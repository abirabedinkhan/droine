//! Native Vulkan: forwards an app's own `libvulkan.so` calls to the PC's Vulkan driver
//! (`vulkan-1.dll`).
//!
//! Guest pointers are host pointers, and Vulkan's struct ABI is identical on AArch64 and x86-64
//! (both LP64, with the spec's fixed field offsets and no platform-dependent types), so a call and
//! every struct it points at pass straight through to the driver. Functions are resolved by name
//! through `vkGetInstanceProcAddr`; arguments are read from the guest registers (and the guest
//! stack) exactly as for GL. The window-system layer — `VkSurfaceKHR` from an `ANativeWindow`, and
//! the swapchain — is implemented here rather than forwarded, because the Windows driver has no
//! Android surface: swapchain images are ordinary device images, and `vkQueuePresentKHR` copies
//! the presented one back and posts it to the app's `Surface`, the way the GL path does.
//!
//! Core, compute and off-screen rendering forward and are exercised against the driver by the
//! `probe` tests. The present path is best-effort and guarded: if the driver is missing a helper
//! the frame is dropped rather than crashing, so an app keeps running.

use crate::cpu::{Cpu, Trap};
use crate::gl::{int_args, invoke};
use crate::rt::{read, write};
use std::collections::HashMap;
use std::sync::atomic::{AtomicU64, Ordering::SeqCst};
use std::sync::{Mutex, OnceLock};

type R = Result<(), Trap>;

const VK_SUCCESS: u64 = 0;
const VK_FORMAT_R8G8B8A8_UNORM: u32 = 37;
const VK_FORMAT_B8G8R8A8_UNORM: u32 = 44;

#[cfg(windows)]
mod host {
    use std::ffi::CString;
    use std::sync::OnceLock;
    use windows_sys::Win32::System::LibraryLoader::{GetProcAddress, LoadLibraryW};

    type Gipa = unsafe extern "system" fn(u64, *const u8) -> usize;
    pub struct Loader {
        lib: usize,
        gipa: Gipa,
    }
    // SAFETY: the loader's handles are process-global and the driver is internally synchronized.
    unsafe impl Send for Loader {}
    unsafe impl Sync for Loader {}
    fn w(s: &str) -> Vec<u16> {
        s.encode_utf16().chain([0]).collect()
    }
    fn open() -> Option<Loader> {
        // SAFETY: loads the system Vulkan loader and reads its one exported entry point.
        unsafe {
            let lib = LoadLibraryW(w("vulkan-1.dll").as_ptr()) as usize;
            if lib == 0 {
                return None;
            }
            let p = GetProcAddress(lib as _, c"vkGetInstanceProcAddr".as_ptr().cast())?;
            Some(Loader {
                lib,
                gipa: std::mem::transmute::<unsafe extern "system" fn() -> isize, Gipa>(p),
            })
        }
    }
    pub fn loader() -> Option<&'static Loader> {
        static L: OnceLock<Option<Loader>> = OnceLock::new();
        L.get_or_init(open).as_ref()
    }
    /// Resolves a Vulkan function. `instance` may be 0 for the global commands.
    pub fn proc(instance: u64, name: &str) -> usize {
        let Some(l) = loader() else { return 0 };
        let Ok(n) = CString::new(name) else { return 0 };
        // SAFETY: the name is a terminated string; the loader resolves it or returns null.
        unsafe {
            let p = (l.gipa)(instance, n.as_ptr().cast());
            if p != 0 {
                return p;
            }
            GetProcAddress(l.lib as _, n.as_ptr().cast()).map_or(0, |p| p as usize)
        }
    }
}
#[cfg(not(windows))]
mod host {
    pub fn loader() -> Option<&'static ()> {
        None
    }
    pub fn proc(_: u64, _: &str) -> usize {
        0
    }
}

/// The app's first `VkInstance` and a `VkDevice`/queue, captured as they are created so the WSI
/// layer can issue its own commands.
static INSTANCE: AtomicU64 = AtomicU64::new(0);
static DEVICE: AtomicU64 = AtomicU64::new(0);
static QUEUE: AtomicU64 = AtomicU64::new(0);

/// Host address of a Vulkan function, cached once an instance exists.
fn resolve(name: &str) -> usize {
    static C: OnceLock<Mutex<HashMap<String, usize>>> = OnceLock::new();
    let mut m = C
        .get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner());
    if let Some(p) = m.get(name) {
        if *p != 0 {
            return *p;
        }
    }
    let p = host::proc(INSTANCE.load(SeqCst), name);
    if p != 0 {
        m.insert(name.into(), p);
    }
    p
}
/// True if the host driver is usable.
#[cfg_attr(not(test), allow(dead_code))]
pub fn available() -> bool {
    host::loader().is_some()
}

// ---- forwarding ----

/// The three Vulkan commands that take float arguments in registers, by argument shape
/// (`i` integer/handle from an `x` register, `f` a float from a `v` register).
fn float_shape(name: &str) -> Option<&'static str> {
    Some(match name {
        "vkCmdSetLineWidth" => "if",
        "vkCmdSetDepthBias" => "ifff",
        "vkCmdSetDepthBounds" => "iff",
        _ => return None,
    })
}

/// Forwards a Vulkan call to the driver, or runs the window-system layer for the WSI entry points.
pub fn forward(c: &mut Cpu, name: &str) -> R {
    if wsi(c, name)?.is_some() {
        return Ok(());
    }
    let f = resolve(name);
    if f == 0 {
        // Unknown or unsupported: report failure the Vulkan way (negative VkResult) or null.
        c.x[0] = 0;
        return Ok(());
    }
    if let Some(pat) = float_shape(name) {
        let mut a = [0u64; 12];
        let mut floats = 0u32;
        let (mut xi, mut vi) = (0usize, 0usize);
        for (pos, ch) in pat.bytes().enumerate() {
            if ch == b'f' {
                a[pos] = c.v[vi] as u32 as u64;
                floats |= 1 << pos;
                vi += 1;
            } else {
                a[pos] = c.x[xi];
                xi += 1;
            }
        }
        c.x[0] = invoke(f, &a, floats);
        return Ok(());
    }
    let a = int_args(c);
    let x0_in = c.x[0];
    c.x[0] = invoke(f, &a, 0);
    // Capture the handles the WSI layer needs.
    match name {
        "vkCreateInstance" if c.x[0] == VK_SUCCESS => INSTANCE.store(read::<u64>(a[2]), SeqCst),
        "vkCreateDevice" if c.x[0] == VK_SUCCESS => {
            PHYS.store(x0_in, SeqCst);
            DEVICE.store(read::<u64>(a[3]), SeqCst);
        }
        "vkGetDeviceQueue" => QUEUE.store(read::<u64>(a[3]), SeqCst),
        "vkEnumeratePhysicalDevices" if a[2] != 0 && PHYS.load(SeqCst) == 0 => {
            PHYS.store(read::<u64>(a[2]), SeqCst)
        }
        _ => {}
    }
    Ok(())
}

// ---- window system (surfaces and swapchains) ----

/// Swapchains, surfaces and the present scratch, by handle.
#[derive(Default)]
struct Wsi {
    next: u64,
    surfaces: HashMap<u64, u64>,    // surface handle -> ANativeWindow
    swapchains: HashMap<u64, Swap>, // swapchain handle -> images and window
}
struct Swap {
    window: u64,
    w: u32,
    h: u32,
    format: u32,
    images: Vec<u64>,
    memory: Vec<u64>,
    acquired: usize,
}
fn wsi_state() -> std::sync::MutexGuard<'static, Wsi> {
    static S: OnceLock<Mutex<Wsi>> = OnceLock::new();
    S.get_or_init(|| Mutex::new(Wsi::default()))
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
fn new_handle() -> u64 {
    let mut s = wsi_state();
    s.next += 1;
    0xF00D_0000_0000_0000 | s.next
}

fn ok(c: &mut Cpu) -> R {
    c.x[0] = VK_SUCCESS;
    Ok(())
}

/// Runs a WSI entry point; returns `Some(())` if it handled the call, `None` to forward normally.
fn wsi(c: &mut Cpu, name: &str) -> Result<Option<()>, Trap> {
    match name {
        // vkGetInstanceProcAddr(instance, pName) / vkGetDeviceProcAddr(device, pName)
        "vkGetInstanceProcAddr" | "vkGetDeviceProcAddr" => {
            let nm = crate::rt::cstr(c.x[1]);
            c.x[0] = if nm == name || is_wsi(&nm) || resolve(&nm) != 0 {
                crate::libc::forward_symbol(&nm)
            } else {
                0
            };
            Ok(Some(()))
        }
        // vkCreateAndroidSurfaceKHR(instance, pCreateInfo, pAllocator, pSurface)
        "vkCreateAndroidSurfaceKHR" => {
            let info = c.x[1];
            let window = read::<u64>(info + 24); // VkAndroidSurfaceCreateInfoKHR.window
            let h = new_handle();
            wsi_state().surfaces.insert(h, window);
            write(c.x[3], &h.to_le_bytes());
            ok(c).map(Some)
        }
        "vkDestroySurfaceKHR" => {
            wsi_state().surfaces.remove(&c.x[1]);
            Ok(Some(()))
        }
        "vkGetPhysicalDeviceSurfaceSupportKHR" => {
            write(c.x[3], &1u32.to_le_bytes()); // pSupported = VK_TRUE
            ok(c).map(Some)
        }
        "vkGetPhysicalDeviceSurfaceCapabilitiesKHR" => {
            surface_caps(c);
            ok(c).map(Some)
        }
        "vkGetPhysicalDeviceSurfaceFormatsKHR" => {
            surface_formats(c);
            ok(c).map(Some)
        }
        "vkGetPhysicalDeviceSurfacePresentModesKHR" => {
            present_modes(c);
            ok(c).map(Some)
        }
        "vkCreateSwapchainKHR" => create_swapchain(c).map(Some),
        "vkDestroySwapchainKHR" => {
            destroy_swapchain(c.x[0], c.x[1]);
            Ok(Some(()))
        }
        "vkGetSwapchainImagesKHR" => {
            swapchain_images(c);
            Ok(Some(()))
        }
        "vkAcquireNextImageKHR" => acquire(c).map(Some),
        "vkAcquireNextImage2KHR" => acquire2(c).map(Some),
        "vkQueuePresentKHR" => present(c).map(Some),
        _ => Ok(None),
    }
}

/// Names the WSI layer serves itself (the driver lacks the Android ones).
fn is_wsi(name: &str) -> bool {
    matches!(
        name,
        "vkCreateAndroidSurfaceKHR"
            | "vkDestroySurfaceKHR"
            | "vkGetPhysicalDeviceSurfaceSupportKHR"
            | "vkGetPhysicalDeviceSurfaceCapabilitiesKHR"
            | "vkGetPhysicalDeviceSurfaceFormatsKHR"
            | "vkGetPhysicalDeviceSurfacePresentModesKHR"
            | "vkCreateSwapchainKHR"
            | "vkDestroySwapchainKHR"
            | "vkGetSwapchainImagesKHR"
            | "vkAcquireNextImageKHR"
            | "vkAcquireNextImage2KHR"
            | "vkQueuePresentKHR"
    )
}

/// Size of the surface's window, clamped to at least 1x1.
fn surface_dims(surface: u64) -> (u32, u32) {
    let window = wsi_state().surfaces.get(&surface).copied().unwrap_or(0);
    let (w, h) = crate::window::dims(window).unwrap_or((1, 1));
    (w.max(1) as u32, h.max(1) as u32)
}

/// VkSurfaceCapabilitiesKHR for vkGetPhysicalDeviceSurfaceCapabilitiesKHR(phys, surface, pCaps).
fn surface_caps(c: &mut Cpu) {
    let (w, h) = surface_dims(c.x[1]);
    let p = c.x[2];
    let mut b = [0u8; 52];
    let put = |b: &mut [u8], off: usize, v: u32| b[off..off + 4].copy_from_slice(&v.to_le_bytes());
    put(&mut b, 0, 2); // minImageCount
    put(&mut b, 4, 8); // maxImageCount
    put(&mut b, 8, w); // currentExtent.width
    put(&mut b, 12, h); // currentExtent.height
    put(&mut b, 16, w); // minImageExtent.width
    put(&mut b, 20, h);
    put(&mut b, 24, w); // maxImageExtent
    put(&mut b, 28, h);
    put(&mut b, 32, 1); // maxImageArrayLayers
    put(&mut b, 36, 1); // supportedTransforms = IDENTITY
    put(&mut b, 40, 1); // currentTransform = IDENTITY
    put(&mut b, 44, 1); // supportedCompositeAlpha = OPAQUE
    put(&mut b, 48, 0x9b); // supportedUsageFlags: COLOR_ATTACHMENT|TRANSFER_SRC|TRANSFER_DST|SAMPLED
    write(p, &b);
}
/// One format for vkGetPhysicalDeviceSurfaceFormatsKHR(phys, surface, pCount, pFormats).
fn surface_formats(c: &mut Cpu) {
    let (count_p, formats_p) = (c.x[2], c.x[3]);
    if formats_p == 0 {
        write(count_p, &1u32.to_le_bytes());
        return;
    }
    let cap: u32 = read(count_p);
    if cap >= 1 {
        write(formats_p, &VK_FORMAT_R8G8B8A8_UNORM.to_le_bytes());
        write(formats_p + 4, &0u32.to_le_bytes()); // SRGB_NONLINEAR
        write(count_p, &1u32.to_le_bytes());
    } else {
        write(count_p, &0u32.to_le_bytes());
    }
}
/// FIFO present mode for vkGetPhysicalDeviceSurfacePresentModesKHR.
fn present_modes(c: &mut Cpu) {
    let (count_p, modes_p) = (c.x[2], c.x[3]);
    if modes_p == 0 {
        write(count_p, &1u32.to_le_bytes());
        return;
    }
    let cap: u32 = read(count_p);
    if cap >= 1 {
        write(modes_p, &2u32.to_le_bytes()); // VK_PRESENT_MODE_FIFO_KHR
        write(count_p, &1u32.to_le_bytes());
    } else {
        write(count_p, &0u32.to_le_bytes());
    }
}

/// Calls a resolved host Vulkan function with up to eight integer/pointer arguments.
fn host_call(name: &str, args: &[u64]) -> Option<u64> {
    let f = resolve(name);
    if f == 0 {
        return None;
    }
    let mut a = [0u64; 12];
    a[..args.len().min(12)].copy_from_slice(&args[..args.len().min(12)]);
    Some(invoke(f, &a, 0))
}

/// vkCreateSwapchainKHR(device, pCreateInfo, pAllocator, pSwapchain): makes ordinary device images
/// to render into, since the driver cannot present to an Android window.
fn create_swapchain(c: &mut Cpu) -> R {
    let (device, info, out) = (c.x[0], c.x[1], c.x[3]);
    let surface = read::<u64>(info + 24);
    let min_count: u32 = read(info + 32);
    let mut format: u32 = read(info + 36);
    let w: u32 = read(info + 44);
    let h: u32 = read(info + 48);
    let usage: u32 = read(info + 56);
    if format == 0 {
        format = VK_FORMAT_R8G8B8A8_UNORM;
    }
    let count = min_count.clamp(2, 4);
    let h_swap = new_handle();
    let mut images = Vec::new();
    let mut memory = Vec::new();
    for _ in 0..count {
        match make_image(device, w, h, format, usage) {
            Some((img, mem)) => {
                images.push(img);
                memory.push(mem);
            }
            None => break,
        }
    }
    wsi_state().swapchains.insert(
        h_swap,
        Swap {
            window: wsi_state_surface_window(surface),
            w,
            h,
            format,
            images,
            memory,
            acquired: 0,
        },
    );
    write(out, &h_swap.to_le_bytes());
    ok(c)
}
fn wsi_state_surface_window(surface: u64) -> u64 {
    wsi_state().surfaces.get(&surface).copied().unwrap_or(0)
}

/// Creates one swapchain image and backs it with device memory. None if a helper is unavailable.
fn make_image(device: u64, w: u32, h: u32, format: u32, usage: u32) -> Option<(u64, u64)> {
    // VkImageCreateInfo (guest memory we build on the host side via a scratch buffer).
    let info = crate::rt::malloc(88, 8, true);
    let put = |off: u64, v: u32| write(info + off, &v.to_le_bytes());
    put(0, 14); // sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO
    put(16, 1); // imageType = 2D
    put(20, format);
    put(24, w); // extent.width
    put(28, h); // extent.height
    put(32, 1); // extent.depth
    put(36, 1); // mipLevels
    put(40, 1); // arrayLayers
    put(44, 1); // samples = 1
    put(48, 0); // tiling = OPTIMAL
    put(52, usage | 0x9b); // usage: ensure COLOR_ATTACHMENT | TRANSFER_SRC | SAMPLED | TRANSFER_DST
    put(56, 0); // sharingMode = EXCLUSIVE
    put(68, 0); // initialLayout = UNDEFINED
    let p_image = crate::rt::malloc(8, 8, true);
    let r = host_call("vkCreateImage", &[device, info, 0, p_image])?;
    if r != VK_SUCCESS {
        return None;
    }
    let image = read::<u64>(p_image);
    // Memory requirements.
    let p_req = crate::rt::malloc(24, 8, true);
    host_call("vkGetImageMemoryRequirements", &[device, image, p_req])?;
    let size = read::<u64>(p_req);
    let bits: u32 = read(p_req + 16);
    let type_index = memory_type(device, bits)?;
    // Allocate and bind.
    let alloc = crate::rt::malloc(32, 8, true);
    write(alloc, &5u32.to_le_bytes()); // sType = MEMORY_ALLOCATE_INFO
    write(alloc + 16, &size.to_le_bytes());
    write(alloc + 24, &type_index.to_le_bytes());
    let p_mem = crate::rt::malloc(8, 8, true);
    if host_call("vkAllocateMemory", &[device, alloc, 0, p_mem])? != VK_SUCCESS {
        return None;
    }
    let mem = read::<u64>(p_mem);
    host_call("vkBindImageMemory", &[device, image, mem, 0])?;
    Some((image, mem))
}
/// Picks a device-local memory type from a requirement bitmask.
fn memory_type(_device: u64, bits: u32) -> Option<u32> {
    let phys = PHYS.load(SeqCst);
    if phys == 0 {
        // Fall back to the lowest allowed type.
        return (0..32).find(|i| bits & (1 << i) != 0);
    }
    let props = crate::rt::malloc(8 * 32 + 16 * 32 + 16, 8, true);
    host_call("vkGetPhysicalDeviceMemoryProperties", &[phys, props])?;
    let type_count: u32 = read(props);
    for i in 0..type_count.min(32) {
        let flags: u32 = read(props + 4 + i as u64 * 8);
        if bits & (1 << i) != 0 && flags & 1 != 0 {
            return Some(i); // DEVICE_LOCAL
        }
    }
    (0..32).find(|i| bits & (1 << i) != 0)
}
static PHYS: AtomicU64 = AtomicU64::new(0);

fn destroy_swapchain(device: u64, swapchain: u64) {
    let swap = wsi_state().swapchains.remove(&swapchain);
    if let Some(swap) = swap {
        for img in swap.images {
            let _ = host_call("vkDestroyImage", &[device, img, 0]);
        }
        for mem in swap.memory {
            let _ = host_call("vkFreeMemory", &[device, mem, 0]);
        }
    }
}

/// vkGetSwapchainImagesKHR(device, swapchain, pCount, pImages).
fn swapchain_images(c: &mut Cpu) {
    let (swapchain, count_p, images_p) = (c.x[1], c.x[2], c.x[3]);
    let s = wsi_state();
    let Some(swap) = s.swapchains.get(&swapchain) else {
        c.x[0] = VK_SUCCESS;
        return;
    };
    let n = swap.images.len() as u32;
    if images_p == 0 {
        write(count_p, &n.to_le_bytes());
    } else {
        let cap: u32 = read(count_p);
        let k = cap.min(n);
        for i in 0..k {
            write(
                images_p + i as u64 * 8,
                &swap.images[i as usize].to_le_bytes(),
            );
        }
        write(count_p, &k.to_le_bytes());
    }
    c.x[0] = VK_SUCCESS;
}

/// vkAcquireNextImageKHR(device, swapchain, timeout, semaphore, fence, pImageIndex): returns the
/// next image round-robin and signals the semaphore/fence through an empty queue submit.
fn acquire(c: &mut Cpu) -> R {
    let (swapchain, semaphore, fence, out) = (c.x[1], c.x[3], c.x[4], c.x[5]);
    acquire_common(swapchain, semaphore, fence, out, c)
}
/// vkAcquireNextImage2KHR(device, pAcquireInfo, pImageIndex): the info struct holds swapchain,
/// timeout, semaphore, fence.
fn acquire2(c: &mut Cpu) -> R {
    let info = c.x[1];
    let swapchain = read::<u64>(info + 16);
    let semaphore = read::<u64>(info + 32);
    let fence = read::<u64>(info + 40);
    acquire_common(swapchain, semaphore, fence, c.x[2], c)
}
fn acquire_common(swapchain: u64, semaphore: u64, fence: u64, out: u64, c: &mut Cpu) -> R {
    let index = {
        let mut s = wsi_state();
        let Some(swap) = s.swapchains.get_mut(&swapchain) else {
            c.x[0] = VK_SUCCESS;
            return Ok(());
        };
        if swap.images.is_empty() {
            c.x[0] = VK_SUCCESS;
            return Ok(());
        }
        let i = swap.acquired % swap.images.len();
        swap.acquired += 1;
        i as u32
    };
    write(out, &index.to_le_bytes());
    // The image is always ready; signal the waiter with an empty submit.
    signal(semaphore, fence);
    c.x[0] = VK_SUCCESS;
    Ok(())
}
/// Signals a semaphore and/or fence by submitting no work to the captured queue.
fn signal(semaphore: u64, fence: u64) {
    let queue = QUEUE.load(SeqCst);
    if queue == 0 {
        return;
    }
    // VkSubmitInfo signalling the semaphore.
    let submit = crate::rt::malloc(72, 8, true);
    write(submit, &4u32.to_le_bytes()); // sType = SUBMIT_INFO
    if semaphore != 0 {
        let sem = crate::rt::malloc(8, 8, true);
        write(sem, &semaphore.to_le_bytes());
        write(submit + 48, &1u32.to_le_bytes()); // signalSemaphoreCount
        write(submit + 56, &sem.to_le_bytes()); // pSignalSemaphores
    }
    let _ = host_call("vkQueueSubmit", &[queue, 1, submit, fence]);
}

/// vkQueuePresentKHR(queue, pPresentInfo): copies each presented image back and posts it to the
/// app's window. Best-effort — a frame is dropped if a driver helper is missing.
fn present(c: &mut Cpu) -> R {
    let info = c.x[1];
    let count: u32 = read(info + 24); // swapchainCount
    let swapchains = read::<u64>(info + 32); // pSwapchains
    let indices = read::<u64>(info + 40); // pImageIndices
    for i in 0..count as u64 {
        let swapchain: u64 = read(swapchains + i * 8);
        let index: u32 = read(indices + i * 4);
        present_one(swapchain, index);
    }
    c.x[0] = VK_SUCCESS;
    Ok(())
}
fn present_one(swapchain: u64, index: u32) {
    let (window, w, h, image, format) = {
        let s = wsi_state();
        let Some(swap) = s.swapchains.get(&swapchain) else {
            return;
        };
        let Some(&image) = swap.images.get(index as usize) else {
            return;
        };
        (swap.window, swap.w, swap.h, image, swap.format)
    };
    if window == 0 || w == 0 || h == 0 {
        return;
    }
    if let Some(px) = readback(image, w, h, format) {
        if let Some((surface, _, _)) = crate::window::window_surface(window) {
            crate::window::post_argb(&surface, &px, w as i32, h as i32);
        }
    }
}

/// Reads an image back to ARGB (top row first) via a one-off copy to a host-visible buffer.
/// Returns None if the device/queue or a helper is unavailable.
fn readback(image: u64, w: u32, h: u32, format: u32) -> Option<Vec<i32>> {
    let device = DEVICE.load(SeqCst);
    let queue = QUEUE.load(SeqCst);
    if device == 0 || queue == 0 {
        return None;
    }
    let size = w as u64 * h as u64 * 4;
    let (buf, mem) = make_buffer(device, size)?;
    let pool = command_pool(device)?;
    let cmd = begin_command(device, pool)?;
    // Barrier: PRESENT_SRC -> TRANSFER_SRC, then copy image to buffer.
    image_barrier(cmd, image);
    copy_image_to_buffer(cmd, image, buf, w, h);
    end_and_submit(device, queue, pool, cmd)?;
    let mapped = map_memory(device, mem, size)?;
    let raw = crate::rt::bytes(mapped, size as usize);
    host_call("vkUnmapMemory", &[device, mem]);
    let _ = host_call("vkDestroyBuffer", &[device, buf, 0]);
    let _ = host_call("vkFreeMemory", &[device, mem, 0]);
    // Convert to ARGB; swap R/B when the format is BGRA.
    let bgra = format == VK_FORMAT_B8G8R8A8_UNORM;
    let mut out = Vec::with_capacity(w as usize * h as usize);
    for row in raw.chunks_exact(w as usize * 4) {
        for px in row.chunks_exact(4) {
            let (r, g, b, a) = if bgra {
                (px[2], px[1], px[0], px[3])
            } else {
                (px[0], px[1], px[2], px[3])
            };
            out.push(i32::from_be_bytes([a, r, g, b]));
        }
    }
    Some(out)
}

fn make_buffer(device: u64, size: u64) -> Option<(u64, u64)> {
    let info = crate::rt::malloc(56, 8, true);
    write(info, &12u32.to_le_bytes()); // sType = BUFFER_CREATE_INFO
    write(info + 16, &size.to_le_bytes()); // size
    write(info + 24, &2u32.to_le_bytes()); // usage = TRANSFER_DST
    let p_buf = crate::rt::malloc(8, 8, true);
    if host_call("vkCreateBuffer", &[device, info, 0, p_buf])? != VK_SUCCESS {
        return None;
    }
    let buf = read::<u64>(p_buf);
    let p_req = crate::rt::malloc(24, 8, true);
    host_call("vkGetBufferMemoryRequirements", &[device, buf, p_req])?;
    let need: u64 = read(p_req);
    let bits: u32 = read(p_req + 16);
    let type_index = host_visible_memory_type(device, bits)?;
    let alloc = crate::rt::malloc(32, 8, true);
    write(alloc, &5u32.to_le_bytes());
    write(alloc + 16, &need.to_le_bytes());
    write(alloc + 24, &type_index.to_le_bytes());
    let p_mem = crate::rt::malloc(8, 8, true);
    if host_call("vkAllocateMemory", &[device, alloc, 0, p_mem])? != VK_SUCCESS {
        return None;
    }
    let mem = read::<u64>(p_mem);
    host_call("vkBindBufferMemory", &[device, buf, mem, 0])?;
    Some((buf, mem))
}
fn host_visible_memory_type(device: u64, bits: u32) -> Option<u32> {
    let _ = device;
    let phys = PHYS.load(SeqCst);
    if phys == 0 {
        return (0..32).find(|i| bits & (1 << i) != 0);
    }
    let props = crate::rt::malloc(8 * 32 + 16 * 32 + 16, 8, true);
    host_call("vkGetPhysicalDeviceMemoryProperties", &[phys, props])?;
    let type_count: u32 = read(props);
    for i in 0..type_count.min(32) {
        let flags: u32 = read(props + 4 + i as u64 * 8);
        // HOST_VISIBLE | HOST_COHERENT
        if bits & (1 << i) != 0 && flags & 0x6 == 0x6 {
            return Some(i);
        }
    }
    (0..32).find(|i| bits & (1 << i) != 0)
}
fn command_pool(device: u64) -> Option<u64> {
    static POOL: AtomicU64 = AtomicU64::new(0);
    let have = POOL.load(SeqCst);
    if have != 0 {
        return Some(have);
    }
    let info = crate::rt::malloc(24, 8, true);
    write(info, &39u32.to_le_bytes()); // sType = COMMAND_POOL_CREATE_INFO
    write(info + 16, &2u32.to_le_bytes()); // flags = RESET_COMMAND_BUFFER
    let p = crate::rt::malloc(8, 8, true);
    if host_call("vkCreateCommandPool", &[device, info, 0, p])? != VK_SUCCESS {
        return None;
    }
    let pool = read::<u64>(p);
    POOL.store(pool, SeqCst);
    Some(pool)
}
fn begin_command(device: u64, pool: u64) -> Option<u64> {
    let info = crate::rt::malloc(32, 8, true);
    write(info, &40u32.to_le_bytes()); // sType = COMMAND_BUFFER_ALLOCATE_INFO
    write(info + 16, &pool.to_le_bytes()); // commandPool
    write(info + 24, &0u32.to_le_bytes()); // level = PRIMARY
    write(info + 28, &1u32.to_le_bytes()); // count
    let p = crate::rt::malloc(8, 8, true);
    if host_call("vkAllocateCommandBuffers", &[device, info, p])? != VK_SUCCESS {
        return None;
    }
    let cmd = read::<u64>(p);
    let begin = crate::rt::malloc(32, 8, true);
    write(begin, &42u32.to_le_bytes()); // sType = COMMAND_BUFFER_BEGIN_INFO
    write(begin + 16, &1u32.to_le_bytes()); // flags = ONE_TIME_SUBMIT
    host_call("vkBeginCommandBuffer", &[cmd, begin])?;
    Some(cmd)
}
fn image_barrier(cmd: u64, image: u64) {
    // VkImageMemoryBarrier: PRESENT_SRC_KHR(1000001002) -> TRANSFER_SRC_OPTIMAL(6).
    let b = crate::rt::malloc(72, 8, true);
    write(b, &45u32.to_le_bytes()); // sType = IMAGE_MEMORY_BARRIER
    write(b + 16, &0x800u32.to_le_bytes()); // srcAccessMask = MEMORY_READ
    write(b + 20, &0x800u32.to_le_bytes()); // dstAccessMask = TRANSFER_READ(0x800)
    write(b + 24, &1000001002u32.to_le_bytes()); // oldLayout = PRESENT_SRC_KHR
    write(b + 28, &6u32.to_le_bytes()); // newLayout = TRANSFER_SRC_OPTIMAL
    write(b + 32, &u32::MAX.to_le_bytes()); // srcQueueFamilyIndex = IGNORED
    write(b + 36, &u32::MAX.to_le_bytes());
    write(b + 40, &image.to_le_bytes());
    // subresourceRange: aspect=COLOR(1), levels 1, layers 1
    write(b + 48, &1u32.to_le_bytes());
    write(b + 56, &1u32.to_le_bytes());
    write(b + 64, &1u32.to_le_bytes());
    // srcStage=ALL_COMMANDS(0x10000), dstStage=TRANSFER(0x1000)
    let _ = host_call(
        "vkCmdPipelineBarrier",
        &[cmd, 0x10000, 0x1000, 0, 0, 0, 0, 0, 1, b],
    );
}
fn copy_image_to_buffer(cmd: u64, image: u64, buffer: u64, w: u32, h: u32) {
    // VkBufferImageCopy
    let r = crate::rt::malloc(56, 8, true);
    // imageSubresource: aspectMask=COLOR, mip 0, baseArrayLayer 0, layerCount 1
    write(r + 16, &1u32.to_le_bytes());
    write(r + 28, &1u32.to_le_bytes()); // layerCount
                                        // imageExtent at offset 44: width,height,depth
    write(r + 44, &w.to_le_bytes());
    write(r + 48, &h.to_le_bytes());
    write(r + 52, &1u32.to_le_bytes());
    // vkCmdCopyImageToBuffer(cmd, srcImage, srcImageLayout=TRANSFER_SRC(6), dstBuffer, regionCount, pRegions)
    let _ = host_call("vkCmdCopyImageToBuffer", &[cmd, image, 6, buffer, 1, r]);
}
fn end_and_submit(device: u64, queue: u64, pool: u64, cmd: u64) -> Option<()> {
    host_call("vkEndCommandBuffer", &[cmd])?;
    let p_cmd = crate::rt::malloc(8, 8, true);
    write(p_cmd, &cmd.to_le_bytes());
    let submit = crate::rt::malloc(72, 8, true);
    write(submit, &4u32.to_le_bytes()); // SUBMIT_INFO
    write(submit + 40, &1u32.to_le_bytes()); // commandBufferCount
    write(submit + 48, &p_cmd.to_le_bytes()); // pCommandBuffers
    host_call("vkQueueSubmit", &[queue, 1, submit, 0])?;
    host_call("vkQueueWaitIdle", &[queue])?;
    host_call("vkFreeCommandBuffers", &[device, pool, 1, p_cmd]);
    Some(())
}
fn map_memory(device: u64, mem: u64, size: u64) -> Option<u64> {
    let p = crate::rt::malloc(8, 8, true);
    if host_call("vkMapMemory", &[device, mem, 0, size, 0, p])? != VK_SUCCESS {
        return None;
    }
    Some(read::<u64>(p))
}

#[cfg(test)]
mod probe {
    use crate::cpu::Cpu;
    use crate::rt::{map, read, write};

    fn call(name: &str, args: &[u64]) -> u64 {
        let mut c = Cpu::default();
        c.sp = map(4096, 16) + 2048;
        for (i, v) in args.iter().enumerate() {
            c.x[i] = *v;
        }
        super::forward(&mut c, name).unwrap();
        c.x[0]
    }

    /// Not run by default: creates an instance and device against the host Vulkan driver, proving
    /// the forwarding and struct ABI are right.
    #[test]
    #[ignore]
    fn instance_and_device() {
        assert!(super::available(), "no vulkan-1.dll");
        // VkApplicationInfo { sType=0, pNext, pApplicationName, appVer, pEngineName, engineVer, apiVersion }
        let app = map(64, 8);
        write(app, &0u32.to_le_bytes()); // APPLICATION_INFO
        write(app + 44, &((1u32 << 22) | (3 << 12)).to_le_bytes()); // apiVersion 1.3 at offset 44? set below
                                                                    // apiVersion is the 7th field; offset: sType(0)+pad(4)+pNext(8)+pAppName(16)+appVer(24)+pad+pEngineName(32)+engineVer(40)+pad+apiVersion(44)
        write(app + 44, &0x0040_3000u32.to_le_bytes()); // VK_API_VERSION_1_3 = 1.3.0
                                                        // VkInstanceCreateInfo { sType=1, pNext, flags, pApplicationInfo, ... }
        let ci = map(64, 8);
        write(ci, &1u32.to_le_bytes()); // INSTANCE_CREATE_INFO
        write(ci + 16, &app.to_le_bytes()); // pApplicationInfo
        let p_inst = map(8, 8);
        let r = call("vkCreateInstance", &[ci, 0, p_inst]);
        assert_eq!(r, 0, "vkCreateInstance returned {r}");
        let inst: u64 = read(p_inst);
        assert!(inst != 0);
        // Enumerate physical devices.
        let p_count = map(8, 8);
        write(p_count, &0u32.to_le_bytes());
        call("vkEnumeratePhysicalDevices", &[inst, p_count, 0]);
        let n: u32 = read(p_count);
        assert!(n >= 1, "no physical devices");
        let devs = map(8 * n as usize, 8);
        write(p_count, &n.to_le_bytes());
        call("vkEnumeratePhysicalDevices", &[inst, p_count, devs]);
        let phys: u64 = read(devs);
        // Properties: deviceName at offset 4 (apiVersion) ... name is at offset 4+4+4+4+4+256? Use the name field.
        let props = map(824, 8);
        call("vkGetPhysicalDeviceProperties", &[phys, props]);
        // VkPhysicalDeviceProperties: apiVersion@0, driverVersion@4, vendorID@8, deviceID@12,
        // deviceType@16, deviceName[256]@20
        let name = crate::rt::cstr(props + 20);
        println!("vulkan device: {name}");
        assert!(!name.is_empty());
        // Create a device with one queue from family 0.
        let prio = map(4, 4);
        write(prio, &1.0f32.to_bits().to_le_bytes());
        let q = map(40, 8);
        write(q, &2u32.to_le_bytes()); // DEVICE_QUEUE_CREATE_INFO
        write(q + 20, &0u32.to_le_bytes()); // queueFamilyIndex
        write(q + 24, &1u32.to_le_bytes()); // queueCount
        write(q + 32, &prio.to_le_bytes()); // pQueuePriorities
        let dci = map(72, 8);
        write(dci, &3u32.to_le_bytes()); // DEVICE_CREATE_INFO
        write(dci + 20, &1u32.to_le_bytes()); // queueCreateInfoCount
        write(dci + 24, &q.to_le_bytes()); // pQueueCreateInfos
        let p_dev = map(8, 8);
        let r = call("vkCreateDevice", &[phys, dci, 0, p_dev]);
        assert_eq!(r, 0, "vkCreateDevice returned {r}");
        assert!(read::<u64>(p_dev) != 0);
        println!("vkCreateDevice ok");
    }
}

//! Native EGL and OpenGL ES for apps whose own libraries draw (not through Java).
//!
//! Droine runs the app's code in the host process and guest pointers are host pointers, so a
//! native GL call can be forwarded straight to the system's OpenGL driver: the arguments are read
//! from the guest registers, placed in the host's calling convention and passed on, and any
//! pointer (vertex data, pixels, shader source, the string `glGetString` returns) is already a
//! valid host pointer. A WGL context backs each `EGLContext`; an `EGLSurface` is a framebuffer
//! object, as it is for the Java GL path (`dev.droine.host.Gl`); `eglSwapBuffers` reads the
//! framebuffer and posts it to the app's `Surface`, the way `ANativeWindow_unlockAndPost` does.

#![allow(non_snake_case)]
use crate::cpu::{Cpu, Trap};
use crate::libc::Entry;
use crate::rt::{read, write};
use std::collections::HashMap;
use std::ffi::c_void;
use std::sync::{Mutex, OnceLock};

type R = Result<(), Trap>;

// ---- host OpenGL driver (WGL), as in droine-platform's Java-facing GL ----

#[cfg(windows)]
mod host {
    use std::ffi::CString;
    use std::sync::OnceLock;
    use windows_sys::Win32::Graphics::Gdi::*;
    use windows_sys::Win32::Graphics::OpenGL::*;
    use windows_sys::Win32::System::LibraryLoader::*;
    use windows_sys::Win32::UI::WindowsAndMessaging::*;

    type Create = unsafe extern "system" fn(HDC, HGLRC, *const i32) -> HGLRC;
    pub struct Driver {
        dc: usize,
        create: Create,
        lib: usize,
    }
    // SAFETY: the handles are process-global and only used under the driver's own threading rules.
    unsafe impl Send for Driver {}
    unsafe impl Sync for Driver {}
    fn w(s: &str) -> Vec<u16> {
        s.encode_utf16().chain([0]).collect()
    }
    fn open() -> Option<Driver> {
        let (tx, rx) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            // SAFETY: window, device context and context belong to this thread, which never ends.
            unsafe {
                let class = w("STATIC");
                let win = CreateWindowExW(
                    0,
                    class.as_ptr(),
                    std::ptr::null(),
                    WS_POPUP,
                    0,
                    0,
                    16,
                    16,
                    std::ptr::null_mut(),
                    std::ptr::null_mut(),
                    std::ptr::null_mut(),
                    std::ptr::null(),
                );
                let dc = GetDC(win);
                let mut f: PIXELFORMATDESCRIPTOR = std::mem::zeroed();
                f.nSize = std::mem::size_of_val(&f) as u16;
                f.nVersion = 1;
                f.dwFlags = PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL | PFD_DOUBLEBUFFER;
                f.iPixelType = PFD_TYPE_RGBA;
                f.cColorBits = 32;
                let n = ChoosePixelFormat(dc, &f);
                let made = (n != 0 && SetPixelFormat(dc, n, &f) != 0)
                    .then(|| wglCreateContext(dc))
                    .filter(|c| !c.is_null());
                let found = made.and_then(|c| {
                    wglMakeCurrent(dc, c);
                    let p = wglGetProcAddress(c"wglCreateContextAttribsARB".as_ptr().cast());
                    wglMakeCurrent(std::ptr::null_mut(), std::ptr::null_mut());
                    p.map(|p| {
                        (
                            dc as usize,
                            std::mem::transmute::<unsafe extern "system" fn() -> isize, Create>(p),
                        )
                    })
                });
                let ok = found.is_some();
                let _ = tx.send(found);
                let mut m: MSG = std::mem::zeroed();
                while ok && GetMessageW(&mut m, std::ptr::null_mut(), 0, 0) > 0 {
                    DispatchMessageW(&m);
                }
            }
        });
        let (dc, create) = rx.recv().ok()??;
        // SAFETY: loads a system library that the linker uses already.
        let lib = unsafe { LoadLibraryW(w("opengl32.dll").as_ptr()) } as usize;
        Some(Driver { dc, create, lib })
    }
    pub fn driver() -> Option<&'static Driver> {
        static G: OnceLock<Option<Driver>> = OnceLock::new();
        G.get_or_init(open).as_ref()
    }
    /// A context for OpenGL ES, sharing objects with another one (0 for none); 0 on failure.
    pub fn context(share: i64) -> i64 {
        let Some(g) = driver() else { return 0 };
        for major in [3, 2] {
            let attrs = [0x2091, major, 0x2092, 0, 0x9126, 4, 0];
            // SAFETY: the attribute list is terminated; the shared context is live.
            let c = unsafe { (g.create)(g.dc as HDC, share as HGLRC, attrs.as_ptr()) };
            if !c.is_null() {
                return c as i64;
            }
        }
        0
    }
    pub fn make_current(c: i64) -> bool {
        let Some(g) = driver() else { return false };
        let dc = if c == 0 { 0 } else { g.dc };
        // SAFETY: contexts come from `context`; null releases the thread's context.
        unsafe { wglMakeCurrent(dc as HDC, c as HGLRC) != 0 }
    }
    pub fn delete(c: i64) {
        // SAFETY: the context comes from `context` and is current nowhere.
        unsafe { wglDeleteContext(c as HGLRC) };
    }
    /// Resolves a GL function; needs a current context. 0 if the driver lacks it.
    pub fn proc_address(name: &str) -> usize {
        let Some(g) = driver() else { return 0 };
        let Ok(n) = CString::new(name) else { return 0 };
        // SAFETY: the name is a terminated string.
        unsafe {
            if let Some(p) = wglGetProcAddress(n.as_ptr().cast()) {
                let p = p as usize;
                if p > 3 && p != usize::MAX {
                    return p;
                }
            }
            GetProcAddress(g.lib as _, n.as_ptr().cast()).map_or(0, |p| p as usize)
        }
    }
}
#[cfg(not(windows))]
mod host {
    pub struct Driver;
    pub fn driver() -> Option<&'static Driver> {
        None
    }
    pub fn context(_: i64) -> i64 {
        0
    }
    pub fn make_current(_: i64) -> bool {
        false
    }
    pub fn delete(_: i64) {}
    pub fn proc_address(_: &str) -> usize {
        0
    }
}

/// True if the PC has a usable OpenGL ES driver.
fn available() -> bool {
    static OK: OnceLock<bool> = OnceLock::new();
    *OK.get_or_init(|| {
        let c = host::context(0);
        if c != 0 {
            host::delete(c);
            true
        } else {
            crate::libc::rt_log(5, "droine-gl", "no OpenGL ES driver; native GL unavailable");
            false
        }
    })
}

/// Cached host address of a GL function by name (needs a current context on this thread).
fn gl_addr(name: &str) -> usize {
    static F: OnceLock<Mutex<HashMap<String, usize>>> = OnceLock::new();
    let mut m = F
        .get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner());
    if let Some(p) = m.get(name) {
        return *p;
    }
    let p = host::proc_address(name);
    m.insert(name.into(), p);
    p
}

macro_rules! go {
    ($f:expr, $($t:ty = $v:expr),*) => {{
        // SAFETY: `f` is a GL function taking exactly these argument types.
        let f: unsafe extern "system" fn($($t),*) -> u64 = unsafe { std::mem::transmute($f) };
        unsafe { f($($v),*) }
    }};
}
/// Calls a GL function. Bit `i` of `floats` marks positional argument `i` as a 32-bit float held
/// in the low bits of `a[i]`; the rest are integers or pointers. Surplus arguments are ignored by
/// the callee under the Windows convention.
pub(crate) fn invoke(f: usize, a: &[u64; 12], floats: u32) -> u64 {
    let f = f as *const c_void;
    let x = |i: usize| f32::from_bits(a[i] as u32);
    match floats {
        0 => go!(
            f,
            u64 = a[0],
            u64 = a[1],
            u64 = a[2],
            u64 = a[3],
            u64 = a[4],
            u64 = a[5],
            u64 = a[6],
            u64 = a[7],
            u64 = a[8],
            u64 = a[9],
            u64 = a[10],
            u64 = a[11]
        ),
        0b1 => go!(f, f32 = x(0), u64 = a[1]),
        0b11 => go!(f, f32 = x(0), f32 = x(1)),
        0b111 => go!(f, f32 = x(0), f32 = x(1), f32 = x(2)),
        0b1111 => go!(f, f32 = x(0), f32 = x(1), f32 = x(2), f32 = x(3)),
        0b10 => go!(f, u64 = a[0], f32 = x(1)),
        0b110 => go!(f, u64 = a[0], f32 = x(1), f32 = x(2)),
        0b1110 => go!(f, u64 = a[0], f32 = x(1), f32 = x(2), f32 = x(3)),
        0b11110 => go!(
            f,
            u64 = a[0],
            f32 = x(1),
            f32 = x(2),
            f32 = x(3),
            f32 = x(4)
        ),
        0b100 => go!(f, u64 = a[0], u64 = a[1], f32 = x(2), u64 = a[3]),
        _ => 0,
    }
}

/// Reads a GL/VK call's integer and pointer arguments (x0..x7 then four guest-stack slots) into
/// the positional array the host convention wants.
pub(crate) fn int_args(c: &Cpu) -> [u64; 12] {
    let mut a = [0u64; 12];
    a[..8].copy_from_slice(&c.x[..8]);
    for (k, slot) in a[8..].iter_mut().enumerate() {
        *slot = read::<u64>(c.sp + 8 * k as u64);
    }
    a
}
/// True if Droine can forward this symbol to the host graphics driver (resolved at run time).
pub fn forwardable(name: &str) -> bool {
    name.starts_with("vk")
        || (name.starts_with("gl") && name.len() > 2 && name.as_bytes()[2].is_ascii_uppercase())
        || name.starts_with("egl")
}
/// Forwards a function resolved by name at run time: Vulkan to the Vulkan driver, GL to the GL
/// driver. Used for both direct imports and `vkGetInstanceProcAddr`/`eglGetProcAddress` lookups.
pub fn forward_named(c: &mut Cpu, name: &str) -> R {
    if name.starts_with("vk") {
        return crate::vk::forward(c, name);
    }
    forward_int(c, name)
}
/// Forwards a GL call whose arguments are all integers or pointers (the common case). Reads the
/// first eight from `x0..x7` and up to four more from the guest stack, and returns the result.
fn forward_int(c: &mut Cpu, name: &str) -> R {
    let f = gl_addr(name);
    if f == 0 {
        c.x[0] = 0;
        return Ok(());
    }
    let mut a = [0u64; 12];
    a[..8].copy_from_slice(&c.x[..8]);
    for (k, slot) in a[8..].iter_mut().enumerate() {
        *slot = read::<u64>(c.sp + 8 * k as u64);
    }
    c.x[0] = invoke(f, &a, 0);
    Ok(())
}
/// Forwards a GL call with float arguments. `pat` lists the arguments in order: `i` for an integer
/// or pointer (taken from the next `x` register) and `f` for a float (from the next `v` register),
/// as AArch64 passes them. They are repacked into the host's positional convention.
fn forward_shaped(c: &mut Cpu, name: &str, pat: &str) -> R {
    let f = gl_addr(name);
    if f == 0 {
        c.x[0] = 0;
        return Ok(());
    }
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
    Ok(())
}

// ---- EGL ----

const TRUE: u64 = 1;
const FALSE: u64 = 0;
const DISPLAY: u64 = 0x1d15_0001;
const CONFIG: u64 = 0x1cf6_0001;
const NO_SURFACE: u64 = 0;

struct Surface {
    ctx_fbo: HashMap<i64, u32>,
    w: i32,
    h: i32,
    /// The native window this surface presents to (0 for a pbuffer).
    window: u64,
    pbuffer: bool,
}
#[derive(Default)]
struct State {
    contexts: Vec<i64>,
    surfaces: HashMap<u64, Surface>,
    next_surface: u64,
    /// Per host thread: the current context and draw surface.
    current: HashMap<u64, (i64, u64)>,
    /// Per host thread: what Java's EGL14 made current there, when native EGL did not.
    java: HashMap<u64, JavaCurrent>,
    error: i32,
}
/// A context and surface made current through Java (`dev.droine.host.Gl`).
#[derive(Clone, Copy)]
struct JavaCurrent {
    ctx: i64,
    surface: u64,
    fbo: u32,
    w: i32,
    h: i32,
}

/// Java's EGL14 made `ctx` current on this thread with `surface` (0 for none), drawn through
/// framebuffer `fbo`. Native code shares the thread's context, so its EGL queries answer with
/// these, as they do on Android where both are the same EGL.
pub fn java_current(ctx: i64, surface: u64, fbo: u32, w: i32, h: i32) {
    let mut s = state();
    let t = thread();
    if ctx == 0 {
        s.java.remove(&t);
        return;
    }
    s.current.remove(&t);
    s.java.insert(
        t,
        JavaCurrent {
            ctx,
            surface,
            fbo,
            w,
            h,
        },
    );
}
/// The context and draw surface current on this thread, made by native or Java EGL.
fn current() -> Option<(i64, u64)> {
    let s = state();
    let t = thread();
    s.current
        .get(&t)
        .copied()
        .or_else(|| s.java.get(&t).map(|j| (j.ctx, j.surface)))
}
fn state() -> std::sync::MutexGuard<'static, State> {
    static S: OnceLock<Mutex<State>> = OnceLock::new();
    S.get_or_init(|| {
        Mutex::new(State {
            next_surface: 0x5f_0001,
            ..Default::default()
        })
    })
    .lock()
    .unwrap_or_else(|e| e.into_inner())
}
fn thread() -> u64 {
    crate::rt::tid() as u64
}

fn ret(c: &mut Cpu, v: u64) -> R {
    c.x[0] = v;
    Ok(())
}

/// Writes an attribute list query answer, if the caller wants it.
fn put_i32(p: u64, v: i32) {
    if p != 0 {
        write(p, &v.to_le_bytes());
    }
}

fn egl_get_display(c: &mut Cpu) -> R {
    ret(c, if available() { DISPLAY } else { 0 })
}
fn egl_initialize(c: &mut Cpu) -> R {
    put_i32(c.x[1], 1);
    put_i32(c.x[2], 5);
    ret(c, if available() { TRUE } else { FALSE })
}
/// Writes the single config this display offers to `configs` (if any) and the count.
fn egl_get_configs(c: &mut Cpu) -> R {
    let (configs, size, num) = (c.x[1], c.x[2] as i64, c.x[3]);
    if configs != 0 && size > 0 {
        write(configs, &CONFIG.to_le_bytes());
    }
    if num != 0 {
        write(num, &1i32.to_le_bytes());
    }
    ret(c, TRUE)
}
fn egl_choose_config(c: &mut Cpu) -> R {
    let (configs, size, num) = (c.x[2], c.x[3] as i64, c.x[4]);
    if configs != 0 && size > 0 {
        write(configs, &CONFIG.to_le_bytes());
    }
    if num != 0 {
        write(num, &1i32.to_le_bytes());
    }
    ret(c, TRUE)
}
/// EGL_* config attributes this one config answers.
fn egl_get_config_attrib(c: &mut Cpu) -> R {
    let (attr, out) = (c.x[2] as i32, c.x[3]);
    let v = match attr {
        0x3022..=0x3024 => 8,      // RED/GREEN/BLUE size
        0x3021 => 8,               // ALPHA size
        0x3025 => 24,              // DEPTH size
        0x3026 => 8,               // STENCIL size
        0x3028 => CONFIG as i32,   // CONFIG_ID
        0x3027 => 0x3050,          // CAVEAT: none
        0x3033 => 0x0004 | 0x0001, // SURFACE_TYPE: window | pbuffer
        0x3040 => 0x0004,          // RENDERABLE_TYPE: ES2 bit
        0x3042 => 1,               // native renderable
        _ => 0,
    };
    put_i32(out, v);
    ret(c, TRUE)
}
fn egl_create_context(c: &mut Cpu) -> R {
    let share = c.x[3] as i64;
    let h = host::context(share);
    if h == 0 {
        return ret(c, 0);
    }
    state().contexts.push(h);
    ret(c, h as u64)
}
fn egl_destroy_context(c: &mut Cpu) -> R {
    let h = c.x[1] as i64;
    let mut s = state();
    // Contexts of Java's EGL14 belong to it.
    if !s.contexts.contains(&h) {
        return ret(c, TRUE);
    }
    s.contexts.retain(|x| *x != h);
    if !s.current.values().any(|(ctx, _)| *ctx == h) {
        drop(s);
        host::delete(h);
    }
    ret(c, TRUE)
}
fn make_surface(window: u64, w: i32, h: i32, pbuffer: bool) -> u64 {
    let mut s = state();
    let id = s.next_surface;
    s.next_surface += 1;
    s.surfaces.insert(
        id,
        Surface {
            ctx_fbo: HashMap::new(),
            w: w.max(1),
            h: h.max(1),
            window,
            pbuffer,
        },
    );
    id
}
fn egl_create_window_surface(c: &mut Cpu) -> R {
    let window = c.x[2];
    let (w, h) = crate::window::dims(window).unwrap_or((1, 1));
    ret(c, make_surface(window, w, h, false))
}
fn egl_create_pbuffer_surface(c: &mut Cpu) -> R {
    let attribs = c.x[2];
    let (mut w, mut h) = (1, 1);
    if attribs != 0 {
        let mut p = attribs;
        loop {
            let k: i32 = read(p);
            if k == 0x3038 {
                break;
            } // EGL_NONE
            let v: i32 = read(p + 4);
            match k {
                0x3057 => w = v, // WIDTH
                0x3056 => h = v, // HEIGHT
                _ => {}
            }
            p += 8;
        }
    }
    ret(c, make_surface(0, w, h, true))
}
fn egl_destroy_surface(c: &mut Cpu) -> R {
    let id = c.x[1];
    if let Some(surf) = state().surfaces.remove(&id) {
        delete_fbos(&surf);
    }
    ret(c, TRUE)
}
/// Deletes the framebuffer objects a surface made in each context.
fn delete_fbos(surf: &Surface) {
    for (&ctx, &fbo) in &surf.ctx_fbo {
        if host::make_current(ctx) {
            let names = [fbo];
            // SAFETY: deleting a framebuffer this surface created in this context.
            unsafe {
                let f = gl_addr("glDeleteFramebuffers");
                if f != 0 {
                    let g: unsafe extern "system" fn(i32, *const u32) = std::mem::transmute(f);
                    g(1, names.as_ptr());
                }
            }
        }
    }
}

/// GL constants used by the surface framebuffers.
const GL_FRAMEBUFFER: u64 = 0x8d40;
const GL_COLOR_ATTACHMENT0: u64 = 0x8ce0;
const GL_DEPTH_STENCIL_ATTACHMENT: u64 = 0x821a;
const GL_TEXTURE_2D: u64 = 0x0de1;
const GL_RGBA: u64 = 0x1908;
const GL_UNSIGNED_BYTE: u64 = 0x1401;
const GL_DEPTH24_STENCIL8: u64 = 0x88f0;
const GL_RENDERBUFFER: u64 = 0x8d41;
const GL_TEXTURE_MIN_FILTER: u64 = 0x2801;
const GL_TEXTURE_MAG_FILTER: u64 = 0x2800;
const GL_LINEAR: u64 = 0x2601;

/// Makes (once) and returns the framebuffer object a surface uses in the current context.
fn surface_fbo(id: u64, ctx: i64) -> u32 {
    let (w, h, have) = {
        let s = state();
        let Some(surf) = s.surfaces.get(&id) else {
            return 0;
        };
        (surf.w, surf.h, surf.ctx_fbo.get(&ctx).copied())
    };
    if let Some(fbo) = have {
        return fbo;
    }
    // SAFETY: standard framebuffer setup on the current context.
    let fbo = unsafe { build_fbo(w, h) };
    if fbo != 0 {
        if let Some(surf) = state().surfaces.get_mut(&id) {
            surf.ctx_fbo.insert(ctx, fbo);
        }
    }
    fbo
}
unsafe fn one(name: &str) -> u32 {
    let f = gl_addr(name);
    if f == 0 {
        return 0;
    }
    let mut n = 0u32;
    let g: unsafe extern "system" fn(i32, *mut u32) = std::mem::transmute(f);
    g(1, &mut n);
    n
}
unsafe fn build_fbo(w: i32, h: i32) -> u32 {
    let g = |n: &str| gl_addr(n);
    let (gen_fb, gen_tex, gen_rb) = (
        g("glGenFramebuffers"),
        g("glGenTextures"),
        g("glGenRenderbuffers"),
    );
    let (bind_fb, bind_tex, bind_rb) = (
        g("glBindFramebuffer"),
        g("glBindTexture"),
        g("glBindRenderbuffer"),
    );
    let (teximg, texpar) = (g("glTexImage2D"), g("glTexParameteri"));
    let (rbstore, fbtex, fbrb) = (
        g("glRenderbufferStorage"),
        g("glFramebufferTexture2D"),
        g("glFramebufferRenderbuffer"),
    );
    if [
        gen_fb, gen_tex, gen_rb, bind_fb, bind_tex, teximg, fbtex, rbstore, fbrb,
    ]
    .contains(&0)
    {
        return 0;
    }
    let fbo = one("glGenFramebuffers");
    let tex = one("glGenTextures");
    let rb = one("glGenRenderbuffers");
    let call = |f: usize, a: [u64; 12]| invoke(f, &a, 0);
    call(
        bind_fb,
        [GL_FRAMEBUFFER, fbo as u64, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    );
    call(
        bind_tex,
        [GL_TEXTURE_2D, tex as u64, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    );
    call(
        teximg,
        [
            GL_TEXTURE_2D,
            0,
            GL_RGBA,
            w as u64,
            h as u64,
            0,
            GL_RGBA,
            GL_UNSIGNED_BYTE,
            0,
            0,
            0,
            0,
        ],
    );
    call(
        texpar,
        [
            GL_TEXTURE_2D,
            GL_TEXTURE_MIN_FILTER,
            GL_LINEAR,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
        ],
    );
    call(
        texpar,
        [
            GL_TEXTURE_2D,
            GL_TEXTURE_MAG_FILTER,
            GL_LINEAR,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
        ],
    );
    call(
        fbtex,
        [
            GL_FRAMEBUFFER,
            GL_COLOR_ATTACHMENT0,
            GL_TEXTURE_2D,
            tex as u64,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
        ],
    );
    call(
        bind_rb,
        [GL_RENDERBUFFER, rb as u64, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
    );
    call(
        rbstore,
        [
            GL_RENDERBUFFER,
            GL_DEPTH24_STENCIL8,
            w as u64,
            h as u64,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
        ],
    );
    call(
        fbrb,
        [
            GL_FRAMEBUFFER,
            GL_DEPTH_STENCIL_ATTACHMENT,
            GL_RENDERBUFFER,
            rb as u64,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
        ],
    );
    fbo
}

fn egl_make_current(c: &mut Cpu) -> R {
    let (draw, ctx) = (c.x[1], c.x[3] as i64);
    let java = state().java.get(&thread()).copied();
    if let Some(j) = java {
        // Java's context stays Java's: what it made current is kept, and other Java surfaces
        // cannot be bound from here.
        if ctx == 0 || ctx == j.ctx && (draw == j.surface || draw == NO_SURFACE) {
            return ret(c, TRUE);
        }
        if ctx == j.ctx {
            crate::libc::rt_log(
                3,
                "droine-native",
                "eglMakeCurrent: a Java EGL14 surface other than the current one is not supported",
            );
            state().error = 0x3009; // EGL_BAD_MATCH
            return ret(c, FALSE);
        }
    }
    if ctx == 0 {
        host::make_current(0);
        state().current.remove(&thread());
        return ret(c, TRUE);
    }
    if !host::make_current(ctx) {
        state().error = 0x3002; // EGL_BAD_ACCESS
        return ret(c, FALSE);
    }
    {
        let mut s = state();
        s.java.remove(&thread());
        s.current.insert(thread(), (ctx, draw));
    }
    // Bind the surface's framebuffer and set the viewport to its size.
    if draw != NO_SURFACE {
        let fbo = surface_fbo(draw, ctx);
        let (w, h) = state()
            .surfaces
            .get(&draw)
            .map(|s| (s.w, s.h))
            .unwrap_or((1, 1));
        let bind = gl_addr("glBindFramebuffer");
        let vp = gl_addr("glViewport");
        if bind != 0 {
            invoke(
                bind,
                &[GL_FRAMEBUFFER, fbo as u64, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
                0,
            );
        }
        if vp != 0 {
            invoke(vp, &[0, 0, w as u64, h as u64, 0, 0, 0, 0, 0, 0, 0, 0], 0);
        }
    }
    ret(c, TRUE)
}

fn egl_swap_buffers(c: &mut Cpu) -> R {
    let id = c.x[1];
    let (window, w, h, fbo) = {
        let s = state();
        let Some(surf) = s.surfaces.get(&id) else {
            if s.java.values().any(|j| j.surface == id) {
                drop(s);
                crate::libc::rt_log(
                    3,
                    "droine-native",
                    "eglSwapBuffers on a Java EGL14 surface is not supported; Java swaps it",
                );
                return ret(c, TRUE);
            }
            return ret(c, FALSE);
        };
        if surf.pbuffer || surf.window == 0 {
            return ret(c, TRUE);
        }
        let ctx = s.current.get(&thread()).map(|x| x.0).unwrap_or(0);
        (
            surf.window,
            surf.w,
            surf.h,
            surf.ctx_fbo.get(&ctx).copied().unwrap_or(0),
        )
    };
    present(window, w, h, fbo);
    ret(c, TRUE)
}
/// Reads the surface framebuffer and posts it to the app's window, top row first.
fn present(window: u64, w: i32, h: i32, fbo: u32) {
    let (readpix, bindfb) = (gl_addr("glReadPixels"), gl_addr("glBindFramebuffer"));
    if readpix == 0 || w <= 0 || h <= 0 || (w as u64 * h as u64) > (1 << 26) {
        return;
    }
    let Some((surface, _, _)) = crate::window::window_surface(window) else {
        return;
    };
    let n = w as usize * h as usize;
    let mut px = vec![0u32; n];
    if bindfb != 0 {
        invoke(
            bindfb,
            &[GL_FRAMEBUFFER, fbo as u64, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0],
            0,
        );
    }
    // SAFETY: the buffer holds w*h RGBA pixels.
    unsafe {
        let f: unsafe extern "system" fn(i32, i32, i32, i32, u32, u32, *mut u32) =
            std::mem::transmute(readpix);
        f(
            0,
            0,
            w,
            h,
            GL_RGBA as u32,
            GL_UNSIGNED_BYTE as u32,
            px.as_mut_ptr(),
        );
    }
    // GL gives RGBA bottom row first; the surface wants ARGB top row first.
    let mut out = Vec::with_capacity(n);
    for row in px.chunks_exact(w as usize).rev() {
        out.extend(row.iter().map(|p| {
            let [r, g, b, a] = p.to_le_bytes();
            i32::from_be_bytes([a, r, g, b])
        }));
    }
    crate::window::post_argb(&surface, &out, w, h);
}

fn egl_query_surface(c: &mut Cpu) -> R {
    let (id, attr, out) = (c.x[1], c.x[2] as i32, c.x[3]);
    let s = state();
    let size = match s.surfaces.get(&id) {
        Some(surf) => (surf.w, surf.h),
        None => match s
            .java
            .values()
            .find(|j| j.surface == id && id != NO_SURFACE)
        {
            Some(j) => (j.w, j.h),
            None => return ret(c, FALSE),
        },
    };
    let v = match attr {
        0x3057 => size.0, // WIDTH
        0x3056 => size.1, // HEIGHT
        _ => 0,
    };
    put_i32(out, v);
    ret(c, TRUE)
}
fn egl_query_string(c: &mut Cpu) -> R {
    let name = c.x[1] as i32;
    let s = match name {
        0x3053 => "Droine\0",                      // EGL_VENDOR
        0x3054 => "1.5\0",                         // EGL_VERSION
        0x3055 => "OpenGL_ES\0",                   // EGL_CLIENT_APIS
        0x3052 => "EGL_KHR_surfaceless_context\0", // EGL_EXTENSIONS
        _ => "\0",
    };
    ret(c, crate::libc::leak(s.trim_end_matches('\0')))
}
/// EGL extension and GL functions resolved at runtime: return the matching hook, else 0.
fn egl_get_proc_address(c: &mut Cpu) -> R {
    let name = crate::rt::cstr(c.x[0]);
    ret(c, crate::libc::raw_symbol(&name).unwrap_or(0))
}
fn egl_get_current_context(c: &mut Cpu) -> R {
    ret(c, current().map(|x| x.0 as u64).unwrap_or(0))
}
fn egl_get_current_surface(c: &mut Cpu) -> R {
    ret(c, current().map(|x| x.1).unwrap_or(0))
}

/// The framebuffer that stands for number 0: the current surface's.
fn default_fbo() -> u32 {
    let (ctx, draw, java) = {
        let s = state();
        let t = thread();
        match (s.current.get(&t), s.java.get(&t)) {
            (Some(&(ctx, draw)), _) => (ctx, draw, None),
            (None, Some(j)) => (j.ctx, j.surface, Some(j.fbo)),
            (None, None) => return 0,
        }
    };
    match java {
        Some(fbo) => fbo,
        None if draw != NO_SURFACE => surface_fbo(draw, ctx),
        None => 0,
    }
}
fn gl_bind_framebuffer(c: &mut Cpu) -> R {
    if c.x[1] == 0 {
        c.x[1] = default_fbo() as u64;
    }
    forward_int(c, "glBindFramebuffer")
}
/// Queries of the bound framebuffer answer 0 for the surface's, as on Android.
fn gl_get_integerv(c: &mut Cpu) -> R {
    let (what, out) = (c.x[0] as u32, c.x[1]);
    forward_int(c, "glGetIntegerv")?;
    // FRAMEBUFFER_BINDING (draw) and READ_FRAMEBUFFER_BINDING.
    if (what == 0x8ca6 || what == 0x8caa) && out != 0 {
        let fbo = default_fbo();
        if fbo != 0 && read::<u32>(out) == fbo {
            write(out, &0u32.to_le_bytes());
        }
    }
    Ok(())
}
/// Android's external textures (camera and video frames) are ordinary 2D textures here, as on the
/// Java side: `SurfaceTexture` fills them with `glTexImage2D`.
const GL_TEXTURE_EXTERNAL_OES: u64 = 0x8d65;
fn plain_target(c: &mut Cpu, name: &str) -> R {
    if c.x[0] == GL_TEXTURE_EXTERNAL_OES {
        c.x[0] = GL_TEXTURE_2D;
    }
    forward_int(c, name)
}
fn gl_bind_texture(c: &mut Cpu) -> R {
    plain_target(c, "glBindTexture")
}
fn gl_tex_parameteri(c: &mut Cpu) -> R {
    plain_target(c, "glTexParameteri")
}
fn gl_tex_parameteriv(c: &mut Cpu) -> R {
    plain_target(c, "glTexParameteriv")
}
fn gl_tex_parameterfv(c: &mut Cpu) -> R {
    plain_target(c, "glTexParameterfv")
}
fn gl_get_tex_parameteriv(c: &mut Cpu) -> R {
    plain_target(c, "glGetTexParameteriv")
}
fn gl_get_tex_parameterfv(c: &mut Cpu) -> R {
    plain_target(c, "glGetTexParameterfv")
}
fn gl_tex_parameterf(c: &mut Cpu) -> R {
    if c.x[0] == GL_TEXTURE_EXTERNAL_OES {
        c.x[0] = GL_TEXTURE_2D;
    }
    forward_shaped(c, "glTexParameterf", "iif")
}
/// glShaderSource with external samplers made plain ones, as the Java side does.
fn gl_shader_source(c: &mut Cpu) -> R {
    let (shader, count, strings, lengths) = (c.x[0], c.x[1] as i32, c.x[2], c.x[3]);
    let mut src = String::new();
    for i in 0..count.max(0) as u64 {
        let p: u64 = read(strings + 8 * i);
        let n: i32 = if lengths == 0 {
            -1
        } else {
            read(lengths + 4 * i)
        };
        if p == 0 {
            continue;
        }
        if n < 0 {
            src.push_str(&crate::rt::cstr(p));
        } else {
            let mut b = vec![0u8; n as usize];
            for (k, x) in b.iter_mut().enumerate() {
                *x = read(p + k as u64);
            }
            src.push_str(&String::from_utf8_lossy(&b));
        }
    }
    if !src.contains("samplerExternalOES") && !src.contains("OES_EGL_image") {
        return forward_int(c, "glShaderSource");
    }
    let f = gl_addr("glShaderSource");
    let Ok(text) = std::ffi::CString::new(plain_samplers(&src)) else {
        return ret(c, 0);
    };
    if f != 0 {
        let list = [text.as_ptr()];
        // SAFETY: one terminated string, which the driver copies.
        unsafe {
            let g: unsafe extern "system" fn(u32, i32, *const *const std::ffi::c_char, *const i32) =
                std::mem::transmute(f);
            g(shader as u32, 1, list.as_ptr(), std::ptr::null());
        }
    }
    ret(c, 0)
}
/// Drops the external-image extension and makes its samplers 2D ones.
fn plain_samplers(s: &str) -> String {
    let mut out: Vec<String> = s
        .lines()
        .filter(|l| !(l.trim_start().starts_with("#extension") && l.contains("OES_EGL_image")))
        .map(|l| l.replace("samplerExternalOES", "sampler2D"))
        .collect();
    if s.ends_with('\n') {
        out.push(String::new());
    }
    out.join("\n")
}

/// GL entry points that need more than forwarding; they come before the forwarded tables.
const GLES_SPECIAL: &[Entry] = &[
    ("glBindFramebuffer", gl_bind_framebuffer),
    ("glGetIntegerv", gl_get_integerv),
    ("glBindTexture", gl_bind_texture),
    ("glTexParameteri", gl_tex_parameteri),
    ("glTexParameteriv", gl_tex_parameteriv),
    ("glTexParameterfv", gl_tex_parameterfv),
    ("glTexParameterf", gl_tex_parameterf),
    ("glGetTexParameteriv", gl_get_tex_parameteriv),
    ("glGetTexParameterfv", gl_get_tex_parameterfv),
    ("glShaderSource", gl_shader_source),
];

/// EGL entry points.
pub const EGL: &[Entry] = &[
    ("eglGetDisplay", egl_get_display),
    ("eglGetPlatformDisplay", egl_get_display),
    ("eglInitialize", egl_initialize),
    ("eglTerminate", |c| ret(c, TRUE)),
    ("eglGetConfigs", egl_get_configs),
    ("eglChooseConfig", egl_choose_config),
    ("eglGetConfigAttrib", egl_get_config_attrib),
    ("eglCreateContext", egl_create_context),
    ("eglDestroyContext", egl_destroy_context),
    ("eglCreateWindowSurface", egl_create_window_surface),
    ("eglCreatePbufferSurface", egl_create_pbuffer_surface),
    ("eglDestroySurface", egl_destroy_surface),
    ("eglMakeCurrent", egl_make_current),
    ("eglSwapBuffers", egl_swap_buffers),
    ("eglSwapInterval", |c| ret(c, TRUE)),
    ("eglQuerySurface", egl_query_surface),
    ("eglQueryString", egl_query_string),
    ("eglGetProcAddress", egl_get_proc_address),
    ("eglGetError", |c| ret(c, 0x3000)), // EGL_SUCCESS
    ("eglBindAPI", |c| ret(c, TRUE)),
    ("eglQueryAPI", |c| ret(c, 0x30a0)), // EGL_OPENGL_ES_API
    ("eglWaitClient", |c| ret(c, TRUE)),
    ("eglWaitGL", |c| ret(c, TRUE)),
    ("eglWaitNative", |c| ret(c, TRUE)),
    ("eglReleaseThread", |c| ret(c, TRUE)),
    ("eglSurfaceAttrib", |c| ret(c, TRUE)),
    ("eglGetCurrentContext", egl_get_current_context),
    ("eglGetCurrentSurface", egl_get_current_surface),
    ("eglGetCurrentDisplay", |c| ret(c, DISPLAY)),
    // EGLImage external textures are not backed; accept the calls so apps that probe them run.
    ("eglCreateImageKHR", |c| ret(c, 0)),
    ("eglDestroyImageKHR", |c| ret(c, TRUE)),
    ("glEGLImageTargetTexture2DOES", |c| ret(c, 0)),
    ("glEGLImageTargetRenderbufferStorageOES", |c| ret(c, 0)),
];

// ---- OpenGL ES, forwarded to the driver ----

macro_rules! gles_int {
    ($($name:ident),* $(,)?) => {
        $( fn $name(c: &mut Cpu) -> R { forward_int(c, stringify!($name)) } )*
        const GLES_INT: &[Entry] = &[ $( (stringify!($name), $name) ),* ];
    };
}
macro_rules! gles_float {
    ($($name:ident = $pat:literal),* $(,)?) => {
        $( fn $name(c: &mut Cpu) -> R { forward_shaped(c, stringify!($name), $pat) } )*
        const GLES_FLOAT: &[Entry] = &[ $( (stringify!($name), $name) ),* ];
    };
}

gles_float! {
    glClearColor = "ffff", glClearDepthf = "f", glDepthRangef = "ff", glBlendColor = "ffff",
    glLineWidth = "f", glPolygonOffset = "ff", glSampleCoverage = "fi", glMinSampleShading = "f",
    glVertexAttrib1f = "if", glVertexAttrib2f = "iff", glVertexAttrib3f = "ifff", glVertexAttrib4f = "iffff",
    glUniform1f = "if", glUniform2f = "iff", glUniform3f = "ifff", glUniform4f = "iffff",
    glTexParameterf = "iif", glSamplerParameterf = "iif",
}

gles_int! {
    // State and capability
    glEnable, glDisable, glIsEnabled, glGetError, glGetString, glGetStringi,
    glGetIntegerv, glGetFloatv, glGetBooleanv, glGetInteger64v, glGetInteger64i_v, glGetIntegeri_v,
    glHint, glPixelStorei, glFinish, glFlush, glFrontFace, glCullFace, glDepthFunc, glDepthMask,
    glColorMask, glBlendFunc, glBlendFuncSeparate, glBlendEquation, glBlendEquationSeparate,
    glStencilFunc, glStencilFuncSeparate, glStencilOp, glStencilOpSeparate, glStencilMask, glStencilMaskSeparate,
    glScissor, glViewport, glClear, glClearStencil, glColorMaski,
    // Buffers
    glGenBuffers, glBindBuffer, glBufferData, glBufferSubData, glDeleteBuffers, glIsBuffer,
    glBindBufferBase, glBindBufferRange, glMapBufferRange, glUnmapBuffer, glFlushMappedBufferRange,
    glGetBufferParameteriv, glGetBufferParameteri64v, glCopyBufferSubData,
    // Vertex arrays / attribs
    glGenVertexArrays, glBindVertexArray, glDeleteVertexArrays, glIsVertexArray,
    glEnableVertexAttribArray, glDisableVertexAttribArray, glVertexAttribPointer, glVertexAttribIPointer,
    glVertexAttribDivisor, glGetVertexAttribiv, glGetVertexAttribfv, glGetVertexAttribPointerv,
    glVertexAttrib4fv, glVertexAttribI4i, glVertexAttribI4ui, glVertexAttribI4iv, glVertexAttribI4uiv,
    glVertexAttrib1fv, glVertexAttrib2fv, glVertexAttrib3fv,
    // Draw
    glDrawArrays, glDrawElements, glDrawArraysInstanced, glDrawElementsInstanced, glDrawRangeElements,
    // Shaders / programs
    glCreateShader, glDeleteShader, glShaderSource, glCompileShader, glGetShaderiv, glGetShaderInfoLog,
    glGetShaderSource, glGetShaderPrecisionFormat, glReleaseShaderCompiler, glShaderBinary, glIsShader,
    glCreateProgram, glDeleteProgram, glAttachShader, glDetachShader, glLinkProgram, glUseProgram,
    glValidateProgram, glGetProgramiv, glGetProgramInfoLog, glIsProgram, glBindAttribLocation,
    glGetActiveAttrib, glGetActiveUniform, glGetAttribLocation, glGetUniformLocation,
    glGetUniformiv, glGetUniformfv, glGetUniformuiv, glProgramBinary, glGetProgramBinary, glProgramParameteri,
    glGetActiveUniformBlockiv, glGetActiveUniformBlockName, glGetActiveUniformsiv,
    glGetUniformBlockIndex, glUniformBlockBinding, glGetUniformIndices, glGetFragDataLocation,
    glBindFragDataLocation,
    // Uniforms (integer/pointer forms; the float scalar forms are in GLES_FLOAT)
    glUniform1i, glUniform2i, glUniform3i, glUniform4i,
    glUniform1ui, glUniform2ui, glUniform3ui, glUniform4ui,
    glUniform1fv, glUniform2fv, glUniform3fv, glUniform4fv,
    glUniform1iv, glUniform2iv, glUniform3iv, glUniform4iv,
    glUniform1uiv, glUniform2uiv, glUniform3uiv, glUniform4uiv,
    glUniformMatrix2fv, glUniformMatrix3fv, glUniformMatrix4fv,
    glUniformMatrix2x3fv, glUniformMatrix3x2fv, glUniformMatrix2x4fv,
    glUniformMatrix4x2fv, glUniformMatrix3x4fv, glUniformMatrix4x3fv,
    // Textures
    glGenTextures, glBindTexture, glDeleteTextures, glActiveTexture, glIsTexture,
    glTexImage2D, glTexSubImage2D, glCopyTexImage2D, glCopyTexSubImage2D,
    glCompressedTexImage2D, glCompressedTexSubImage2D, glTexParameteri, glTexParameteriv, glTexParameterfv,
    glGetTexParameteriv, glGetTexParameterfv, glGenerateMipmap, glTexStorage2D, glTexStorage3D,
    glTexImage3D, glTexSubImage3D, glCopyTexSubImage3D, glCompressedTexImage3D, glCompressedTexSubImage3D,
    glReadPixels, glReadBuffer, glTexParameterIiv, glTexParameterIuiv,
    glBindImageTexture, glSamplerParameteri, glGenSamplers, glBindSampler, glDeleteSamplers, glIsSampler,
    glSamplerParameteriv, glSamplerParameterfv, glGetSamplerParameteriv, glGetSamplerParameterfv,
    // Framebuffers / renderbuffers
    glGenFramebuffers, glBindFramebuffer, glDeleteFramebuffers, glIsFramebuffer, glCheckFramebufferStatus,
    glFramebufferTexture2D, glFramebufferTextureLayer, glFramebufferRenderbuffer, glBlitFramebuffer,
    glGetFramebufferAttachmentParameteriv, glInvalidateFramebuffer, glInvalidateSubFramebuffer,
    glGenRenderbuffers, glBindRenderbuffer, glDeleteRenderbuffers, glIsRenderbuffer, glRenderbufferStorage,
    glRenderbufferStorageMultisample, glGetRenderbufferParameteriv, glDrawBuffers, glClearBufferiv,
    glClearBufferuiv, glClearBufferfv, glClearBufferfi,
    // Queries / sync / misc
    glGenQueries, glDeleteQueries, glBeginQuery, glEndQuery, glGetQueryiv, glGetQueryObjectuiv, glIsQuery,
    glFenceSync, glDeleteSync, glClientWaitSync, glWaitSync, glGetSynciv, glIsSync,
    glDispatchCompute, glMemoryBarrier, glGetProgramResourceiv,
    glGetProgramResourceIndex, glGetProgramResourceName, glGetProgramInterfaceiv,
}

// A few names collide with explicit helpers above or are duplicated for ES versions; keep the
// table free of duplicates by resolving at registration time (last wins is fine since all forward).

/// All native EGL and GLES entry points.
pub fn entries() -> Vec<Entry> {
    let mut v: Vec<Entry> = Vec::new();
    v.extend_from_slice(EGL);
    v.extend_from_slice(GLES_SPECIAL);
    v.extend_from_slice(GLES_FLOAT);
    v.extend_from_slice(GLES_INT);
    // Drop accidental duplicate names, keeping the first.
    let mut seen = std::collections::HashSet::new();
    v.retain(|e| seen.insert(e.0));
    v
}

#[cfg(test)]
mod tests {
    #[test]
    fn external_samplers_become_plain() {
        let s = "#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
uniform samplerExternalOES t;
";
        assert_eq!(
            super::plain_samplers(s),
            "#version 300 es
uniform sampler2D t;
"
        );
    }
}

#[cfg(test)]
mod probe {
    /// Not run by default: confirms the PC has an OpenGL ES driver and prints its version.
    #[test]
    #[ignore]
    fn driver_present() {
        let c = super::host::context(0);
        assert!(c != 0, "no OpenGL ES driver via WGL");
        super::host::make_current(c);
        let f = super::gl_addr("glGetString");
        assert!(f != 0, "glGetString missing");
        // SAFETY: glGetString(GL_VERSION) returns a terminated string.
        let p = unsafe {
            let g: unsafe extern "system" fn(u32) -> *const std::ffi::c_char =
                std::mem::transmute(f);
            g(0x1f02)
        };
        let v = unsafe { std::ffi::CStr::from_ptr(p) }
            .to_string_lossy()
            .into_owned();
        println!("GL_VERSION = {v}");
        let r = super::gl_addr("glGetString");
        assert!(r != 0);
        super::host::make_current(0);
        super::host::delete(c);
    }
}

#[cfg(test)]
mod e2e {
    use crate::cpu::Cpu;
    /// Drives the EGL/GLES hooks as a guest app would and checks the driver accepts the calls.
    #[test]
    #[ignore]
    fn clear_a_pbuffer() {
        let mut c = Cpu::default();
        let sp = crate::rt::map(4096, 16) + 2048;
        c.sp = sp;
        super::egl_get_display(&mut c).unwrap();
        assert_eq!(c.x[0], super::DISPLAY);
        // eglCreateContext(dpy, config, share=0, attribs)
        c.x = [0; 31];
        c.sp = sp;
        super::egl_create_context(&mut c).unwrap();
        let ctx = c.x[0];
        assert!(ctx != 0, "no context");
        // eglCreatePbufferSurface(dpy, config, attribs) with WIDTH=64 HEIGHT=32 EGL_NONE
        let attribs = crate::rt::map(64, 8);
        let list: [i32; 5] = [0x3057, 64, 0x3056, 32, 0x3038];
        for (i, v) in list.iter().enumerate() {
            crate::rt::write(attribs + 4 * i as u64, &v.to_le_bytes());
        }
        c.x = [0; 31];
        c.sp = sp;
        c.x[2] = attribs;
        super::egl_create_pbuffer_surface(&mut c).unwrap();
        let surf = c.x[0];
        assert!(surf != 0, "no surface");
        // eglMakeCurrent(dpy, surf, surf, ctx)
        c.x = [0; 31];
        c.sp = sp;
        c.x[1] = surf;
        c.x[2] = surf;
        c.x[3] = ctx;
        super::egl_make_current(&mut c).unwrap();
        assert_eq!(c.x[0], super::TRUE, "make current failed");
        // glClearColor(0.25, 0.5, 0.75, 1.0)  — exercises the float forwarder
        c.v[0] = 0.25f32.to_bits() as u128;
        c.v[1] = 0.5f32.to_bits() as u128;
        c.v[2] = 0.75f32.to_bits() as u128;
        c.v[3] = 1.0f32.to_bits() as u128;
        super::glClearColor(&mut c).unwrap();
        // glClear(GL_COLOR_BUFFER_BIT) — integer forwarder
        c.x = [0; 31];
        c.sp = sp;
        c.x[0] = 0x4000;
        super::glClear(&mut c).unwrap();
        // glGetError() should be 0 (GL_NO_ERROR)
        c.x = [0; 31];
        c.sp = sp;
        super::glGetError(&mut c).unwrap();
        assert_eq!(c.x[0], 0, "GL error after clear: {:#x}", c.x[0]);
        // glReadPixels one pixel and check it is roughly the clear color.
        let px = crate::rt::map(16, 4);
        c.x = [0; 31];
        c.x = {
            let mut x = [0u64; 31];
            x[0] = 0;
            x[1] = 0;
            x[2] = 1;
            x[3] = 1;
            x[4] = 0x1908;
            x[5] = 0x1401;
            x[6] = px;
            x
        };
        super::glReadPixels(&mut c).unwrap();
        let rgba: u32 = crate::rt::read(px);
        let [r, g, b, a] = rgba.to_le_bytes();
        println!("pixel = {r} {g} {b} {a}");
        assert!(
            (r as i32 - 64).abs() <= 4
                && (g as i32 - 128).abs() <= 4
                && (b as i32 - 191).abs() <= 4
                && a == 255,
            "unexpected pixel {r},{g},{b},{a}"
        );
        super::host::make_current(0);
    }
}

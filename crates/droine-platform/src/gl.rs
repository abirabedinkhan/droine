//! OpenGL ES for apps: off-screen contexts of the system's OpenGL driver.
//!
//! Every context is made current on one hidden window, whose own framebuffer is never used; EGL
//! surfaces are framebuffer objects managed in Java (`dev.droine.host.Gl`).

use jni::objects::{JByteBuffer, JClass, JIntArray, JLongArray, JString};
use jni::sys::{jboolean, jint, jlong, jstring};
use jni::JNIEnv;
use std::collections::HashMap;
use std::ffi::{c_char, c_void, CStr, CString};
use std::sync::{Mutex, OnceLock};

#[cfg(windows)]
mod sys {
    use std::ffi::{c_void, CString};
    use std::sync::OnceLock;
    use windows_sys::Win32::Graphics::Gdi::*;
    use windows_sys::Win32::Graphics::OpenGL::*;
    use windows_sys::Win32::System::LibraryLoader::*;
    use windows_sys::Win32::UI::WindowsAndMessaging::*;

    type Create = unsafe extern "system" fn(HDC, HGLRC, *const i32) -> HGLRC;
    pub struct Gl {
        dc: usize,
        create: Create,
        lib: usize,
    }
    fn w(s: &str) -> Vec<u16> {
        s.encode_utf16().chain([0]).collect()
    }
    /// Opens the hidden window on a thread that keeps it alive. The result is (dc, create).
    fn open() -> Option<Gl> {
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
        Some(Gl { dc, create, lib })
    }
    fn gl() -> Option<&'static Gl> {
        static G: OnceLock<Option<Gl>> = OnceLock::new();
        G.get_or_init(open).as_ref()
    }
    /// A context for OpenGL ES, sharing objects with another one.
    pub fn context(share: i64) -> i64 {
        let Some(g) = gl() else { return 0 };
        // The ES profile of the driver, first version 3 and then 2.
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
    pub fn current(c: i64) -> bool {
        let Some(g) = gl() else { return false };
        let dc = if c == 0 { 0 } else { g.dc };
        // SAFETY: contexts come from `context`; null releases.
        unsafe { wglMakeCurrent(dc as HDC, c as HGLRC) != 0 }
    }
    pub fn delete(c: i64) {
        // SAFETY: the context comes from `context` and is used no more.
        unsafe {
            wglDeleteContext(c as HGLRC);
        }
    }
    /// Needs a current context.
    pub fn address(name: &str) -> *const c_void {
        let Some(g) = gl() else {
            return std::ptr::null();
        };
        let Ok(n) = CString::new(name) else {
            return std::ptr::null();
        };
        // SAFETY: the names are terminated strings.
        unsafe {
            let p = wglGetProcAddress(n.as_ptr().cast()).map_or(0, |p| p as usize);
            if p > 3 && p != usize::MAX {
                return p as *const c_void;
            }
            GetProcAddress(g.lib as _, n.as_ptr().cast())
                .map_or(std::ptr::null(), |p| p as *const c_void)
        }
    }
}
#[cfg(not(windows))]
mod sys {
    use std::ffi::c_void;
    pub fn context(_: i64) -> i64 {
        0
    }
    pub fn current(_: i64) -> bool {
        false
    }
    pub fn delete(_: i64) {}
    pub fn address(_: &str) -> *const c_void {
        std::ptr::null()
    }
}

pub(crate) extern "system" fn context(_: JNIEnv, _: JClass, share: jlong) -> jlong {
    sys::context(share)
}
pub(crate) extern "system" fn current(_: JNIEnv, _: JClass, c: jlong) -> jboolean {
    sys::current(c) as jboolean
}
pub(crate) extern "system" fn delete(_: JNIEnv, _: JClass, c: jlong) {
    sys::delete(c);
}
fn find(name: &str) -> usize {
    static F: OnceLock<Mutex<HashMap<String, usize>>> = OnceLock::new();
    let mut m = crate::lock(F.get_or_init(Default::default));
    if let Some(p) = m.get(name) {
        return *p;
    }
    let p = sys::address(name) as usize;
    m.insert(name.into(), p);
    p
}
/// Address of a function, 0 if the driver lacks it. Needs a current context.
pub(crate) extern "system" fn function(mut env: JNIEnv, _: JClass, name: JString) -> jlong {
    let n: String = env.get_string(&name).map(Into::into).unwrap_or_default();
    find(&n) as jlong
}

macro_rules! go {
    ($f:expr, $($t:ty = $v:expr),*) => {{
        let f: unsafe extern "system" fn($($t),*) -> u64 = std::mem::transmute($f);
        f($($v),*)
    }};
}
/// Calls a function. Bit `i` of `floats` marks argument `i` as a float, held by its bits.
///
/// # Safety
/// `f` must be an OpenGL function that takes these arguments.
unsafe fn invoke(f: *const c_void, a: &[u64; 12], floats: u32) -> Option<u64> {
    let x = |i: usize| f32::from_bits(a[i] as u32);
    Some(match floats {
        // Surplus arguments are ignored by the callee under the Windows convention.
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
        _ => return None,
    })
}
pub(crate) extern "system" fn call(
    env: JNIEnv,
    _: JClass,
    f: jlong,
    args: JLongArray,
    floats: jint,
) -> jlong {
    let n = env.get_array_length(&args).unwrap_or(0).min(12) as usize;
    let mut v = [0i64; 12];
    if f == 0 || env.get_long_array_region(&args, 0, &mut v[..n]).is_err() {
        return 0;
    }
    // SAFETY: the Java side generates the argument list from the function's declaration, and the
    // buffers it points to stay alive during the call.
    unsafe { invoke(f as *const c_void, &v.map(|x| x as u64), floats as u32) }.unwrap_or(0) as jlong
}
/// Address of a direct buffer.
pub(crate) extern "system" fn address(env: JNIEnv, _: JClass, b: JByteBuffer) -> jlong {
    env.get_direct_buffer_address(&b)
        .map_or(0, |p| p as usize as jlong)
}
/// Text at an address.
pub(crate) extern "system" fn text(env: JNIEnv, _: JClass, p: jlong) -> jstring {
    if p == 0 {
        return std::ptr::null_mut();
    }
    // SAFETY: the address is a terminated string of the driver.
    let s = unsafe { CStr::from_ptr(p as *const c_char) };
    env.new_string(s.to_string_lossy())
        .map_or(std::ptr::null_mut(), |s| s.into_raw())
}
/// glShaderSource with one string. Android's external textures are ordinary ones here.
pub(crate) extern "system" fn shader_source(
    mut env: JNIEnv,
    _: JClass,
    shader: jint,
    source: JString,
) {
    let s: String = env.get_string(&source).map(Into::into).unwrap_or_default();
    let f = find("glShaderSource");
    let Ok(c) = CString::new(plain_samplers(&s)) else {
        return;
    };
    if f == 0 {
        return;
    }
    let list = [c.as_ptr()];
    // SAFETY: one terminated string, which the driver copies.
    unsafe {
        let f: unsafe extern "system" fn(u32, i32, *const *const c_char, *const i32) =
            std::mem::transmute(f);
        f(shader as u32, 1, list.as_ptr(), std::ptr::null());
    }
}
fn plain_samplers(s: &str) -> String {
    s.lines()
        .filter(|l| !(l.trim_start().starts_with("#extension") && l.contains("OES_EGL_image")))
        .map(|l| l.replace("samplerExternalOES", "sampler2D"))
        .collect::<Vec<_>>()
        .join("\n")
}
/// Reads the bound framebuffer as ARGB, top row first.
pub(crate) extern "system" fn read(env: JNIEnv, _: JClass, w: jint, h: jint, out: JIntArray) {
    let (w, h) = (w.max(0) as usize, h.max(0) as usize);
    let f = find("glReadPixels");
    if f == 0 || w * h == 0 || w * h > 1 << 26 {
        return;
    }
    let mut px = vec![0u32; w * h];
    // SAFETY: the buffer holds w * h pixels of four bytes; rows are aligned to four bytes.
    unsafe {
        let f: unsafe extern "system" fn(i32, i32, i32, i32, u32, u32, *mut u32) =
            std::mem::transmute(f);
        f(0, 0, w as i32, h as i32, 0x1908, 0x1401, px.as_mut_ptr());
    }
    let mut v = Vec::with_capacity(w * h);
    for row in px.chunks_exact(w).rev() {
        v.extend(row.iter().map(|p| {
            let [r, g, b, a] = p.to_le_bytes();
            // Bitmaps are kept without premultiplied colours.
            let d = |v: u8| match a {
                0 | 255 => v,
                _ => (v as u32 * 255 / a as u32).min(255) as u8,
            };
            i32::from_be_bytes([a, d(r), d(g), d(b)])
        }));
    }
    let _ = env.set_int_array_region(&out, 0, &v);
}

#[cfg(test)]
mod tests {
    #[test]
    fn external_samplers_become_plain() {
        let s = "#extension GL_OES_EGL_image_external : require\nuniform samplerExternalOES t;";
        assert_eq!(super::plain_samplers(s), "uniform sampler2D t;");
    }
}

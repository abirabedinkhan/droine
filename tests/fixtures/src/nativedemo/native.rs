//! JNI library of the native fixture, written against the raw function table.
#![no_std]
#![allow(non_snake_case)]
use core::ffi::{c_char, c_void};

type P = *mut c_void;
type Env = *mut *const P;
extern "C" {
    fn __android_log_print(prio: i32, tag: *const c_char, fmt: *const c_char, ...) -> i32;
    fn snprintf(b: *mut c_char, n: usize, f: *const c_char, ...) -> i32;
    fn pthread_create(t: *mut usize, a: P, f: extern "C" fn(P) -> P, arg: P) -> i32;
    fn pthread_detach(t: usize) -> i32;
    fn eglGetDisplay(d: P) -> P;
    fn abort() -> !;
}
#[panic_handler]
fn panic(_: &core::panic::PanicInfo) -> ! {
    unsafe { abort() }
}
macro_rules! jni {
    ($e:expr, $i:expr, fn($($t:ty),*) $(-> $r:ty)?, $($a:expr),*) => {{
        let f: unsafe extern "C" fn(Env $(, $t)*) $(-> $r)? = core::mem::transmute(*(*$e).add($i));
        f($e $(, $a)*)
    }};
}
macro_rules! vari {
    ($e:expr, $i:expr, $r:ty, $o:expr, $m:expr $(, $a:expr)*) => {{
        let f: unsafe extern "C" fn(Env, P, P, ...) -> $r = core::mem::transmute(*(*$e).add($i));
        f($e, $o, $m $(, $a)*)
    }};
}
#[cfg(target_arch = "aarch64")]
const ARCH: &[u8] = b"ARM64\0";
#[cfg(not(target_arch = "aarch64"))]
const ARCH: &[u8] = b"ARM\0";

const fn c(s: &'static [u8]) -> *const c_char {
    s.as_ptr() as *const c_char
}
unsafe fn cls(e: Env, n: &'static [u8]) -> P {
    jni!(e, 6, fn(*const c_char) -> P, c(n))
}
unsafe fn string(e: Env, s: *const c_char) -> P {
    jni!(e, 167, fn(*const c_char) -> P, s)
}

#[no_mangle]
pub extern "C" fn Java_dev_droine_nativedemo_MainActivity_add(_: Env, _: P, a: i32, b: i32) -> i32 {
    a + b
}
#[no_mangle]
pub unsafe extern "C" fn Java_dev_droine_nativedemo_MainActivity_many(
    env: Env, _: P, a: f32, b: f64, c_: i64, d: i32, e: u8, g: i8, h: i16, i: u16, j: i32, k: i32, l: i32,
    m: f32, n: f64, o: f32, p: f32, q: f32, r: f32, s: f32, t: f64, u: P,
) -> f64 {
    let len = jni!(env, 168, fn(P) -> i32, u);
    (a + m + o + p + q + r + s) as f64 + b + n + t
        + (c_ + d as i64 + e as i64 + g as i64 + h as i64 + i as i64 + j as i64 + k as i64 + l as i64) as f64
        + len as f64 * 1000.0
}
#[no_mangle]
pub unsafe extern "C" fn Java_dev_droine_nativedemo_MainActivity_hello(e: Env, _: P, s: P) -> P {
    let t = jni!(e, 169, fn(P, P) -> *const c_char, s, core::ptr::null_mut());
    let mut b = [0u8; 128];
    let p = b.as_mut_ptr() as *mut c_char;
    snprintf(p, 128, c(b"Hello %s from %s (%d bits, pi=%.4f)\0"), t, c(ARCH), usize::BITS as i32, 3.14159265f64);
    jni!(e, 170, fn(P, *const c_char), s, t);
    string(e, p)
}
#[no_mangle]
pub unsafe extern "C" fn Java_dev_droine_nativedemo_MainActivity_doubled(e: Env, _: P, v: P) -> P {
    let n = jni!(e, 171, fn(P) -> i32, v);
    let mut b = [0i32; 64];
    jni!(e, 203, fn(P, i32, i32, *mut i32), v, 0, n, b.as_mut_ptr());
    for x in &mut b {
        *x *= 2;
    }
    let o = jni!(e, 179, fn(i32) -> P, n);
    jni!(e, 211, fn(P, i32, i32, *const i32), o, 0, n, b.as_ptr());
    o
}
#[no_mangle]
pub unsafe extern "C" fn Java_dev_droine_nativedemo_MainActivity_callbacks(e: Env, this: P, pre: P) -> P {
    let k = jni!(e, 31, fn(P) -> P, this);
    let id = |i: usize, n: &'static [u8], s: &'static [u8]| jni!(e, i, fn(P, *const c_char, *const c_char) -> P, k, c(n), c(s));
    let sum = id(33, b"sum\0", b"(IJDFZCLjava/lang/String;)I\0");
    let a = vari!(e, 49, i32, this, sum, 1i32, 1i64 << 33 >> 33, 2.0f64, 3.5f64, 1i32, 65i32, pre);
    let half = id(113, b"half\0", b"(D)D\0");
    let b = vari!(e, 138, f64, k, half, 5.0f64);
    let q = id(33, b"quarter\0", b"(F)F\0");
    let mut arg = [0u8; 8];
    arg[..4].copy_from_slice(&10f32.to_le_bytes());
    // CallFloatMethodA takes a jvalue array.
    let d = jni!(e, 57, fn(P, P, *const u8) -> f32, this, q, arg.as_ptr());
    let ff = id(94, b"f\0", b"F\0");
    let old = jni!(e, 102, fn(P, P) -> f32, this, ff);
    jni!(e, 111, fn(P, P, f32), this, ff, old * 3.0);
    let sd = id(144, b"sd\0", b"D\0");
    let o2 = jni!(e, 153, fn(P, P) -> f64, k, sd);
    jni!(e, 162, fn(P, P, f64), k, sd, o2 + 1.0);
    let sb = cls(e, b"java/lang/StringBuilder\0");
    let init = jni!(e, 33, fn(P, *const c_char, *const c_char) -> P, sb, c(b"<init>\0"), c(b"(Ljava/lang/String;)V\0"));
    let app = jni!(e, 33, fn(P, *const c_char, *const c_char) -> P, sb, c(b"append\0"), c(b"(D)Ljava/lang/StringBuilder;\0"));
    let ts = jni!(e, 33, fn(P, *const c_char, *const c_char) -> P, sb, c(b"toString\0"), c(b"()Ljava/lang/String;\0"));
    let o = vari!(e, 28, P, sb, init, pre);
    vari!(e, 34, P, o, app, a as f64 + b + d as f64);
    vari!(e, 34, P, o, ts)
}
#[no_mangle]
pub unsafe extern "C" fn Java_dev_droine_nativedemo_MainActivity_fail(e: Env, _: P, m: P) {
    let k = cls(e, b"java/lang/IllegalStateException\0");
    let t = jni!(e, 169, fn(P, P) -> *const c_char, m, core::ptr::null_mut());
    jni!(e, 14, fn(P, *const c_char) -> i32, k, t);
    jni!(e, 170, fn(P, *const c_char), m, t);
}
#[no_mangle]
pub unsafe extern "C" fn Java_dev_droine_nativedemo_MainActivity_missing(_: Env, _: P) {
    eglGetDisplay(core::ptr::null_mut());
}
#[no_mangle]
pub extern "C" fn Java_dev_droine_nativedemo_MainActivity_sync(_: Env, _: P, v: i64) -> i64 {
    v * 2 + 1
}

static mut VM: Env = core::ptr::null_mut();

extern "C" fn worker(r: P) -> P {
    unsafe {
        let mut e: Env = core::ptr::null_mut();
        let f: unsafe extern "C" fn(Env, *mut Env, P) -> i32 = core::mem::transmute(*(*VM).add(4));
        f(VM, &mut e, core::ptr::null_mut());
        let k = jni!(e, 31, fn(P) -> P, r);
        let m = jni!(e, 33, fn(P, *const c_char, *const c_char) -> P, k, c(b"run\0"), c(b"()V\0"));
        vari!(e, 61, (), r, m);
        jni!(e, 22, fn(P), r);
        let d: unsafe extern "C" fn(Env) -> i32 = core::mem::transmute(*(*VM).add(5));
        d(VM);
    }
    core::ptr::null_mut()
}
#[no_mangle]
pub unsafe extern "C" fn Java_dev_droine_nativedemo_MainActivity_background(e: Env, _: P, r: P) {
    let g = jni!(e, 21, fn(P) -> P, r);
    let mut t = 0;
    pthread_create(&mut t, core::ptr::null_mut(), worker, g);
    pthread_detach(t);
}
unsafe extern "C" fn reg(e: Env, _: P, x: i32) -> P {
    let mut b = [0u8; 32];
    let p = b.as_mut_ptr() as *mut c_char;
    snprintf(p, 32, c(b"%d squared is %d\0"), x, x * x);
    string(e, p)
}
#[no_mangle]
pub unsafe extern "C" fn JNI_OnLoad(vm: Env, _: P) -> i32 {
    VM = vm;
    let mut e: Env = core::ptr::null_mut();
    let f: unsafe extern "C" fn(Env, *mut Env, i32) -> i32 = core::mem::transmute(*(*vm).add(6));
    f(vm, &mut e, 0x10006);
    let k = cls(e, b"dev/droine/nativedemo/MainActivity\0");
    let m: [P; 3] = [c(b"registered\0") as P, c(b"(I)Ljava/lang/String;\0") as P, reg as *const () as P];
    jni!(e, 215, fn(P, *const P, i32) -> i32, k, m.as_ptr(), 1);
    __android_log_print(4, c(b"native\0"), c(b"OnLoad %s %d\0"), c(b"ok\0"), 7i32);
    0x10006
}

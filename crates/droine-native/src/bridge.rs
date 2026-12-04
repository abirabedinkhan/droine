//! Native methods of `dev.droine.rt.NativeBridge`.

use crate::cpu::Trap;
use crate::{elf, jni as j};
use jni::objects::{JByteArray, JClass, JLongArray, JObject, JObjectArray, JString};
use jni::sys::{jint, jlong, jobject, jstring};
use jni::{JNIEnv, NativeMethod};
use std::ffi::c_void;
use std::path::Path;

/// Binds the bridge class.
pub fn register(env: &mut JNIEnv) -> jni::errors::Result<()> {
    let m = |name: &str, sig: &str, f: *mut c_void| NativeMethod {
        name: name.into(),
        sig: sig.into(),
        fn_ptr: f,
    };
    let call = "(JLjava/lang/String;Ljava/lang/Object;[J[Ljava/lang/Object;)";
    let list = [
        m(
            "load0",
            "(Ljava/lang/String;)Ljava/lang/String;",
            load as *mut c_void,
        ),
        m(
            "find0",
            "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)J",
            find as *mut c_void,
        ),
        m("pollLooper0", "()I", poll_looper as *mut c_void),
        m("glCurrent0", "(JJIII)V", gl_current as *mut c_void),
        m("readFd0", "(I[BII)I", read_fd as *mut c_void),
        m("writeFd0", "(I[BII)I", write_fd as *mut c_void),
        m("closeFd0", "(I)V", close_fd as *mut c_void),
        m("callJ0", &format!("{call}J"), call_j as *mut c_void),
        m(
            "callL0",
            &format!("{call}Ljava/lang/Object;"),
            call_l as *mut c_void,
        ),
    ];
    let c = env.find_class("dev/droine/rt/NativeBridge")?;
    env.register_native_methods(c, &list)
}

/// Java's EGL14 made a context current on this thread; native EGL queries see it.
extern "system" fn gl_current(
    _: JNIEnv,
    _: JClass,
    ctx: jlong,
    surface: jlong,
    fbo: jint,
    w: jint,
    h: jint,
) {
    crate::gl::java_current(ctx, surface as u64, fbo as u32, w, h);
}

fn text(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(Into::into).unwrap_or_default()
}

/// Ends the process on exit, otherwise raises a Java error.
fn fail(env: &mut JNIEnv, t: Trap) {
    if let Trap::Exit(n) = t {
        j::rt_log(&format!("native code ended the app with exit({n})"));
        std::process::exit(n);
    }
    if let Trap::Missing(n) = &t {
        j::rt_log(&format!("native function {n}: not implemented"));
    }
    let pending = env.exception_check().unwrap_or(false);
    if !pending {
        let _ = env.throw_new(
            // What is missing can be caught by apps that expect failures.
            match t {
                Trap::Missing(_) => "dev/droine/rt/MissingNativeException",
                _ => "java/lang/InternalError",
            },
            format!("native code: {}", describe(&t)),
        );
    }
}

/// An address as library and offset.
pub fn place(pc: u64) -> String {
    match elf::modules()
        .iter()
        .find(|m| pc >= m.base && pc < m.base + m.size)
    {
        Some(m) => format!("{}+{:#x}", m.name, pc - m.base),
        None => format!("{pc:#x}"),
    }
}

/// Message of a trap, with the library and offset of its address.
pub fn describe(t: &Trap) -> String {
    let pc = match t {
        Trap::Undefined(_, p) | Trap::Null(_, p) => *p,
        _ => return t.to_string(),
    };
    match elf::modules()
        .iter()
        .find(|m| pc >= m.base && pc < m.base + m.size)
    {
        Some(m) => format!("{t} ({}+{:#x})", m.name, pc - m.base),
        None => t.to_string(),
    }
}

extern "system" fn load<'a>(mut env: JNIEnv<'a>, _: JClass<'a>, path: JString<'a>) -> jstring {
    let path = text(&mut env, &path);
    let path = Path::new(&path);
    let known: Vec<String> = elf::modules().iter().map(|m| m.name.clone()).collect();
    let prev = j::enter(&env);
    if let Some(d) = path.parent() {
        elf::set_library_dir(d);
    }
    let r =
        elf::load(path)
            .map_err(|e| e.to_string())
            .and_then(|m| match known.contains(&m.name) {
                true => Ok(()),
                false => {
                    j::on_load(&m).map_err(|e| format!("{}: JNI_OnLoad: {}", m.name, describe(&e)))
                }
            });
    j::leave(prev);
    match r {
        Ok(()) => std::ptr::null_mut(),
        Err(e) => env
            .new_string(e)
            .map_or(std::ptr::null_mut(), |s| s.into_raw()),
    }
}

extern "system" fn read_fd<'a>(
    env: JNIEnv<'a>,
    _: JClass<'a>,
    fd: jint,
    buf: JByteArray<'a>,
    off: jint,
    len: jint,
) -> jint {
    match crate::files::read_for_java(fd, len.max(0) as usize) {
        // Nothing more to read: the other end is closed.
        Ok(b) if b.is_empty() => -1,
        Ok(b) => {
            let s: Vec<i8> = b.iter().map(|x| *x as i8).collect();
            match env.set_byte_array_region(&buf, off, &s) {
                Ok(()) => b.len() as jint,
                Err(_) => -5,
            }
        }
        Err(e) => -e.max(1),
    }
}

extern "system" fn write_fd<'a>(
    env: JNIEnv<'a>,
    _: JClass<'a>,
    fd: jint,
    buf: JByteArray<'a>,
    off: jint,
    len: jint,
) -> jint {
    let mut s = vec![0i8; len.max(0) as usize];
    if env.get_byte_array_region(&buf, off, &mut s).is_err() {
        return -5;
    }
    let b: Vec<u8> = s.iter().map(|x| *x as u8).collect();
    match crate::files::write_for_java(fd, &b) {
        Ok(n) => n as jint,
        Err(e) => -e.max(1),
    }
}

extern "system" fn close_fd<'a>(_: JNIEnv<'a>, _: JClass<'a>, fd: jint) {
    crate::files::close_for_java(fd);
}

extern "system" fn find<'a>(
    mut env: JNIEnv<'a>,
    _: JClass<'a>,
    class: JString<'a>,
    name: JString<'a>,
    sig: JString<'a>,
) -> jlong {
    let (c, n, s) = (
        text(&mut env, &class),
        text(&mut env, &name),
        text(&mut env, &sig),
    );
    j::registered(&format!("{c}.{n}{s}"))
        .or_else(|| elf::find(&j::mangle(&c, &n, &s, false)))
        .or_else(|| elf::find(&j::mangle(&c, &n, &s, true)))
        .unwrap_or(0) as jlong
}

/// Runs native callbacks of the current thread's loop; returns the number of watched descriptors.
extern "system" fn poll_looper<'a>(mut env: JNIEnv<'a>, _: JClass<'a>) -> jni::sys::jint {
    let prev = j::enter(&env);
    let r = crate::events::poll_looper();
    j::leave(prev);
    match r {
        Ok(n) => n as jni::sys::jint,
        Err(t) => {
            fail(&mut env, t);
            0
        }
    }
}

fn run<'a>(
    env: &mut JNIEnv<'a>,
    f: jlong,
    sig: &JString<'a>,
    this: &JObject<'a>,
    p: &JLongArray<'a>,
    r: &JObjectArray<'a>,
) -> Option<u64> {
    let sig = text(env, sig);
    let mut prims = vec![0i64; env.get_array_length(p).unwrap_or(0) as usize];
    env.get_long_array_region(p, 0, &mut prims).ok()?;
    let n = env.get_array_length(r).unwrap_or(0);
    let mut refs = vec![];
    for i in 0..n {
        refs.push(env.get_object_array_element(r, i).ok()?.into_raw() as u64);
    }
    let prev = j::enter(env);
    let out = j::invoke(f as u64, &sig, this.as_raw() as u64, &prims, &refs);
    j::leave(prev);
    match out {
        Ok(v) => Some(v),
        Err(t) => {
            fail(env, t);
            None
        }
    }
}

extern "system" fn call_j<'a>(
    mut env: JNIEnv<'a>,
    _: JClass<'a>,
    f: jlong,
    sig: JString<'a>,
    this: JObject<'a>,
    p: JLongArray<'a>,
    r: JObjectArray<'a>,
) -> jlong {
    run(&mut env, f, &sig, &this, &p, &r).unwrap_or(0) as jlong
}

extern "system" fn call_l<'a>(
    mut env: JNIEnv<'a>,
    _: JClass<'a>,
    f: jlong,
    sig: JString<'a>,
    this: JObject<'a>,
    p: JLongArray<'a>,
    r: JObjectArray<'a>,
) -> jobject {
    run(&mut env, f, &sig, &this, &p, &r).unwrap_or(0) as jobject
}

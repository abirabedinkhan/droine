//! JNI in both directions: guest code calling the JVM, and Java calling guest functions.
//!
//! The guest sees one `JNIEnv` whose function table holds hook addresses. Most functions take
//! only integers and pointers and are forwarded to the host table by index. Functions that use
//! floating-point values or variable arguments are handled individually.

use crate::cpu::{Cpu, Trap};
use crate::fmt::Va;
use crate::libc::{jni_symbol, Entry};
use crate::rt::{self, cstr, read, write};
use jni::sys;
use std::cell::Cell;
use std::collections::HashMap;
use std::ffi::c_void;
use std::sync::{Mutex, OnceLock};

type R = Result<(), Trap>;
pub(crate) const FUNCTIONS: usize = 235;
/// Extra hook numbers for the invocation interface.
pub(crate) const VM_AT: usize = 300;

thread_local! {
    static ENV: Cell<*mut sys::JNIEnv> = const { Cell::new(std::ptr::null_mut()) };
    static ATTACHED: Cell<bool> = const { Cell::new(false) };
}

struct Vm(*mut sys::JavaVM);
// SAFETY: a JavaVM pointer may be used from any thread (JNI specification).
unsafe impl Send for Vm {}
// SAFETY: as above.
unsafe impl Sync for Vm {}
static VM: OnceLock<Vm> = OnceLock::new();

fn env_block() -> u64 {
    static E: OnceLock<u64> = OnceLock::new();
    *E.get_or_init(|| table(FUNCTIONS, 0, 4))
}
fn vm_block() -> u64 {
    static E: OnceLock<u64> = OnceLock::new();
    *E.get_or_init(|| table(8, VM_AT, 3))
}
/// A pointer to a table of hook addresses whose first `null` entries are empty.
fn table(n: usize, at: usize, null: usize) -> u64 {
    let p = rt::malloc(n * 8 + 16, 16, true);
    write(p, &(p + 16).to_le_bytes());
    for i in null..n {
        write(p + 16 + i as u64 * 8, &jni_symbol(at + i).to_le_bytes());
    }
    p
}

pub(crate) fn sigs() -> &'static Mutex<HashMap<u64, String>> {
    static S: OnceLock<Mutex<HashMap<u64, String>>> = OnceLock::new();
    S.get_or_init(Default::default)
}
/// Method ids of `ClassLoader.loadClass(String)` and its overrides.
fn loaders() -> &'static Mutex<std::collections::HashSet<u64>> {
    static S: OnceLock<Mutex<std::collections::HashSet<u64>>> = OnceLock::new();
    S.get_or_init(Default::default)
}
pub(crate) fn natives() -> &'static Mutex<HashMap<String, u64>> {
    static S: OnceLock<Mutex<HashMap<String, u64>>> = OnceLock::new();
    S.get_or_init(Default::default)
}
/// A function registered with RegisterNatives, by "class.name(signature)".
pub fn registered(key: &str) -> Option<u64> {
    natives()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(key)
        .copied()
}

pub(crate) fn env() -> Result<*mut sys::JNIEnv, Trap> {
    let e = ENV.with(Cell::get);
    if e.is_null() {
        return Err(Trap::Abort(
            "JNI used on a thread that is not attached".into(),
        ));
    }
    Ok(e)
}
/// Host function `i` of the JNI table.
pub(crate) fn host(i: usize) -> Result<*const c_void, Trap> {
    let e = env()?;
    // SAFETY: a JNIEnv points to a table of at least FUNCTIONS pointers.
    Ok(unsafe { *(*e as *const *const c_void).add(i) })
}
type Fwd = unsafe extern "system" fn(*mut sys::JNIEnv, u64, u64, u64, u64, u64) -> u64;
/// Calls host function `i` with integer arguments. Surplus arguments are ignored by the callee.
pub(crate) fn forward(i: usize, x: [u64; 5]) -> Result<u64, Trap> {
    let f = host(i)?;
    // SAFETY: the function takes at most five further integer or pointer arguments; under the
    // host convention passing more is harmless. Guest pointers are valid host pointers.
    Ok(unsafe {
        let f: Fwd = std::mem::transmute(f);
        f(env()?, x[0], x[1], x[2], x[3], x[4])
    })
}

/// Parameter type characters of a method signature; references become `L`.
pub(crate) fn params(sig: &str) -> Vec<u8> {
    let b = sig.as_bytes();
    let (mut i, mut v) = (1, vec![]);
    while i < b.len() && b[i] != b')' {
        let start = b[i];
        while b.get(i) == Some(&b'[') {
            i += 1;
        }
        if b.get(i) == Some(&b'L') {
            while i < b.len() && b[i] != b';' {
                i += 1;
            }
        }
        v.push(if start == b'[' { b'L' } else { start });
        i += 1;
    }
    v
}
/// Builds a jvalue array from variable arguments.
fn jvalues(mid: u64, va: &mut Va) -> Result<Vec<u64>, Trap> {
    let sig = sigs()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(&mid)
        .cloned()
        .ok_or_else(|| Trap::Missing("Call<Type>Method with a reflected method id".into()))?;
    Ok(params(&sig)
        .into_iter()
        .map(|t| match t {
            b'D' => va.f64().to_bits(),
            b'F' => (va.f64() as f32).to_bits() as u64,
            _ => va.int(),
        })
        .collect())
}

/// Narrows a raw return value to the JNI type at `kind` (0 object, 1 boolean ... 8 double).
fn narrow(kind: usize, v: u64) -> u64 {
    match kind {
        1 | 2 => v as u8 as u64,
        3 | 4 => v as u16 as u64,
        5 => v as u32 as u64,
        _ => v,
    }
}

/// FindClass. ART leaves the class uninitialised, unlike the JVM's own function.
fn find_class(name: u64) -> Result<u64, Trap> {
    // SAFETY: `env` returns the environment of this attached thread.
    let mut e = unsafe { jni::JNIEnv::from_raw(env()?) }
        .map_err(|e| Trap::Abort(format!("no JNI environment: {e}")))?;
    if e.exception_check().unwrap_or(true) {
        return forward(6, [name, 0, 0, 0, 0]);
    }
    let found = e.new_string(cstr(name)).and_then(|n| {
        let r = e.call_static_method(
            "dev/droine/rt/NativeBridge",
            "findClass",
            "(Ljava/lang/String;)Ljava/lang/Class;",
            &[(&n).into()],
        );
        let _ = e.delete_local_ref(n);
        r?.l()
    });
    // On failure the Java exception stays pending for the guest.
    Ok(found.map_or(0, |o| o.into_raw() as u64))
}

/// File classes and Droine's subclasses of them that take Android paths (/data/app/...,
/// /data/user/0/..., /sdcard) to the Windows files; the translator makes the app's Java code
/// construct these instead, and native code that constructs them through JNI gets them too.
const FILE_CLASSES: [(&str, &str); 5] = [
    ("java/io/File", "dev/droine/rt/AndroidFile"),
    ("java/io/FileInputStream", "dev/droine/rt/AndroidFileInputStream"),
    ("java/io/FileOutputStream", "dev/droine/rt/AndroidFileOutputStream"),
    ("java/io/RandomAccessFile", "dev/droine/rt/AndroidRandomAccessFile"),
    ("java/io/FileReader", "dev/droine/rt/AndroidFileReader"),
];

/// For NewObject: when `cls` is exactly one of `FILE_CLASSES` and `mid` a constructor whose
/// signature Droine's subclass also has, that subclass and its constructor.
pub(crate) fn file_ctor(cls: u64, mid: u64) -> Option<(u64, u64)> {
    static PAIRS: OnceLock<Vec<(jni::objects::GlobalRef, jni::objects::GlobalRef)>> =
        OnceLock::new();
    let sig = sigs()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(&mid)
        .cloned()?;
    if !sig.ends_with(")V") {
        return None;
    }
    java(|e| {
        let pairs = match PAIRS.get() {
            Some(p) => p,
            None => {
                let mut v = vec![];
                for (from, to) in FILE_CLASSES {
                    let f = e.find_class(from)?;
                    let t = e.find_class(to)?;
                    v.push((e.new_global_ref(&f)?, e.new_global_ref(&t)?));
                    e.delete_local_ref(f)?;
                    e.delete_local_ref(t)?;
                }
                PAIRS.get_or_init(|| v)
            }
        };
        // SAFETY: `cls` is the guest's class reference, valid for this call.
        let c = unsafe { jni::objects::JObject::from_raw(cls as _) };
        for (from, to) in pairs {
            if e.is_same_object(&c, from.as_obj())? {
                let to = <&jni::objects::JClass>::from(to.as_obj());
                let m = e.get_method_id(to, "<init>", &sig)?;
                return Ok(Some((to.as_raw() as u64, m.into_raw() as u64)));
            }
        }
        Ok(None)
    })
    .flatten()
}

/// ClassLoader.loadClass from native code. Android's loaders also give array classes, which
/// native code such as Chromium's asks them for; Java's do not.
fn load_class(loader: u64, name: u64) -> Result<u64, Trap> {
    // SAFETY: `env` returns the environment of this attached thread; the references are the guest's.
    let mut e = unsafe { jni::JNIEnv::from_raw(env()?) }
        .map_err(|e| Trap::Abort(format!("no JNI environment: {e}")))?;
    if e.exception_check().unwrap_or(true) {
        return Ok(0);
    }
    // SAFETY: both are live references the guest passed.
    let (l, n) = unsafe {
        (
            jni::objects::JObject::from_raw(loader as _),
            jni::objects::JObject::from_raw(name as _),
        )
    };
    let found = e
        .call_static_method(
            "dev/droine/rt/NativeBridge",
            "loadClass",
            "(Ljava/lang/ClassLoader;Ljava/lang/String;)Ljava/lang/Class;",
            &[(&l).into(), (&n).into()],
        )
        .and_then(|r| r.l());
    Ok(found.map_or(0, |o| o.into_raw() as u64))
}

/// Calls a method of `NativeBridge` or of an object, unless an exception is pending.
pub(crate) fn java<'a, T>(
    f: impl FnOnce(&mut jni::JNIEnv<'a>) -> jni::errors::Result<T>,
) -> Option<T> {
    // SAFETY: `env` returns the environment of this attached thread.
    let mut e = unsafe { jni::JNIEnv::from_raw(env().ok()?) }.ok()?;
    if e.exception_check().unwrap_or(true) {
        return None;
    }
    let r = f(&mut e).ok();
    if r.is_none() {
        let _ = e.exception_clear();
    }
    r
}
/// True if this thread has a JNI environment.
pub(crate) fn attached() -> bool {
    !ENV.with(Cell::get).is_null()
}
/// True if the app holds the microphone permission.
pub fn microphone_allowed() -> bool {
    java(|e| {
        e.call_static_method("dev/droine/rt/NativeBridge", "microphone", "()Z", &[])?
            .z()
    })
    .unwrap_or(false)
}
/// Logs a problem in native code.
pub fn rt_log(m: &str) {
    crate::libc::rt_log(6, "droine-native", m);
}

/// Reports a call that would crash the JVM: the app passed null where a value is required.
fn null_check(c: &Cpu, i: usize) -> Result<bool, Trap> {
    let x = c.x;
    let bad = match i {
        31 | 33 | 94 | 113 | 144 | 171 => x[1] == 0,
        34..=63 | 95..=112 | 114..=143 | 145..=162 => x[1] == 0 || x[2] == 0,
        64..=93 => x[1] == 0 || x[3] == 0,
        27..=30 | 173..=175 => x[1] == 0,
        _ => false,
    };
    if !bad {
        return Ok(false);
    }
    // SAFETY: `env` returns the environment of this attached thread.
    let e = unsafe { jni::JNIEnv::from_raw(env()?) };
    if e.is_ok_and(|e| e.exception_check().unwrap_or(false)) {
        return Ok(true);
    }
    let at = crate::bridge::describe(&Trap::Null(0, x[30]));
    Err(Trap::Abort(format!("JNI function {i} with null: {at}")))
}

/// Executes JNI function `i` for the guest.
pub fn call(c: &mut Cpu, i: usize) -> R {
    if i >= VM_AT {
        return vm_call(c, i - VM_AT);
    }
    if null_check(c, i)? {
        // An exception is on its way to Java.
        c.x[0] = 0;
        c.v[0] = 0;
        return Ok(());
    }
    let x = c.x;
    let r = match i {
        6 => find_class(x[1])?,
        28..=30 => {
            let args = arg_array(c, i - 28, x[2], 3)?;
            let (cls, mid) = file_ctor(x[1], x[2]).unwrap_or((x[1], x[2]));
            forward(30, [cls, mid, args.ptr(), 0, 0])?
        }
        // Call<T>Method, CallNonvirtual<T>Method, CallStatic<T>Method: ten types, three forms.
        34..=93 | 114..=143 => {
            let (base, nonvirt) = match i {
                34..=63 => (34, false),
                64..=93 => (64, true),
                _ => (114, false),
            };
            let (kind, form) = ((i - base) / 3, (i - base) % 3);
            let mid = if nonvirt { x[3] } else { x[2] };
            let fixed = 3 + nonvirt as usize;
            let args = arg_array(c, form, mid, fixed)?;
            if base == 34
                && kind == 0
                && loaders()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .contains(&mid)
            {
                let name = match &args {
                    Args::Own(v) => v.first().copied().unwrap_or(0),
                    Args::Guest(p) => read(*p),
                };
                c.x[0] = load_class(x[1], name)?;
                return Ok(());
            }
            let f = base + kind * 3 + 2;
            let a = if nonvirt {
                [x[1], x[2], x[3], args.ptr(), 0]
            } else {
                [x[1], x[2], args.ptr(), 0, 0]
            };
            if kind == 7 || kind == 8 {
                c.v[0] = fcall(f, a, kind == 8)? as u128;
                return Ok(());
            }
            narrow(kind, forward(f, a)?)
        }
        33 | 113 => {
            let id = forward(i, [x[1], x[2], x[3], 0, 0])?;
            if id != 0
                && i == 33
                && cstr(x[2]) == "loadClass"
                && cstr(x[3]) == "(Ljava/lang/String;)Ljava/lang/Class;"
            {
                loaders()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .insert(id);
            }
            if id != 0 {
                sigs()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .insert(id, cstr(x[3]));
            }
            id
        }
        // Get and Set of float and double fields.
        102 | 103 | 152 | 153 => {
            let dbl = i % 2 == 1;
            c.v[0] = fcall(i, [x[1], x[2], 0, 0, 0], dbl)? as u128;
            return Ok(());
        }
        111 | 112 | 161 | 162 => {
            let f = host(i)?;
            let dbl = matches!(i, 112 | 162);
            let bits = c.v[0] as u64;
            // SAFETY: Set<Float|Double>Field(env, obj, id, value).
            unsafe {
                if dbl {
                    let f: unsafe extern "system" fn(*mut sys::JNIEnv, u64, u64, f64) =
                        std::mem::transmute(f);
                    f(env()?, x[1], x[2], f64::from_bits(bits));
                } else {
                    let f: unsafe extern "system" fn(*mut sys::JNIEnv, u64, u64, f32) =
                        std::mem::transmute(f);
                    f(env()?, x[1], x[2], f32::from_bits(bits as u32));
                }
            }
            0
        }
        95..=101 => narrow(i - 95, forward(i, [x[1], x[2], 0, 0, 0])?),
        145..=151 => narrow(i - 145, forward(i, [x[1], x[2], 0, 0, 0])?),
        5 => return Err(Trap::Missing("JNI DefineClass".into())),
        18 => return Err(Trap::Abort(format!("FatalError: {}", cstr(x[1])))),
        215 => register(x[1], x[2], x[3])?,
        219 => {
            write(x[1], &vm_block().to_le_bytes());
            0
        }
        // The string functions: Windows paths reach native code as Unix ones ("/C:/Users/..."),
        // as Android's do, whichever way native code reads them (fbjni reads UTF-16 through
        // GetStringCritical). File URLs made of them must parse, and Droine's file functions
        // take them. Lengths and regions agree with the characters given out.
        164 => match path_view(x[1])? {
            Some(u) => u.len() as u64,
            None => forward(i, [x[1], 0, 0, 0, 0])?,
        },
        168 => match path_view(x[1])? {
            Some(u) => String::from_utf16_lossy(&u).len() as u64,
            None => forward(i, [x[1], 0, 0, 0, 0])?,
        },
        165 | 169 | 224 => match path_view(x[1])? {
            None => forward(i, [x[1], x[2], 0, 0, 0])?,
            Some(u) => {
                if x[2] != 0 {
                    write(x[2], &[1]);
                }
                let q = if i == 169 {
                    let s = String::from_utf16_lossy(&u);
                    let q = rt::malloc(s.len() + 1, 16, true);
                    write(q, s.as_bytes());
                    q
                } else {
                    let q = rt::malloc(u.len() * 2 + 2, 16, true);
                    let b: Vec<u8> = u.iter().flat_map(|c| c.to_le_bytes()).collect();
                    write(q, &b);
                    q
                };
                ours().insert(q);
                q
            }
        },
        166 | 170 | 225 => {
            if ours().remove(&x[2]) {
                rt::free(x[2]);
            } else {
                forward(i, [x[1], x[2], 0, 0, 0])?;
            }
            0
        }
        // GetStringRegion, GetStringUTFRegion(env, string, start, len, buf).
        220 | 221 => match path_view(x[1])? {
            Some(u) if x[2] as usize + x[3] as usize <= u.len() => {
                let part = &u[x[2] as usize..(x[2] + x[3]) as usize];
                if i == 220 {
                    let b: Vec<u8> = part.iter().flat_map(|c| c.to_le_bytes()).collect();
                    write(x[4], &b);
                } else {
                    let s = String::from_utf16_lossy(part);
                    write(x[4], s.as_bytes());
                    write(x[4] + s.len() as u64, &[0]);
                }
                0
            }
            _ => forward(i, [x[1], x[2], x[3], x[4], 0])?,
        },
        11 | 24 | 32 | 228 => forward(i, [x[1], x[2], 0, 0, 0])? & 0xff,
        _ if i < FUNCTIONS => forward(i, [x[1], x[2], x[3], x[4], x[5]])?,
        _ => return Err(Trap::Abort(format!("JNI function {i}"))),
    };
    c.x[0] = r;
    Ok(())
}

/// Strings given to native code in place of the JVM's own characters.
fn ours() -> std::sync::MutexGuard<'static, std::collections::HashSet<u64>> {
    static P: OnceLock<Mutex<std::collections::HashSet<u64>>> = OnceLock::new();
    P.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
/// The characters native code sees of a Java string that is a Windows absolute path, or a file
/// URL made of one; `None` for any other string, which native code sees unchanged.
fn path_view(s: u64) -> Result<Option<Vec<u16>>, Trap> {
    if s == 0 {
        return Ok(None);
    }
    let n = forward(164, [s, 0, 0, 0, 0])? as usize;
    if n < 3 {
        return Ok(None);
    }
    let mut head = [0u16; 10];
    let k = n.min(head.len());
    forward(220, [s, 0, k as u64, head.as_mut_ptr() as u64, 0])?;
    // Ten characters decide: "file://C:\" is the longest beginning that marks one.
    if native_text(&String::from_utf16_lossy(&head[..k])).is_none() {
        return Ok(None);
    }
    let mut all = vec![0u16; n];
    forward(220, [s, 0, n as u64, all.as_mut_ptr() as u64, 0])?;
    Ok(native_text(&String::from_utf16_lossy(&all)).map(|u| u.encode_utf16().collect()))
}
/// A Windows path, or a file URL made of one ("file://C:\x"), as native code on Android would
/// see it: "/C:/x", "file:///C:/x".
fn native_text(s: &str) -> Option<String> {
    match s.strip_prefix("file://") {
        Some(rest) => unix_path(rest).map(|u| format!("file://{u}")),
        None => unix_path(s),
    }
}
/// A Windows absolute path ("C:\x" or "C:/x") as native code on Android sees paths: "/C:/x".
fn unix_path(s: &str) -> Option<String> {
    let b = s.as_bytes();
    let drive =
        b.len() >= 3 && b[0].is_ascii_alphabetic() && b[1] == b':' && matches!(b[2], b'\\' | b'/');
    drive.then(|| format!("/{}", s.replace('\\', "/")))
}

/// jvalue arguments: built here, or supplied by the guest.
enum Args {
    Own(Vec<u64>),
    Guest(u64),
}
impl Args {
    fn ptr(&self) -> u64 {
        match self {
            Args::Own(v) => v.as_ptr() as u64,
            Args::Guest(p) => *p,
        }
    }
}
/// Arguments of a `...` (0), `va_list` (1) or array (2) form with `fixed` leading arguments.
fn arg_array(c: &Cpu, form: usize, mid: u64, fixed: usize) -> Result<Args, Trap> {
    Ok(match form {
        0 => Args::Own(jvalues(mid, &mut Va::regs(c, fixed))?),
        1 => Args::Own(jvalues(mid, &mut Va::list(c.x[fixed]))?),
        _ => Args::Guest(c.x[fixed]),
    })
}
/// Calls a host function returning float or double; gives the bits.
fn fcall(i: usize, x: [u64; 5], dbl: bool) -> Result<u64, Trap> {
    let f = host(i)?;
    let e = env()?;
    // SAFETY: as `forward`, with a floating-point result.
    Ok(unsafe {
        if dbl {
            let f: unsafe extern "system" fn(*mut sys::JNIEnv, u64, u64, u64, u64) -> f64 =
                std::mem::transmute(f);
            f(e, x[0], x[1], x[2], x[3]).to_bits()
        } else {
            let f: unsafe extern "system" fn(*mut sys::JNIEnv, u64, u64, u64, u64) -> f32 =
                std::mem::transmute(f);
            f(e, x[0], x[1], x[2], x[3]).to_bits() as u64
        }
    })
}

fn register(cls: u64, list: u64, n: u64) -> Result<u64, Trap> {
    let name = class_name(cls)?;
    let mut m = natives().lock().unwrap_or_else(|e| e.into_inner());
    for i in 0..n {
        let p = list + i * 24;
        let key = format!("{name}.{}{}", cstr(read(p)), cstr(read(p + 8)));
        if std::env::var_os("DROINE_HOOK_TRACE").is_some() {
            crate::libc::rt_log(3, "droine-native", &format!("RegisterNatives {key}"));
        }
        m.insert(key, read(p + 16));
    }
    Ok(0)
}
pub(crate) fn class_name(cls: u64) -> Result<String, Trap> {
    let e = env()?;
    // SAFETY: `e` is this thread's JNIEnv and `cls` a class reference from the guest.
    unsafe {
        let mut env = jni::JNIEnv::from_raw(e).map_err(|e| Trap::Abort(e.to_string()))?;
        let o = jni::objects::JObject::from_raw(cls as sys::jobject);
        let r = env
            .call_method(&o, "getName", "()Ljava/lang/String;", &[])
            .and_then(|v| v.l())
            .and_then(|s| env.get_string(&s.into()).map(String::from));
        let _ = o.into_raw();
        r.map(|s| s.replace('.', "/"))
            .map_err(|e| Trap::Abort(e.to_string()))
    }
}

/// JNIInvokeInterface: 3 DestroyJavaVM, 4 Attach, 5 Detach, 6 GetEnv, 7 AttachAsDaemon.
fn vm_call(c: &mut Cpu, i: usize) -> R {
    let out = c.x[1];
    c.x[0] = match i {
        4 | 7 => {
            if !attach() {
                -1i64 as u64
            } else {
                write(out, &env_block().to_le_bytes());
                0
            }
        }
        5 => {
            detach();
            0
        }
        6 => {
            if ENV.with(Cell::get).is_null() {
                write(out, &0u64.to_le_bytes());
                -2i64 as u64
            } else {
                write(out, &env_block().to_le_bytes());
                0
            }
        }
        _ => return Err(Trap::Missing("JavaVM.DestroyJavaVM".into())),
    };
    Ok(())
}
pub(crate) fn attach() -> bool {
    if !ENV.with(Cell::get).is_null() {
        return true;
    }
    let Some(vm) = VM.get() else { return false };
    let mut e: *mut c_void = std::ptr::null_mut();
    // SAFETY: the VM pointer comes from GetJavaVM and the function table is complete.
    let ok = unsafe {
        match (**vm.0).AttachCurrentThreadAsDaemon {
            Some(f) => f(vm.0, &mut e, std::ptr::null_mut()) == 0,
            None => false,
        }
    };
    if ok {
        ENV.with(|x| x.set(e as *mut sys::JNIEnv));
        ATTACHED.with(|x| x.set(true));
    }
    ok
}
/// Detaches a thread that Droine attached.
pub fn detach() {
    if ATTACHED.with(|x| x.replace(false)) {
        ENV.with(|x| x.set(std::ptr::null_mut()));
        if let Some(vm) = VM.get() {
            // SAFETY: this thread was attached and runs no Java frames.
            unsafe {
                if let Some(f) = (**vm.0).DetachCurrentThread {
                    f(vm.0);
                }
            }
        }
    }
}

/// Makes the calling Java thread's environment available to guest code; returns the previous one.
pub fn enter(e: &jni::JNIEnv) -> *mut sys::JNIEnv {
    if VM.get().is_none() {
        if let Ok(v) = e.get_java_vm() {
            let _ = VM.set(Vm(v.get_java_vm_pointer()));
        }
    }
    ENV.with(|x| x.replace(e.get_raw()))
}
/// Undoes [`enter`].
pub fn leave(prev: *mut sys::JNIEnv) {
    ENV.with(|x| x.set(prev));
}

/// Calls `JNI_OnLoad` of a module if present.
pub fn on_load(m: &crate::elf::Module) -> R {
    if m.arm32 {
        return crate::a32::jni::on_load(m);
    }
    if let Some(f) = m.syms.get("JNI_OnLoad") {
        rt::cpu().call(*f, &[vm_block(), 0])?;
    }
    Ok(())
}

/// Mangled symbol name of a native method; `long` includes the signature.
pub fn mangle(class: &str, name: &str, sig: &str, long: bool) -> String {
    fn esc(s: &str, o: &mut String) {
        for u in s.encode_utf16() {
            match u {
                0x2f => o.push('_'),
                0x5f => o.push_str("_1"),
                0x3b => o.push_str("_2"),
                0x5b => o.push_str("_3"),
                u if u < 128 && (u as u8).is_ascii_alphanumeric() => o.push(u as u8 as char),
                u => o.push_str(&format!("_0{u:04x}")),
            }
        }
    }
    let mut o = String::from("Java_");
    esc(class, &mut o);
    o.push('_');
    esc(name, &mut o);
    if long {
        o.push_str("__");
        let inner = sig[1..].split(')').next().unwrap_or("");
        esc(inner, &mut o);
    }
    o
}

/// Calls a native method. `prims` and `refs` hold the arguments in order of their kind; `sig` is
/// the method signature. Returns the raw result bits.
pub fn invoke(f: u64, sig: &str, this: u64, prims: &[i64], refs: &[u64]) -> Result<u64, Trap> {
    if crate::a32::active() {
        return crate::a32::jni::invoke(f as u32, sig, this, prims, refs);
    }
    let mut c = rt::cpu();
    c.x[0] = env_block();
    c.x[1] = this;
    let (mut g, mut v, mut p, mut r) = (2, 0, 0, 0);
    let mut stack: Vec<u64> = vec![];
    for t in params(sig) {
        let val = if t == b'L' {
            r += 1;
            refs.get(r - 1).copied().unwrap_or(0)
        } else {
            p += 1;
            prims.get(p - 1).copied().unwrap_or(0) as u64
        };
        if matches!(t, b'F' | b'D') {
            if v < 8 {
                c.v[v] = val as u128;
                v += 1;
            } else {
                stack.push(val);
            }
        } else if g < 8 {
            c.x[g] = val;
            g += 1;
        } else {
            stack.push(val);
        }
    }
    c.sp = (c.sp - stack.len() as u64 * 8) & !15;
    for (i, s) in stack.iter().enumerate() {
        write(c.sp + i as u64 * 8, &s.to_le_bytes());
    }
    c.enter(f)?;
    let ret = sig.rsplit(')').next().unwrap_or("V").as_bytes()[0];
    Ok(match ret {
        b'F' => c.v[0] as u32 as u64,
        b'D' => c.v[0] as u64,
        b'Z' => (c.x[0] as u8 != 0) as u64,
        b'B' => c.x[0] as i8 as i64 as u64,
        b'S' => c.x[0] as i16 as i64 as u64,
        b'C' => c.x[0] as u16 as u64,
        b'I' => c.x[0] as i32 as i64 as u64,
        _ => c.x[0],
    })
}

/// A read-only asset opened by the guest.
struct Asset {
    data: Vec<u8>,
    pos: usize,
    ptr: u64,
}
fn assets() -> &'static Mutex<HashMap<u64, Asset>> {
    static S: OnceLock<Mutex<HashMap<u64, Asset>>> = OnceLock::new();
    S.get_or_init(Default::default)
}
/// Reads an APK entry.
pub type AssetReader = fn(&str) -> Option<Vec<u8>>;
static READER: OnceLock<AssetReader> = OnceLock::new();
/// Installs the source of assets.
pub fn set_asset_reader(f: AssetReader) {
    let _ = READER.set(f);
}
fn asset<T>(c: &Cpu, d: T, f: impl FnOnce(&mut Asset) -> T) -> T {
    match assets()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get_mut(&c.x[0])
    {
        Some(a) => f(a),
        None => d,
    }
}

/// Size and pixel format of a bitmap. Results: 0, or -1 for a bad argument.
fn bitmap_info(c: &mut Cpu) -> R {
    let (b, out) = (c.x[1], c.x[2]);
    let size = bitmap(b, |e, o| {
        Ok((
            e.call_method(o, "getWidth", "()I", &[])?.i()? as u32,
            e.call_method(o, "getHeight", "()I", &[])?.i()? as u32,
        ))
    });
    c.x[0] = match size {
        Some((w, h)) if out != 0 => {
            // RGBA_8888, premultiplied.
            for (i, v) in [w, h, w * 4, 1, 0].iter().enumerate() {
                write(out + i as u64 * 4, &v.to_le_bytes());
            }
            0
        }
        _ => u32::MAX as u64,
    };
    Ok(())
}
fn bitmap<T>(
    b: u64,
    f: impl FnOnce(&mut jni::JNIEnv, &jni::objects::JObject) -> jni::errors::Result<T>,
) -> Option<T> {
    if b == 0 {
        return None;
    }
    // SAFETY: `b` is a reference from the guest; it is not deleted here.
    let o = unsafe { jni::objects::JObject::from_raw(b as sys::jobject) };
    let r = java(|e| f(e, &o));
    let _ = o.into_raw();
    r
}
/// Copies of the pixels of locked bitmaps stay with the Java object until they are unlocked.
fn bitmap_lock(c: &mut Cpu) -> R {
    let (b, out) = (c.x[1], c.x[2]);
    let p = bitmap(b, |e, o| {
        let locked = e.call_method(o, "hostLocked", "()J", &[])?.j()? as u64;
        if locked != 0 {
            e.call_method(o, "hostLock", "(J)V", &[(locked as i64).into()])?;
            return Ok(locked);
        }
        let a = e.call_method(o, "hostPixels", "()[I", &[])?.l()?;
        let a = jni::objects::JIntArray::from(a);
        let mut v = vec![0i32; e.get_array_length(&a)? as usize];
        e.get_int_array_region(&a, 0, &mut v)?;
        e.delete_local_ref(a)?;
        let p = rt::malloc(v.len() * 4, 16, false);
        let px: Vec<u8> = v.into_iter().flat_map(premultiplied).collect();
        write(p, &px);
        e.call_method(o, "hostLock", "(J)V", &[(p as i64).into()])?;
        Ok(p)
    });
    c.x[0] = match p {
        Some(p) => {
            if out != 0 {
                write(out, &p.to_le_bytes());
            }
            0
        }
        None => u32::MAX as u64,
    };
    Ok(())
}
fn bitmap_unlock(c: &mut Cpu) -> R {
    let r = bitmap(c.x[1], |e, o| {
        let p = e.call_method(o, "hostUnlock", "()J", &[])?.j()? as u64;
        if p == 0 {
            return Ok(());
        }
        let v: Vec<i32> = rt::bytes(p, rt::msize(p))
            .chunks_exact(4)
            .map(|x| straight([x[0], x[1], x[2], x[3]]))
            .collect();
        rt::free(p);
        let a = e.new_int_array(v.len() as i32)?;
        e.set_int_array_region(&a, 0, &v)?;
        e.call_method(o, "hostPixels", "([I)V", &[(&a).into()])?;
        e.delete_local_ref(a)
    });
    c.x[0] = if r.is_some() { 0 } else { u32::MAX as u64 };
    Ok(())
}
fn premultiplied(p: i32) -> [u8; 4] {
    let [a, r, g, b] = p.to_be_bytes();
    let m = |v: u8| ((v as u32 * a as u32 + 127) / 255) as u8;
    [m(r), m(g), m(b), a]
}
fn straight([r, g, b, a]: [u8; 4]) -> i32 {
    if a == 0 {
        return 0;
    }
    let d = |v: u8| ((v as u32 * 255 + a as u32 / 2) / a as u32).min(255) as u8;
    i32::from_be_bytes([a, d(r), d(g), d(b)])
}

/// libandroid asset functions.
#[rustfmt::skip]
pub const EXTRA: &[Entry] = &[
    ("AndroidBitmap_getInfo", bitmap_info), ("AndroidBitmap_lockPixels", bitmap_lock), ("AndroidBitmap_unlockPixels", bitmap_unlock),
    ("AAssetManager_fromJava", |c| { c.x[0] = 1; Ok(()) }),
    ("AAssetManager_open", |c| {
        let data = READER.get().and_then(|f| f(&format!("assets/{}", cstr(c.x[1]))));
        c.x[0] = match data { Some(data) => { let h = rt::malloc(16, 16, true); assets().lock().unwrap_or_else(|e| e.into_inner()).insert(h, Asset { data, pos: 0, ptr: 0 }); h } None => 0 };
        Ok(())
    }),
    ("AAsset_getLength", |c| { c.x[0] = asset(c, 0, |a| a.data.len() as u64); Ok(()) }), ("AAsset_getLength64", |c| { c.x[0] = asset(c, 0, |a| a.data.len() as u64); Ok(()) }),
    ("AAsset_getRemainingLength", |c| { c.x[0] = asset(c, 0, |a| (a.data.len() - a.pos) as u64); Ok(()) }),
    ("AAsset_read", |c| { let (p, n) = (c.x[1], c.x[2] as usize); c.x[0] = asset(c, 0, |a| { let k = n.min(a.data.len() - a.pos); write(p, &a.data[a.pos..a.pos + k]); a.pos += k; k as u64 }); Ok(()) }),
    ("AAsset_seek", |c| { let (o, w) = (c.x[1] as i64, c.x[2]); c.x[0] = asset(c, u64::MAX, |a| { let b = match w { 0 => 0, 1 => a.pos as i64, _ => a.data.len() as i64 }; match b.checked_add(o) { Some(p) if p >= 0 && p <= a.data.len() as i64 => { a.pos = p as usize; p as u64 } _ => u64::MAX } }); Ok(()) }),
    ("AAsset_getBuffer", |c| { c.x[0] = asset(c, 0, |a| { if a.ptr == 0 { a.ptr = rt::malloc(a.data.len() + 1, 16, true); write(a.ptr, &a.data); } a.ptr }); Ok(()) }),
    ("AAsset_close", |c| { if let Some(a) = assets().lock().unwrap_or_else(|e| e.into_inner()).remove(&c.x[0]) { rt::free(a.ptr); rt::free(c.x[0]); } Ok(()) }),
    ("AAsset_isAllocated", |c| { c.x[0] = asset(c, 0, |a| (a.ptr != 0) as u64); Ok(()) }),
    // NDK looper: no event source is wired, so a poll always times out (-3).
    ("ALooper_prepare", |c| { c.x[0] = 1; Ok(()) }), ("ALooper_forThread", |c| { c.x[0] = 1; Ok(()) }),
    ("ALooper_acquire", |_| Ok(())), ("ALooper_release", |_| Ok(())), ("ALooper_wake", |_| Ok(())),
    ("ALooper_addFd", |c| { c.x[0] = 1; Ok(()) }), ("ALooper_removeFd", |c| { c.x[0] = 1; Ok(()) }),
    ("ALooper_pollOnce", |c| { c.x[0] = (-3i32) as u32 as u64; Ok(()) }), ("ALooper_pollAll", |c| { c.x[0] = (-3i32) as u32 as u64; Ok(()) }),
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn windows_paths_look_like_unix_ones() {
        assert_eq!(
            unix_path(r"C:\Users\u\db\x.db").as_deref(),
            Some("/C:/Users/u/db/x.db")
        );
        assert_eq!(unix_path("D:/a").as_deref(), Some("/D:/a"));
        for other in ["/data/x", "C:", "hello", "1:\\x", ""] {
            assert_eq!(unix_path(other), None, "{other}");
        }
        assert_eq!(
            native_text(r"file://C:\Users\u\x.db").as_deref(),
            Some("file:///C:/Users/u/x.db")
        );
        for other in ["file:///data/x", "file://", "content://C:/x"] {
            assert_eq!(native_text(other), None, "{other}");
        }
    }

    #[test]
    fn mangling() {
        assert_eq!(
            mangle("a/b_c/D$E", "f", "(I[Ljava/lang/String;)V", true),
            "Java_a_b_1c_D_00024E_f__I_3Ljava_lang_String_2"
        );
    }
    #[test]
    fn signatures() {
        assert_eq!(params("(I[[JLjava/lang/Object;D)V"), b"ILLD");
    }
}

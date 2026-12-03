//! JNI for 32-bit guests.
//!
//! References and member ids of the JVM are 64-bit values, so 32-bit code holds handles
//! instead: local handles live in a per-thread table released when the native method
//! returns, global and weak ones in a process table, and member ids are interned. A call is
//! translated into the 64-bit form and served by [`crate::jni::call`], which keeps one
//! behaviour for both kinds of guests; strings and arrays the JVM hands out are copied below
//! 4 GiB. Variable arguments become `jvalue` arrays using the signatures of the method ids.

use super::cpu::{Cpu32, R};
use super::libc::{a, a64, ret, ret64, JNI_AT};
use super::mem;
use crate::cpu::Trap;
use crate::fmt::Va;
use crate::jni as j;
use crate::rt::{read, write};
use std::cell::RefCell;
use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};

const LOCAL: u32 = 0x1000_0000;
const GLOBAL: u32 = 0x2000_0000;
const IDS: u32 = 0x3000_0000;
/// Hook numbers of the invocation interface, after the environment's.
const VM_AT: u32 = 0x300;

#[derive(Default)]
struct Locals {
    refs: Vec<u64>,
    free: Vec<u32>,
    frames: Vec<usize>,
}
thread_local! {
    static LOCALS: RefCell<Locals> = RefCell::default();
}
#[derive(Default)]
struct Globals {
    refs: Vec<u64>,
    free: Vec<u32>,
}
fn globals() -> std::sync::MutexGuard<'static, Globals> {
    static G: OnceLock<Mutex<Globals>> = OnceLock::new();
    G.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
#[derive(Default)]
struct Ids {
    by_host: HashMap<u64, u32>,
    list: Vec<u64>,
}
fn ids() -> std::sync::MutexGuard<'static, Ids> {
    static I: OnceLock<Mutex<Ids>> = OnceLock::new();
    I.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
/// Copies of strings and arrays given to the guest: element kind and length.
fn copies() -> std::sync::MutexGuard<'static, HashMap<u32, (usize, u32)>> {
    static C: OnceLock<Mutex<HashMap<u32, (usize, u32)>>> = OnceLock::new();
    C.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}

/// A local handle for a host reference.
fn local(o: u64) -> u32 {
    if o == 0 {
        return 0;
    }
    LOCALS.with_borrow_mut(|l| match l.free.pop() {
        Some(i) => {
            l.refs[i as usize] = o;
            LOCAL + 4 * i
        }
        None => {
            l.refs.push(o);
            LOCAL + 4 * (l.refs.len() as u32 - 1)
        }
    })
}
fn global(o: u64) -> u32 {
    if o == 0 {
        return 0;
    }
    let mut g = globals();
    match g.free.pop() {
        Some(i) => {
            g.refs[i as usize] = o;
            GLOBAL + 4 * i
        }
        None => {
            g.refs.push(o);
            GLOBAL + 4 * (g.refs.len() as u32 - 1)
        }
    }
}
/// The host reference of a handle.
fn host(h: u32) -> u64 {
    match h {
        LOCAL..GLOBAL => {
            LOCALS.with_borrow(|l| l.refs.get(((h - LOCAL) / 4) as usize).copied().unwrap_or(0))
        }
        GLOBAL..IDS => globals()
            .refs
            .get(((h - GLOBAL) / 4) as usize)
            .copied()
            .unwrap_or(0),
        _ => 0,
    }
}
fn id(v: u64) -> u32 {
    if v == 0 {
        return 0;
    }
    let mut t = ids();
    if let Some(i) = t.by_host.get(&v) {
        return *i;
    }
    t.list.push(v);
    let i = IDS + 4 * (t.list.len() as u32 - 1);
    t.by_host.insert(v, i);
    i
}
fn host_id(i: u32) -> u64 {
    if i < IDS {
        return 0;
    }
    ids()
        .list
        .get(((i - IDS) / 4) as usize)
        .copied()
        .unwrap_or(0)
}
fn drop_local(h: u32) {
    if (LOCAL..GLOBAL).contains(&h) {
        LOCALS.with_borrow_mut(|l| {
            let i = ((h - LOCAL) / 4) as usize;
            if i < l.refs.len() && l.refs[i] != 0 {
                l.refs[i] = 0;
                l.free.push(i as u32);
            }
        });
    }
}
fn drop_global(h: u32) {
    if (GLOBAL..IDS).contains(&h) {
        let mut g = globals();
        let i = ((h - GLOBAL) / 4) as usize;
        if i < g.refs.len() && g.refs[i] != 0 {
            g.refs[i] = 0;
            g.free.push(i as u32);
        }
    }
}
fn push_frame() {
    LOCALS.with_borrow_mut(|l| {
        let n = l.refs.len();
        l.frames.push(n);
    });
}
fn pop_frame() {
    LOCALS.with_borrow_mut(|l| {
        if let Some(n) = l.frames.pop() {
            l.refs.truncate(n);
            l.free.retain(|i| (*i as usize) < n);
        }
    });
}

/// A table of hook addresses behind a pointer, as JNIEnv and JavaVM are.
fn table(n: u32, at: u32, null: u32) -> u32 {
    let p = mem::malloc(n * 4 + 16, 16, true);
    write(p as u64, &(p + 16).to_le_bytes());
    for i in null..n {
        write(
            (p + 16 + 4 * i) as u64,
            &super::hook(JNI_AT + at + i).to_le_bytes(),
        );
    }
    p
}
/// The guest's JNIEnv.
pub fn env32() -> u32 {
    static E: OnceLock<u32> = OnceLock::new();
    *E.get_or_init(|| table(j::FUNCTIONS as u32, 0, 4))
}
/// The guest's JavaVM.
pub fn vm32() -> u32 {
    static V: OnceLock<u32> = OnceLock::new();
    *V.get_or_init(|| table(8, VM_AT, 3))
}

/// Runs a JNI function of the 64-bit layer with host arguments: integer result and v0.
fn call64(i: usize, x: &[u64], v0: u64) -> R<(u64, u64)> {
    let mut c = crate::cpu::Cpu::default();
    c.x[1..1 + x.len()].copy_from_slice(x);
    c.v[0] = v0 as u128;
    crate::jni::call(&mut c, i)?;
    Ok((c.x[0], c.v[0] as u64))
}
fn host_call(i: usize, x: &[u64]) -> R<u64> {
    call64(i, x, 0).map(|r| r.0)
}

/// Words of the arguments after the JNIEnv, under AAPCS.
struct Cur<'a> {
    c: &'a Cpu32,
    n: u32,
}
impl Cur<'_> {
    fn w(&mut self) -> u32 {
        let v = a(self.c, self.n);
        self.n += 1;
        v
    }
    fn d(&mut self) -> u64 {
        self.n = (self.n + 1) & !1;
        let v = a64(self.c, self.n);
        self.n += 2;
        v
    }
}

/// Type characters of Call<T>Method and Get/Set<T>Field families, in table order.
const CALL_TYPES: &[u8] = b"LZBCSIJFDV";
const PRIMS: &[u8] = b"ZBCSIJFD";
fn elem_size(t: u8) -> u32 {
    match t {
        b'Z' | b'B' => 1,
        b'C' | b'S' => 2,
        b'J' | b'D' => 8,
        _ => 4,
    }
}

/// Argument kinds and result kind of JNI function `i`. Arguments: `o` reference, `m` method id,
/// `f` field id, `p` pointer, `i` int, `j` long, `F` float, `D` double. Results as arguments,
/// plus `G` global and `W` weak reference, `v` nothing, `b`/`s` signed byte/short.
fn kinds(i: usize) -> Option<(&'static str, u8)> {
    let k = |t: u8| match t {
        b'L' => b'o',
        b'Z' | b'C' | b'I' => b'i',
        b'B' => b'b',
        b'S' => b's',
        b'J' => b'j',
        b'F' => b'F',
        b'D' => b'D',
        _ => b'v',
    };
    Some(match i {
        4 => ("", b'i'),
        6 => ("p", b'o'),
        7 => ("o", b'm'),
        8 => ("o", b'f'),
        9 => ("omi", b'o'),
        10 => ("o", b'o'),
        11 => ("oo", b'i'),
        12 => ("ofi", b'o'),
        13 => ("o", b'i'),
        14 => ("op", b'i'),
        15 => ("", b'o'),
        16 | 17 => ("", b'v'),
        18 => ("p", b'v'),
        19 => ("i", b'i'),
        21 => ("o", b'G'),
        22 => ("o", b'v'),
        23 => ("o", b'v'),
        24 => ("oo", b'i'),
        25 => ("o", b'o'),
        26 => ("i", b'i'),
        27 => ("o", b'o'),
        30 => ("omp", b'o'),
        31 => ("o", b'o'),
        32 => ("oo", b'i'),
        33 | 113 => ("opp", b'm'),
        94 | 144 => ("opp", b'f'),
        95..=103 => ("of", k(CALL_TYPES[i - 95])),
        104..=112 => match CALL_TYPES[i - 104] {
            b'L' => ("ofo", b'v'),
            b'J' => ("ofj", b'v'),
            b'F' => ("ofF", b'v'),
            b'D' => ("ofD", b'v'),
            _ => ("ofi", b'v'),
        },
        145..=153 => ("of", k(CALL_TYPES[i - 145])),
        154..=162 => match CALL_TYPES[i - 154] {
            b'L' => ("ofo", b'v'),
            b'J' => ("ofj", b'v'),
            b'F' => ("ofF", b'v'),
            b'D' => ("ofD", b'v'),
            _ => ("ofi", b'v'),
        },
        163 => ("pi", b'o'),
        164 | 168 | 171 => ("o", b'i'),
        167 => ("p", b'o'),
        172 => ("ioo", b'o'),
        173 => ("oi", b'o'),
        174 => ("oio", b'v'),
        175..=182 => ("i", b'o'),
        199..=214 => ("oiip", b'v'),
        216..=218 => ("o", b'i'),
        220 | 221 => ("oiip", b'v'),
        226 => ("o", b'W'),
        227 => ("o", b'v'),
        228 => ("", b'i'),
        229 => ("pj", b'o'),
        231 => ("o", b'j'),
        232 => ("o", b'i'),
        _ => return None,
    })
}

/// Executes JNI function `i` (or invocation function `i - VM_AT`) for the guest.
pub(crate) fn call(c: &mut Cpu32, i: u32) -> R {
    if i >= VM_AT {
        return vm_call(c, i - VM_AT);
    }
    let i = i as usize;
    match i {
        5 => return Err(Trap::Missing("JNI DefineClass".into())),
        19 => {
            let r = host_call(19, &[a(c, 1) as i32 as i64 as u64])?;
            if r as i32 == 0 {
                push_frame();
            }
            return ret(c, r as u32);
        }
        20 => {
            let keep = host(a(c, 1));
            let r = host_call(20, &[keep])?;
            pop_frame();
            return ret(c, local(r));
        }
        22 => {
            host_call(22, &[host(a(c, 1))])?;
            drop_global(a(c, 1));
            return Ok(());
        }
        227 => {
            host_call(227, &[host(a(c, 1))])?;
            drop_global(a(c, 1));
            return Ok(());
        }
        23 => {
            let h = a(c, 1);
            if (LOCAL..GLOBAL).contains(&h) {
                host_call(23, &[host(h)])?;
                drop_local(h);
            }
            return Ok(());
        }
        28 | 29 => {
            let (cls, mid) = (a(c, 1), a(c, 2));
            let mut va = if i == 28 {
                Va::regs32([c.r[0], c.r[1], c.r[2], c.r[3]], c.r[13] as u64, 12)
            } else {
                Va::list32(a(c, 3) as u64)
            };
            let args = jvalues(host_id(mid), &mut va)?;
            let (k, m) = crate::jni::file_ctor(host(cls), host_id(mid))
                .unwrap_or((host(cls), host_id(mid)));
            let r = host_call(30, &[k, m, args.as_ptr() as u64])?;
            return ret(c, local(r));
        }
        30 => {
            let (cls, mid) = (a(c, 1), a(c, 2));
            let args = from_array(host_id(mid), a(c, 3))?;
            let (k, m) = crate::jni::file_ctor(host(cls), host_id(mid))
                .unwrap_or((host(cls), host_id(mid)));
            let r = host_call(30, &[k, m, args.as_ptr() as u64])?;
            return ret(c, local(r));
        }
        34..=93 | 114..=143 => return method_call(c, i),
        165 | 169 | 224 => return string_chars(c, i),
        166 | 170 | 225 => {
            let (s, p) = (a(c, 1), a(c, 2));
            if copies().remove(&p).is_some() {
                mem::free(p);
            } else {
                host_call(i, &[host(s), p as u64])?;
            }
            return Ok(());
        }
        183..=190 => return array_elements(c, PRIMS[i - 183], i),
        191..=198 => return release_elements(c, i, i - 191 + 207),
        222 => {
            let arr = a(c, 1);
            let cls = host_call(31, &[host(arr)])?;
            let name = j::class_name(cls)?;
            let _ = host_call(23, &[cls]);
            let t = name.as_bytes().get(1).copied().unwrap_or(b'B');
            let k = PRIMS.iter().position(|x| *x == t).unwrap_or(1);
            return array_elements(c, t, 183 + k);
        }
        223 => {
            let p = a(c, 2);
            let Some((k, _)) = copies().get(&p).copied() else {
                return Ok(());
            };
            return release_elements(c, 191 + k, 207 + k);
        }
        215 => {
            let (cls, list, n) = (host(a(c, 1)), a(c, 2), a(c, 3));
            let name = j::class_name(cls)?;
            let mut m = j::natives().lock().unwrap_or_else(|e| e.into_inner());
            for k in 0..n {
                let p = (list + k * 12) as u64;
                let key = format!(
                    "{name}.{}{}",
                    crate::rt::cstr(read::<u32>(p) as u64),
                    crate::rt::cstr(read::<u32>(p + 4) as u64)
                );
                m.insert(key, read::<u32>(p + 8) as u64);
            }
            return ret(c, 0);
        }
        219 => {
            write(a(c, 1) as u64, &vm32().to_le_bytes());
            return ret(c, 0);
        }
        230 => {
            let r = host_call(230, &[host(a(c, 1))])?;
            if r >> 32 != 0 {
                return Err(Trap::Missing(format!(
                    "GetDirectBufferAddress of a buffer at {r:#x}, which 32-bit code cannot reach"
                )));
            }
            return ret(c, r as u32);
        }
        _ => {}
    }
    let Some((args, out)) = kinds(i) else {
        return Err(Trap::Missing(format!("JNI function {i}")));
    };
    let mut cur = Cur { c, n: 1 };
    let mut x = vec![];
    let mut v0 = 0u64;
    for t in args.bytes() {
        match t {
            b'o' => x.push(host(cur.w())),
            b'm' | b'f' => x.push(host_id(cur.w())),
            b'i' => x.push(cur.w() as i32 as i64 as u64),
            b'j' => x.push(cur.d()),
            b'F' => v0 = cur.w() as u64,
            b'D' => v0 = cur.d(),
            _ => x.push(cur.w() as u64),
        }
    }
    let (r, v) = call64(i, &x, v0)?;
    result(c, out, r, v)
}

fn result(c: &mut Cpu32, out: u8, r: u64, v: u64) -> R {
    match out {
        b'o' => ret(c, local(r)),
        b'G' | b'W' => ret(c, global(r)),
        b'm' | b'f' => ret(c, id(r)),
        b'b' => ret(c, r as i8 as i32 as u32),
        b's' => ret(c, r as i16 as i32 as u32),
        b'j' => ret64(c, r),
        b'F' => ret(c, v as u32),
        b'D' => ret64(c, v),
        b'v' => Ok(()),
        _ => ret(c, r as u32),
    }
}

/// The `jvalue` array of a call from variable arguments.
fn jvalues(mid: u64, va: &mut Va) -> R<Vec<u64>> {
    let sig = j::sigs()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(&mid)
        .cloned()
        .ok_or_else(|| Trap::Missing("Call<Type>Method with a reflected method id".into()))?;
    Ok(j::params(&sig)
        .into_iter()
        .map(|t| match t {
            b'L' => host(va.int() as u32),
            b'J' => va.sized(8),
            b'D' => va.f64().to_bits(),
            b'F' => (va.f64() as f32).to_bits() as u64,
            _ => va.int() as i32 as i64 as u64,
        })
        .collect())
}
/// The host `jvalue` array of a guest one, whose references are handles.
fn from_array(mid: u64, p: u32) -> R<Vec<u64>> {
    let sig = j::sigs()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(&mid)
        .cloned();
    let Some(sig) = sig else {
        return Err(Trap::Missing(
            "Call<Type>MethodA with a reflected method id".into(),
        ));
    };
    Ok(j::params(&sig)
        .into_iter()
        .enumerate()
        .map(|(k, t)| {
            let at = p as u64 + 8 * k as u64;
            if t == b'L' {
                host(read::<u32>(at))
            } else {
                read::<u64>(at)
            }
        })
        .collect())
}

fn method_call(c: &mut Cpu32, i: usize) -> R {
    let (base, nonvirt) = match i {
        34..=63 => (34, false),
        64..=93 => (64, true),
        _ => (114, false),
    };
    let (kind, form) = ((i - base) / 3, (i - base) % 3);
    let obj = host(a(c, 1));
    let (cls, mid, fixed) = if nonvirt {
        (host(a(c, 2)), host_id(a(c, 3)), 4)
    } else {
        (0, host_id(a(c, 2)), 3)
    };
    let args = match form {
        0 => jvalues(
            mid,
            &mut Va::regs32(
                [c.r[0], c.r[1], c.r[2], c.r[3]],
                c.r[13] as u64,
                4 * fixed as u64,
            ),
        )?,
        1 => jvalues(mid, &mut Va::list32(a(c, fixed) as u64))?,
        _ => from_array(mid, a(c, fixed))?,
    };
    let x = if nonvirt {
        vec![obj, cls, mid, args.as_ptr() as u64]
    } else {
        vec![obj, mid, args.as_ptr() as u64]
    };
    let (r, v) = call64(base + kind * 3 + 2, &x, 0)?;
    let out = match CALL_TYPES[kind] {
        b'L' => b'o',
        b'B' => b'b',
        b'S' => b's',
        b'J' => b'j',
        b'F' => b'F',
        b'D' => b'D',
        b'V' => b'v',
        _ => b'i',
    };
    result(c, out, r, v)
}

/// GetStringChars, GetStringUTFChars, GetStringCritical: a copy below 4 GiB.
fn string_chars(c: &mut Cpu32, i: usize) -> R {
    let (s, is_copy) = (host(a(c, 1)), a(c, 2));
    let p = host_call(i, &[s, 0])?;
    if p >> 32 == 0 {
        // Droine's own copy (see crate::jni path_view), already reachable.
        if is_copy != 0 && p != 0 {
            write(is_copy as u64, &[1]);
        }
        return ret(c, p as u32);
    }
    let bytes = if i == 169 {
        let mut b = crate::rt::cbytes(p);
        b.push(0);
        b
    } else {
        let n = host_call(164, &[s])? as usize;
        let mut b = crate::rt::bytes(p, n * 2);
        b.extend([0, 0]);
        b
    };
    host_call(i + 1, &[s, p])?;
    let q = mem::malloc(bytes.len() as u32, 8, false);
    write(q as u64, &bytes);
    copies().insert(q, (usize::MAX, bytes.len() as u32));
    if is_copy != 0 {
        write(is_copy as u64, &[1]);
    }
    ret(c, q)
}

/// Get<Type>ArrayElements: a copy, written back on release.
fn array_elements(c: &mut Cpu32, t: u8, get: usize) -> R {
    let (arr, is_copy) = (host(a(c, 1)), a(c, 2));
    let n = host_call(171, &[arr])? as u32;
    let size = elem_size(t);
    let q = mem::malloc((n * size).max(1), 8, false);
    if n > 0 {
        let p = host_call(get, &[arr, 0])?;
        if p == 0 {
            mem::free(q);
            return ret(c, 0);
        }
        write(q as u64, &crate::rt::bytes(p, (n * size) as usize));
        // Release without copying back: JNI_ABORT.
        host_call(get + 8, &[arr, p, 2])?;
    }
    let k = PRIMS.iter().position(|x| *x == t).unwrap_or(0);
    copies().insert(q, (k, n));
    if is_copy != 0 {
        write(is_copy as u64, &[1]);
    }
    ret(c, q)
}
/// Release<Type>ArrayElements: mode 0 copies back and frees, 1 copies back, 2 frees.
fn release_elements(c: &mut Cpu32, _release: usize, set_region: usize) -> R {
    let (arr, p, mode) = (host(a(c, 1)), a(c, 2), a(c, 3));
    let Some((_, n)) = copies().get(&p).copied() else {
        return Ok(());
    };
    if mode != 2 && n > 0 {
        host_call(set_region, &[arr, 0, n as u64, p as u64])?;
    }
    if mode != 1 {
        copies().remove(&p);
        mem::free(p);
    }
    Ok(())
}

/// JNIInvokeInterface: 3 DestroyJavaVM, 4 Attach, 5 Detach, 6 GetEnv, 7 AttachAsDaemon.
fn vm_call(c: &mut Cpu32, i: u32) -> R {
    let out = a(c, 1);
    match i {
        4 | 7 => {
            if !j::attach() {
                return ret(c, u32::MAX);
            }
            write(out as u64, &env32().to_le_bytes());
            ret(c, 0)
        }
        5 => {
            j::detach();
            ret(c, 0)
        }
        6 => {
            if j::attached() {
                write(out as u64, &env32().to_le_bytes());
                ret(c, 0)
            } else {
                write(out as u64, &0u32.to_le_bytes());
                ret(c, (-2i32) as u32)
            }
        }
        _ => Err(Trap::Missing("JavaVM.DestroyJavaVM".into())),
    }
}

/// Calls `JNI_OnLoad` of a module if present.
pub fn on_load(m: &crate::elf::Module) -> R {
    if let Some(f) = m.syms.get("JNI_OnLoad") {
        push_frame();
        let r = super::cpu().call(*f as u32, &[vm32(), 0]);
        pop_frame();
        r?;
    }
    Ok(())
}

/// Calls a 32-bit native method; as [`crate::jni::invoke`].
pub fn invoke(f: u32, sig: &str, this: u64, prims: &[i64], refs: &[u64]) -> R<u64> {
    push_frame();
    let r = invoke_in_frame(f, sig, this, prims, refs);
    pop_frame();
    r
}
fn invoke_in_frame(f: u32, sig: &str, this: u64, prims: &[i64], refs: &[u64]) -> R<u64> {
    let mut words: Vec<u32> = vec![env32(), local(this)];
    let (mut p, mut r) = (0, 0);
    for t in j::params(sig) {
        if t == b'L' {
            r += 1;
            words.push(local(refs.get(r - 1).copied().unwrap_or(0)));
            continue;
        }
        p += 1;
        let v = prims.get(p - 1).copied().unwrap_or(0) as u64;
        if matches!(t, b'J' | b'D') {
            if words.len() % 2 == 1 {
                words.push(0);
            }
            words.push(v as u32);
            words.push((v >> 32) as u32);
        } else {
            words.push(v as u32);
        }
    }
    let mut c = super::cpu();
    let v = c.call64(f, &words)?;
    let ret = sig.rsplit(')').next().unwrap_or("V").as_bytes()[0];
    Ok(match ret {
        b'L' | b'[' => host(v as u32),
        b'F' => v as u32 as u64,
        b'D' | b'J' => v,
        b'Z' => (v as u8 != 0) as u64,
        b'B' => v as u8 as i8 as i64 as u64,
        b'S' => v as u16 as i16 as i64 as u64,
        b'C' => v as u16 as u64,
        b'I' => v as u32 as i32 as i64 as u64,
        _ => 0,
    })
}

//! Host implementations of the bionic, libm, libdl and liblog functions apps import.
//!
//! A hook reads its arguments from guest registers and writes its result back; the interpreter
//! makes the ARM calling convention explicit, so no machine-code thunks are needed.

use crate::cpu::{Cpu, Trap, HOOK_BASE};
use crate::fmt::{parse_float, parse_int, printf, scanf, Va};
use crate::{elf, events, extra, files, jni, net, opensl, rt};
use rt::{bytes, cbytes, cstr, errno, read, strlen, write};
use std::collections::HashMap;
use std::sync::atomic::Ordering::SeqCst;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

type R = Result<(), Trap>;
/// A host function callable by guest code.
pub type Hook = fn(&mut Cpu) -> R;
/// Name and implementation.
pub type Entry = (&'static str, Hook);

const EINVAL: i32 = 22;
const EAGAIN: i32 = 11;
const EBUSY: i32 = 16;
const ETIMEDOUT: i32 = 110;
const ENOSYS: i32 = 38;

struct Table {
    list: Vec<Entry>,
    by_name: HashMap<&'static str, usize>,
}
fn table() -> &'static Table {
    static T: OnceLock<Table> = OnceLock::new();
    T.get_or_init(|| {
        let mut list = vec![];
        list.extend_from_slice(CORE);
        list.extend_from_slice(MATH);
        list.extend_from_slice(THREADS);
        list.extend_from_slice(files::TABLE);
        list.extend_from_slice(extra::TABLE);
        list.extend_from_slice(events::TABLE);
        list.extend_from_slice(net::TABLE);
        list.extend_from_slice(jni::EXTRA);
        list.extend_from_slice(crate::window::ENTRIES);
        list.extend_from_slice(opensl::TABLE);
        list.extend(crate::gl::entries());
        let by_name = list.iter().enumerate().map(|(i, e)| (e.0, i)).collect();
        Table { list, by_name }
    })
}
/// Index space: named hooks, then JNI functions at `JNI_AT`, then dynamically named forwarders
/// (Vulkan and GL functions resolved by name at run time) at `FORWARD_AT`, then missing symbols.
const JNI_AT: usize = 0x1_0000;
const FORWARD_AT: usize = 0x2_0000;
const MISS_AT: usize = 0x3_0000;

fn missing_list() -> &'static Mutex<Vec<String>> {
    static M: OnceLock<Mutex<Vec<String>>> = OnceLock::new();
    M.get_or_init(Default::default)
}
fn forward_list() -> &'static Mutex<Vec<String>> {
    static F: OnceLock<Mutex<Vec<String>>> = OnceLock::new();
    F.get_or_init(Default::default)
}
/// A hook that forwards the named function to the host graphics driver when called. Used for
/// Vulkan entry points and GL functions an app resolves by name; interns the name.
pub fn forward_symbol(n: &str) -> u64 {
    let mut l = forward_list().lock().unwrap_or_else(|e| e.into_inner());
    let i = l.iter().position(|x| x == n).unwrap_or_else(|| {
        l.push(n.into());
        l.len() - 1
    });
    addr(FORWARD_AT + i)
}
fn addr(i: usize) -> u64 {
    HOOK_BASE + i as u64 * 16
}
/// Address that traps when called, naming the symbol.
pub fn missing_symbol(n: &str) -> u64 {
    let mut l = missing_list().lock().unwrap_or_else(|e| e.into_inner());
    let i = l.iter().position(|x| x == n).unwrap_or_else(|| {
        l.push(n.into());
        l.len() - 1
    });
    addr(MISS_AT + i)
}
/// Address of JNI function `i`.
pub fn jni_symbol(i: usize) -> u64 {
    addr(JNI_AT + i)
}
/// Address of a function or data symbol provided by the host. Functions have real code there
/// that loads the hook address into x16 with four moves and branches to it, so that code that
/// reads or patches the start of a library function (inline hooks, as crash reporters install)
/// finds plain instructions it can copy elsewhere.
pub fn symbol(n: &str) -> Option<u64> {
    if let Some(i) = table().by_name.get(n) {
        return Some(stubs() + *i as u64 * STUB);
    }
    data().get(n).copied()
}
/// The hook address behind a host function stub at `pc`, for calls into a stub whose start
/// was patched with something that is not code (a crash reporter's inline hook that cannot
/// reach its target from where Droine keeps stubs): the call then goes to the function itself.
pub fn stub_hook(pc: u64) -> Option<u64> {
    let (base, n) = (stubs(), table().list.len() as u64);
    (pc >= base && pc < base + n * STUB && (pc - base).is_multiple_of(STUB))
        .then(|| addr(((pc - base) / STUB) as usize))
}
/// The hook address itself, for callers with a convention that keeps x16 (TLS descriptors).
pub fn raw_symbol(n: &str) -> Option<u64> {
    table().by_name.get(n).map(|i| addr(*i))
}
/// Where bionic's libc is on Android. The host function stubs are the code of a shared object
/// that stands for it in /proc/self/maps, dladdr and when the file is read: protection
/// libraries find libc there and compare its exports with the code in memory.
pub const LIBC_PATH: &str = "/apex/com.android.runtime/lib64/bionic/libc.so";
/// Start and end of the libc image in memory.
pub fn stub_pages() -> (u64, u64) {
    let (at, len) = libc_image();
    (at, at + len)
}
/// The libc image as the file at [`LIBC_PATH`] holds it.
pub fn libc_file() -> Vec<u8> {
    let (at, len) = libc_image();
    rt::bytes(at, len as usize)
}
const STUB: u64 = 32;
/// Offset of the stubs in the libc image.
const TEXT: u64 = 0x10000;
fn stubs() -> u64 {
    libc_image().0 + TEXT
}
/// Builds the libc image: an ELF header, program and section headers, a dynamic section with
/// the symbols and their hash table, and at [`TEXT`] the stubs, which load the hook address
/// into x16 with four moves and branch to it.
fn libc_image() -> (u64, u64) {
    static S: OnceLock<(u64, u64)> = OnceLock::new();
    *S.get_or_init(|| {
        let list = &table().list;
        let n = list.len() as u64;
        // Dynamic symbols (the first is null) and their names; the soname comes first.
        let mut strs = b"\0libc.so\0".to_vec();
        let mut syms = vec![0u8; 24];
        for (i, e) in list.iter().enumerate() {
            let name = strs.len() as u32;
            strs.extend_from_slice(e.0.as_bytes());
            strs.push(0);
            syms.extend_from_slice(&name.to_le_bytes());
            syms.extend_from_slice(&[0x12, 0, 4, 0]); // global function in section 4 (.text)
            syms.extend_from_slice(&(TEXT + i as u64 * STUB).to_le_bytes());
            syms.extend_from_slice(&STUB.to_le_bytes());
        }
        // SysV hash table.
        let buckets = (n / 2).max(1) as u32;
        let mut bucket = vec![0u32; buckets as usize];
        let mut chain = vec![0u32; n as usize + 1];
        for (i, e) in list.iter().enumerate() {
            let h = e.0.bytes().fold(0u32, |h, b| {
                let h = (h << 4).wrapping_add(b as u32);
                (h ^ (h & 0xf000_0000) >> 24) & 0x0fff_ffff
            });
            let b = (h % buckets) as usize;
            chain[i + 1] = bucket[b];
            bucket[b] = i as u32 + 1;
        }
        let mut hash = Vec::new();
        for v in [buckets, n as u32 + 1].iter().chain(&bucket).chain(&chain) {
            hash.extend_from_slice(&v.to_le_bytes());
        }
        let shstr = b"\0.hash\0.dynsym\0.dynstr\0.text\0.dynamic\0.shstrtab\0";
        let align = |x: u64| (x + 7) & !7;
        let o_hash = 0x40 + 2 * 56;
        let o_sym = align(o_hash + hash.len() as u64);
        let o_str = o_sym + syms.len() as u64;
        let o_dyn = align(o_str + strs.len() as u64);
        let dynamic: [(u64, u64); 7] = [
            (4, o_hash),
            (5, o_str),
            (6, o_sym),
            (10, strs.len() as u64),
            (11, 24),
            (14, 1),
            (0, 0),
        ];
        let o_shstr = o_dyn + dynamic.len() as u64 * 16;
        let o_sh = align(o_shstr + shstr.len() as u64);
        assert!(o_sh + 7 * 64 <= TEXT, "libc image headers overflow");
        let size = TEXT + n * STUB;
        let total = (size + 4095) & !4095;
        let mem: &'static mut [u64] =
            Box::leak(vec![0u64; (total / 8 + 512) as usize].into_boxed_slice());
        let base = (mem.as_ptr() as u64 + 4095) & !4095;
        let put = |o: u64, b: &[u8]| write(base + o, b);
        let le = |v: &[u64], w: usize| -> Vec<u8> {
            v.iter()
                .flat_map(|x| x.to_le_bytes()[..w].to_vec())
                .collect()
        };
        // ELF header: 64-bit, little-endian, shared object for AArch64.
        put(0, b"\x7fELF\x02\x01\x01\0\0\0\0\0\0\0\0\0");
        put(16, &le(&[3, 183], 2));
        put(20, &le(&[1], 4));
        put(24, &le(&[0, 0x40, o_sh], 8));
        put(48, &le(&[0], 4));
        put(52, &le(&[64, 56, 2, 64, 7, 6], 2));
        // Program headers: one read and execute segment over the image, and the dynamic one.
        put(0x40, &le(&[1, 5], 4));
        put(0x48, &le(&[0, 0, 0, size, size, 0x1000], 8));
        put(0x78, &le(&[2, 4], 4));
        let dyn_len = dynamic.len() as u64 * 16;
        put(0x80, &le(&[o_dyn, o_dyn, o_dyn, dyn_len, dyn_len, 8], 8));
        put(o_hash, &hash);
        put(o_sym, &syms);
        put(o_str, &strs);
        for (i, (t, v)) in dynamic.iter().enumerate() {
            put(o_dyn + i as u64 * 16, &le(&[*t, *v], 8));
        }
        put(o_shstr, shstr);
        // Section headers (the first, null, is left zero). Fields: name offset in .shstrtab,
        // type, flags, file offset, size, link, info, alignment, entry size. Sections with the
        // ALLOC flag (2) also carry that offset as their load address.
        let mut sh = o_sh + 64;
        let mut section = |name: u64,
                           ty: u64,
                           flags: u64,
                           at: u64,
                           len: u64,
                           link: u64,
                           info: u64,
                           al: u64,
                           ent: u64| {
            let addr = if flags & 2 != 0 { at } else { 0 };
            put(sh, &le(&[name, ty], 4));
            put(sh + 8, &le(&[flags, addr, at, len], 8));
            put(sh + 40, &le(&[link, info], 4));
            put(sh + 48, &le(&[al, ent], 8));
            sh += 64;
        };
        section(1, 5, 2, o_hash, hash.len() as u64, 2, 0, 8, 4); // .hash
        section(7, 11, 2, o_sym, syms.len() as u64, 3, 1, 8, 24); // .dynsym
        section(15, 3, 2, o_str, strs.len() as u64, 0, 0, 1, 0); // .dynstr
        section(23, 1, 6, TEXT, n * STUB, 0, 0, 32, 0); // .text
        section(29, 6, 3, o_dyn, dyn_len, 3, 0, 8, 16); // .dynamic
        section(38, 3, 0, o_shstr, shstr.len() as u64, 0, 0, 1, 0); // .shstrtab
        let stubs = base + TEXT;
        for i in 0..n {
            let (p, h) = (stubs + i * STUB, addr(i as usize));
            let part = |k: u64| (h >> (16 * k) & 0xffff) as u32;
            let code = [
                0xd280_0010 | part(0) << 5, // movz x16, #h[15:0]
                0xf2a0_0010 | part(1) << 5, // movk x16, #h[31:16], lsl 16
                0xf2c0_0010 | part(2) << 5, // movk x16, #h[47:32], lsl 32
                0xf2e0_0010 | part(3) << 5, // movk x16, #h[63:48], lsl 48
                0xd61f_0200,                // br x16
                0xd420_0000,                // brk #0
                0xd420_0000,
                0xd420_0000,
            ];
            for (k, w) in code.iter().enumerate() {
                write(p + 4 * k as u64, &w.to_le_bytes());
            }
        }
        (base, size)
    })
}
/// True if the host provides a symbol.
pub fn provides(n: &str) -> bool {
    table().by_name.contains_key(n)
        || DATA.iter().any(|d| d.0 == n)
        || opensl::IDS.iter().any(|d| d.0 == n)
}

const DATA: &[(&str, usize)] = &[
    ("environ", 16),
    ("stdin", 8),
    ("stdout", 8),
    ("stderr", 8),
    ("__sF", 1024),
    ("__stack_chk_guard", 8),
    ("timezone", 8),
    ("daylight", 8),
    ("tzname", 16),
    ("in6addr_any", 16),
    ("in6addr_loopback", 16),
    ("__progname", 8),
    ("optind", 8),
    ("optarg", 8),
    ("_ctype_", 8 + 257),
];
fn data() -> &'static HashMap<&'static str, u64> {
    static D: OnceLock<HashMap<&'static str, u64>> = OnceLock::new();
    D.get_or_init(|| {
        let mut m: HashMap<_, _> = DATA
            .iter()
            .map(|(n, s)| (*n, rt::map(*s + 16, 16)))
            .collect();
        for (n, i) in opensl::IDS {
            let p = rt::map(16, 16);
            write(p, &opensl::id_block(*i).to_le_bytes());
            m.insert(*n, p);
        }
        let ptr = |n: &str, v: u64| write(m[n], &v.to_le_bytes());
        // A FILE is identified by its address; the first three are the standard streams.
        for (i, n) in ["stdin", "stdout", "stderr"].iter().enumerate() {
            ptr(n, files::std_stream(i as i32));
        }
        // A pointer to classes of EOF and the 256 characters.
        ptr("_ctype_", m["_ctype_"] + 8);
        for b in 0..=255u8 {
            let (x, hex) = (b, b.is_ascii_hexdigit() && !b.is_ascii_digit());
            let v = (x.is_ascii_uppercase() as u8)
                | (x.is_ascii_lowercase() as u8) << 1
                | (x.is_ascii_digit() as u8) << 2
                | (matches!(x, 9..=13 | b' ') as u8) << 3
                | (x.is_ascii_punctuation() as u8) << 4
                | (x.is_ascii_control() as u8) << 5
                | (hex as u8) << 6
                | ((x == b' ') as u8) << 7;
            write(m["_ctype_"] + 9 + x as u64, &[v]);
        }
        ptr("environ", m["environ"] + 8);
        ptr("__progname", leak("droine"));
        ptr("tzname", leak("UTC"));
        write(m["tzname"] + 8, &leak("UTC").to_le_bytes());
        ptr("__stack_chk_guard", 0x5bd1_e995_c0de_0000);
        m
    })
}
/// Leaks a C string.
pub fn leak(s: &str) -> u64 {
    let p = rt::malloc(s.len() + 1, 16, true);
    write(p, s.as_bytes());
    p
}

/// Checks the pointers of a block operation, whose size is the third argument.
fn valid(c: &Cpu, args: &[usize]) -> R {
    let n = c.x[2];
    for i in args {
        let p = c.x[*i];
        let end = p.saturating_add(n);
        if n > 0 && (p < 0x1_0000 || end > 1 << 47) {
            return Err(Trap::Null(p, c.x[30]));
        }
    }
    Ok(())
}

/// Logs the first frees of pointers that are not live blocks (Android's allocator would abort).
fn bad_free(c: &Cpu, p: u64) {
    static N: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
    if N.fetch_add(1, std::sync::atomic::Ordering::Relaxed) < 20 {
        rt_log(
            5,
            "droine-native",
            &format!(
                "free of {p:#x}, not a live block, ignored (from {})",
                crate::bridge::place(c.x[30])
            ),
        );
    }
}
/// Reports the first change to the start of a host function's stub: code that patches it
/// (inline hooks) and where that happened, between the last host call of this thread and now.
fn watch_stubs(c: &Cpu, pc: u64) {
    use std::sync::atomic::{AtomicBool, AtomicU64, Ordering::Relaxed};
    static SEEN: AtomicBool = AtomicBool::new(false);
    static CALLS: AtomicU64 = AtomicU64::new(0);
    thread_local!(static LAST: std::cell::Cell<(u64, u64)> = const { std::cell::Cell::new((0, 0)) });
    let prev = LAST.with(|l| l.replace((pc, c.x[30])));
    if SEEN.load(Relaxed) {
        return;
    }
    static WATCHED: OnceLock<Vec<usize>> = OnceLock::new();
    let t = table();
    let first = |i: usize| 0xd280_0010 | ((addr(i) & 0xffff) as u32) << 5;
    let changed = |i: usize| rt::read::<u32>(stubs() + i as u64 * STUB) != first(i);
    let watched = WATCHED.get_or_init(|| {
        ["abort", "dlopen"]
            .iter()
            .filter_map(|n| t.by_name.get(*n).copied())
            .collect()
    });
    let mut bad: Vec<usize> = watched.iter().copied().filter(|i| changed(*i)).collect();
    if bad.is_empty() && CALLS.fetch_add(1, Relaxed).is_multiple_of(65536) {
        bad = (0..t.list.len()).filter(|i| changed(*i)).collect();
    }
    if bad.is_empty() || SEEN.swap(true, Relaxed) {
        return;
    }
    let what: Vec<String> = bad
        .iter()
        .take(8)
        .map(|i| {
            format!(
                "{} = {:08x}",
                t.list[*i].0,
                rt::read::<u32>(stubs() + *i as u64 * STUB)
            )
        })
        .collect();
    rt_log(
        5,
        "droine-native",
        &format!(
            "host function stubs changed: {}; seen at {} called from {}, after {} called from {}",
            what.join(", "),
            hook_name(pc),
            crate::bridge::place(c.x[30]),
            hook_name(prev.0),
            crate::bridge::place(prev.1)
        ),
    );
}
/// The name of the host function at hook address `pc`.
pub fn hook_name(pc: u64) -> String {
    let i = (pc.wrapping_sub(HOOK_BASE) / 16) as usize;
    if i < JNI_AT {
        table()
            .list
            .get(i)
            .map_or_else(|| format!("{pc:#x}"), |e| e.0.to_string())
    } else if i < FORWARD_AT {
        format!("JNI#{}", i - JNI_AT)
    } else if i < MISS_AT {
        forward_list()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get(i - FORWARD_AT)
            .cloned()
            .unwrap_or_default()
    } else {
        missing_list()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get(i - MISS_AT)
            .cloned()
            .unwrap_or_default()
    }
}

/// Runs the host function behind a hook address.
pub fn dispatch(c: &mut Cpu, pc: u64) -> R {
    watch_stubs(c, pc);
    let i = ((pc - HOOK_BASE) / 16) as usize;
    let prev = rt::enter(c.sp);
    let r = if i < JNI_AT {
        match table().list.get(i) {
            Some(e) => (e.1)(c),
            None => Err(Trap::Abort(format!("jump to {pc:#x}"))),
        }
    } else if i < FORWARD_AT {
        jni::call(c, i - JNI_AT)
    } else if i < MISS_AT {
        let name = forward_list()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get(i - FORWARD_AT)
            .cloned();
        match name {
            Some(n) => crate::gl::forward_named(c, &n),
            None => Err(Trap::Abort(format!("jump to {pc:#x}"))),
        }
    } else {
        let l = missing_list().lock().unwrap_or_else(|e| e.into_inner());
        Err(match l.get(i - MISS_AT) {
            Some(n) => Trap::Missing(n.clone()),
            None => Trap::Abort(format!("jump to {pc:#x}")),
        })
    };
    rt::enter(prev);
    r
}

/// Nanoseconds since an arbitrary start.
pub fn monotonic_nanos() -> u64 {
    static S: OnceLock<Instant> = OnceLock::new();
    S.get_or_init(Instant::now).elapsed().as_nanos() as u64 + 1_000_000_000
}
fn unix() -> Duration {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
}
fn ret(c: &mut Cpu, v: u64) -> R {
    c.x[0] = v;
    Ok(())
}
fn reti(c: &mut Cpu, v: i32) -> R {
    ret(c, v as i64 as u64)
}
fn fail(c: &mut Cpu, e: i32) -> R {
    errno(e);
    ret(c, u64::MAX)
}
fn a(c: &Cpu, i: usize) -> u64 {
    c.x[i]
}
fn timespec(p: u64) -> Duration {
    let (s, n): (i64, i64) = (read(p), read(p + 8));
    Duration::new(s.max(0) as u64, n.clamp(0, 999_999_999) as u32)
}
fn put_time(p: u64, secs: u64, sub: u64) {
    if p != 0 {
        write(p, &secs.to_le_bytes());
        write(p + 8, &sub.to_le_bytes());
    }
}
fn log(c: &mut Cpu, prio: i32, tag: u64, msg: &[u8]) -> R {
    let tag = if tag == 0 { String::new() } else { cstr(tag) };
    rt_log(prio, &tag, &String::from_utf8_lossy(msg));
    reti(c, 1)
}
/// Sends a line to the host log.
pub fn rt_log(prio: i32, tag: &str, msg: &str) {
    if let Some(f) = LOGGER.get() {
        f(prio, tag, msg);
    } else {
        eprintln!("{prio}/{tag}: {msg}");
    }
}
/// Receives log lines.
pub type Logger = fn(i32, &str, &str);
static LOGGER: OnceLock<Logger> = OnceLock::new();
/// Installs the log sink.
pub fn set_logger(f: Logger) {
    let _ = LOGGER.set(f);
}

fn cmp(x: &[u8], y: &[u8]) -> i32 {
    for (p, q) in x.iter().zip(y) {
        if p != q {
            return *p as i32 - *q as i32;
        }
    }
    0
}
/// The strcmp family: a pointer into the null page is a fault of the caller, reported where it
/// happened instead of ending the process inside Droine.
fn compare(c: &mut Cpu, max: u64, fold: bool) -> R {
    let (p, q) = (a(c, 0), a(c, 1));
    if max > 0 {
        if let Some(bad) = [p, q].into_iter().find(|x| *x < 0x1_0000) {
            return Err(Trap::Null(bad, c.x[30]));
        }
    }
    let r = strcmp(p, q, max, fold);
    reti(c, r)
}
fn strcmp(p: u64, q: u64, max: u64, fold: bool) -> i32 {
    for i in 0..max {
        let (mut x, mut y): (u8, u8) = (read(p + i), read(q + i));
        if fold {
            (x, y) = (x.to_ascii_lowercase(), y.to_ascii_lowercase());
        }
        if x != y {
            return x as i32 - y as i32;
        }
        if x == 0 {
            break;
        }
    }
    0
}
fn copy(d: u64, s: u64, n: u64) {
    if crate::fork::in_child() {
        return write(d, &crate::rt::bytes(s, n as usize));
    }
    // SAFETY: guest pointers; `copy` allows overlap.
    unsafe { std::ptr::copy(s as *const u8, d as *mut u8, n as usize) }
}
fn fill(d: u64, v: u8, n: u64) {
    if crate::fork::in_child() {
        return write(d, &vec![v; n as usize]);
    }
    // SAFETY: guest pointer valid for n bytes.
    unsafe { std::ptr::write_bytes(d as *mut u8, v, n as usize) }
}
fn find(h: &[u8], n: &[u8]) -> Option<usize> {
    if n.is_empty() {
        return Some(0);
    }
    h.windows(n.len()).position(|w| w == n)
}
fn ctype(c: &mut Cpu, f: fn(&u8) -> bool) -> R {
    let v = a(c, 0);
    let r = v < 128 && f(&(v as u8));
    reti(c, r as i32)
}
fn wtype(c: &mut Cpu, f: fn(char) -> bool) -> R {
    let r = char::from_u32(a(c, 0) as u32).is_some_and(f);
    reti(c, r as i32)
}
thread_local! {
    /// The last text this thread formatted: aborts usually follow their message.
    static FORMATTED: std::cell::RefCell<Vec<u8>> = const { std::cell::RefCell::new(Vec::new()) };
}
/// abort(): the report carries the text formatted just before, which is usually the reason.
fn abort(_: &mut Cpu) -> R {
    let last = FORMATTED.with(|f| String::from_utf8_lossy(&f.borrow()).into_owned());
    Err(Trap::Abort(if last.is_empty() {
        "abort()".into()
    } else {
        format!("abort() after formatting {last:?}")
    }))
}
/// Writes formatted output into a sized buffer.
fn to_buf(c: &mut Cpu, p: u64, n: u64, s: &[u8]) -> R {
    FORMATTED.with(|f| {
        let mut f = f.borrow_mut();
        f.clear();
        f.extend_from_slice(&s[..s.len().min(400)]);
    });
    if n > 0 {
        let k = s.len().min(n as usize - 1);
        write(p, &s[..k]);
        write(p + k as u64, &[0]);
    }
    reti(c, s.len() as i32)
}
fn strtol(c: &mut Cpu, lo: i128, hi: i128) -> R {
    let (p, end, base) = (a(c, 0), a(c, 1), a(c, 2) as u32);
    let (v, n) = parse_int(&cbytes(p), base);
    if end != 0 {
        write(end, &(p + n as u64).to_le_bytes());
    }
    let k = v.clamp(lo, hi);
    if k != v {
        errno(34);
    }
    ret(c, k as u64)
}
fn strtod(c: &mut Cpu) -> f64 {
    let (p, end) = (a(c, 0), a(c, 1));
    let (v, n) = parse_float(&cbytes(p));
    if end != 0 {
        write(end, &(p + n as u64).to_le_bytes());
    }
    v
}
fn sort(c: &mut Cpu, base: u64, n: u64, size: u64, f: u64, arg: Option<u64>) -> R {
    let mut v: Vec<Vec<u8>> = (0..n)
        .map(|i| bytes(base + i * size, size as usize))
        .collect();
    // Elements are compared from stable copies in guest-visible memory.
    let tmp = rt::malloc(2 * size as usize + 16, 16, false);
    let mut err = None;
    v.sort_by(|x, y| {
        if err.is_some() {
            return std::cmp::Ordering::Equal;
        }
        write(tmp, x);
        write(tmp + size, y);
        match c.call(f, &[tmp, tmp + size, arg.unwrap_or(0)]) {
            Ok(r) => (r as i32).cmp(&0),
            Err(e) => {
                err = Some(e);
                std::cmp::Ordering::Equal
            }
        }
    });
    rt::free(tmp);
    if let Some(e) = err {
        return Err(e);
    }
    for (i, e) in v.iter().enumerate() {
        write(base + i as u64 * size, e);
    }
    Ok(())
}
/// Days since the epoch to (year, month 1-12, day).
fn civil(z: i64) -> (i64, i64, i64) {
    let z = z + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    (
        yoe + era * 400 + (m <= 2) as i64,
        m,
        doy - (153 * mp + 2) / 5 + 1,
    )
}
fn days(y: i64, m: i64, d: i64) -> i64 {
    let y = y - (m <= 2) as i64;
    let era = y.div_euclid(400);
    let yoe = y.rem_euclid(400);
    let doy = (153 * (m + if m > 2 { -3 } else { 9 }) + 2) / 5 + d - 1;
    era * 146_097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719_468
}
/// Fills a `struct tm` in UTC.
fn tm(c: &mut Cpu, t: i64, p: u64) -> R {
    let (d, s) = (t.div_euclid(86400), t.rem_euclid(86400));
    let (y, m, day) = civil(d);
    let yday = d - days(y, 1, 1);
    let f = [
        s % 60,
        s / 60 % 60,
        s / 3600,
        day,
        m - 1,
        y - 1900,
        (d + 4).rem_euclid(7),
        yday,
        0,
    ];
    fill(p, 0, 56);
    for (i, v) in f.iter().enumerate() {
        write(p + i as u64 * 4, &(*v as i32).to_le_bytes());
    }
    write(p + 48, &leak_utc().to_le_bytes());
    ret(c, p)
}
fn leak_utc() -> u64 {
    static U: OnceLock<u64> = OnceLock::new();
    *U.get_or_init(|| leak("UTC"))
}
/// asctime's "Wed Jun 30 21:49:08 1993\n" of the tm at `p`, written to `b` (26 bytes).
fn asctime(c: &mut Cpu, p: u64, b: u64) -> R {
    let mut s = strftime(b"%a %b %e %H:%M:%S %Y\n", p);
    s.truncate(25);
    s.push(0);
    write(b, &s);
    ret(c, b)
}
fn static_text() -> u64 {
    static U: OnceLock<u64> = OnceLock::new();
    *U.get_or_init(|| rt::malloc(32, 16, true))
}
fn static_tm() -> u64 {
    static U: OnceLock<u64> = OnceLock::new();
    *U.get_or_init(|| rt::malloc(64, 16, true))
}
fn strftime(f: &[u8], p: u64) -> Vec<u8> {
    const D: [&str; 7] = [
        "Sunday",
        "Monday",
        "Tuesday",
        "Wednesday",
        "Thursday",
        "Friday",
        "Saturday",
    ];
    const M: [&str; 12] = [
        "January",
        "February",
        "March",
        "April",
        "May",
        "June",
        "July",
        "August",
        "September",
        "October",
        "November",
        "December",
    ];
    let t = |i: u64| read::<i32>(p + 4 * i);
    let (wd, mo) = (
        D[t(6).rem_euclid(7) as usize],
        M[t(4).rem_euclid(12) as usize],
    );
    let mut o = String::new();
    let mut it = f.iter();
    while let Some(c) = it.next() {
        if *c != b'%' {
            o.push(*c as char);
            continue;
        }
        let y = t(5) + 1900;
        let h12 = if t(2) % 12 == 0 { 12 } else { t(2) % 12 };
        match it.next().copied().unwrap_or(b'%') {
            b'Y' => o += &y.to_string(),
            b'y' => o += &format!("{:02}", y % 100),
            b'm' => o += &format!("{:02}", t(4) + 1),
            b'd' => o += &format!("{:02}", t(3)),
            b'e' => o += &format!("{:2}", t(3)),
            b'H' => o += &format!("{:02}", t(2)),
            b'I' => o += &format!("{h12:02}"),
            b'M' => o += &format!("{:02}", t(1)),
            b'S' => o += &format!("{:02}", t(0)),
            b'j' => o += &format!("{:03}", t(7) + 1),
            b'p' => o += if t(2) < 12 { "AM" } else { "PM" },
            b'a' => o += &wd[..3],
            b'A' => o += wd,
            b'b' | b'h' => o += &mo[..3],
            b'B' => o += mo,
            b'F' => o += &format!("{y}-{:02}-{:02}", t(4) + 1, t(3)),
            b'T' => o += &format!("{:02}:{:02}:{:02}", t(2), t(1), t(0)),
            b'R' => o += &format!("{:02}:{:02}", t(2), t(1)),
            b'D' => o += &format!("{:02}/{:02}/{:02}", t(4) + 1, t(3), y % 100),
            b'Z' => o += "UTC",
            b'z' => o += "+0000",
            b'n' => o.push('\n'),
            b'%' => o.push('%'),
            x => {
                o.push('%');
                o.push(x as char);
            }
        }
    }
    o.into_bytes()
}
fn random() -> u64 {
    let mut b = [0; 8];
    // Failure of the OS generator is not recoverable for security-relevant callers.
    getrandom::fill(&mut b).expect("OS random generator");
    u64::from_le_bytes(b)
}
fn rand_state() -> &'static std::sync::atomic::AtomicU64 {
    static S: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(1);
    &S
}
fn rand(c: &mut Cpu) -> R {
    let s = rand_state()
        .fetch_add(0x9e37_79b9_7f4a_7c15, SeqCst)
        .wrapping_mul(0xbf58_476d_1ce4_e5b9);
    ret(c, (s >> 33) & 0x7fff_ffff)
}
fn strtok(c: &mut Cpu, s: u64, save: u64) -> R {
    let d = cbytes(a(c, 1));
    let mut p = if s != 0 { s } else { read(save) };
    if p == 0 {
        return ret(c, 0);
    }
    while read::<u8>(p) != 0 && d.contains(&read::<u8>(p)) {
        p += 1;
    }
    if read::<u8>(p) == 0 {
        write(save, &0u64.to_le_bytes());
        return ret(c, 0);
    }
    let st = p;
    while read::<u8>(p) != 0 && !d.contains(&read::<u8>(p)) {
        p += 1;
    }
    let next = if read::<u8>(p) == 0 {
        0
    } else {
        write(p, &[0]);
        p + 1
    };
    write(save, &next.to_le_bytes());
    ret(c, st)
}
fn strdup(b: &[u8]) -> u64 {
    let p = rt::malloc(b.len() + 1, 16, true);
    write(p, b);
    p
}
fn span(c: &mut Cpu, want: bool) -> R {
    let set = cbytes(a(c, 1));
    let n = cbytes(a(c, 0))
        .iter()
        .take_while(|x| set.contains(x) == want)
        .count();
    ret(c, n as u64)
}
fn chr(c: &mut Cpu, s: &[u8], back: bool) -> R {
    let (p, k) = (a(c, 0), a(c, 1) as u8);
    let i = if back {
        s.iter().rposition(|x| *x == k)
    } else {
        s.iter().position(|x| *x == k)
    };
    ret(c, i.map_or(0, |i| p + i as u64))
}
fn with_nul(p: u64) -> Vec<u8> {
    bytes(p, strlen(p) + 1)
}
fn strerror(e: i32) -> u64 {
    static S: OnceLock<Mutex<HashMap<i32, u64>>> = OnceLock::new();
    let mut m = S
        .get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner());
    *m.entry(e).or_insert_with(|| {
        leak(match e {
            0 => "Success",
            1 => "Operation not permitted",
            2 => "No such file or directory",
            9 => "Bad file descriptor",
            11 => "Try again",
            12 => "Out of memory",
            13 => "Permission denied",
            17 => "File exists",
            22 => "Invalid argument",
            34 => "Math result not representable",
            38 => "Function not implemented",
            110 => "Connection timed out",
            _ => "Unknown error",
        })
    })
}
/// Sets up one of the `setjmp` family: x19-x30, sp, d8-d15.
fn setjmp(c: &mut Cpu) -> R {
    let p = a(c, 0);
    for i in 0..12 {
        write(p + 8 * i, &c.x[19 + i as usize].to_le_bytes());
    }
    write(p + 96, &c.sp.to_le_bytes());
    for i in 0..8 {
        write(p + 104 + 8 * i, &(c.v[8 + i as usize] as u64).to_le_bytes());
    }
    ret(c, 0)
}
fn longjmp(c: &mut Cpu) -> R {
    let (p, v) = (a(c, 0), a(c, 1) as i32);
    for i in 0..12 {
        c.x[19 + i as usize] = read(p + 8 * i);
    }
    c.sp = read(p + 96);
    for i in 0..8 {
        c.v[8 + i as usize] = read::<u64>(p + 104 + 8 * i) as u128;
    }
    c.pc = c.x[30];
    reti(c, if v == 0 { 1 } else { v })
}
/// Mappings placed at a hint, freed with VirtualFree.
fn near_maps() -> &'static Mutex<std::collections::HashSet<u64>> {
    static M: OnceLock<Mutex<std::collections::HashSet<u64>>> = OnceLock::new();
    M.get_or_init(Default::default)
}
fn maps() -> &'static Mutex<HashMap<u64, usize>> {
    static M: OnceLock<Mutex<HashMap<u64, usize>>> = OnceLock::new();
    M.get_or_init(Default::default)
}
fn mmap(c: &mut Cpu) -> R {
    let (len, flags, fd, off) = (a(c, 1) as usize, a(c, 3), a(c, 4) as i32, a(c, 5));
    if len == 0 {
        return fail(c, EINVAL);
    }
    let len = (len + 4095) & !4095;
    if flags & 0x10 != 0 {
        return map_fixed(c, a(c, 0), len, a(c, 2), flags & 0x20 == 0, fd, off);
    }
    // An address hint is honoured as Linux does when that space is free (near enough here).
    let near = if a(c, 0) != 0 {
        rt::map_near(a(c, 0), len)
    } else {
        0
    };
    if near != 0 {
        near_maps()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(near);
    }
    if a(c, 0) != 0 {
        rt_log(
            3,
            "droine-native",
            &format!(
                "mmap near {:#x}: {near:#x} (from {})",
                a(c, 0),
                crate::bridge::place(c.x[30])
            ),
        );
    }
    let p = if near != 0 { near } else { rt::map(len, 4096) };
    if p == 0 {
        return fail(c, 12);
    }
    if flags & 0x20 == 0 {
        // File mappings are private copies.
        match files::pread(fd, off, len) {
            Some(b) => write(p, &b),
            None => {
                if near_maps()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .remove(&p)
                {
                    rt::unmap_near(p)
                } else {
                    rt::unmap(p, len, 4096)
                }
                return fail(c, 9);
            }
        }
    }
    maps()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .insert(p, len);
    ret(c, p)
}
/// The guest mapping that holds `p`, as "mmap base+offset", for reports.
pub fn region(p: u64) -> Option<String> {
    let m = maps().lock().unwrap_or_else(|e| e.into_inner());
    m.iter()
        .find(|(at, n)| p >= **at && p < **at + **n as u64)
        .map(|(at, n)| format!("mmap {at:#x}+{:#x} of {n:#x}", p - at))
}
/// True if the guest has mapped the whole range.
fn mapped(p: u64, len: usize) -> bool {
    let m = maps().lock().unwrap_or_else(|e| e.into_inner());
    m.iter()
        .any(|(at, n)| p >= *at && p.saturating_add(len as u64) <= *at + *n as u64)
}
/// MAP_FIXED renews part of an earlier mapping, as runtimes do after they reserved a range.
fn map_fixed(c: &mut Cpu, p: u64, len: usize, prot: u64, file: bool, fd: i32, off: u64) -> R {
    if p & 4095 != 0 || !mapped(p, len) {
        return fail(c, EINVAL);
    }
    if file {
        match files::pread(fd, off, len) {
            Some(b) => {
                write(p, &b);
                fill(p + b.len() as u64, 0, (len - b.len().min(len)) as u64);
            }
            None => return fail(c, 9),
        }
    } else if prot != 0 {
        fill(p, 0, len as u64);
    }
    ret(c, p)
}
fn munmap(c: &mut Cpu) -> R {
    let p = a(c, 0);
    let len = maps().lock().unwrap_or_else(|e| e.into_inner()).remove(&p);
    // Partial unmapping keeps the memory.
    match len {
        Some(l) if a(c, 1) as usize >= l => {
            crate::jit::unmapped(p, l as u64);
            if near_maps()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .remove(&p)
            {
                rt::unmap_near(p)
            } else {
                rt::unmap(p, l, 4096)
            }
        }
        Some(l) => {
            maps()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .insert(p, l);
        }
        None => {}
    }
    reti(c, 0)
}
fn futex(c: &mut Cpu, p: u64, op: u64, v: u32, t: u64) -> R {
    match op & 0x7f {
        0 | 9 => {
            let d = (t != 0).then(|| timespec(t));
            let d = match (op & 0x7f, d) {
                (9, Some(d)) if op & 256 != 0 => Some(d.saturating_sub(unix())),
                (9, Some(d)) => Some(d.saturating_sub(Duration::from_nanos(monotonic_nanos()))),
                (_, d) => d,
            };
            if rt::word(p).load(SeqCst) != v {
                return fail(c, EAGAIN);
            }
            if rt::futex_wait(p, v, d) {
                reti(c, 0)
            } else {
                fail(c, ETIMEDOUT)
            }
        }
        1 | 10 => {
            rt::futex_wake(p);
            reti(c, 1)
        }
        _ => fail(c, ENOSYS),
    }
}
/// `svc #0`: the few system calls libraries issue directly.
pub fn syscall(c: &mut Cpu) -> R {
    let x = c.x;
    // Raw system calls return -errno instead of setting it.
    let before = read::<i32>(rt::errno_ptr());
    if crate::cpu::trace_hooks(crate::fork::in_child()) {
        // The path of the calls that name one (openat, faccessat, readlinkat, fstatat, statx).
        let path = match x[8] {
            48 | 56 | 78 | 79 | 291 if x[1] != 0 => format!(" {:?}", rt::cstr(x[1])),
            _ => String::new(),
        };
        rt_log(
            3,
            "fork-trace",
            &format!(
                "svc {} {:x?} at {}{path}",
                x[8],
                &x[..6],
                crate::bridge::place(c.pc)
            ),
        );
    }
    raw_syscall(c, x[8], [x[0], x[1], x[2], x[3], x[4], x[5]])?;
    if c.x[0] == u64::MAX {
        c.x[0] = -(read::<i32>(rt::errno_ptr()) as i64) as u64;
        errno(before);
    }
    Ok(())
}
/// System calls that take the arguments of a library function.
const RAW: &[(u64, &str)] = &[
    (17, "getcwd"),
    (20, "epoll_create1"),
    (21, "epoll_ctl"),
    (22, "epoll_wait"),
    (23, "dup"),
    (24, "dup3"),
    (25, "fcntl"),
    (29, "ioctl"),
    (34, "mkdirat"),
    (35, "unlinkat"),
    (46, "ftruncate"),
    (48, "faccessat"),
    (56, "openat"),
    (59, "pipe2"),
    (61, "getdents64"),
    (62, "lseek"),
    (63, "read"),
    (64, "write"),
    (65, "readv"),
    (66, "writev"),
    (67, "pread64"),
    (68, "pwrite64"),
    (73, "ppoll"),
    (78, "readlinkat"),
    (79, "fstatat"),
    (80, "fstat"),
    (82, "fsync"),
    (115, "clock_nanosleep"),
    (160, "uname"),
    (163, "getrlimit"),
    (169, "gettimeofday"),
    (173, "getppid"),
    (174, "getuid"),
    (175, "geteuid"),
    (176, "getgid"),
    (177, "getegid"),
    (198, "socket"),
    (199, "socketpair"),
    (200, "bind"),
    (201, "listen"),
    (202, "accept"),
    (203, "connect"),
    (204, "getsockname"),
    (205, "getpeername"),
    (206, "sendto"),
    (207, "recvfrom"),
    (208, "setsockopt"),
    (209, "getsockopt"),
    (210, "shutdown"),
    (211, "sendmsg"),
    (212, "recvmsg"),
    (215, "munmap"),
    (216, "mremap"),
    (222, "mmap"),
    (226, "mprotect"),
    (227, "msync"),
    (242, "accept4"),
    (261, "prlimit64"),
];
fn named(c: &mut Cpu, n: &str) -> R {
    match table().by_name.get(n) {
        Some(i) => (table().list[*i].1)(c),
        None => fail(c, ENOSYS),
    }
}
fn raw_syscall(c: &mut Cpu, n: u64, x: [u64; 6]) -> R {
    match n {
        // rt_sigprocmask copies the mask in before it rejects an unknown operation.
        135 => {
            if x[1] != 0 && !rt::readable(x[1]) {
                return fail(c, 14);
            }
            if x[1] != 0 && x[0] > 2 {
                return fail(c, EINVAL);
            }
            if x[2] != 0 {
                write(x[2], &[0; 8]);
            }
            ret(c, 0)
        }
        98 => futex(c, x[0], x[1], x[2] as u32, x[3]),
        178 | 172 => {
            let t = if n == 172 {
                crate::fork::pid() as u32
            } else {
                rt::tid()
            };
            reti(c, t as i32)
        }
        278 => {
            for i in 0..x[1] {
                write(x[0] + i, &[random() as u8]);
            }
            ret(c, x[1])
        }
        113 => {
            c.x[0] = x[0];
            c.x[1] = x[1];
            clock_gettime(c)
        }
        57 => {
            let f = crate::files::TABLE.iter().find(|e| e.0 == "close");
            f.map_or(Ok(()), |e| (e.1)(c))
        }
        19 => crate::events::eventfd(c),
        85 => crate::events::timerfd_create(c),
        86 => crate::events::timerfd_settime(c),
        87 => crate::events::timerfd_gettime(c),
        124 => {
            std::thread::yield_now();
            reti(c, 0)
        }
        // mincore. Go finds the page size by asking which addresses are valid.
        232 => {
            if x[0] & 4095 != 0 {
                return fail(c, EINVAL);
            }
            if !rt::readable(x[0]) {
                return fail(c, 12);
            }
            for i in 0..x[1].div_ceil(4096) {
                write(x[2] + i, &[1]);
            }
            ret(c, 0)
        }
        // madvise: released memory reads as zero.
        233 => {
            let len = (x[1] as usize + 4095) & !4095;
            if x[2] == 4 && mapped(x[0], len) {
                fill(x[0], 0, len as u64);
            }
            ret(c, 0)
        }
        101 => named(c, "nanosleep"),
        123 => {
            named(c, "sched_getaffinity")?;
            // The raw call returns the size of the mask.
            if c.x[0] == 0 {
                c.x[0] = x[1].min(8);
            }
            Ok(())
        }
        94 if crate::fork::in_child() => Err(Trap::Exit(x[0] as i32)),
        94 => Err(Trap::Abort(format!("exit_group({})", x[0] as i32))),
        117 => {
            let r = crate::fork::ptrace(x[0], x[1] as i32, x[2], x[3], true);
            if r < 0 {
                return fail(c, -r as i32);
            }
            ret(c, r as u64)
        }
        // clone without CLONE_VM is fork; threads come through pthread_create.
        220 if x[0] & 0x100 == 0 => crate::fork::fork(c),
        260 => {
            c.x[0] = x[0];
            c.x[1] = x[1];
            c.x[2] = x[2];
            crate::fork::waitpid(c)
        }
        // Runtimes report fatal errors with write(2, ...).
        64 if x[0] <= 2 => {
            let t: Vec<u8> = (0..x[2].min(4096)).map(|i| read::<u8>(x[1] + i)).collect();
            let t = String::from_utf8_lossy(&t);
            rt_log(6, "stderr", t.trim_end());
            ret(c, x[2])
        }
        // Signals never arrive, so handlers and their stacks only need to be accepted.
        132 => {
            if x[1] != 0 {
                fill(x[1], 0, 24);
                write(x[1] + 8, &2u32.to_le_bytes());
            }
            ret(c, 0)
        }
        139 => crate::signals::sigreturn(c),
        134 => {
            let r = crate::signals::sigaction(x[0], x[1], x[2], true);
            ret(c, r as i64 as u64)
        }
        93 => Err(Trap::ThreadExit(0)),
        129..=131 => ret(c, 0),
        _ if RAW
            .iter()
            .any(|r| r.0 == n && table().by_name.contains_key(r.1)) =>
        {
            let name = RAW.iter().find(|r| r.0 == n).map_or("", |r| r.1);
            named(c, name)
        }
        _ => {
            static SEEN: Mutex<Vec<u64>> = Mutex::new(Vec::new());
            let mut l = SEEN.lock().unwrap_or_else(|e| e.into_inner());
            if !l.contains(&n) {
                l.push(n);
                rt_log(
                    5,
                    "droine-native",
                    &format!("system call {n}: not implemented"),
                );
            }
            drop(l);
            fail(c, ENOSYS)
        }
    }
}
fn clock_gettime(c: &mut Cpu) -> R {
    let t = match a(c, 0) {
        0 | 5 => unix(),
        _ => Duration::from_nanos(monotonic_nanos()),
    };
    put_time(a(c, 1), t.as_secs(), t.subsec_nanos() as u64);
    reti(c, 0)
}
fn dlerr() -> &'static Mutex<Option<u64>> {
    static E: Mutex<Option<u64>> = Mutex::new(None);
    &E
}
fn set_dlerr(s: &str) {
    *dlerr().lock().unwrap_or_else(|e| e.into_inner()) = Some(leak(s));
}
const SYSTEM_HANDLE: u64 = 0xD100;
fn dlopen(c: &mut Cpu) -> R {
    if a(c, 0) == 0 {
        return ret(c, SYSTEM_HANDLE);
    }
    let n = cstr(a(c, 0));
    let file = n.rsplit(['/', '\\']).next().unwrap_or(&n).to_owned();
    if elf::is_system(&file) {
        return ret(c, SYSTEM_HANDLE);
    }
    match elf::load(&elf::in_dir(&file)) {
        Ok(m) => ret(c, m.base),
        Err(e) => {
            set_dlerr(&e.to_string());
            ret(c, 0)
        }
    }
}
fn dlsym(c: &mut Cpu) -> R {
    let (h, n) = (a(c, 0), cstr(a(c, 1)));
    let m = elf::modules().into_iter().find(|m| m.base == h);
    let r = match m {
        Some(m) => m.syms.get(&n).copied(),
        None => elf::find(&n)
            .or_else(|| symbol(&n))
            .or_else(|| crate::gl::forwardable(&n).then(|| forward_symbol(&n))),
    };
    if r.is_none() {
        set_dlerr(&format!("undefined symbol: {n}"));
    }
    ret(c, r.unwrap_or(0))
}
fn dladdr(c: &mut Cpu) -> R {
    let (p, info) = (a(c, 0), a(c, 1));
    let Some(m) = elf::module_at(p) else {
        let (lo, hi) = stub_pages();
        if !(lo..hi).contains(&p) || p < stubs() {
            return reti(c, 0);
        }
        let i = ((p - stubs()) / STUB) as usize;
        let Some(e) = table().list.get(i) else {
            return reti(c, 0);
        };
        let at = stubs() + i as u64 * STUB;
        for (k, v) in [leak(LIBC_PATH), lo, leak(e.0), at].iter().enumerate() {
            write(info + k as u64 * 8, &v.to_le_bytes());
        }
        return reti(c, 1);
    };
    let best = m
        .syms
        .iter()
        .filter(|s| *s.1 <= p)
        .max_by_key(|s| *s.1)
        .map(|s| (leak(s.0), *s.1))
        .unwrap_or((0, 0));
    for (i, v) in [leak(&m.name), m.base, best.0, best.1].iter().enumerate() {
        write(info + i as u64 * 8, &v.to_le_bytes());
    }
    reti(c, 1)
}
fn iterate_phdr(c: &mut Cpu) -> R {
    let (f, arg) = (a(c, 0), a(c, 1));
    let p = rt::malloc(64, 16, true);
    let mut r = 0;
    let mods = elf::modules();
    for m in &mods {
        // dlpi_name is the path a device shows for the object, not the Windows file it loads from.
        let name = leak(&crate::files::android_lib_path(&m.name, m.arm32));
        for (o, v) in [
            (0, m.base),
            (8, name),
            (16, m.phdr.0),
            (24, m.phdr.1 as u64),
            (32, mods.len() as u64),
            (40, 0),
        ] {
            write(p + o, &v.to_le_bytes());
        }
        let x = c.call(f, &[p, 64, arg]);
        rt::free(name);
        r = x?;
        if r as i32 != 0 {
            break;
        }
    }
    rt::free(p);
    ret(c, r)
}

/// Strings, memory, time, environment, dynamic loading.
#[rustfmt::skip]
const CORE: &[Entry] = &[
    // Memory.
    ("malloc", |c| { let r = rt::malloc(a(c, 0) as usize, 16, false); ret(c, r) }),
    ("calloc", |c| { let r = a(c, 0).checked_mul(a(c, 1)).map_or(0, |n| rt::malloc(n as usize, 16, true)); ret(c, r) }),
    ("realloc", |c| { let r = rt::realloc(a(c, 0), a(c, 1) as usize); ret(c, r) }),
    ("reallocarray", |c| { let r = a(c, 1).checked_mul(a(c, 2)).map_or(0, |n| rt::realloc(a(c, 0), n as usize)); ret(c, r) }),
    ("free", |c| { let p = a(c, 0); if !rt::free(p) { bad_free(c, p) } Ok(()) }),
    ("memalign", |c| { let r = rt::malloc(a(c, 1) as usize, a(c, 0) as usize, false); ret(c, r) }),
    ("aligned_alloc", |c| { let r = rt::malloc(a(c, 1) as usize, a(c, 0) as usize, false); ret(c, r) }),
    ("valloc", |c| { let r = rt::malloc(a(c, 0) as usize, 4096, false); ret(c, r) }),
    ("posix_memalign", |c| { let r = rt::malloc(a(c, 2) as usize, a(c, 1) as usize, false); if r == 0 { return reti(c, 12); } write(a(c, 0), &r.to_le_bytes()); reti(c, 0) }),
    ("malloc_usable_size", |c| { let p = a(c, 0); ret(c, if p == 0 { 0 } else { rt::msize(p) as u64 }) }),
    ("mallopt", |c| reti(c, 1)),
    ("mmap", mmap), ("mmap64", mmap), ("munmap", munmap),
    ("mprotect", |c| reti(c, 0)), ("madvise", |c| reti(c, 0)), ("msync", |c| reti(c, 0)), ("mlock", |c| reti(c, 0)), ("munlock", |c| reti(c, 0)),
    ("memcpy", |c| { valid(c, &[0, 1])?; copy(a(c, 0), a(c, 1), a(c, 2)); Ok(()) }),
    ("memmove", |c| { valid(c, &[0, 1])?; copy(a(c, 0), a(c, 1), a(c, 2)); Ok(()) }),
    ("mempcpy", |c| { copy(a(c, 0), a(c, 1), a(c, 2)); let r = a(c, 0) + a(c, 2); ret(c, r) }),
    ("__memcpy_chk", |c| { valid(c, &[0, 1])?; copy(a(c, 0), a(c, 1), a(c, 2)); Ok(()) }),
    ("__memmove_chk", |c| { valid(c, &[0, 1])?; copy(a(c, 0), a(c, 1), a(c, 2)); Ok(()) }),
    ("memset", |c| { valid(c, &[0])?; fill(a(c, 0), a(c, 1) as u8, a(c, 2)); Ok(()) }),
    ("__memset_chk", |c| { valid(c, &[0])?; fill(a(c, 0), a(c, 1) as u8, a(c, 2)); Ok(()) }),
    ("bzero", |c| { fill(a(c, 0), 0, a(c, 1)); Ok(()) }),
    ("memcmp", |c| { valid(c, &[0, 1])?; let n = a(c, 2) as usize; let r = cmp(&bytes(a(c, 0), n), &bytes(a(c, 1), n)); reti(c, r) }),
    ("bcmp", |c| { let n = a(c, 2) as usize; let r = cmp(&bytes(a(c, 0), n), &bytes(a(c, 1), n)); reti(c, r) }),
    ("memchr", |c| { valid(c, &[0])?; let (p, k, n) = (a(c, 0), a(c, 1) as u8, a(c, 2)); let r = (0..n).find(|i| read::<u8>(p + i) == k).map_or(0, |i| p + i); ret(c, r) }),
    ("memrchr", |c| { let s = bytes(a(c, 0), a(c, 2) as usize); chr(c, &s, true) }),
    ("memmem", |c| { let r = find(&bytes(a(c, 0), a(c, 1) as usize), &bytes(a(c, 2), a(c, 3) as usize)).map_or(0, |i| a(c, 0) + i as u64); ret(c, r) }),
    // Strings.
    ("strlen", |c| { let r = strlen(a(c, 0)); ret(c, r as u64) }),
    ("__strlen_chk", |c| { let r = strlen(a(c, 0)); ret(c, r as u64) }),
    ("strnlen", |c| { let (p, n) = (a(c, 0), a(c, 1)); let r = (0..n).find(|i| read::<u8>(p + i) == 0).unwrap_or(n); ret(c, r) }),
    ("strcmp", |c| compare(c, u64::MAX, false)),
    ("strcoll", |c| { let r = strcmp(a(c, 0), a(c, 1), u64::MAX, false); reti(c, r) }),
    ("strncmp", |c| { let n = a(c, 2); compare(c, n, false) }),
    ("strcasecmp", |c| compare(c, u64::MAX, true)),
    ("strncasecmp", |c| { let n = a(c, 2); compare(c, n, true) }),
    ("strcpy", |c| { let s = with_nul(a(c, 1)); write(a(c, 0), &s); Ok(()) }),
    ("__strcpy_chk", |c| { let s = with_nul(a(c, 1)); write(a(c, 0), &s); Ok(()) }),
    ("stpcpy", |c| { let s = with_nul(a(c, 1)); write(a(c, 0), &s); let r = a(c, 0) + s.len() as u64 - 1; ret(c, r) }),
    ("strncpy", strncpy), ("__strncpy_chk", strncpy), ("__strncpy_chk2", strncpy),
    ("strcat", |c| { let s = with_nul(a(c, 1)); let d = a(c, 0); write(d + strlen(d) as u64, &s); Ok(()) }),
    ("__strcat_chk", |c| { let s = with_nul(a(c, 1)); let d = a(c, 0); write(d + strlen(d) as u64, &s); Ok(()) }),
    ("strncat", strncat), ("__strncat_chk", strncat),
    ("strlcpy", strlcpy), ("__strlcpy_chk", strlcpy),
    ("strlcat", strlcat), ("__strlcat_chk", strlcat),
    ("strchr", |c| { let s = with_nul(a(c, 0)); chr(c, &s, false) }),
    ("__strchr_chk", |c| { let s = with_nul(a(c, 0)); chr(c, &s, false) }),
    ("strrchr", |c| { let s = with_nul(a(c, 0)); chr(c, &s, true) }),
    ("__strrchr_chk", |c| { let s = with_nul(a(c, 0)); chr(c, &s, true) }),
    ("strchrnul", |c| { let s = cbytes(a(c, 0)); let k = a(c, 1) as u8; let r = a(c, 0) + s.iter().position(|x| *x == k).unwrap_or(s.len()) as u64; ret(c, r) }),
    ("strstr", |c| { let r = find(&cbytes(a(c, 0)), &cbytes(a(c, 1))).map_or(0, |i| a(c, 0) + i as u64); ret(c, r) }),
    ("strcasestr", |c| { let r = find(&cbytes(a(c, 0)).to_ascii_lowercase(), &cbytes(a(c, 1)).to_ascii_lowercase()).map_or(0, |i| a(c, 0) + i as u64); ret(c, r) }),
    ("strpbrk", |c| { let set = cbytes(a(c, 1)); let r = cbytes(a(c, 0)).iter().position(|x| set.contains(x)).map_or(0, |i| a(c, 0) + i as u64); ret(c, r) }),
    ("strspn", |c| span(c, true)), ("strcspn", |c| span(c, false)),
    ("strdup", |c| { let r = strdup(&cbytes(a(c, 0))); ret(c, r) }),
    ("strndup", |c| { let mut s = vec![]; let (p, n) = (a(c, 0), a(c, 1)); while (s.len() as u64) < n { match read::<u8>(p + s.len() as u64) { 0 => break, x => s.push(x) } } let r = strdup(&s); ret(c, r) }),
    ("strtok_r", |c| { let (s, save) = (a(c, 0), a(c, 2)); strtok(c, s, save) }),
    ("strtok", |c| { static S: OnceLock<u64> = OnceLock::new(); let save = *S.get_or_init(|| rt::malloc(16, 16, true)); let s = a(c, 0); strtok(c, s, save) }),
    ("strerror", |c| { let r = strerror(a(c, 0) as i32); ret(c, r) }),
    // Returns the message, as GNU does.
    ("__gnu_strerror_r", |c| { let s = cbytes(strerror(a(c, 0) as i32)); let (p, n) = (a(c, 1), a(c, 2)); to_buf(c, p, n, &s)?; ret(c, p) }),
    ("__android_log_buf_print", |c| { let m = printf(&cbytes(a(c, 3)), &mut Va::regs(c, 4)); let (p, t) = (a(c, 1) as i32, a(c, 2)); log(c, p, t, &m) }),
    ("__libc_current_sigrtmin", |c| reti(c, 36)), ("posix_fadvise", |c| reti(c, 0)), ("readahead", |c| reti(c, 0)), ("wait", |c| { c.x[2] = 0; c.x[1] = c.x[0]; c.x[0] = u64::MAX; crate::fork::waitpid(c) }), ("wait4", crate::fork::waitpid), ("execvp", |c| fail(c, 13)),
    ("mincore", |c| { let (p, n, v) = (a(c, 0), a(c, 1), a(c, 2)); for i in 0..n.div_ceil(4096) { if !rt::readable(p + i * 4096) { return fail(c, 12); } write(v + i, &[1]); } reti(c, 0) }),
    ("isdigit_l", |c| { let k = a(c, 0) as u8; reti(c, k.is_ascii_digit() as i32) }), ("islower_l", |c| { let k = a(c, 0) as u8; reti(c, k.is_ascii_lowercase() as i32) }),
    ("isupper_l", |c| { let k = a(c, 0) as u8; reti(c, k.is_ascii_uppercase() as i32) }), ("isxdigit_l", |c| { let k = a(c, 0) as u8; reti(c, k.is_ascii_hexdigit() as i32) }),
    ("tolower_l", |c| { let k = a(c, 0) as i32; reti(c, if (65..=90).contains(&k) { k + 32 } else { k }) }), ("toupper_l", |c| { let k = a(c, 0) as i32; reti(c, if (97..=122).contains(&k) { k - 32 } else { k }) }),
    ("strerror_r", |c| { let s = cbytes(strerror(a(c, 0) as i32)); let (p, n) = (a(c, 1), a(c, 2)); to_buf(c, p, n, &s)?; reti(c, 0) }),
    ("strsignal", |c| { let r = leak("signal"); ret(c, r) }),
    ("strtol", |c| strtol(c, i64::MIN as i128, i64::MAX as i128)), ("strtoll", |c| strtol(c, i64::MIN as i128, i64::MAX as i128)), ("strtoimax", |c| strtol(c, i64::MIN as i128, i64::MAX as i128)),
    ("strtoul", |c| strtol(c, i64::MIN as i128, u64::MAX as i128)), ("strtoull", |c| strtol(c, i64::MIN as i128, u64::MAX as i128)), ("strtoumax", |c| strtol(c, i64::MIN as i128, u64::MAX as i128)),
    ("strtoll_l", |c| strtol(c, i64::MIN as i128, i64::MAX as i128)), ("strtoull_l", |c| strtol(c, i64::MIN as i128, u64::MAX as i128)),
    ("atoi", |c| { let r = parse_int(&cbytes(a(c, 0)), 10).0 as i32; reti(c, r) }),
    ("atol", |c| { let r = parse_int(&cbytes(a(c, 0)), 10).0; ret(c, r as u64) }), ("atoll", |c| { let r = parse_int(&cbytes(a(c, 0)), 10).0; ret(c, r as u64) }),
    ("atof", |c| { c.v[0] = parse_float(&cbytes(a(c, 0))).0.to_bits() as u128; Ok(()) }),
    ("strtod", |c| { let v = strtod(c); c.v[0] = v.to_bits() as u128; Ok(()) }), ("strtod_l", |c| { let v = strtod(c); c.v[0] = v.to_bits() as u128; Ok(()) }),
    ("strtof", |c| { let v = strtod(c); c.v[0] = (v as f32).to_bits() as u128; Ok(()) }), ("strtof_l", |c| { let v = strtod(c); c.v[0] = (v as f32).to_bits() as u128; Ok(()) }),
    ("strtold", |c| { let v = strtod(c); c.v[0] = crate::fmt::f64_to_quad(v); Ok(()) }), ("strtold_l", |c| { let v = strtod(c); c.v[0] = crate::fmt::f64_to_quad(v); Ok(()) }),
    // Character classes.
    ("isalpha", |c| ctype(c, u8::is_ascii_alphabetic)), ("isdigit", |c| ctype(c, u8::is_ascii_digit)), ("isalnum", |c| ctype(c, u8::is_ascii_alphanumeric)),
    ("isspace", |c| ctype(c, |x| x.is_ascii_whitespace() || *x == 11)), ("isupper", |c| ctype(c, u8::is_ascii_uppercase)), ("islower", |c| ctype(c, u8::is_ascii_lowercase)),
    ("ispunct", |c| ctype(c, u8::is_ascii_punctuation)), ("isxdigit", |c| ctype(c, u8::is_ascii_hexdigit)), ("isprint", |c| ctype(c, |x| (32..127).contains(x))),
    ("isgraph", |c| ctype(c, u8::is_ascii_graphic)), ("iscntrl", |c| ctype(c, u8::is_ascii_control)), ("isblank", |c| ctype(c, |x| *x == 32 || *x == 9)), ("isascii", |c| ctype(c, |_| true)),
    ("toupper", |c| { if a(c, 0) < 128 { c.x[0] = (a(c, 0) as u8).to_ascii_uppercase() as u64; } Ok(()) }), ("tolower", |c| { if a(c, 0) < 128 { c.x[0] = (a(c, 0) as u8).to_ascii_lowercase() as u64; } Ok(()) }),
    ("iswalpha", |c| wtype(c, char::is_alphabetic)), ("iswdigit", |c| wtype(c, |x| x.is_ascii_digit())), ("iswalnum", |c| wtype(c, char::is_alphanumeric)), ("iswspace", |c| wtype(c, char::is_whitespace)),
    ("iswupper", |c| wtype(c, char::is_uppercase)), ("iswlower", |c| wtype(c, char::is_lowercase)), ("iswpunct", |c| wtype(c, |x| x.is_ascii_punctuation())), ("iswprint", |c| wtype(c, |x| !x.is_control())),
    ("iswcntrl", |c| wtype(c, char::is_control)), ("iswxdigit", |c| wtype(c, |x| x.is_ascii_hexdigit())), ("iswblank", |c| wtype(c, |x| x == ' ' || x == '\t')),
    ("towupper", |c| { let r = char::from_u32(a(c, 0) as u32).and_then(|x| x.to_uppercase().next()); let v = r.map_or(a(c, 0), |x| x as u64); ret(c, v) }),
    ("towlower", |c| { let r = char::from_u32(a(c, 0) as u32).and_then(|x| x.to_lowercase().next()); let v = r.map_or(a(c, 0), |x| x as u64); ret(c, v) }),
    // Wide and multibyte (UTF-8).
    ("wcslen", |c| { let p = a(c, 0); let n = (0u64..).find(|i| read::<u32>(p + 4 * i) == 0).unwrap_or(0); ret(c, n) }),
    ("wmemcpy", |c| { copy(a(c, 0), a(c, 1), a(c, 2) * 4); Ok(()) }), ("wmemmove", |c| { copy(a(c, 0), a(c, 1), a(c, 2) * 4); Ok(()) }),
    ("wmemset", |c| { for i in 0..a(c, 2) { write(a(c, 0) + 4 * i, &(a(c, 1) as u32).to_le_bytes()); } Ok(()) }),
    ("wmemcmp", |c| { let r = (0..a(c, 2)).map(|i| read::<i32>(a(c, 0) + 4 * i).cmp(&read(a(c, 1) + 4 * i)) as i32).find(|x| *x != 0); reti(c, r.unwrap_or(0)) }),
    ("wmemchr", |c| { let (p, k) = (a(c, 0), a(c, 1) as u32); let r = (0..a(c, 2)).find(|i| read::<u32>(p + 4 * i) == k).map_or(0, |i| p + 4 * i); ret(c, r) }),
    ("wcscmp", |c| { let r = crate::fmt::wide(a(c, 0)).cmp(&crate::fmt::wide(a(c, 1))) as i32; reti(c, r) }), ("wcscoll", |c| { let r = crate::fmt::wide(a(c, 0)).cmp(&crate::fmt::wide(a(c, 1))) as i32; reti(c, r) }),
    ("btowc", |c| { if a(c, 0) >= 128 { c.x[0] = u64::MAX; } Ok(()) }), ("wctob", |c| { if a(c, 0) >= 128 { c.x[0] = u64::MAX; } Ok(()) }),
    ("mbrtowc", mbrtowc), ("mbtowc", mbrtowc), ("mbrlen", |c| { c.x[2] = c.x[1]; c.x[1] = c.x[0]; c.x[0] = 0; mbrtowc(c) }),
    ("wcrtomb", wcrtomb), ("wctomb", wcrtomb),
    ("mbsrtowcs", |c| { let n = a(c, 2); c.x[3] = n; c.x[2] = u64::MAX; mbsn(c) }), ("mbsnrtowcs", mbsn),
    ("mbstowcs", |c| { let s = String::from_utf8_lossy(&cbytes(a(c, 1))).into_owned(); let (d, n) = (a(c, 0), a(c, 2)); let k = put_wide(d, n, &s); ret(c, k) }),
    ("wcsnrtombs", |c| { let n = a(c, 3); c.x[2] = n; wcsr(c) }), ("wcsrtombs", wcsr),
    ("__ctype_get_mb_cur_max", |c| reti(c, 4)), ("mbsinit", |c| reti(c, 1)),
    ("strxfrm", |c| { let s = cbytes(a(c, 1)); let (p, n) = (a(c, 0), a(c, 2)); to_buf(c, p, n, &s) }), ("strxfrm_l", |c| { let s = cbytes(a(c, 1)); let (p, n) = (a(c, 0), a(c, 2)); to_buf(c, p, n, &s) }), ("strcoll_l", |c| { let r = strcmp(a(c, 0), a(c, 1), u64::MAX, false); reti(c, r) }),
    // Locale: always C.UTF-8.
    ("setlocale", |c| { static S: OnceLock<u64> = OnceLock::new(); let p = *S.get_or_init(|| leak("C.UTF-8")); ret(c, p) }),
    ("newlocale", |c| ret(c, 1)), ("duplocale", |c| ret(c, 1)), ("uselocale", |c| ret(c, 1)), ("freelocale", |_| Ok(())),
    ("localeconv", |c| { static S: OnceLock<u64> = OnceLock::new(); let p = *S.get_or_init(|| { let p = rt::malloc(128, 16, true); let e = leak(""); for i in 0..10 { write(p + 8 * i, &e.to_le_bytes()); } write(p, &leak(".").to_le_bytes()); p }); ret(c, p) }),
    ("nl_langinfo", |c| { let r = leak("UTF-8"); ret(c, r) }),
    // Formatting.
    ("snprintf", |c| { let s = printf(&cbytes(a(c, 2)), &mut Va::regs(c, 3)); let (p, n) = (a(c, 0), a(c, 1)); to_buf(c, p, n, &s) }),
    ("vsnprintf", |c| { let s = printf(&cbytes(a(c, 2)), &mut Va::list(a(c, 3))); let (p, n) = (a(c, 0), a(c, 1)); to_buf(c, p, n, &s) }),
    ("__snprintf_chk", |c| { let s = printf(&cbytes(a(c, 4)), &mut Va::regs(c, 5)); let (p, n) = (a(c, 0), a(c, 1)); to_buf(c, p, n, &s) }),
    ("__vsnprintf_chk", |c| { let s = printf(&cbytes(a(c, 4)), &mut Va::list(a(c, 5))); let (p, n) = (a(c, 0), a(c, 1)); to_buf(c, p, n, &s) }),
    ("sprintf", |c| { let s = printf(&cbytes(a(c, 1)), &mut Va::regs(c, 2)); let p = a(c, 0); to_buf(c, p, u64::MAX, &s) }),
    ("vsprintf", |c| { let s = printf(&cbytes(a(c, 1)), &mut Va::list(a(c, 2))); let p = a(c, 0); to_buf(c, p, u64::MAX, &s) }),
    ("__sprintf_chk", |c| { let s = printf(&cbytes(a(c, 3)), &mut Va::regs(c, 4)); let p = a(c, 0); to_buf(c, p, u64::MAX, &s) }),
    ("__vsprintf_chk", |c| { let s = printf(&cbytes(a(c, 3)), &mut Va::list(a(c, 4))); let p = a(c, 0); to_buf(c, p, u64::MAX, &s) }),
    ("asprintf", |c| { let s = printf(&cbytes(a(c, 1)), &mut Va::regs(c, 2)); write(a(c, 0), &strdup(&s).to_le_bytes()); reti(c, s.len() as i32) }),
    ("vasprintf", |c| { let s = printf(&cbytes(a(c, 1)), &mut Va::list(a(c, 2))); write(a(c, 0), &strdup(&s).to_le_bytes()); reti(c, s.len() as i32) }),
    ("sscanf", |c| { let r = scanf(&cbytes(a(c, 0)), &cbytes(a(c, 1)), &mut Va::regs(c, 2)); reti(c, r) }),
    ("vsscanf", |c| { let r = scanf(&cbytes(a(c, 0)), &cbytes(a(c, 1)), &mut Va::list(a(c, 2))); reti(c, r) }),
    // Logging.
    ("__android_log_write", |c| { let (p, t, m) = (a(c, 0) as i32, a(c, 1), cbytes(a(c, 2))); log(c, p, t, &m) }),
    ("__android_log_buf_write", |c| { let (p, t, m) = (a(c, 1) as i32, a(c, 2), cbytes(a(c, 3))); log(c, p, t, &m) }),
    ("__android_log_print", |c| { let m = printf(&cbytes(a(c, 2)), &mut Va::regs(c, 3)); let (p, t) = (a(c, 0) as i32, a(c, 1)); log(c, p, t, &m) }),
    ("__android_log_vprint", |c| { let m = printf(&cbytes(a(c, 2)), &mut Va::list(a(c, 3))); let (p, t) = (a(c, 0) as i32, a(c, 1)); log(c, p, t, &m) }),
    ("__android_log_is_loggable", |c| reti(c, 1)),
    ("__android_log_assert", |c| { let m = if a(c, 2) == 0 { cstr(a(c, 0)) } else { String::from_utf8_lossy(&printf(&cbytes(a(c, 2)), &mut Va::regs(c, 3))).into_owned() }; Err(Trap::Abort(m)) }),
    ("android_set_abort_message", |c| { let m = cbytes(a(c, 0)); log(c, 7, 0, &m) }),
    ("syslog", |_| Ok(())), ("openlog", |_| Ok(())), ("closelog", |_| Ok(())),
    // Process.
    ("abort", abort),
    ("exit", |c| Err(Trap::Exit(a(c, 0) as i32))), ("_exit", |c| Err(Trap::Exit(a(c, 0) as i32))), ("_Exit", |c| Err(Trap::Exit(a(c, 0) as i32))),
    ("__assert", |c| Err(Trap::Abort(format!("{}:{}: {}", cstr(a(c, 0)), a(c, 1), cstr(a(c, 2)))))),
    ("__assert2", |c| Err(Trap::Abort(format!("{}:{}: {}: {}", cstr(a(c, 0)), a(c, 1), cstr(a(c, 2)), cstr(a(c, 3)))))),
    ("__stack_chk_fail", |_| Err(Trap::Abort("stack corruption detected".into()))),
    ("__fortify_fail", |_| Err(Trap::Abort("FORTIFY failure".into()))),
    // Exit handlers never run: the host process ends without unloading libraries.
    ("atexit", |c| reti(c, 0)), ("__cxa_atexit", |c| reti(c, 0)), ("__cxa_finalize", |_| Ok(())), ("__cxa_thread_atexit_impl", |c| reti(c, 0)), ("__register_atfork", |c| reti(c, 0)), ("pthread_atfork", |c| reti(c, 0)),
    ("__errno", |c| ret(c, rt::errno_ptr())),
    ("getpid", |c| reti(c, crate::fork::pid())), ("getppid", |c| reti(c, crate::fork::ppid())), ("gettid", |c| reti(c, rt::tid() as i32)),
    ("getuid", |c| reti(c, 10000)), ("geteuid", |c| reti(c, 10000)), ("getgid", |c| reti(c, 10000)), ("getegid", |c| reti(c, 10000)),
    ("getenv", |c| ret(c, 0)), ("secure_getenv", |c| ret(c, 0)), ("setenv", |c| reti(c, 0)), ("unsetenv", |c| reti(c, 0)), ("putenv", |c| reti(c, 0)),
    ("getprogname", |c| { let r = leak("droine"); ret(c, r) }),
    ("getauxval", |c| { let v = match a(c, 0) { 6 => 4096, 16 => 0x183, 17 => 100, _ => 0 }; ret(c, v) }),
    ("getpagesize", |c| reti(c, 4096)),
    ("sysconf", |c| { let v: i64 = match a(c, 0) { 39 | 40 => 4096, 96 | 97 => std::thread::available_parallelism().map_or(1, |n| n.get() as i64), 98 => 1 << 20, 99 => 1 << 19, 6 => 100, 4 => 1024, _ => -1 }; ret(c, v as u64) }),
    ("__system_property_get", |c| { let v = match cstr(a(c, 0)).as_str() { "ro.build.version.sdk" => "34", "ro.build.version.release" => "14", "ro.product.cpu.abi" => "arm64-v8a", "ro.product.model" => "SM-S942B", "ro.product.manufacturer" | "ro.product.brand" => "samsung", "ro.product.device" | "ro.product.name" => "m1", _ => "" }; write(a(c, 1), v.as_bytes()); write(a(c, 1) + v.len() as u64, &[0]); reti(c, v.len() as i32) }),
    ("__system_property_find", |c| ret(c, 0)), ("android_get_device_api_level", |c| reti(c, 34)),
    ("getrusage", |c| { fill(a(c, 1), 0, 144); reti(c, 0) }), ("getrlimit", |c| { write(a(c, 1), &[0xff; 16]); reti(c, 0) }), ("setrlimit", |c| reti(c, 0)),
    ("prlimit64", |c| { if a(c, 3) != 0 { write(a(c, 3), &[0xff; 16]); } reti(c, 0) }), ("prlimit", |c| { if a(c, 3) != 0 { write(a(c, 3), &[0xff; 16]); } reti(c, 0) }), ("getpriority", |c| reti(c, 0)), ("setpriority", |c| reti(c, 0)), ("prctl", |c| reti(c, 0)),
    ("uname", |c| { let p = a(c, 0); fill(p, 0, 390); for (i, s) in ["Linux", "localhost", "5.10.0", "#1", "aarch64"].iter().enumerate() { write(p + 65 * i as u64, s.as_bytes()); } reti(c, 0) }),
    ("sigaction", |c| { let r = crate::signals::sigaction(a(c, 0), a(c, 1), a(c, 2), false); reti(c, r) }), ("signal", |c| { let r = crate::signals::signal(a(c, 0), a(c, 1)); ret(c, r) }), ("sigprocmask", |c| reti(c, 0)), ("pthread_sigmask", |c| reti(c, 0)), ("sigaltstack", |c| reti(c, 0)),
    ("sigemptyset", |c| { fill(a(c, 0), 0, 8); reti(c, 0) }), ("sigfillset", |c| { fill(a(c, 0), 0xff, 8); reti(c, 0) }), ("sigaddset", |c| reti(c, 0)), ("sigdelset", |c| reti(c, 0)),
    ("raise", |c| { let sig = a(c, 0); let from = c.x[30]; if c.raise_signal(sig, -6i32 as u32, from) { Ok(()) } else { Err(Trap::Abort(format!("raise({sig})"))) } }), ("kill", |c| if let Some(r) = crate::fork::kill(a(c, 0) as i32, a(c, 1) as i32) { reti(c, r as i32) } else if a(c, 1) == 0 { reti(c, 0) } else { Err(Trap::Abort(format!("kill({})", a(c, 1)))) }), ("tgkill", |c| Err(Trap::Abort(format!("tgkill({})", a(c, 2))))),
    ("syscall", |c| { let x = c.x; raw_syscall(c, x[0], [x[1], x[2], x[3], x[4], x[5], x[6]]) }),
    ("setjmp", setjmp), ("_setjmp", setjmp), ("sigsetjmp", setjmp), ("longjmp", longjmp), ("_longjmp", longjmp), ("siglongjmp", longjmp),
    // Time.
    ("time", |c| { let t = unix().as_secs(); if a(c, 0) != 0 { write(a(c, 0), &t.to_le_bytes()); } ret(c, t) }),
    ("clock", |c| ret(c, monotonic_nanos() / 1000)), ("clock_gettime", clock_gettime),
    ("clock_getres", |c| { put_time(a(c, 1), 0, 1); reti(c, 0) }),
    ("gettimeofday", |c| { let t = unix(); put_time(a(c, 0), t.as_secs(), t.subsec_micros() as u64); reti(c, 0) }),
    ("nanosleep", |c| { std::thread::sleep(timespec(a(c, 0))); reti(c, 0) }),
    ("clock_nanosleep", |c| { let mut d = timespec(a(c, 2)); if a(c, 1) & 1 != 0 { d = d.saturating_sub(if a(c, 0) == 0 { unix() } else { Duration::from_nanos(monotonic_nanos()) }); } std::thread::sleep(d); reti(c, 0) }),
    ("usleep", |c| { std::thread::sleep(Duration::from_micros(a(c, 0) as u32 as u64)); reti(c, 0) }), ("sleep", |c| { std::thread::sleep(Duration::from_secs(a(c, 0) as u32 as u64)); reti(c, 0) }),
    ("gmtime_r", |c| { let (t, p) = (read(a(c, 0)), a(c, 1)); tm(c, t, p) }), ("localtime_r", |c| { let (t, p) = (read(a(c, 0)), a(c, 1)); tm(c, t, p) }),
    ("gmtime", |c| { let t = read(a(c, 0)); tm(c, t, static_tm()) }), ("localtime", |c| { let t = read(a(c, 0)); tm(c, t, static_tm()) }),
    ("mktime", mktime), ("timegm", mktime), ("timelocal", mktime), ("tzset", |_| Ok(())),
    ("ctime_r", |c| { let (t, b) = (read(a(c, 0)), a(c, 1)); tm(c, t, static_tm())?; asctime(c, static_tm(), b) }),
    ("ctime", |c| { let t = read(a(c, 0)); tm(c, t, static_tm())?; let b = static_text(); asctime(c, static_tm(), b) }),
    ("asctime_r", |c| { let (p, b) = (a(c, 0), a(c, 1)); asctime(c, p, b) }), ("asctime", |c| { let p = a(c, 0); let b = static_text(); asctime(c, p, b) }),
    ("difftime", |c| { c.v[0] = ((a(c, 0) as i64 - a(c, 1) as i64) as f64).to_bits() as u128; Ok(()) }),
    ("strftime", |c| { let s = strftime(&cbytes(a(c, 2)), a(c, 3)); let (p, n) = (a(c, 0), a(c, 1)); if s.len() as u64 >= n { return ret(c, 0); } to_buf(c, p, n, &s) }),
    ("strftime_l", |c| { let s = strftime(&cbytes(a(c, 2)), a(c, 3)); let (p, n) = (a(c, 0), a(c, 1)); if s.len() as u64 >= n { return ret(c, 0); } to_buf(c, p, n, &s) }),
    // Random.
    ("rand", rand), ("random", rand), ("lrand48", rand),
    ("rand_r", |c| { let s = read::<u32>(a(c, 0)).wrapping_mul(1_103_515_245).wrapping_add(12345); write(a(c, 0), &s.to_le_bytes()); reti(c, (s >> 1) as i32) }),
    ("srand", |c| { rand_state().store(a(c, 0), SeqCst); Ok(()) }), ("srandom", |c| { rand_state().store(a(c, 0), SeqCst); Ok(()) }), ("srand48", |c| { rand_state().store(a(c, 0), SeqCst); Ok(()) }),
    ("drand48", |c| { c.v[0] = ((random() >> 11) as f64 / (1u64 << 53) as f64).to_bits() as u128; Ok(()) }),
    ("arc4random", |c| ret(c, random() as u32 as u64)), ("arc4random_uniform", |c| { let n = (a(c, 0) as u32).max(1) as u64; ret(c, random() % n) }),
    ("arc4random_buf", |c| { for i in 0..a(c, 1) { write(a(c, 0) + i, &[random() as u8]); } Ok(()) }), ("getentropy", |c| { for i in 0..a(c, 1) { write(a(c, 0) + i, &[random() as u8]); } reti(c, 0) }),
    ("getrandom", |c| { for i in 0..a(c, 1) { write(a(c, 0) + i, &[random() as u8]); } let n = a(c, 1); ret(c, n) }),
    // Algorithms.
    ("qsort", |c| { let (b, n, s, f) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3)); sort(c, b, n, s, f, None) }),
    ("qsort_r", |c| { let (b, n, s, f, g) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3), a(c, 4)); sort(c, b, n, s, f, Some(g)) }),
    ("bsearch", bsearch),
    ("abs", |c| { let r = (a(c, 0) as i32).wrapping_abs(); reti(c, r) }), ("labs", |c| { let r = (a(c, 0) as i64).wrapping_abs(); ret(c, r as u64) }), ("llabs", |c| { let r = (a(c, 0) as i64).wrapping_abs(); ret(c, r as u64) }),
    ("div", |c| { let (x, y) = (a(c, 0) as i32, a(c, 1) as i32); if y == 0 { return reti(c, 0); } ret(c, x.wrapping_div(y) as u32 as u64 | (x.wrapping_rem(y) as u32 as u64) << 32) }),
    ("ldiv", |c| { let (x, y) = (a(c, 0) as i64, a(c, 1) as i64); if y == 0 { return reti(c, 0); } c.x[1] = x.wrapping_rem(y) as u64; ret(c, x.wrapping_div(y) as u64) }),
    ("ffs", |c| { let x = a(c, 0) as u32; reti(c, if x == 0 { 0 } else { x.trailing_zeros() as i32 + 1 }) }),
    // Dynamic loading.
    ("dlopen", dlopen), ("__loader_dlopen", dlopen), ("__loader_android_dlopen_ext", dlopen), ("__loader_dlsym", dlsym), ("__loader_dladdr", dladdr), ("android_dlopen_ext", dlopen), ("dlsym", dlsym), ("dlclose", |c| reti(c, 0)), ("dladdr", dladdr),
    ("dlerror", |c| { let e = dlerr().lock().unwrap_or_else(|e| e.into_inner()).take(); ret(c, e.unwrap_or(0)) }),
    ("dl_iterate_phdr", iterate_phdr),
    ("__droine_tlsdesc", |c| { let (m, o): (u64, u64) = (read(read::<u64>(a(c, 0) + 8)), read(read::<u64>(a(c, 0) + 8) + 8)); let r = rt::tls_block(m).wrapping_add(o).wrapping_sub(rt::tp()); ret(c, r) }),
    ("__tls_get_addr", |c| { let (m, o): (u64, u64) = (read(a(c, 0)), read(a(c, 0) + 8)); let r = rt::tls_block(m) + o; ret(c, r) }),
];

fn strncpy(c: &mut Cpu) -> R {
    let (d, s, n) = (a(c, 0), a(c, 1), a(c, 2));
    let mut end = false;
    for i in 0..n {
        let x = if end { 0 } else { read::<u8>(s + i) };
        end |= x == 0;
        write(d + i, &[x]);
    }
    Ok(())
}
fn strncat(c: &mut Cpu) -> R {
    let mut s = cbytes(a(c, 1));
    s.truncate(a(c, 2) as usize);
    s.push(0);
    let d = a(c, 0);
    write(d + strlen(d) as u64, &s);
    Ok(())
}
fn strlcpy(c: &mut Cpu) -> R {
    let s = cbytes(a(c, 1));
    let (p, n) = (a(c, 0), a(c, 2));
    to_buf(c, p, n, &s)
}
fn strlcat(c: &mut Cpu) -> R {
    let (d, n) = (a(c, 0), a(c, 2));
    let have = (strlen(d) as u64).min(n);
    let s = cbytes(a(c, 1));
    to_buf(c, d + have, n - have, &s)?;
    ret(c, have + s.len() as u64)
}
fn bsearch(c: &mut Cpu) -> R {
    let (key, base, mut n, size, f) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3), a(c, 4));
    let mut lo = 0;
    while n > 0 {
        let mid = lo + n / 2;
        let p = base + mid * size;
        match c.call(f, &[key, p])? as i32 {
            0 => return ret(c, p),
            x if x < 0 => n /= 2,
            _ => {
                n -= n / 2 + 1;
                lo = mid + 1;
            }
        }
    }
    ret(c, 0)
}
fn mktime(c: &mut Cpu) -> R {
    let p = a(c, 0);
    let t = |i: u64| read::<i32>(p + 4 * i) as i64;
    let y = t(5) + 1900 + t(4).div_euclid(12);
    let s = days(y, t(4).rem_euclid(12) + 1, 1) * 86400
        + (t(3) - 1) * 86400
        + t(2) * 3600
        + t(1) * 60
        + t(0);
    tm(c, s, p)?;
    ret(c, s as u64)
}
fn mbrtowc(c: &mut Cpu) -> R {
    let (d, s, n) = (a(c, 0), a(c, 1), a(c, 2));
    if s == 0 || n == 0 {
        return ret(c, if s == 0 { 0 } else { -2i64 as u64 });
    }
    let lead: u8 = read(s);
    let len = match lead {
        0..=0x7f => 1,
        0xc2..=0xdf => 2,
        0xe0..=0xef => 3,
        0xf0..=0xf4 => 4,
        _ => return fail(c, 84),
    };
    if len > n {
        return ret(c, -2i64 as u64);
    }
    let b = bytes(s, len as usize);
    match std::str::from_utf8(&b).ok().and_then(|t| t.chars().next()) {
        Some(ch) => {
            if d != 0 {
                write(d, &(ch as u32).to_le_bytes());
            }
            ret(c, if ch == '\0' { 0 } else { len })
        }
        None => fail(c, 84),
    }
}
fn wcrtomb(c: &mut Cpu) -> R {
    let (d, w) = (a(c, 0), a(c, 1) as u32);
    if d == 0 {
        return ret(c, 1);
    }
    match char::from_u32(w) {
        Some(ch) => {
            let mut b = [0; 4];
            let n = ch.encode_utf8(&mut b).len();
            write(d, &b[..n]);
            ret(c, n as u64)
        }
        None => fail(c, 84),
    }
}
/// Stores up to `n` wide characters, terminated if they fit; returns the count.
fn put_wide(d: u64, n: u64, s: &str) -> u64 {
    let total = s.chars().count() as u64;
    if d == 0 {
        return total;
    }
    for (i, ch) in s.chars().take(n as usize).enumerate() {
        write(d + 4 * i as u64, &(ch as u32).to_le_bytes());
    }
    if total < n {
        write(d + 4 * total, &[0; 4]);
    }
    total.min(n)
}
/// mbsnrtowcs(dst, src**, nms, len).
fn mbsn(c: &mut Cpu) -> R {
    let (d, sp, nms, len) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3));
    let s: u64 = read(sp);
    let mut b = vec![];
    while (b.len() as u64) < nms {
        match read::<u8>(s + b.len() as u64) {
            0 => break,
            x => b.push(x),
        }
    }
    let Ok(t) = std::str::from_utf8(&b) else {
        return fail(c, 84);
    };
    let k = put_wide(d, len, t);
    if d != 0 {
        let used: usize = t.chars().take(k as usize).map(char::len_utf8).sum();
        let done = used == b.len() && (b.len() as u64) < nms && k < len;
        let next = if done { 0 } else { s + used as u64 };
        write(sp, &next.to_le_bytes());
    }
    ret(c, k)
}
/// wcsrtombs(dst, src**, len).
fn wcsr(c: &mut Cpu) -> R {
    let (d, sp, len) = (a(c, 0), a(c, 1), a(c, 2));
    let t = crate::fmt::wide(read(sp));
    if d == 0 {
        return ret(c, t.len() as u64);
    }
    let mut n = 0u64;
    for ch in t.chars() {
        if n + ch.len_utf8() as u64 > len {
            return ret(c, n);
        }
        let mut b = [0; 4];
        write(d + n, ch.encode_utf8(&mut b).as_bytes());
        n += ch.len_utf8() as u64;
    }
    if n < len {
        write(d + n, &[0]);
        write(sp, &0u64.to_le_bytes());
    }
    ret(c, n)
}

// ---- libm ----

fn d1(c: &mut Cpu, f: fn(f64) -> f64) -> R {
    c.v[0] = f(f64::from_bits(c.v[0] as u64)).to_bits() as u128;
    Ok(())
}
fn f1(c: &mut Cpu, f: fn(f32) -> f32) -> R {
    c.v[0] = f(f32::from_bits(c.v[0] as u32)).to_bits() as u128;
    Ok(())
}
fn d2(c: &mut Cpu, f: fn(f64, f64) -> f64) -> R {
    c.v[0] = f(f64::from_bits(c.v[0] as u64), f64::from_bits(c.v[1] as u64)).to_bits() as u128;
    Ok(())
}
fn f2(c: &mut Cpu, f: fn(f32, f32) -> f32) -> R {
    c.v[0] = f(f32::from_bits(c.v[0] as u32), f32::from_bits(c.v[1] as u32)).to_bits() as u128;
    Ok(())
}
fn dd(c: &Cpu) -> f64 {
    f64::from_bits(c.v[0] as u64)
}
fn ff(c: &Cpu) -> f32 {
    f32::from_bits(c.v[0] as u32)
}
fn put_d(c: &mut Cpu, v: f64) -> R {
    c.v[0] = v.to_bits() as u128;
    Ok(())
}
fn put_f(c: &mut Cpu, v: f32) -> R {
    c.v[0] = v.to_bits() as u128;
    Ok(())
}

#[rustfmt::skip]
const MATH: &[Entry] = &[
    ("sin", |c| d1(c, libm::sin)), ("cos", |c| d1(c, libm::cos)), ("tan", |c| d1(c, libm::tan)), ("asin", |c| d1(c, libm::asin)), ("acos", |c| d1(c, libm::acos)), ("atan", |c| d1(c, libm::atan)),
    ("sinh", |c| d1(c, libm::sinh)), ("cosh", |c| d1(c, libm::cosh)), ("tanh", |c| d1(c, libm::tanh)), ("asinh", |c| d1(c, libm::asinh)), ("acosh", |c| d1(c, libm::acosh)), ("atanh", |c| d1(c, libm::atanh)),
    ("exp", |c| d1(c, libm::exp)), ("exp2", |c| d1(c, libm::exp2)), ("expm1", |c| d1(c, libm::expm1)), ("log", |c| d1(c, libm::log)), ("log2", |c| d1(c, libm::log2)), ("log10", |c| d1(c, libm::log10)), ("log1p", |c| d1(c, libm::log1p)),
    ("sqrt", |c| d1(c, f64::sqrt)), ("cbrt", |c| d1(c, libm::cbrt)), ("floor", |c| d1(c, f64::floor)), ("ceil", |c| d1(c, f64::ceil)), ("trunc", |c| d1(c, f64::trunc)), ("round", |c| d1(c, f64::round)),
    ("rint", |c| d1(c, f64::round_ties_even)), ("nearbyint", |c| d1(c, f64::round_ties_even)), ("fabs", |c| d1(c, f64::abs)), ("erf", |c| d1(c, libm::erf)), ("erfc", |c| d1(c, libm::erfc)), ("tgamma", |c| d1(c, libm::tgamma)), ("lgamma", |c| d1(c, libm::lgamma)),
    ("pow", |c| d2(c, libm::pow)), ("atan2", |c| d2(c, libm::atan2)), ("fmod", |c| d2(c, libm::fmod)), ("remainder", |c| d2(c, libm::remainder)), ("hypot", |c| d2(c, libm::hypot)), ("fmin", |c| d2(c, f64::min)), ("fmax", |c| d2(c, f64::max)), ("fdim", |c| d2(c, libm::fdim)), ("copysign", |c| d2(c, f64::copysign)), ("nextafter", |c| d2(c, libm::nextafter)),
    ("sinf", |c| f1(c, libm::sinf)), ("cosf", |c| f1(c, libm::cosf)), ("tanf", |c| f1(c, libm::tanf)), ("asinf", |c| f1(c, libm::asinf)), ("acosf", |c| f1(c, libm::acosf)), ("atanf", |c| f1(c, libm::atanf)),
    ("sinhf", |c| f1(c, libm::sinhf)), ("coshf", |c| f1(c, libm::coshf)), ("tanhf", |c| f1(c, libm::tanhf)), ("asinhf", |c| f1(c, libm::asinhf)), ("acoshf", |c| f1(c, libm::acoshf)), ("atanhf", |c| f1(c, libm::atanhf)),
    ("expf", |c| f1(c, libm::expf)), ("exp2f", |c| f1(c, libm::exp2f)), ("expm1f", |c| f1(c, libm::expm1f)), ("logf", |c| f1(c, libm::logf)), ("log2f", |c| f1(c, libm::log2f)), ("log10f", |c| f1(c, libm::log10f)), ("log1pf", |c| f1(c, libm::log1pf)),
    ("sqrtf", |c| f1(c, f32::sqrt)), ("cbrtf", |c| f1(c, libm::cbrtf)), ("floorf", |c| f1(c, f32::floor)), ("ceilf", |c| f1(c, f32::ceil)), ("truncf", |c| f1(c, f32::trunc)), ("roundf", |c| f1(c, f32::round)), ("rintf", |c| f1(c, f32::round_ties_even)), ("nearbyintf", |c| f1(c, f32::round_ties_even)), ("fabsf", |c| f1(c, f32::abs)), ("erff", |c| f1(c, libm::erff)), ("erfcf", |c| f1(c, libm::erfcf)), ("tgammaf", |c| f1(c, libm::tgammaf)), ("lgammaf", |c| f1(c, libm::lgammaf)),
    ("powf", |c| f2(c, libm::powf)), ("atan2f", |c| f2(c, libm::atan2f)), ("fmodf", |c| f2(c, libm::fmodf)), ("remainderf", |c| f2(c, libm::remainderf)), ("hypotf", |c| f2(c, libm::hypotf)), ("fminf", |c| f2(c, f32::min)), ("fmaxf", |c| f2(c, f32::max)), ("fdimf", |c| f2(c, libm::fdimf)), ("copysignf", |c| f2(c, f32::copysign)), ("nextafterf", |c| f2(c, libm::nextafterf)),
    ("fma", |c| { let r = dd(c).mul_add(f64::from_bits(c.v[1] as u64), f64::from_bits(c.v[2] as u64)); put_d(c, r) }), ("fmaf", |c| { let r = ff(c).mul_add(f32::from_bits(c.v[1] as u32), f32::from_bits(c.v[2] as u32)); put_f(c, r) }),
    ("lround", |c| { let r = dd(c).round() as i64; ret(c, r as u64) }), ("llround", |c| { let r = dd(c).round() as i64; ret(c, r as u64) }), ("lrint", |c| { let r = dd(c).round_ties_even() as i64; ret(c, r as u64) }), ("llrint", |c| { let r = dd(c).round_ties_even() as i64; ret(c, r as u64) }),
    ("lroundf", |c| { let r = ff(c).round() as i64; ret(c, r as u64) }), ("llroundf", |c| { let r = ff(c).round() as i64; ret(c, r as u64) }), ("lrintf", |c| { let r = ff(c).round_ties_even() as i64; ret(c, r as u64) }), ("llrintf", |c| { let r = ff(c).round_ties_even() as i64; ret(c, r as u64) }),
    ("ldexp", |c| { let r = libm::ldexp(dd(c), a(c, 0) as i32); put_d(c, r) }), ("scalbn", |c| { let r = libm::ldexp(dd(c), a(c, 0) as i32); put_d(c, r) }), ("ldexpf", |c| { let r = libm::ldexpf(ff(c), a(c, 0) as i32); put_f(c, r) }), ("scalbnf", |c| { let r = libm::ldexpf(ff(c), a(c, 0) as i32); put_f(c, r) }),
    ("frexp", |c| { let (m, e) = libm::frexp(dd(c)); write(a(c, 0), &e.to_le_bytes()); put_d(c, m) }), ("frexpf", |c| { let (m, e) = libm::frexpf(ff(c)); write(a(c, 0), &e.to_le_bytes()); put_f(c, m) }),
    ("modf", |c| { let (f, i) = libm::modf(dd(c)); write(a(c, 0), &i.to_le_bytes()); put_d(c, f) }), ("modff", |c| { let (f, i) = libm::modff(ff(c)); write(a(c, 0), &i.to_le_bytes()); put_f(c, f) }),
    ("sincos", |c| { let (s, k) = libm::sincos(dd(c)); write(a(c, 0), &s.to_le_bytes()); write(a(c, 1), &k.to_le_bytes()); Ok(()) }), ("sincosf", |c| { let (s, k) = libm::sincosf(ff(c)); write(a(c, 0), &s.to_le_bytes()); write(a(c, 1), &k.to_le_bytes()); Ok(()) }),
    ("ilogb", |c| { let r = libm::ilogb(dd(c)); reti(c, r) }), ("ilogbf", |c| { let r = libm::ilogbf(ff(c)); reti(c, r) }), ("logb", |c| { let r = libm::ilogb(dd(c)) as f64; put_d(c, r) }), ("logbf", |c| { let r = libm::ilogbf(ff(c)) as f32; put_f(c, r) }),
    ("__isfinite", |c| { let r = dd(c).is_finite(); reti(c, r as i32) }), ("__isinf", |c| { let r = dd(c).is_infinite(); reti(c, r as i32) }), ("isnan", |c| { let r = dd(c).is_nan(); reti(c, r as i32) }), ("isinf", |c| { let r = dd(c).is_infinite(); reti(c, r as i32) }), ("__isnanf", |c| { let r = ff(c).is_nan(); reti(c, r as i32) }),
    ("fesetround", |c| reti(c, 0)), ("fegetround", |c| reti(c, 0)), ("feclearexcept", |c| reti(c, 0)), ("fetestexcept", |c| reti(c, 0)), ("feraiseexcept", |c| reti(c, 0)), ("fegetenv", |c| reti(c, 0)), ("fesetenv", |c| reti(c, 0)),
];

// ---- pthread ----

/// Mutex layout used here: lock word at 4, owner at 8, depth at 12; the type stays at 0.
fn mutex_lock(m: u64, deadline: Option<Instant>) -> i32 {
    let kind = read::<u32>(m) >> 14 & 3;
    let me = rt::tid();
    if kind != 0 && rt::word(m + 8).load(SeqCst) == me {
        if kind == 2 {
            return 35; // EDEADLK
        }
        rt::word(m + 12).fetch_add(1, SeqCst);
        return 0;
    }
    if !rt::lock(m + 4, deadline) {
        return ETIMEDOUT;
    }
    rt::word(m + 8).store(me, SeqCst);
    0
}
fn mutex_unlock(m: u64) -> i32 {
    if read::<u32>(m) >> 14 & 3 != 0 && rt::word(m + 12).load(SeqCst) > 0 {
        rt::word(m + 12).fetch_sub(1, SeqCst);
        return 0;
    }
    rt::word(m + 8).store(0, SeqCst);
    rt::unlock(m + 4);
    0
}
fn mutex_trylock(m: u64) -> i32 {
    if rt::word(m + 8).load(SeqCst) == rt::tid() {
        return if read::<u32>(m) >> 14 & 3 == 1 {
            mutex_lock(m, None)
        } else {
            EBUSY
        };
    }
    if rt::word(m + 4)
        .compare_exchange(0, 1, SeqCst, SeqCst)
        .is_err()
    {
        return EBUSY;
    }
    rt::word(m + 8).store(rt::tid(), SeqCst);
    0
}
fn until(abs: u64, realtime: bool) -> Duration {
    let now = if realtime {
        unix()
    } else {
        Duration::from_nanos(monotonic_nanos())
    };
    timespec(abs).saturating_sub(now)
}
/// Condition variable: sequence at 0, clock flag at 4.
fn cond_wait(cv: u64, m: u64, t: Option<Duration>) -> i32 {
    let seq = rt::word(cv).load(SeqCst);
    mutex_unlock(m);
    let ok = rt::futex_wait(cv, seq, t);
    mutex_lock(m, None);
    if ok {
        0
    } else {
        ETIMEDOUT
    }
}
fn cond_wake(c: &mut Cpu) -> R {
    rt::word(a(c, 0)).fetch_add(1, SeqCst);
    rt::futex_wake(a(c, 0));
    reti(c, 0)
}
/// Read-write lock: reader count at 4 (u32::MAX is a writer).
fn rw_lock(p: u64, write: bool, block: bool) -> i32 {
    let w = rt::word(p + 4);
    loop {
        let v = w.load(SeqCst);
        let next = match (write, v) {
            (true, 0) => u32::MAX,
            (false, v) if v < u32::MAX - 1 => v + 1,
            _ if !block => return EBUSY,
            _ => {
                rt::futex_wait(p + 4, v, Some(Duration::from_millis(50)));
                continue;
            }
        };
        if w.compare_exchange(v, next, SeqCst, SeqCst).is_ok() {
            return 0;
        }
    }
}
fn rw_unlock(p: u64) -> i32 {
    let w = rt::word(p + 4);
    if w.load(SeqCst) == u32::MAX {
        w.store(0, SeqCst);
    } else {
        w.fetch_sub(1, SeqCst);
    }
    rt::futex_wake(p + 4);
    0
}
fn keys() -> &'static Mutex<Vec<u64>> {
    static K: Mutex<Vec<u64>> = Mutex::new(Vec::new());
    &K
}
/// Destructor of a thread-specific key.
pub fn destructor(k: u32) -> u64 {
    let l = keys().lock().unwrap_or_else(|e| e.into_inner());
    l.get(k as usize - 1).copied().unwrap_or(0)
}
type Handle = std::thread::JoinHandle<u64>;
fn threads() -> &'static Mutex<HashMap<u64, Handle>> {
    static T: OnceLock<Mutex<HashMap<u64, Handle>>> = OnceLock::new();
    T.get_or_init(Default::default)
}
fn pthread_create(c: &mut Cpu) -> R {
    let (out, f, arg) = (a(c, 0), a(c, 2), a(c, 3));
    let (tx, rx) = std::sync::mpsc::channel();
    let (go_tx, go_rx) = std::sync::mpsc::channel::<()>();
    let h = std::thread::Builder::new()
        .stack_size(2 << 20)
        .spawn(move || {
            let _ = tx.send(rt::tp());
            // Wait until the creator has stored the id, as POSIX promises for pthread_self.
            let _ = go_rx.recv();
            let mut cpu = rt::cpu();
            let r = match cpu.call(f, &[arg]) {
                Ok(v) | Err(Trap::ThreadExit(v)) => v,
                Err(Trap::Exit(n)) => {
                    rt_log(
                        4,
                        "droine-native",
                        &format!("native code ended the app with exit({n})"),
                    );
                    std::process::exit(n)
                }
                Err(e @ Trap::Missing(_)) => {
                    // A gap in Droine ends only the thread that ran into it.
                    rt_log(6, "droine-native", &format!("thread ended: {e}"));
                    0
                }
                Err(e) => {
                    rt_log(
                        7,
                        "droine-native",
                        &format!("thread ended: {}", crate::bridge::describe(&e)),
                    );
                    std::process::exit(1)
                }
            };
            rt::thread_exit(&destructor);
            jni::detach();
            r
        });
    match (h, rx.recv()) {
        (Ok(h), Ok(id)) => {
            threads()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .insert(id, h);
            write(out, &id.to_le_bytes());
            let _ = go_tx.send(());
            reti(c, 0)
        }
        _ => reti(c, EAGAIN),
    }
}
fn once(c: &mut Cpu) -> R {
    let (p, f) = (a(c, 0), a(c, 1));
    loop {
        match rt::word(p).compare_exchange(0, 1, SeqCst, SeqCst) {
            Ok(_) => {
                c.call(f, &[])?;
                rt::word(p).store(2, SeqCst);
                rt::futex_wake(p);
                return reti(c, 0);
            }
            Err(2) => return reti(c, 0),
            Err(v) => {
                rt::futex_wait(p, v, None);
            }
        }
    }
}
fn sem_wait(p: u64, t: Option<Duration>) -> bool {
    let end = t.map(|t| Instant::now() + t);
    loop {
        let v = rt::word(p).load(SeqCst);
        if v > 0 {
            if rt::word(p)
                .compare_exchange(v, v - 1, SeqCst, SeqCst)
                .is_ok()
            {
                return true;
            }
            continue;
        }
        let left = end.map(|e| e.saturating_duration_since(Instant::now()));
        if left == Some(Duration::ZERO) {
            return false;
        }
        rt::futex_wait(p, 0, left);
    }
}

#[rustfmt::skip]
const THREADS: &[Entry] = &[
    ("pthread_create", pthread_create),
    ("pthread_join", |c| { let h = threads().lock().unwrap_or_else(|e| e.into_inner()).remove(&a(c, 0)); match h { Some(h) => { let v = h.join().unwrap_or(0); if a(c, 1) != 0 { write(a(c, 1), &v.to_le_bytes()); } reti(c, 0) } None => reti(c, 3) } }),
    ("pthread_detach", |c| { threads().lock().unwrap_or_else(|e| e.into_inner()).remove(&a(c, 0)); reti(c, 0) }),
    ("pthread_exit", |c| Err(Trap::ThreadExit(a(c, 0)))),
    ("pthread_self", |c| ret(c, rt::tp())), ("pthread_equal", |c| { let r = a(c, 0) == a(c, 1); reti(c, r as i32) }),
    ("pthread_gettid_np", |c| reti(c, rt::tid() as i32)), ("pthread_setname_np", |c| reti(c, 0)), ("pthread_getname_np", |c| { write(a(c, 1), &[0]); reti(c, 0) }), ("pthread_kill", |c| reti(c, 0)),
    ("pthread_getschedparam", |c| { fill(a(c, 2), 0, 4); reti(c, 0) }), ("pthread_setschedparam", |c| reti(c, 0)), ("pthread_setschedprio", |c| reti(c, 0)),
    ("sched_yield", |c| { std::thread::yield_now(); reti(c, 0) }), ("sched_get_priority_max", |c| reti(c, 0)), ("sched_get_priority_min", |c| reti(c, 0)), ("sched_setaffinity", |c| reti(c, 0)), ("sched_getaffinity", |c| { fill(a(c, 2), 0, a(c, 1)); let n = std::thread::available_parallelism().map_or(1, |n| n.get()).min(63); write(a(c, 2), &((1u64 << n) - 1).to_le_bytes()); reti(c, 0) }), ("sched_getcpu", |c| reti(c, 0)), ("__sched_cpucount", |c| { let n: u32 = bytes(a(c, 1), a(c, 0) as usize).iter().map(|b| b.count_ones()).sum(); reti(c, n as i32) }),
    ("pthread_attr_init", |c| { fill(a(c, 0), 0, 56); reti(c, 0) }), ("pthread_attr_destroy", |c| reti(c, 0)), ("pthread_attr_setdetachstate", |c| reti(c, 0)), ("pthread_attr_setstacksize", |c| reti(c, 0)), ("pthread_attr_setschedparam", |c| reti(c, 0)), ("pthread_attr_setschedpolicy", |c| reti(c, 0)), ("pthread_attr_setscope", |c| reti(c, 0)), ("pthread_attr_setinheritsched", |c| reti(c, 0)), ("pthread_attr_setguardsize", |c| reti(c, 0)),
    ("pthread_attr_getstacksize", |c| { write(a(c, 1), &rt::stack().1.to_le_bytes()); reti(c, 0) }), ("pthread_attr_getguardsize", |c| { write(a(c, 1), &4096u64.to_le_bytes()); reti(c, 0) }),
    ("pthread_getattr_np", |c| { fill(a(c, 1), 0, 56); reti(c, 0) }),
    ("pthread_attr_getstack", |c| { let (b, n) = rt::stack(); write(a(c, 1), &b.to_le_bytes()); write(a(c, 2), &n.to_le_bytes()); reti(c, 0) }),
    ("pthread_mutex_init", |c| { let k = if a(c, 1) != 0 { read::<u32>(a(c, 1)) } else { 0 }; fill(a(c, 0), 0, 40); write(a(c, 0), &(k << 14).to_le_bytes()); reti(c, 0) }),
    ("pthread_mutex_destroy", |c| reti(c, 0)),
    ("pthread_mutex_lock", |c| { let r = mutex_lock(a(c, 0), None); reti(c, r) }), ("pthread_mutex_unlock", |c| { let r = mutex_unlock(a(c, 0)); reti(c, r) }), ("pthread_mutex_trylock", |c| { let r = mutex_trylock(a(c, 0)); reti(c, r) }),
    ("pthread_mutex_timedlock", |c| { let r = mutex_lock(a(c, 0), Some(Instant::now() + until(a(c, 1), true))); reti(c, r) }),
    ("pthread_mutexattr_init", |c| { fill(a(c, 0), 0, 8); reti(c, 0) }), ("pthread_mutexattr_destroy", |c| reti(c, 0)), ("pthread_mutexattr_settype", |c| { let k = a(c, 1) as u32; write(a(c, 0), &k.to_le_bytes()); reti(c, 0) }), ("pthread_mutexattr_setpshared", |c| reti(c, 0)), ("pthread_mutexattr_setprotocol", |c| reti(c, 0)),
    ("pthread_cond_init", |c| { let k = if a(c, 1) != 0 { read::<u32>(a(c, 1)) } else { 0 }; fill(a(c, 0), 0, 48); write(a(c, 0) + 4, &k.to_le_bytes()); reti(c, 0) }), ("pthread_cond_destroy", |c| reti(c, 0)),
    ("pthread_cond_wait", |c| { let r = cond_wait(a(c, 0), a(c, 1), None); reti(c, r) }),
    ("pthread_cond_timedwait", |c| { let t = until(a(c, 2), read::<u32>(a(c, 0) + 4) == 0); let r = cond_wait(a(c, 0), a(c, 1), Some(t)); reti(c, r) }),
    ("pthread_cond_timedwait_monotonic_np", |c| { let t = until(a(c, 2), false); let r = cond_wait(a(c, 0), a(c, 1), Some(t)); reti(c, r) }),
    ("pthread_cond_clockwait", |c| { let t = until(a(c, 3), a(c, 2) == 0); let r = cond_wait(a(c, 0), a(c, 1), Some(t)); reti(c, r) }),
    ("pthread_cond_timedwait_relative_np", |c| { let t = timespec(a(c, 2)); let r = cond_wait(a(c, 0), a(c, 1), Some(t)); reti(c, r) }),
    ("pthread_cond_signal", cond_wake), ("pthread_cond_broadcast", cond_wake),
    ("pthread_condattr_init", |c| { fill(a(c, 0), 0, 8); reti(c, 0) }), ("pthread_condattr_destroy", |c| reti(c, 0)), ("pthread_condattr_setclock", |c| { let k = a(c, 1) as u32; write(a(c, 0), &k.to_le_bytes()); reti(c, 0) }),
    ("pthread_rwlock_init", |c| { fill(a(c, 0), 0, 56); reti(c, 0) }), ("pthread_rwlock_destroy", |c| reti(c, 0)), ("pthread_rwlock_rdlock", |c| { let r = rw_lock(a(c, 0), false, true); reti(c, r) }), ("pthread_rwlock_wrlock", |c| { let r = rw_lock(a(c, 0), true, true); reti(c, r) }), ("pthread_rwlock_tryrdlock", |c| { let r = rw_lock(a(c, 0), false, false); reti(c, r) }), ("pthread_rwlock_trywrlock", |c| { let r = rw_lock(a(c, 0), true, false); reti(c, r) }), ("pthread_rwlock_unlock", |c| { let r = rw_unlock(a(c, 0)); reti(c, r) }),
    ("pthread_once", once),
    ("pthread_key_create", |c| { let d = a(c, 1); let mut l = keys().lock().unwrap_or_else(|e| e.into_inner()); l.push(d); write(a(c, 0), &(l.len() as u32).to_le_bytes()); drop(l); reti(c, 0) }), ("pthread_key_delete", |c| { if let Some(x) = keys().lock().unwrap_or_else(|e| e.into_inner()).get_mut(a(c, 0) as usize - 1) { *x = 0; } reti(c, 0) }),
    ("pthread_getspecific", |c| { let r = rt::getspecific(a(c, 0) as u32); ret(c, r) }), ("pthread_setspecific", |c| { rt::setspecific(a(c, 0) as u32, a(c, 1)); reti(c, 0) }),
    ("sem_init", |c| { let v = a(c, 2) as u32; write(a(c, 0), &v.to_le_bytes()); reti(c, 0) }), ("sem_destroy", |c| reti(c, 0)), ("sem_post", |c| { rt::word(a(c, 0)).fetch_add(1, SeqCst); rt::futex_wake(a(c, 0)); reti(c, 0) }), ("sem_getvalue", |c| { let v = rt::word(a(c, 0)).load(SeqCst); write(a(c, 1), &v.to_le_bytes()); reti(c, 0) }),
    ("sem_wait", |c| { sem_wait(a(c, 0), None); reti(c, 0) }), ("sem_trywait", |c| if sem_wait(a(c, 0), Some(Duration::ZERO)) { reti(c, 0) } else { fail(c, EAGAIN) }), ("sem_timedwait", |c| { let t = until(a(c, 1), true); if sem_wait(a(c, 0), Some(t)) { reti(c, 0) } else { fail(c, ETIMEDOUT) } }),
];

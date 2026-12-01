//! The system libraries for 32-bit guests (bionic's ILP32 ABI, AAPCS with soft-float calls).
//!
//! Functions whose arguments and results are integers and pointers of any width run Droine's
//! 64-bit implementations through [`via`]: guest pointers are valid host pointers, and the
//! memory those functions hand out lies below 4 GiB while a 32-bit library runs. Functions
//! that depend on `long`, structure layouts, variable arguments, doubles or callbacks are
//! written here.

use super::cpu::{Cpu32, R};
use super::{jni, mem};
use crate::cpu::Trap;
use crate::fmt::{self, Va};
use crate::rt::{self, cstr, read, write};
use std::collections::HashMap;
use std::sync::atomic::{AtomicU32, Ordering::SeqCst};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

type F = fn(&mut Cpu32) -> R;

/// Hook slots: 0 returns to the host, named functions from `NAMED`, JNI from `JNI_AT`,
/// missing symbols from `MISS_AT`.
const NAMED: u32 = 16;
pub(crate) const JNI_AT: u32 = 0x1000;
const MISS_AT: u32 = 0x4000;

/// Argument `i` under AAPCS: r0-r3, then the stack.
pub(crate) fn a(c: &Cpu32, i: u32) -> u32 {
    if i < 4 {
        c.r[i as usize]
    } else {
        read(c.r[13] as u64 + 4 * (i as u64 - 4))
    }
}
/// A 64-bit argument starting at word `i` (even).
pub(crate) fn a64(c: &Cpu32, i: u32) -> u64 {
    a(c, i) as u64 | (a(c, i + 1) as u64) << 32
}
fn ad(c: &Cpu32, i: u32) -> f64 {
    f64::from_bits(a64(c, i))
}
fn af(c: &Cpu32, i: u32) -> f32 {
    f32::from_bits(a(c, i))
}
pub(crate) fn ret(c: &mut Cpu32, v: u32) -> R {
    c.r[0] = v;
    Ok(())
}
pub(crate) fn ret64(c: &mut Cpu32, v: u64) -> R {
    c.r[0] = v as u32;
    c.r[1] = (v >> 32) as u32;
    Ok(())
}
fn retd(c: &mut Cpu32, v: f64) -> R {
    ret64(c, v.to_bits())
}
fn retf(c: &mut Cpu32, v: f32) -> R {
    ret(c, v.to_bits())
}
fn fail(c: &mut Cpu32, e: i32) -> R {
    rt::errno(e);
    ret(c, u32::MAX)
}

/// Runs Droine's 64-bit implementation of `name` with the given arguments.
pub(crate) fn via(c: &mut Cpu32, name: &str, args: &[u64]) -> R<u64> {
    let h = crate::libc::raw_symbol(name).ok_or_else(|| Trap::Missing(name.into()))?;
    let mut x = crate::cpu::Cpu::default();
    x.x[..args.len()].copy_from_slice(args);
    x.sp = (c.r[13] as u64 - 64) & !15;
    x.x[30] = c.r[14] as u64;
    x.tp = rt::tp();
    crate::libc::dispatch(&mut x, h)?;
    c.r[1] = (x.x[0] >> 32) as u32;
    Ok(x.x[0])
}

/// Argument kinds of forwarded functions: `p` pointer or unsigned, `i` signed, `f` FILE*.
fn convert(c: &Cpu32, kinds: &str) -> Vec<u64> {
    kinds
        .bytes()
        .enumerate()
        .map(|(k, t)| {
            let v = a(c, k as u32);
            match t {
                b'i' => v as i32 as i64 as u64,
                b'f' => file(v),
                _ => v as u64,
            }
        })
        .collect()
}

macro_rules! fwd {
    ($name:literal, $kinds:literal) => {
        (
            $name,
            (|c: &mut Cpu32| {
                let args = convert(c, $kinds);
                let v = via(c, $name, &args)?;
                ret(c, v as u32)
            }) as F,
        )
    };
}

// ---- stdio streams ----

/// bionic's `__sF`: stdin, stdout and stderr, 84 bytes each on 32-bit.
fn sf() -> u32 {
    static P: OnceLock<u32> = OnceLock::new();
    *P.get_or_init(|| mem::malloc(3 * 84, 16, true))
}
/// The host stream for a guest FILE*.
fn file(p: u32) -> u64 {
    let b = sf();
    if p >= b && p < b + 3 * 84 && (p - b).is_multiple_of(84) {
        crate::files::std_stream(((p - b) / 84) as i32)
    } else {
        p as u64
    }
}

// ---- data symbols ----

fn data() -> &'static HashMap<&'static str, u32> {
    static D: OnceLock<HashMap<&'static str, u32>> = OnceLock::new();
    D.get_or_init(|| {
        let mut m = HashMap::new();
        let word = |v: u32| {
            let p = mem::malloc(16, 16, true);
            write(p as u64, &v.to_le_bytes());
            p
        };
        m.insert("__sF", sf());
        m.insert("__stack_chk_guard", word(0xc0de_5bd1));
        m.insert("environ", word(mem::malloc(16, 16, true)));
        m.insert("__progname", word(mem::cstring(b"app_process")));
        m.insert("_ctype_", {
            // bionic's classification table (one byte per character, offset by one).
            let p = mem::malloc(257, 16, true);
            for ch in 0..256u32 {
                let b = ch as u8;
                let mut v = 0u8;
                if b.is_ascii_uppercase() {
                    v |= 0x01;
                }
                if b.is_ascii_lowercase() {
                    v |= 0x02;
                }
                if b.is_ascii_digit() {
                    v |= 0x04;
                }
                if b.is_ascii_whitespace() || b == 0x0b {
                    v |= 0x08;
                }
                if b.is_ascii_punctuation() {
                    v |= 0x10;
                }
                if b.is_ascii_control() {
                    v |= 0x20;
                }
                if b.is_ascii_hexdigit() && !b.is_ascii_digit() {
                    v |= 0x40;
                }
                if b == b' ' {
                    v |= 0x80;
                }
                write(p as u64 + 1 + ch as u64, &[v]);
            }
            p
        });
        m
    })
}

// ---- table ----

struct Table {
    list: Vec<(&'static str, F)>,
    by_name: HashMap<&'static str, u32>,
}
fn table() -> &'static Table {
    static T: OnceLock<Table> = OnceLock::new();
    T.get_or_init(|| {
        let mut list: Vec<(&'static str, F)> = vec![];
        // Only what the 64-bit side implements can be forwarded.
        list.extend(
            forwarded()
                .into_iter()
                .filter(|e| crate::libc::raw_symbol(e.0).is_some()),
        );
        list.extend_from_slice(&own());
        list.extend_from_slice(&math());
        list.extend_from_slice(&threads());
        let mut by_name = HashMap::new();
        for (i, e) in list.iter().enumerate() {
            // Later entries replace forwarded ones of the same name.
            by_name.insert(e.0, i as u32);
        }
        Table { list, by_name }
    })
}

fn missing_list() -> &'static Mutex<Vec<String>> {
    static M: OnceLock<Mutex<Vec<String>>> = OnceLock::new();
    M.get_or_init(Default::default)
}
/// Address that traps when called, naming the symbol.
pub fn missing_symbol(n: &str) -> u32 {
    let mut l = missing_list().lock().unwrap_or_else(|e| e.into_inner());
    let i = l.iter().position(|x| x == n).unwrap_or_else(|| {
        l.push(n.into());
        l.len() - 1
    });
    super::hook(MISS_AT + i as u32)
}
/// Address of a function or data symbol the host provides to 32-bit code.
pub fn symbol(n: &str) -> Option<u32> {
    if let Some(i) = table().by_name.get(n) {
        return Some(super::hook(NAMED + i));
    }
    data().get(n).copied()
}
/// True if 32-bit code can import the symbol.
pub fn provides(n: &str) -> bool {
    table().by_name.contains_key(n)
        || matches!(
            n,
            "__sF" | "__stack_chk_guard" | "environ" | "__progname" | "_ctype_"
        )
}
/// Name of the host function at a hook slot.
pub fn hook_name(i: u32) -> String {
    if (NAMED..JNI_AT).contains(&i) {
        if let Some(e) = table().list.get((i - NAMED) as usize) {
            return e.0.into();
        }
    }
    if i >= MISS_AT {
        if let Some(n) = missing_list()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get((i - MISS_AT) as usize)
        {
            return n.clone();
        }
    }
    if (JNI_AT..MISS_AT).contains(&i) {
        return format!("JNI function {}", i - JNI_AT);
    }
    format!("hook {i}")
}

/// Runs the host function of hook slot `i`.
pub(crate) fn dispatch(c: &mut Cpu32, i: u32) -> R {
    if (NAMED..JNI_AT).contains(&i) {
        match table().list.get((i - NAMED) as usize) {
            Some(e) => (e.1)(c),
            None => Err(Trap::Abort(format!("jump to hook {i}"))),
        }
    } else if (JNI_AT..MISS_AT).contains(&i) {
        jni::call(c, i - JNI_AT)
    } else if i >= MISS_AT {
        let l = missing_list().lock().unwrap_or_else(|e| e.into_inner());
        Err(match l.get((i - MISS_AT) as usize) {
            Some(n) => Trap::Missing(n.clone()),
            None => Trap::Abort(format!("jump to hook {i}")),
        })
    } else {
        Err(Trap::Abort(format!("jump to hook {i}")))
    }
}

fn forwarded() -> Vec<(&'static str, F)> {
    vec![
        fwd!("memcpy", "ppp"),
        fwd!("memmove", "ppp"),
        fwd!("memset", "pip"),
        fwd!("memcmp", "ppp"),
        fwd!("memchr", "pip"),
        fwd!("memrchr", "pip"),
        fwd!("memmem", "pppp"),
        fwd!("strlen", "p"),
        fwd!("strnlen", "pp"),
        fwd!("strcmp", "pp"),
        fwd!("strncmp", "ppp"),
        fwd!("strcasecmp", "pp"),
        fwd!("strncasecmp", "ppp"),
        fwd!("strcoll", "pp"),
        fwd!("strcpy", "pp"),
        fwd!("strncpy", "ppp"),
        fwd!("stpcpy", "pp"),
        fwd!("strcat", "pp"),
        fwd!("strncat", "ppp"),
        fwd!("strlcpy", "ppp"),
        fwd!("strlcat", "ppp"),
        fwd!("strchr", "pi"),
        fwd!("strrchr", "pi"),
        fwd!("strstr", "pp"),
        fwd!("strcasestr", "pp"),
        fwd!("strdup", "p"),
        fwd!("strndup", "pp"),
        fwd!("strspn", "pp"),
        fwd!("strcspn", "pp"),
        fwd!("strpbrk", "pp"),
        fwd!("strerror", "i"),
        fwd!("strerror_r", "ipp"),
        fwd!("isalpha", "i"),
        fwd!("isdigit", "i"),
        fwd!("isalnum", "i"),
        fwd!("isspace", "i"),
        fwd!("isupper", "i"),
        fwd!("islower", "i"),
        fwd!("isxdigit", "i"),
        fwd!("isprint", "i"),
        fwd!("ispunct", "i"),
        fwd!("iscntrl", "i"),
        fwd!("isgraph", "i"),
        fwd!("toupper", "i"),
        fwd!("tolower", "i"),
        fwd!("atoi", "p"),
        fwd!("abs", "i"),
        fwd!("getenv", "p"),
        fwd!("setenv", "ppi"),
        fwd!("unsetenv", "p"),
        fwd!("open", "pii"),
        fwd!("openat", "ipii"),
        fwd!("creat", "pi"),
        fwd!("close", "i"),
        fwd!("read", "ipp"),
        fwd!("write", "ipp"),
        fwd!("lseek", "iii"),
        fwd!("unlink", "p"),
        fwd!("unlinkat", "ipi"),
        fwd!("remove", "p"),
        fwd!("rmdir", "p"),
        fwd!("mkdir", "pi"),
        fwd!("mkdirat", "ipi"),
        fwd!("access", "pi"),
        fwd!("faccessat", "ipii"),
        fwd!("rename", "pp"),
        fwd!("chdir", "p"),
        fwd!("getcwd", "pp"),
        fwd!("realpath", "pp"),
        fwd!("readlink", "ppp"),
        fwd!("dup", "i"),
        fwd!("dup2", "ii"),
        fwd!("dup3", "iii"),
        fwd!("pipe", "p"),
        fwd!("pipe2", "pi"),
        fwd!("fsync", "i"),
        fwd!("fdatasync", "i"),
        fwd!("ftruncate", "ii"),
        fwd!("truncate", "pi"),
        fwd!("isatty", "i"),
        fwd!("fcntl", "iii"),
        fwd!("chmod", "pi"),
        fwd!("fchmod", "ii"),
        fwd!("umask", "i"),
        fwd!("fopen", "pp"),
        fwd!("fdopen", "ip"),
        fwd!("freopen", "ppf"),
        fwd!("fclose", "f"),
        fwd!("fread", "pppf"),
        fwd!("fwrite", "pppf"),
        fwd!("fgets", "pif"),
        fwd!("fputs", "pf"),
        fwd!("fputc", "if"),
        fwd!("putc", "if"),
        fwd!("fgetc", "f"),
        fwd!("getc", "f"),
        fwd!("ungetc", "if"),
        fwd!("fflush", "f"),
        fwd!("feof", "f"),
        fwd!("ferror", "f"),
        fwd!("clearerr", "f"),
        fwd!("fileno", "f"),
        fwd!("fseek", "fii"),
        fwd!("ftell", "f"),
        fwd!("rewind", "f"),
        fwd!("setvbuf", "fpip"),
        fwd!("setbuf", "fp"),
        fwd!("puts", "p"),
        fwd!("putchar", "i"),
        fwd!("opendir", "p"),
        fwd!("fdopendir", "i"),
        fwd!("closedir", "p"),
        fwd!("readdir", "p"),
        fwd!("dirfd", "p"),
        fwd!("usleep", "p"),
        fwd!("sleep", "p"),
        fwd!("getpid", ""),
        fwd!("getppid", ""),
        fwd!("getuid", ""),
        fwd!("geteuid", ""),
        fwd!("getgid", ""),
        fwd!("getegid", ""),
        fwd!("sched_yield", ""),
        fwd!("sysconf", "i"),
        fwd!("getpagesize", ""),
        fwd!("getrandom", "ppp"),
        fwd!("poll", "pii"),
        fwd!("prctl", "ippppp"),
        fwd!("munmap", "pp"),
        fwd!("mprotect", "ppi"),
        fwd!("madvise", "ppi"),
        fwd!("__android_log_write", "ipp"),
        fwd!("android_set_abort_message", "p"),
        fwd!("__android_log_is_loggable", "ipi"),
        fwd!("uname", "p"),
        fwd!("kill", "ii"),
        fwd!("raise", "i"),
        fwd!("signal", "ip"),
        fwd!("sigaction", "ipp"),
        fwd!("sigemptyset", "p"),
        fwd!("sigfillset", "p"),
        fwd!("sigaddset", "pi"),
        fwd!("sigprocmask", "ipp"),
        fwd!("pthread_sigmask", "ipp"),
        fwd!("socket", "iii"),
        fwd!("connect", "ipi"),
        fwd!("bind", "ipi"),
        fwd!("listen", "ii"),
        fwd!("accept", "ipp"),
        fwd!("send", "ippi"),
        fwd!("recv", "ippi"),
        fwd!("shutdown", "ii"),
        fwd!("setsockopt", "iiipi"),
        fwd!("getsockopt", "iiipp"),
        fwd!("inet_addr", "p"),
        fwd!("htonl", "p"),
        fwd!("htons", "p"),
        fwd!("ntohl", "p"),
        fwd!("ntohs", "p"),
    ]
}

// ---- helpers ----

fn strtol_like(c: &mut Cpu32, lo: i128, hi: i128, wide: bool) -> R {
    let (s, end, base) = (a(c, 0), a(c, 1), a(c, 2));
    let text = rt::cbytes(s as u64);
    let (v, used) = fmt::parse_int(&text, base);
    if end != 0 {
        write(end as u64, &(s + used as u32).to_le_bytes());
    }
    let v = if v < lo {
        rt::errno(34);
        lo
    } else if v > hi {
        rt::errno(34);
        hi
    } else {
        v
    };
    if wide {
        ret64(c, v as u64)
    } else {
        ret(c, v as u32)
    }
}

fn strtod(c: &mut Cpu32) -> f64 {
    let (s, end) = (a(c, 0), a(c, 1));
    let text = rt::cbytes(s as u64);
    let (v, used) = fmt::parse_float(&text);
    if end != 0 {
        write(end as u64, &(s + used as u32).to_le_bytes());
    }
    v
}

fn put_timespec(p: u32, d: Duration) {
    write(p as u64, &(d.as_secs() as u32).to_le_bytes());
    write(p as u64 + 4, &d.subsec_nanos().to_le_bytes());
}
fn get_timespec(p: u32) -> Duration {
    let s: i32 = read(p as u64);
    let n: i32 = read(p as u64 + 4);
    Duration::new(s.max(0) as u64, n.clamp(0, 999_999_999) as u32)
}
fn unix() -> Duration {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
}

/// Converts a 64-bit `struct stat` to the 32-bit one at `out`.
fn stat_out(c: &mut Cpu32, name: &str, args: &[u64], out: u32) -> R {
    stat_with(c, name, args, out, None)
}
fn stat_with(c: &mut Cpu32, name: &str, args: &[u64], out: u32, flags: Option<u64>) -> R {
    let tmp = mem::malloc(128, 16, true);
    let mut v = args.to_vec();
    v.push(tmp as u64);
    v.extend(flags);
    let r = via(c, name, &v)?;
    if r as i32 == 0 {
        let t = tmp as u64;
        let o = out as u64;
        let z = [0u8; 104];
        write(o, &z);
        write(o, &read::<u64>(t).to_le_bytes()); // st_dev
        write(o + 12, &(read::<u64>(t + 8) as u32).to_le_bytes()); // __st_ino
        write(o + 16, &read::<u32>(t + 16).to_le_bytes()); // st_mode
        write(o + 20, &read::<u32>(t + 20).to_le_bytes()); // st_nlink
        write(o + 24, &read::<u32>(t + 24).to_le_bytes()); // st_uid
        write(o + 28, &read::<u32>(t + 28).to_le_bytes()); // st_gid
        write(o + 32, &read::<u64>(t + 32).to_le_bytes()); // st_rdev
        write(o + 48, &read::<u64>(t + 48).to_le_bytes()); // st_size
        write(o + 56, &read::<u32>(t + 56).to_le_bytes()); // st_blksize
        write(o + 64, &read::<u64>(t + 64).to_le_bytes()); // st_blocks
        for k in 0..3 {
            write(
                o + 72 + 8 * k,
                &(read::<u64>(t + 72 + 16 * k) as u32).to_le_bytes(),
            );
            write(
                o + 76 + 8 * k,
                &(read::<u64>(t + 80 + 16 * k) as u32).to_le_bytes(),
            );
        }
        write(o + 96, &read::<u64>(t + 8).to_le_bytes()); // st_ino
    }
    mem::free(tmp);
    ret(c, r as u32)
}

fn printf_of(c: &Cpu32, fmt_at: u32, va: &mut Va) -> Vec<u8> {
    fmt::printf(&rt::cbytes(a(c, fmt_at) as u64), va)
}
/// `...` arguments after `fixed` named words.
fn dots(c: &Cpu32, fixed: u32) -> Va {
    Va::regs32(
        [c.r[0], c.r[1], c.r[2], c.r[3]],
        c.r[13] as u64,
        4 * fixed as u64,
    )
}
/// Copies formatted output into a buffer of `n` bytes; returns the full length.
fn to_buf(c: &mut Cpu32, p: u32, n: u32, s: &[u8]) -> R {
    if n > 0 {
        let k = s.len().min(n as usize - 1);
        write(p as u64, &s[..k]);
        write(p as u64 + k as u64, &[0]);
    }
    ret(c, s.len() as u32)
}
fn log_text(c: &mut Cpu32, prio: u32, tag: u32, msg: &[u8]) -> R {
    crate::libc::rt_log(
        prio as i32,
        &cstr(tag as u64),
        &String::from_utf8_lossy(msg),
    );
    ret(c, 1)
}
fn out_stream(c: &mut Cpu32, f: u64, s: &[u8]) -> R {
    let p = mem::cstring(s);
    let r = via(c, "fwrite", &[p as u64, 1, s.len() as u64, f]);
    mem::free(p);
    r?;
    ret(c, s.len() as u32)
}

// ---- exit handlers ----

fn exits() -> &'static Mutex<Vec<(u32, u32, u32)>> {
    static E: OnceLock<Mutex<Vec<(u32, u32, u32)>>> = OnceLock::new();
    E.get_or_init(Default::default)
}

// ---- dynamic loading ----

/// Handles of dlopen: 1 + module index; `SELF` for system libraries and the null name.
const SELF: u32 = 0xffff_0000;
static DLERROR: AtomicU32 = AtomicU32::new(0);
fn dl_fail(c: &mut Cpu32, m: &str) -> R {
    DLERROR.store(mem::cstring(m.as_bytes()), SeqCst);
    ret(c, 0)
}

fn own() -> Vec<(&'static str, F)> {
    vec![
        ("malloc", |c| ret(c, mem::malloc(a(c, 0), 8, false))),
        ("calloc", |c| {
            let n = (a(c, 0) as u64) * (a(c, 1) as u64);
            ret(
                c,
                if n >> 31 != 0 {
                    0
                } else {
                    mem::malloc(n as u32, 8, true)
                },
            )
        }),
        ("realloc", |c| ret(c, mem::realloc(a(c, 0), a(c, 1)))),
        ("free", |c| {
            let p = a(c, 0);
            if !mem::free(p) {
                crate::libc::rt_log(
                    5,
                    "droine-native",
                    &format!(
                        "free of {p:#x}, which is not a live block (lr {})",
                        crate::bridge::place(c.r[14] as u64)
                    ),
                );
            }
            Ok(())
        }),
        ("memalign", |c| ret(c, mem::malloc(a(c, 1), a(c, 0), false))),
        ("aligned_alloc", |c| {
            ret(c, mem::malloc(a(c, 1), a(c, 0), false))
        }),
        ("valloc", |c| ret(c, mem::malloc(a(c, 0), 4096, false))),
        ("posix_memalign", |c| {
            let p = mem::malloc(a(c, 2), a(c, 1), false);
            if p == 0 {
                return ret(c, 12);
            }
            write(a(c, 0) as u64, &p.to_le_bytes());
            ret(c, 0)
        }),
        ("malloc_usable_size", |c| ret(c, mem::msize(a(c, 0)))),
        ("_Znwj", |c| ret(c, mem::malloc(a(c, 0), 8, false))),
        ("_Znaj", |c| ret(c, mem::malloc(a(c, 0), 8, false))),
        ("_ZnwjRKSt9nothrow_t", |c| {
            ret(c, mem::malloc(a(c, 0), 8, false))
        }),
        ("_ZnajRKSt9nothrow_t", |c| {
            ret(c, mem::malloc(a(c, 0), 8, false))
        }),
        ("_ZdlPv", |c| {
            mem::free(a(c, 0));
            Ok(())
        }),
        ("_ZdaPv", |c| {
            mem::free(a(c, 0));
            Ok(())
        }),
        ("_ZdlPvj", |c| {
            mem::free(a(c, 0));
            Ok(())
        }),
        ("_ZdaPvj", |c| {
            mem::free(a(c, 0));
            Ok(())
        }),
        ("__errno", |c| {
            let p = rt::errno_ptr();
            ret(c, p as u32)
        }),
        ("abort", |_| Err(Trap::Abort("abort() called".into()))),
        ("exit", |c| Err(Trap::Exit(a(c, 0) as i32))),
        ("_exit", |c| Err(Trap::Exit(a(c, 0) as i32))),
        ("__stack_chk_fail", |c| {
            Err(Trap::Abort(format!(
                "stack corruption detected (lr {})",
                crate::bridge::place(c.r[14] as u64)
            )))
        }),
        ("__assert2", |c| {
            Err(Trap::Abort(format!(
                "{}:{}: {}: assertion \"{}\" failed",
                cstr(a(c, 0) as u64),
                a(c, 1),
                cstr(a(c, 2) as u64),
                cstr(a(c, 3) as u64)
            )))
        }),
        ("__assert", |c| {
            Err(Trap::Abort(format!(
                "{}:{}: assertion \"{}\" failed",
                cstr(a(c, 0) as u64),
                a(c, 1),
                cstr(a(c, 2) as u64)
            )))
        }),
        ("__cxa_atexit", |c| {
            let e = (a(c, 0), a(c, 1), a(c, 2));
            exits().lock().unwrap_or_else(|e| e.into_inner()).push(e);
            ret(c, 0)
        }),
        ("atexit", |c| {
            let e = (a(c, 0), 0, 0);
            exits().lock().unwrap_or_else(|e| e.into_inner()).push(e);
            ret(c, 0)
        }),
        ("__cxa_finalize", |c| {
            let dso = a(c, 0);
            loop {
                let next = {
                    let mut l = exits().lock().unwrap_or_else(|e| e.into_inner());
                    let i = l.iter().rposition(|e| dso == 0 || e.2 == dso);
                    i.map(|i| l.remove(i))
                };
                let Some((f, arg, _)) = next else { break };
                c.call(f, &[arg])?;
            }
            Ok(())
        }),
        ("__cxa_pure_virtual", |_| {
            Err(Trap::Abort("pure virtual function called".into()))
        }),
        ("__cxa_guard_acquire", |c| {
            let g = a(c, 0);
            ret(c, (read::<u8>(g as u64) & 1 == 0) as u32)
        }),
        ("__cxa_guard_release", |c| {
            write(a(c, 0) as u64, &[1]);
            Ok(())
        }),
        ("__cxa_guard_abort", |_| Ok(())),
        ("__gnu_Unwind_Find_exidx", |c| {
            // The exception index of the module holding pc: address, and entry count at r1.
            let pc = a(c, 0);
            ret(c, exidx(pc, a(c, 1)))
        }),
        ("strtol", |c| {
            strtol_like(c, i32::MIN as i128, i32::MAX as i128, false)
        }),
        ("strtoul", |c| {
            strtol_like(c, -(u32::MAX as i128), u32::MAX as i128, false)
        }),
        ("strtoll", |c| {
            strtol_like(c, i64::MIN as i128, i64::MAX as i128, true)
        }),
        ("strtoull", |c| {
            strtol_like(c, -(u64::MAX as i128), u64::MAX as i128, true)
        }),
        ("strtoimax", |c| {
            strtol_like(c, i64::MIN as i128, i64::MAX as i128, true)
        }),
        ("strtoumax", |c| {
            strtol_like(c, -(u64::MAX as i128), u64::MAX as i128, true)
        }),
        ("atol", |c| {
            let (v, _) = fmt::parse_int(&rt::cbytes(a(c, 0) as u64), 10);
            ret(c, v as u32)
        }),
        ("atoll", |c| {
            let (v, _) = fmt::parse_int(&rt::cbytes(a(c, 0) as u64), 10);
            ret64(c, v as u64)
        }),
        ("labs", |c| ret(c, (a(c, 0) as i32).unsigned_abs())),
        ("llabs", |c| ret64(c, (a64(c, 0) as i64).unsigned_abs())),
        ("strtod", |c| {
            let v = strtod(c);
            retd(c, v)
        }),
        ("strtold", |c| {
            let v = strtod(c);
            retd(c, v)
        }),
        ("strtof", |c| {
            let v = strtod(c);
            retf(c, v as f32)
        }),
        ("atof", |c| {
            let (v, _) = fmt::parse_float(&rt::cbytes(a(c, 0) as u64));
            retd(c, v)
        }),
        ("strtok_r", |c| {
            let (s, delim, save) = (a(c, 0), a(c, 1), a(c, 2));
            let d = rt::cbytes(delim as u64);
            let mut p = if s != 0 { s } else { read::<u32>(save as u64) };
            if p == 0 {
                return ret(c, 0);
            }
            while read::<u8>(p as u64) != 0 && d.contains(&read::<u8>(p as u64)) {
                p += 1;
            }
            if read::<u8>(p as u64) == 0 {
                write(save as u64, &0u32.to_le_bytes());
                return ret(c, 0);
            }
            let start = p;
            while read::<u8>(p as u64) != 0 && !d.contains(&read::<u8>(p as u64)) {
                p += 1;
            }
            let next = if read::<u8>(p as u64) != 0 {
                write(p as u64, &[0]);
                p + 1
            } else {
                0
            };
            write(save as u64, &next.to_le_bytes());
            ret(c, start)
        }),
        ("qsort", |c| {
            let (base, n, size, f) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3));
            if n < 2 || size == 0 {
                return Ok(());
            }
            // A stable sort of copies; the comparator sees them in two scratch elements.
            let mut v: Vec<Vec<u8>> = (0..n)
                .map(|i| rt::bytes((base + i * size) as u64, size as usize))
                .collect();
            let (x, y) = (mem::malloc(size, 8, false), mem::malloc(size, 8, false));
            let mut err = None;
            v.sort_by(|p, q| {
                if err.is_some() {
                    return std::cmp::Ordering::Equal;
                }
                write(x as u64, p);
                write(y as u64, q);
                match c.call(f, &[x, y]) {
                    Ok(r) => (r as i32).cmp(&0),
                    Err(e) => {
                        err = Some(e);
                        std::cmp::Ordering::Equal
                    }
                }
            });
            mem::free(x);
            mem::free(y);
            if let Some(e) = err {
                return Err(e);
            }
            for (i, e) in v.iter().enumerate() {
                write((base + i as u32 * size) as u64, e);
            }
            Ok(())
        }),
        ("bsearch", |c| {
            let (key, base, n, size, f) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3), a(c, 4));
            let (mut lo, mut hi) = (0, n);
            while lo < hi {
                let mid = (lo + hi) / 2;
                let p = base + mid * size;
                let r = c.call(f, &[key, p])? as i32;
                if r == 0 {
                    return ret(c, p);
                }
                if r < 0 {
                    hi = mid;
                } else {
                    lo = mid + 1;
                }
            }
            ret(c, 0)
        }),
        ("rand", |c| {
            let v = via(c, "rand", &[])?;
            ret(c, v as u32)
        }),
        ("srand", |c| via(c, "srand", &[a(c, 0) as u64]).map(|_| ())),
        ("random", |c| {
            let v = via(c, "rand", &[])?;
            ret(c, v as u32 & 0x7fff_ffff)
        }),
        ("srandom", |c| {
            via(c, "srand", &[a(c, 0) as u64]).map(|_| ())
        }),
        ("lrand48", |c| {
            let v = via(c, "rand", &[])?;
            ret(c, v as u32 & 0x7fff_ffff)
        }),
        ("srand48", |_| Ok(())),
        ("time", |c| {
            let t = unix().as_secs() as u32;
            if a(c, 0) != 0 {
                write(a(c, 0) as u64, &t.to_le_bytes());
            }
            ret(c, t)
        }),
        ("gettimeofday", |c| {
            let (p, d) = (a(c, 0), unix());
            if p != 0 {
                write(p as u64, &(d.as_secs() as u32).to_le_bytes());
                write(p as u64 + 4, &d.subsec_micros().to_le_bytes());
            }
            ret(c, 0)
        }),
        ("clock_gettime", |c| {
            let d = match a(c, 0) {
                0 | 5 | 8 => unix(),
                _ => Duration::from_nanos(crate::libc::monotonic_nanos()),
            };
            put_timespec(a(c, 1), d);
            ret(c, 0)
        }),
        ("clock_getres", |c| {
            if a(c, 1) != 0 {
                put_timespec(a(c, 1), Duration::from_nanos(1));
            }
            ret(c, 0)
        }),
        ("clock", |c| {
            ret(c, (crate::libc::monotonic_nanos() / 1000) as u32)
        }),
        ("nanosleep", |c| {
            std::thread::sleep(get_timespec(a(c, 0)));
            ret(c, 0)
        }),
        ("clock_nanosleep", |c| {
            let d = get_timespec(a(c, 2));
            let d = if a(c, 1) & 1 != 0 {
                let now = Duration::from_nanos(crate::libc::monotonic_nanos());
                d.saturating_sub(now)
            } else {
                d
            };
            std::thread::sleep(d);
            ret(c, 0)
        }),
        ("gettid", |c| ret(c, rt::tid())),
        ("stat", |c| {
            let args = [a(c, 0) as u64];
            stat_out(c, "stat", &args, a(c, 1))
        }),
        ("lstat", |c| {
            let args = [a(c, 0) as u64];
            stat_out(c, "lstat", &args, a(c, 1))
        }),
        ("fstat", |c| {
            let args = [a(c, 0) as i32 as i64 as u64];
            stat_out(c, "fstat", &args, a(c, 1))
        }),
        ("stat64", |c| {
            let args = [a(c, 0) as u64];
            stat_out(c, "stat", &args, a(c, 1))
        }),
        ("lstat64", |c| {
            let args = [a(c, 0) as u64];
            stat_out(c, "lstat", &args, a(c, 1))
        }),
        ("fstat64", |c| {
            let args = [a(c, 0) as i32 as i64 as u64];
            stat_out(c, "fstat", &args, a(c, 1))
        }),
        ("fstatat", |c| {
            let args = [a(c, 0) as i32 as i64 as u64, a(c, 1) as u64];
            let (out, flags) = (a(c, 2), a(c, 3));
            stat_with(c, "fstatat", &args, out, Some(flags as u64))
        }),
        ("lseek64", |c| {
            let (fd, off, wh) = (a(c, 0), a64(c, 2), a(c, 4));
            let v = via(c, "lseek", &[fd as i32 as i64 as u64, off, wh as u64])?;
            ret64(c, v)
        }),
        ("pread", |c| {
            let v = via(
                c,
                "pread",
                &[
                    a(c, 0) as i32 as i64 as u64,
                    a(c, 1) as u64,
                    a(c, 2) as u64,
                    a(c, 3) as i32 as i64 as u64,
                ],
            )?;
            ret(c, v as u32)
        }),
        ("pwrite", |c| {
            let v = via(
                c,
                "pwrite",
                &[
                    a(c, 0) as i32 as i64 as u64,
                    a(c, 1) as u64,
                    a(c, 2) as u64,
                    a(c, 3) as i32 as i64 as u64,
                ],
            )?;
            ret(c, v as u32)
        }),
        ("pread64", |c| {
            let v = via(
                c,
                "pread64",
                &[
                    a(c, 0) as i32 as i64 as u64,
                    a(c, 1) as u64,
                    a(c, 2) as u64,
                    a64(c, 4),
                ],
            )?;
            ret(c, v as u32)
        }),
        ("pwrite64", |c| {
            let v = via(
                c,
                "pwrite64",
                &[
                    a(c, 0) as i32 as i64 as u64,
                    a(c, 1) as u64,
                    a(c, 2) as u64,
                    a64(c, 4),
                ],
            )?;
            ret(c, v as u32)
        }),
        ("ftruncate64", |c| {
            let v = via(c, "ftruncate", &[a(c, 0) as i32 as i64 as u64, a64(c, 2)])?;
            ret(c, v as u32)
        }),
        ("writev", |c| iov(c, false)),
        ("readv", |c| iov(c, true)),
        ("mmap", |c| {
            let args = [
                a(c, 0) as u64,
                a(c, 1) as u64,
                a(c, 2) as u64,
                a(c, 3) as u64,
                a(c, 4) as i32 as i64 as u64,
                a(c, 5) as u64,
            ];
            let v = via(c, "mmap", &args)?;
            ret(c, v as u32)
        }),
        ("mmap64", |c| {
            let args = [
                a(c, 0) as u64,
                a(c, 1) as u64,
                a(c, 2) as u64,
                a(c, 3) as u64,
                a(c, 4) as i32 as i64 as u64,
                a64(c, 6),
            ];
            let v = via(c, "mmap", &args)?;
            ret(c, v as u32)
        }),
        ("syscall", syscall),
        ("getauxval", |c| {
            // HWCAP: half, thumb, fast multiply, VFP, DSP, VFPv3, TLS, VFPv4, integer divide.
            let v = match a(c, 0) {
                6 => 4096,
                16 => 2 | 4 | 16 | 64 | 128 | 8192 | 32768 | 65536 | 131072 | 262144,
                _ => 0,
            };
            ret(c, v)
        }),
        ("__system_property_get", |c| {
            let v = match cstr(a(c, 0) as u64).as_str() {
                "ro.product.cpu.abi" => "armeabi-v7a",
                "ro.product.cpu.abi2" => "armeabi",
                "ro.product.cpu.abilist" | "ro.product.cpu.abilist32" => "armeabi-v7a,armeabi",
                _ => {
                    let r = via(
                        c,
                        "__system_property_get",
                        &[a(c, 0) as u64, a(c, 1) as u64],
                    )?;
                    return ret(c, r as u32);
                }
            };
            write(a(c, 1) as u64, v.as_bytes());
            write(a(c, 1) as u64 + v.len() as u64, &[0]);
            ret(c, v.len() as u32)
        }),
        // printf family.
        ("vsnprintf", |c| {
            let s = fmt::printf(&rt::cbytes(a(c, 2) as u64), &mut Va::list32(a(c, 3) as u64));
            to_buf(c, a(c, 0), a(c, 1), &s)
        }),
        ("snprintf", |c| {
            let s = printf_of(c, 2, &mut dots(c, 3));
            to_buf(c, a(c, 0), a(c, 1), &s)
        }),
        ("vsprintf", |c| {
            let s = fmt::printf(&rt::cbytes(a(c, 1) as u64), &mut Va::list32(a(c, 2) as u64));
            to_buf(c, a(c, 0), u32::MAX, &s)
        }),
        ("sprintf", |c| {
            let s = printf_of(c, 1, &mut dots(c, 2));
            to_buf(c, a(c, 0), u32::MAX, &s)
        }),
        ("__vsnprintf_chk", |c| {
            let s = fmt::printf(&rt::cbytes(a(c, 4) as u64), &mut Va::list32(a(c, 5) as u64));
            to_buf(c, a(c, 0), a(c, 1), &s)
        }),
        ("__snprintf_chk", |c| {
            let s = printf_of(c, 4, &mut dots(c, 5));
            to_buf(c, a(c, 0), a(c, 1), &s)
        }),
        ("__vsprintf_chk", |c| {
            let s = fmt::printf(&rt::cbytes(a(c, 3) as u64), &mut Va::list32(a(c, 4) as u64));
            to_buf(c, a(c, 0), a(c, 2), &s)
        }),
        ("__sprintf_chk", |c| {
            let s = printf_of(c, 3, &mut dots(c, 4));
            to_buf(c, a(c, 0), a(c, 2), &s)
        }),
        ("vasprintf", |c| {
            let s = fmt::printf(&rt::cbytes(a(c, 1) as u64), &mut Va::list32(a(c, 2) as u64));
            write(a(c, 0) as u64, &mem::cstring(&s).to_le_bytes());
            ret(c, s.len() as u32)
        }),
        ("asprintf", |c| {
            let s = printf_of(c, 1, &mut dots(c, 2));
            write(a(c, 0) as u64, &mem::cstring(&s).to_le_bytes());
            ret(c, s.len() as u32)
        }),
        ("printf", |c| {
            let s = printf_of(c, 0, &mut dots(c, 1));
            out_stream(c, crate::files::std_stream(1), &s)
        }),
        ("vprintf", |c| {
            let s = fmt::printf(&rt::cbytes(a(c, 0) as u64), &mut Va::list32(a(c, 1) as u64));
            out_stream(c, crate::files::std_stream(1), &s)
        }),
        ("fprintf", |c| {
            let s = printf_of(c, 1, &mut dots(c, 2));
            out_stream(c, file(a(c, 0)), &s)
        }),
        ("vfprintf", |c| {
            let s = fmt::printf(&rt::cbytes(a(c, 1) as u64), &mut Va::list32(a(c, 2) as u64));
            out_stream(c, file(a(c, 0)), &s)
        }),
        ("sscanf", |c| {
            let (s, f) = (rt::cbytes(a(c, 0) as u64), rt::cbytes(a(c, 1) as u64));
            let n = fmt::scanf(&s, &f, &mut dots(c, 2));
            ret(c, n as u32)
        }),
        ("vsscanf", |c| {
            let (s, f) = (rt::cbytes(a(c, 0) as u64), rt::cbytes(a(c, 1) as u64));
            let n = fmt::scanf(&s, &f, &mut Va::list32(a(c, 2) as u64));
            ret(c, n as u32)
        }),
        ("__android_log_print", |c| {
            let s = printf_of(c, 2, &mut dots(c, 3));
            log_text(c, a(c, 0), a(c, 1), &s)
        }),
        ("__android_log_vprint", |c| {
            let s = fmt::printf(&rt::cbytes(a(c, 2) as u64), &mut Va::list32(a(c, 3) as u64));
            log_text(c, a(c, 0), a(c, 1), &s)
        }),
        ("__android_log_assert", |c| {
            let s = if a(c, 2) != 0 {
                printf_of(c, 2, &mut dots(c, 3))
            } else {
                b"assertion failed".to_vec()
            };
            Err(Trap::Abort(format!(
                "{}: {}",
                cstr(a(c, 0) as u64),
                String::from_utf8_lossy(&s)
            )))
        }),
        // Dynamic loading.
        ("dlopen", |c| {
            let p = a(c, 0);
            if p == 0 {
                return ret(c, SELF);
            }
            let name = cstr(p as u64);
            let file = name.rsplit('/').next().unwrap_or(&name).to_string();
            if crate::elf::is_system(&file) {
                return ret(c, SELF);
            }
            let path = if name.contains('/') {
                std::path::PathBuf::from(&name)
            } else {
                crate::elf::in_dir(&name)
            };
            match crate::elf::load(&path) {
                Ok(m) => {
                    let i = crate::elf::modules()
                        .iter()
                        .position(|x| x.name == m.name)
                        .unwrap_or(0);
                    if let Err(e) = jni::on_load(&m) {
                        return dl_fail(
                            c,
                            &format!("{}: JNI_OnLoad: {}", m.name, crate::bridge::describe(&e)),
                        );
                    }
                    ret(c, i as u32 + 1)
                }
                Err(e) => dl_fail(c, &e.to_string()),
            }
        }),
        ("dlsym", |c| {
            let (h, n) = (a(c, 0), cstr(a(c, 1) as u64));
            let mods = crate::elf::modules();
            let found = match h {
                1.. if (h as usize) <= mods.len() => {
                    mods[h as usize - 1].syms.get(&n).map(|v| *v as u32)
                }
                _ => mods.iter().find_map(|m| m.syms.get(&n).map(|v| *v as u32)),
            }
            .or_else(|| symbol(&n));
            match found {
                Some(v) => ret(c, v),
                None => dl_fail(c, &format!("undefined symbol: {n}")),
            }
        }),
        ("dlclose", |c| ret(c, 0)),
        ("dlerror", |c| ret(c, DLERROR.swap(0, SeqCst))),
        ("dladdr", |c| {
            let (p, info) = (a(c, 0), a(c, 1));
            let Some(m) = crate::elf::module_at(p as u64) else {
                return ret(c, 0);
            };
            let best = m
                .syms
                .iter()
                .filter(|(_, v)| **v as u32 <= p)
                .max_by_key(|(_, v)| **v);
            let name = mem::cstring(m.name.as_bytes());
            let (sn, sa) = match best {
                Some((n, v)) => (mem::cstring(n.as_bytes()), *v as u32),
                None => (0, 0),
            };
            for (k, v) in [name, m.base as u32, sn, sa].iter().enumerate() {
                write(info as u64 + 4 * k as u64, &v.to_le_bytes());
            }
            ret(c, 1)
        }),
        ("dl_iterate_phdr", |c| {
            let (f, data) = (a(c, 0), a(c, 1));
            let info = mem::malloc(32, 8, true);
            let mut r = 0;
            for m in crate::elf::modules() {
                let name = mem::cstring(m.name.as_bytes());
                write(info as u64, &(m.base as u32).to_le_bytes());
                write(info as u64 + 4, &name.to_le_bytes());
                write(info as u64 + 8, &(m.phdr.0 as u32).to_le_bytes());
                write(info as u64 + 12, &m.phdr.1.to_le_bytes());
                r = c.call(f, &[info, 16, data])?;
                mem::free(name);
                if r != 0 {
                    break;
                }
            }
            mem::free(info);
            ret(c, r)
        }),
        // Run-time helpers of the ARM EABI.
        ("__aeabi_memcpy", |c| aeabi_copy(c)),
        ("__aeabi_memcpy4", |c| aeabi_copy(c)),
        ("__aeabi_memcpy8", |c| aeabi_copy(c)),
        ("__aeabi_memmove", |c| aeabi_copy(c)),
        ("__aeabi_memmove4", |c| aeabi_copy(c)),
        ("__aeabi_memmove8", |c| aeabi_copy(c)),
        ("__aeabi_memset", |c| aeabi_set(c, a(c, 2) as u8)),
        ("__aeabi_memset4", |c| aeabi_set(c, a(c, 2) as u8)),
        ("__aeabi_memset8", |c| aeabi_set(c, a(c, 2) as u8)),
        ("__aeabi_memclr", |c| aeabi_set(c, 0)),
        ("__aeabi_memclr4", |c| aeabi_set(c, 0)),
        ("__aeabi_memclr8", |c| aeabi_set(c, 0)),
        ("__aeabi_idiv", |c| {
            let (x, y) = (a(c, 0) as i32, a(c, 1) as i32);
            ret(c, if y == 0 { 0 } else { x.wrapping_div(y) as u32 })
        }),
        ("__aeabi_uidiv", |c| {
            ret(c, a(c, 0).checked_div(a(c, 1)).unwrap_or(0))
        }),
        ("__aeabi_idivmod", |c| {
            let (x, y) = (a(c, 0) as i32, a(c, 1) as i32);
            let (q, r) = if y == 0 {
                (0, x)
            } else {
                (x.wrapping_div(y), x.wrapping_rem(y))
            };
            ret64(c, q as u32 as u64 | (r as u32 as u64) << 32)
        }),
        ("__aeabi_uidivmod", |c| {
            let (x, y) = (a(c, 0), a(c, 1));
            let (q, r) = x.checked_div(y).map_or((0, x), |q| (q, x - q * y));
            ret64(c, q as u64 | (r as u64) << 32)
        }),
        ("__aeabi_ldivmod", |c| {
            let (x, y) = (a64(c, 0) as i64, a64(c, 2) as i64);
            let (q, r) = if y == 0 {
                (0, x)
            } else {
                (x.wrapping_div(y), x.wrapping_rem(y))
            };
            c.r[2] = r as u32;
            c.r[3] = (r as u64 >> 32) as u32;
            ret64(c, q as u64)
        }),
        ("__aeabi_uldivmod", |c| {
            let (x, y) = (a64(c, 0), a64(c, 2));
            let (q, r) = x.checked_div(y).map_or((0, x), |q| (q, x - q * y));
            c.r[2] = r as u32;
            c.r[3] = (r >> 32) as u32;
            ret64(c, q)
        }),
        ("__aeabi_lmul", |c| {
            ret64(c, a64(c, 0).wrapping_mul(a64(c, 2)))
        }),
        ("__aeabi_llsl", |c| {
            ret64(c, a64(c, 0).checked_shl(a(c, 2)).unwrap_or(0))
        }),
        ("__aeabi_llsr", |c| {
            ret64(c, a64(c, 0).checked_shr(a(c, 2)).unwrap_or(0))
        }),
        ("__aeabi_lasr", |c| {
            ret64(c, ((a64(c, 0) as i64) >> a(c, 2).min(63)) as u64)
        }),
        ("__aeabi_dadd", |c| retd(c, ad(c, 0) + ad(c, 2))),
        ("__aeabi_dsub", |c| retd(c, ad(c, 0) - ad(c, 2))),
        ("__aeabi_drsub", |c| retd(c, ad(c, 2) - ad(c, 0))),
        ("__aeabi_dmul", |c| retd(c, ad(c, 0) * ad(c, 2))),
        ("__aeabi_ddiv", |c| retd(c, ad(c, 0) / ad(c, 2))),
        ("__aeabi_drdiv", |c| retd(c, ad(c, 2) / ad(c, 0))),
        ("__aeabi_dneg", |c| retd(c, -ad(c, 0))),
        ("__aeabi_fadd", |c| retf(c, af(c, 0) + af(c, 1))),
        ("__aeabi_fsub", |c| retf(c, af(c, 0) - af(c, 1))),
        ("__aeabi_frsub", |c| retf(c, af(c, 1) - af(c, 0))),
        ("__aeabi_fmul", |c| retf(c, af(c, 0) * af(c, 1))),
        ("__aeabi_fdiv", |c| retf(c, af(c, 0) / af(c, 1))),
        ("__aeabi_frdiv", |c| retf(c, af(c, 1) / af(c, 0))),
        ("__aeabi_fneg", |c| retf(c, -af(c, 0))),
        ("__aeabi_i2d", |c| retd(c, a(c, 0) as i32 as f64)),
        ("__aeabi_ui2d", |c| retd(c, a(c, 0) as f64)),
        ("__aeabi_l2d", |c| retd(c, a64(c, 0) as i64 as f64)),
        ("__aeabi_ul2d", |c| retd(c, a64(c, 0) as f64)),
        ("__aeabi_i2f", |c| retf(c, a(c, 0) as i32 as f32)),
        ("__aeabi_ui2f", |c| retf(c, a(c, 0) as f32)),
        ("__aeabi_l2f", |c| retf(c, a64(c, 0) as i64 as f32)),
        ("__aeabi_ul2f", |c| retf(c, a64(c, 0) as f32)),
        ("__aeabi_d2iz", |c| ret(c, ad(c, 0) as i32 as u32)),
        ("__aeabi_d2uiz", |c| ret(c, ad(c, 0) as u32)),
        ("__aeabi_d2lz", |c| ret64(c, ad(c, 0) as i64 as u64)),
        ("__aeabi_d2ulz", |c| ret64(c, ad(c, 0) as u64)),
        ("__aeabi_f2iz", |c| ret(c, af(c, 0) as i32 as u32)),
        ("__aeabi_f2uiz", |c| ret(c, af(c, 0) as u32)),
        ("__aeabi_f2lz", |c| ret64(c, af(c, 0) as i64 as u64)),
        ("__aeabi_f2ulz", |c| ret64(c, af(c, 0) as u64)),
        ("__aeabi_f2d", |c| retd(c, af(c, 0) as f64)),
        ("__aeabi_d2f", |c| retf(c, ad(c, 0) as f32)),
        ("__aeabi_dcmpeq", |c| ret(c, (ad(c, 0) == ad(c, 2)) as u32)),
        ("__aeabi_dcmplt", |c| ret(c, (ad(c, 0) < ad(c, 2)) as u32)),
        ("__aeabi_dcmple", |c| ret(c, (ad(c, 0) <= ad(c, 2)) as u32)),
        ("__aeabi_dcmpge", |c| ret(c, (ad(c, 0) >= ad(c, 2)) as u32)),
        ("__aeabi_dcmpgt", |c| ret(c, (ad(c, 0) > ad(c, 2)) as u32)),
        ("__aeabi_dcmpun", |c| {
            ret(c, (ad(c, 0).is_nan() || ad(c, 2).is_nan()) as u32)
        }),
        ("__aeabi_fcmpeq", |c| ret(c, (af(c, 0) == af(c, 1)) as u32)),
        ("__aeabi_fcmplt", |c| ret(c, (af(c, 0) < af(c, 1)) as u32)),
        ("__aeabi_fcmple", |c| ret(c, (af(c, 0) <= af(c, 1)) as u32)),
        ("__aeabi_fcmpge", |c| ret(c, (af(c, 0) >= af(c, 1)) as u32)),
        ("__aeabi_fcmpgt", |c| ret(c, (af(c, 0) > af(c, 1)) as u32)),
        ("__aeabi_fcmpun", |c| {
            ret(c, (af(c, 0).is_nan() || af(c, 1).is_nan()) as u32)
        }),
        ("__aeabi_cdcmple", |c| cmp_flags(c, ad(c, 0), ad(c, 2))),
        ("__aeabi_cdcmpeq", |c| cmp_flags(c, ad(c, 0), ad(c, 2))),
        ("__aeabi_cdrcmple", |c| cmp_flags(c, ad(c, 2), ad(c, 0))),
        ("__aeabi_cfcmple", |c| {
            cmp_flags(c, af(c, 0) as f64, af(c, 1) as f64)
        }),
        ("__aeabi_cfcmpeq", |c| {
            cmp_flags(c, af(c, 0) as f64, af(c, 1) as f64)
        }),
        ("__aeabi_cfrcmple", |c| {
            cmp_flags(c, af(c, 1) as f64, af(c, 0) as f64)
        }),
        ("__aeabi_unwind_cpp_pr0", |_| {
            Err(Trap::Missing(
                "C++ exception unwinding (__aeabi_unwind_cpp_pr0)".into(),
            ))
        }),
        ("__aeabi_unwind_cpp_pr1", |_| {
            Err(Trap::Missing(
                "C++ exception unwinding (__aeabi_unwind_cpp_pr1)".into(),
            ))
        }),
        ("__clear_cache", |_| {
            super::jit_flush();
            Ok(())
        }),
        ("cacheflush", |c| {
            super::jit_flush();
            ret(c, 0)
        }),
        ("__aeabi_atexit", |c| {
            // (object, destructor, dso): note the order.
            let e = (a(c, 1), a(c, 0), a(c, 2));
            exits().lock().unwrap_or_else(|e| e.into_inner()).push(e);
            ret(c, 0)
        }),
    ]
}

/// `__aeabi_cdcmple` and friends: the result is in the flags (Z for equal, C clear for less).
fn cmp_flags(c: &mut Cpu32, x: f64, y: f64) -> R {
    c.nzcv = if x.is_nan() || y.is_nan() {
        [false, false, true, false]
    } else if x == y {
        [false, true, true, false]
    } else if x < y {
        [true, false, false, false]
    } else {
        [false, false, true, false]
    };
    Ok(())
}
fn aeabi_copy(c: &mut Cpu32) -> R {
    let (d, s, n) = (a(c, 0), a(c, 1), a(c, 2));
    if n > 0 {
        c.chk(d)?;
        c.chk(s)?;
        let b = rt::bytes(s as u64, n as usize);
        write(d as u64, &b);
    }
    Ok(())
}
/// `__aeabi_memset(dest, n, c)`, `__aeabi_memclr(dest, n)`.
fn aeabi_set(c: &mut Cpu32, v: u8) -> R {
    let (d, n) = (a(c, 0), a(c, 1));
    if n > 0 {
        c.chk(d)?;
        write(d as u64, &vec![v; n as usize]);
    }
    Ok(())
}
fn iov(c: &mut Cpu32, read_: bool) -> R {
    let (fd, v, n) = (a(c, 0), a(c, 1), a(c, 2));
    let mut total = 0u32;
    for i in 0..n {
        let (p, len): (u32, u32) = (
            read(v as u64 + 8 * i as u64),
            read(v as u64 + 8 * i as u64 + 4),
        );
        if len == 0 {
            continue;
        }
        let r = via(
            c,
            if read_ { "read" } else { "write" },
            &[fd as i32 as i64 as u64, p as u64, len as u64],
        )? as i64;
        if r < 0 {
            return if total > 0 {
                ret(c, total)
            } else {
                ret(c, r as u32)
            };
        }
        total += r as u32;
        if (r as u32) < len {
            break;
        }
    }
    ret(c, total)
}

/// The `.ARM.exidx` table of the module holding `pc`; writes its entry count to `count`.
fn exidx(pc: u32, count: u32) -> u32 {
    let Some(m) = crate::elf::module_at(pc as u64) else {
        return 0;
    };
    let (ph, n) = m.phdr;
    for i in 0..n as u64 {
        let p = ph + i * 32;
        if read::<u32>(p) == 0x7000_0001 {
            let (va, sz): (u32, u32) = (read(p + 8), read(p + 20));
            if count != 0 {
                write(count as u64, &(sz / 8).to_le_bytes());
            }
            return m.base as u32 + va;
        }
    }
    0
}

/// System calls by number (ARM EABI).
fn syscall(c: &mut Cpu32) -> R {
    let n = a(c, 0);
    match n {
        224 => ret(c, rt::tid()),
        20 => ret(c, std::process::id()),
        240 => {
            let (addr, op, val, ts) = (a(c, 1), a(c, 2) & 127, a(c, 3), a(c, 4));
            match op {
                0 | 9 => {
                    let t = (ts != 0).then(|| get_timespec(ts));
                    let t = if op == 9 {
                        // FUTEX_WAIT_BITSET takes an absolute monotonic time.
                        t.map(|d| {
                            d.saturating_sub(Duration::from_nanos(crate::libc::monotonic_nanos()))
                        })
                    } else {
                        t
                    };
                    if rt::word(addr as u64).load(SeqCst) != val {
                        return fail(c, 11);
                    }
                    if !rt::futex_wait(addr as u64, val, t) {
                        return fail(c, 110);
                    }
                    ret(c, 0)
                }
                1 | 10 => {
                    rt::futex_wake(addr as u64);
                    ret(c, val.min(i32::MAX as u32))
                }
                _ => fail(c, 38),
            }
        }
        384 => {
            let v = via(
                c,
                "getrandom",
                &[a(c, 1) as u64, a(c, 2) as u64, a(c, 3) as u64],
            )?;
            ret(c, v as u32)
        }
        158 => {
            std::thread::yield_now();
            ret(c, 0)
        }
        // ARM's cacheflush: code was written.
        0xf0002 => {
            super::jit_flush();
            ret(c, 0)
        }
        _ => {
            crate::libc::rt_log(
                5,
                "droine-native",
                &format!("system call {n} is not implemented"),
            );
            fail(c, 38)
        }
    }
}

// ---- math (soft-float calls) ----

macro_rules! d1 {
    ($n:literal, $f:expr) => {
        ($n, (|c: &mut Cpu32| retd(c, ($f)(ad(c, 0)))) as F)
    };
}
macro_rules! d2 {
    ($n:literal, $f:expr) => {
        ($n, (|c: &mut Cpu32| retd(c, ($f)(ad(c, 0), ad(c, 2)))) as F)
    };
}
macro_rules! f1 {
    ($n:literal, $f:expr) => {
        ($n, (|c: &mut Cpu32| retf(c, ($f)(af(c, 0)))) as F)
    };
}
macro_rules! f2 {
    ($n:literal, $f:expr) => {
        ($n, (|c: &mut Cpu32| retf(c, ($f)(af(c, 0), af(c, 1)))) as F)
    };
}

fn math() -> Vec<(&'static str, F)> {
    vec![
        d1!("sin", f64::sin),
        d1!("cos", f64::cos),
        d1!("tan", f64::tan),
        d1!("asin", f64::asin),
        d1!("acos", f64::acos),
        d1!("atan", f64::atan),
        d1!("sinh", f64::sinh),
        d1!("cosh", f64::cosh),
        d1!("tanh", f64::tanh),
        d1!("exp", f64::exp),
        d1!("exp2", f64::exp2),
        d1!("expm1", f64::exp_m1),
        d1!("log", f64::ln),
        d1!("log2", f64::log2),
        d1!("log10", f64::log10),
        d1!("log1p", f64::ln_1p),
        d1!("sqrt", f64::sqrt),
        d1!("cbrt", f64::cbrt),
        d1!("floor", f64::floor),
        d1!("ceil", f64::ceil),
        d1!("round", f64::round),
        d1!("trunc", f64::trunc),
        d1!("rint", f64::round_ties_even),
        d1!("nearbyint", f64::round_ties_even),
        d1!("fabs", f64::abs),
        d2!("atan2", f64::atan2),
        d2!("pow", f64::powf),
        d2!("fmod", libm::fmod),
        d2!("hypot", f64::hypot),
        d2!("fmin", f64::min),
        d2!("fmax", f64::max),
        d2!("copysign", f64::copysign),
        f1!("sinf", f32::sin),
        f1!("cosf", f32::cos),
        f1!("tanf", f32::tan),
        f1!("asinf", f32::asin),
        f1!("acosf", f32::acos),
        f1!("atanf", f32::atan),
        f1!("expf", f32::exp),
        f1!("exp2f", f32::exp2),
        f1!("logf", f32::ln),
        f1!("log2f", f32::log2),
        f1!("log10f", f32::log10),
        f1!("sqrtf", f32::sqrt),
        f1!("floorf", f32::floor),
        f1!("ceilf", f32::ceil),
        f1!("roundf", f32::round),
        f1!("truncf", f32::trunc),
        f1!("fabsf", f32::abs),
        f1!("tanhf", f32::tanh),
        f2!("atan2f", f32::atan2),
        f2!("powf", f32::powf),
        f2!("fmodf", libm::fmodf),
        f2!("hypotf", f32::hypot),
        f2!("fminf", f32::min),
        f2!("fmaxf", f32::max),
        ("lrint", |c| {
            ret(c, ad(c, 0).round_ties_even() as i32 as u32)
        }),
        ("lround", |c| ret(c, ad(c, 0).round() as i32 as u32)),
        ("llrint", |c| {
            ret64(c, ad(c, 0).round_ties_even() as i64 as u64)
        }),
        ("llround", |c| ret64(c, ad(c, 0).round() as i64 as u64)),
        ("lrintf", |c| {
            ret(c, af(c, 0).round_ties_even() as i32 as u32)
        }),
        ("lroundf", |c| ret(c, af(c, 0).round() as i32 as u32)),
        ("ldexp", |c| retd(c, libm::ldexp(ad(c, 0), a(c, 2) as i32))),
        ("scalbn", |c| {
            retd(c, libm::scalbn(ad(c, 0), a(c, 2) as i32))
        }),
        ("ldexpf", |c| {
            retf(c, libm::ldexpf(af(c, 0), a(c, 1) as i32))
        }),
        ("frexp", |c| {
            let (m, e) = libm::frexp(ad(c, 0));
            write(a(c, 2) as u64, &e.to_le_bytes());
            retd(c, m)
        }),
        ("frexpf", |c| {
            let (m, e) = libm::frexpf(af(c, 0));
            write(a(c, 1) as u64, &e.to_le_bytes());
            retf(c, m)
        }),
        ("modf", |c| {
            let x = ad(c, 0);
            let i = x.trunc();
            write(a(c, 2) as u64, &i.to_bits().to_le_bytes());
            retd(
                c,
                if x.is_infinite() {
                    0.0f64.copysign(x)
                } else {
                    x - i
                },
            )
        }),
        ("modff", |c| {
            let x = af(c, 0);
            let i = x.trunc();
            write(a(c, 1) as u64, &i.to_bits().to_le_bytes());
            retf(
                c,
                if x.is_infinite() {
                    0.0f32.copysign(x)
                } else {
                    x - i
                },
            )
        }),
    ]
}

// ---- threads ----

/// Recursive mutexes: owner thread and depth, by address.
fn owners() -> &'static Mutex<HashMap<u32, (u32, u32)>> {
    static O: OnceLock<Mutex<HashMap<u32, (u32, u32)>>> = OnceLock::new();
    O.get_or_init(Default::default)
}
const RECURSIVE: u32 = 0x4000;
const ERRORCHECK: u32 = 0x8000;

/// Locks a bionic 32-bit mutex word: bits 0-1 the state (0 free, 1 locked, 2 contended),
/// bits 14-15 the type.
fn mutex_lock(p: u32, deadline: Option<Instant>, try_only: bool) -> u32 {
    let w = rt::word(p as u64);
    let ty = w.load(SeqCst) & 0xc000;
    let me = rt::tid();
    if ty != 0 {
        let o = owners()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .get(&p)
            .copied();
        if let Some((owner, depth)) = o {
            if owner == me && w.load(SeqCst) & 3 != 0 {
                if ty == ERRORCHECK {
                    return 35; // EDEADLK
                }
                owners()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .insert(p, (me, depth + 1));
                return 0;
            }
        }
    }
    if w.compare_exchange(ty, ty | 1, SeqCst, SeqCst).is_err() {
        if try_only {
            return 16; // EBUSY
        }
        while w.swap(ty | 2, SeqCst) & 3 != 0 {
            let left = deadline.map(|d| d.saturating_duration_since(Instant::now()));
            if left == Some(Duration::ZERO) {
                return 110;
            }
            rt::futex_wait(p as u64, ty | 2, left);
        }
    }
    if ty != 0 {
        owners()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(p, (me, 1));
    }
    0
}
fn mutex_unlock(p: u32) -> u32 {
    let w = rt::word(p as u64);
    let ty = w.load(SeqCst) & 0xc000;
    if ty != 0 {
        let mut o = owners().lock().unwrap_or_else(|e| e.into_inner());
        match o.get(&p).copied() {
            Some((owner, depth)) if owner == rt::tid() => {
                if depth > 1 {
                    o.insert(p, (owner, depth - 1));
                    return 0;
                }
                o.remove(&p);
            }
            _ if ty == ERRORCHECK => return 1, // EPERM
            _ => {}
        }
    }
    if w.swap(ty, SeqCst) & 3 == 2 {
        rt::futex_wake(p as u64);
    }
    0
}

struct Joinable {
    handle: Option<std::thread::JoinHandle<u32>>,
}
fn threads_map() -> &'static Mutex<HashMap<u32, Joinable>> {
    static T: OnceLock<Mutex<HashMap<u32, Joinable>>> = OnceLock::new();
    T.get_or_init(Default::default)
}
static NEXT_THREAD: AtomicU32 = AtomicU32::new(2);
thread_local! {
    static SELF_ID: std::cell::Cell<u32> = const { std::cell::Cell::new(0) };
}
fn self_id() -> u32 {
    SELF_ID.with(|s| {
        if s.get() == 0 {
            s.set(NEXT_THREAD.fetch_add(1, SeqCst));
        }
        s.get()
    })
}
fn key_dtors() -> &'static Mutex<HashMap<u32, u32>> {
    static K: OnceLock<Mutex<HashMap<u32, u32>>> = OnceLock::new();
    K.get_or_init(Default::default)
}
static NEXT_KEY: AtomicU32 = AtomicU32::new(1);

/// Runs key destructors of the current thread.
fn thread_cleanup(c: &mut Cpu32) {
    for _ in 0..4 {
        let live = super::take_specific();
        if live.is_empty() {
            break;
        }
        for (k, v) in live {
            let d = key_dtors()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .get(&k)
                .copied()
                .unwrap_or(0);
            if d != 0 && v != 0 {
                let _ = c.call(d, &[v]);
            }
        }
    }
}

fn abs_deadline(ts: u32) -> Option<Instant> {
    (ts != 0).then(|| {
        let at = get_timespec(ts);
        let now = unix();
        Instant::now() + at.saturating_sub(now)
    })
}

fn threads() -> Vec<(&'static str, F)> {
    vec![
        ("pthread_mutex_init", |c| {
            let (m, attr) = (a(c, 0), a(c, 1));
            let ty = if attr == 0 {
                0
            } else {
                read::<u32>(attr as u64) & 3
            };
            let v = match ty {
                1 => RECURSIVE,
                2 => ERRORCHECK,
                _ => 0,
            };
            write(m as u64, &v.to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_mutex_destroy", |c| ret(c, 0)),
        ("pthread_mutex_lock", |c| {
            ret(c, mutex_lock(a(c, 0), None, false))
        }),
        ("pthread_mutex_trylock", |c| {
            ret(c, mutex_lock(a(c, 0), None, true))
        }),
        ("pthread_mutex_timedlock", |c| {
            let d = abs_deadline(a(c, 1));
            ret(c, mutex_lock(a(c, 0), d, false))
        }),
        ("pthread_mutex_unlock", |c| ret(c, mutex_unlock(a(c, 0)))),
        ("pthread_mutexattr_init", |c| {
            write(a(c, 0) as u64, &0u32.to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_mutexattr_destroy", |c| ret(c, 0)),
        ("pthread_mutexattr_settype", |c| {
            write(a(c, 0) as u64, &(a(c, 1) & 3).to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_mutexattr_setpshared", |c| ret(c, 0)),
        ("pthread_cond_init", |c| {
            write(a(c, 0) as u64, &0u32.to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_cond_destroy", |c| ret(c, 0)),
        ("pthread_cond_signal", |c| {
            rt::word(a(c, 0) as u64).fetch_add(1, SeqCst);
            rt::futex_wake(a(c, 0) as u64);
            ret(c, 0)
        }),
        ("pthread_cond_broadcast", |c| {
            rt::word(a(c, 0) as u64).fetch_add(1, SeqCst);
            rt::futex_wake(a(c, 0) as u64);
            ret(c, 0)
        }),
        ("pthread_cond_wait", |c| {
            let (cv, m) = (a(c, 0), a(c, 1));
            let seq = rt::word(cv as u64).load(SeqCst);
            mutex_unlock(m);
            rt::futex_wait(cv as u64, seq, None);
            ret(c, mutex_lock(m, None, false))
        }),
        ("pthread_cond_timedwait", |c| {
            let (cv, m, ts) = (a(c, 0), a(c, 1), a(c, 2));
            let seq = rt::word(cv as u64).load(SeqCst);
            let d = abs_deadline(ts);
            mutex_unlock(m);
            let ok = rt::futex_wait(
                cv as u64,
                seq,
                d.map(|d| d.saturating_duration_since(Instant::now())),
            );
            mutex_lock(m, None, false);
            ret(c, if ok { 0 } else { 110 })
        }),
        ("pthread_condattr_init", |c| ret(c, 0)),
        ("pthread_condattr_destroy", |c| ret(c, 0)),
        ("pthread_condattr_setclock", |c| ret(c, 0)),
        ("pthread_rwlock_init", |c| {
            write(a(c, 0) as u64, &0u32.to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_rwlock_destroy", |c| ret(c, 0)),
        ("pthread_rwlock_rdlock", |c| {
            ret(c, mutex_lock(a(c, 0), None, false))
        }),
        ("pthread_rwlock_wrlock", |c| {
            ret(c, mutex_lock(a(c, 0), None, false))
        }),
        ("pthread_rwlock_tryrdlock", |c| {
            ret(c, mutex_lock(a(c, 0), None, true))
        }),
        ("pthread_rwlock_trywrlock", |c| {
            ret(c, mutex_lock(a(c, 0), None, true))
        }),
        ("pthread_rwlock_unlock", |c| ret(c, mutex_unlock(a(c, 0)))),
        ("pthread_once", |c| {
            let (o, f) = (a(c, 0), a(c, 1));
            let w = rt::word(o as u64);
            loop {
                match w.compare_exchange(0, 1, SeqCst, SeqCst) {
                    Ok(_) => {
                        let r = c.call(f, &[]);
                        w.store(2, SeqCst);
                        rt::futex_wake(o as u64);
                        r?;
                        return ret(c, 0);
                    }
                    Err(2) => return ret(c, 0),
                    Err(v) => {
                        rt::futex_wait(o as u64, v, Some(Duration::from_millis(10)));
                    }
                }
            }
        }),
        ("pthread_key_create", |c| {
            let k = NEXT_KEY.fetch_add(1, SeqCst);
            key_dtors()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .insert(k, a(c, 1));
            write(a(c, 0) as u64, &k.to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_key_delete", |c| {
            key_dtors()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .remove(&a(c, 0));
            ret(c, 0)
        }),
        ("pthread_getspecific", |c| {
            ret(c, super::getspecific(a(c, 0)))
        }),
        ("pthread_setspecific", |c| {
            super::setspecific(a(c, 0), a(c, 1));
            ret(c, 0)
        }),
        ("pthread_self", |c| ret(c, self_id())),
        ("pthread_equal", |c| ret(c, (a(c, 0) == a(c, 1)) as u32)),
        ("pthread_attr_init", |c| {
            write(a(c, 0) as u64, &[0u8; 24]);
            write(a(c, 0) as u64 + 8, &(1u32 << 20).to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_attr_destroy", |c| ret(c, 0)),
        ("pthread_attr_setdetachstate", |c| {
            write(a(c, 0) as u64, &a(c, 1).to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_attr_getdetachstate", |c| {
            let v: u32 = read(a(c, 0) as u64);
            write(a(c, 1) as u64, &(v & 1).to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_attr_setstacksize", |c| {
            write(a(c, 0) as u64 + 8, &a(c, 1).to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_attr_getstacksize", |c| {
            let v: u32 = read(a(c, 0) as u64 + 8);
            write(a(c, 1) as u64, &v.max(1 << 20).to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_attr_setschedparam", |c| ret(c, 0)),
        ("pthread_attr_getschedparam", |c| ret(c, 0)),
        ("pthread_attr_setschedpolicy", |c| ret(c, 0)),
        ("pthread_attr_setstack", |c| ret(c, 0)),
        ("pthread_attr_setguardsize", |c| ret(c, 0)),
        ("pthread_getattr_np", |c| {
            let (lo, n) = super::stack();
            let attr = a(c, 1) as u64;
            write(attr, &[0u8; 24]);
            write(attr + 4, &lo.to_le_bytes());
            write(attr + 8, &n.to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_attr_getstack", |c| {
            let attr = a(c, 0) as u64;
            let (lo, n): (u32, u32) = (read(attr + 4), read(attr + 8));
            write(a(c, 1) as u64, &lo.to_le_bytes());
            write(a(c, 2) as u64, &n.to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_setname_np", |c| ret(c, 0)),
        ("pthread_getschedparam", |c| ret(c, 0)),
        ("pthread_setschedparam", |c| ret(c, 0)),
        ("pthread_create", |c| {
            let (out, attr, f, arg) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3));
            let detached = attr != 0 && read::<u32>(attr as u64) & 1 != 0;
            let id = NEXT_THREAD.fetch_add(1, SeqCst);
            let h = std::thread::Builder::new()
                .name("droine-guest32".into())
                .stack_size(4 << 20)
                .spawn(move || {
                    SELF_ID.with(|s| s.set(id));
                    let mut c = super::cpu();
                    let r = c.call(f, &[arg]);
                    thread_cleanup(&mut c);
                    crate::jni::detach();
                    match r {
                        Ok(v) => v,
                        Err(Trap::ThreadExit(v)) => v as u32,
                        Err(Trap::Exit(n)) => std::process::exit(n),
                        Err(e) => {
                            crate::libc::rt_log(
                                6,
                                "droine-native",
                                &format!("native thread failed: {}", crate::bridge::describe(&e)),
                            );
                            std::process::exit(134)
                        }
                    }
                });
            let Ok(h) = h else { return ret(c, 11) };
            if !detached {
                threads_map()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .insert(id, Joinable { handle: Some(h) });
            }
            write(out as u64, &id.to_le_bytes());
            ret(c, 0)
        }),
        ("pthread_join", |c| {
            let (id, out) = (a(c, 0), a(c, 1));
            let h = threads_map()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .get_mut(&id)
                .and_then(|j| j.handle.take());
            let Some(h) = h else { return ret(c, 3) };
            let v = h.join().unwrap_or(0);
            threads_map()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .remove(&id);
            if out != 0 {
                write(out as u64, &v.to_le_bytes());
            }
            ret(c, 0)
        }),
        ("pthread_detach", |c| {
            threads_map()
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .remove(&a(c, 0));
            ret(c, 0)
        }),
        ("pthread_exit", |c| Err(Trap::ThreadExit(a(c, 0) as u64))),
        ("pthread_kill", |c| ret(c, 0)),
        ("sem_init", |c| {
            write(a(c, 0) as u64, &a(c, 2).to_le_bytes());
            ret(c, 0)
        }),
        ("sem_destroy", |c| ret(c, 0)),
        ("sem_post", |c| {
            rt::word(a(c, 0) as u64).fetch_add(1, SeqCst);
            rt::futex_wake(a(c, 0) as u64);
            ret(c, 0)
        }),
        ("sem_wait", |c| {
            let w = rt::word(a(c, 0) as u64);
            loop {
                let v = w.load(SeqCst);
                if v > 0 && w.compare_exchange(v, v - 1, SeqCst, SeqCst).is_ok() {
                    return ret(c, 0);
                }
                if v == 0 {
                    rt::futex_wait(a(c, 0) as u64, 0, None);
                }
            }
        }),
        ("sem_trywait", |c| {
            let w = rt::word(a(c, 0) as u64);
            let v = w.load(SeqCst);
            if v > 0 && w.compare_exchange(v, v - 1, SeqCst, SeqCst).is_ok() {
                return ret(c, 0);
            }
            fail(c, 11)
        }),
        ("sem_getvalue", |c| {
            let v = rt::word(a(c, 0) as u64).load(SeqCst);
            write(a(c, 1) as u64, &v.to_le_bytes());
            ret(c, 0)
        }),
    ]
}

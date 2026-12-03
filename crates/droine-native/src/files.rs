//! File descriptors and stdio. Paths are host paths, as the framework hands them to the app.

use crate::cpu::{Cpu, Trap};
use crate::fmt::{printf, scanf, Va};
use crate::libc::{rt_log, Entry};
use crate::rt::{bytes, cbytes, cstr, errno, malloc, read, write as put};
use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::{ErrorKind, Read, Seek, SeekFrom, Write};
use std::sync::{Mutex, OnceLock};
use std::time::UNIX_EPOCH;

type R = Result<(), Trap>;

struct Stream {
    fd: i32,
    unget: Option<u8>,
    eof: bool,
    err: bool,
    /// Cookie and read, write, seek and close functions of `funopen`.
    cb: Option<[u64; 5]>,
}
#[derive(Default)]
struct State {
    fds: HashMap<i32, File>,
    streams: HashMap<u64, Stream>,
    dirs: HashMap<u64, (Vec<(String, bool)>, usize)>,
    /// Entries of directories opened as descriptors, for getdents64.
    dirfds: HashMap<i32, (Vec<(String, bool)>, usize)>,
    std: [u64; 3],
    /// Partial lines written to stdout and stderr.
    line: [Vec<u8>; 2],
}
/// A path of the guest as Windows takes it. Native code that builds Unix paths from Windows
/// ones (SQLite does, from getcwd) gives "/C:/..." and "/C:"; they are "C:/..." and "C:\\".
fn hp(a: u64) -> String {
    hp_str(&cstr(a))
}
fn hp_str(s: &str) -> String {
    if let Some(w) = shared_storage(s)
        .or_else(|| private_storage(s))
        .or_else(|| install_storage(s))
    {
        return w;
    }
    let s = s.to_string();
    let b = s.as_bytes();
    if b.len() >= 3 && b[0] == b'/' && b[1].is_ascii_alphabetic() && b[2] == b':' {
        if b.len() == 3 {
            return format!("{}\\", &s[1..]);
        }
        if b[3] == b'/' || b[3] == b'\\' {
            return s[1..].to_string();
        }
    }
    s
}
/// Android's shared storage on Windows: the folder and the shared folders kept elsewhere.
static STORAGE: OnceLock<(String, Vec<(String, String)>)> = OnceLock::new();
/// Sets where /sdcard and its shared folders (DCIM, Download, ...) are.
pub fn set_storage(root: String, folders: Vec<(String, String)>) {
    let _ = STORAGE.set((root, folders));
}
/// The app's package and its data folder, which Android calls /data/data/<package>.
static PRIVATE: OnceLock<(String, String)> = OnceLock::new();
/// Sets the app's package and data folder.
pub fn set_app(package: String, data: String) {
    let _ = PRIVATE.set((package, data));
}
/// An Android path into the app's own data (/data/data/<package>/...) as a Windows path.
fn private_storage(p: &str) -> Option<String> {
    let (pkg, data) = PRIVATE.get()?;
    let rest = ["/data/data/", "/data/user/0/", "/data/user_de/0/"]
        .iter()
        .find_map(|r| {
            let t = p.strip_prefix(r)?.strip_prefix(pkg.as_str())?;
            (t.is_empty() || t.starts_with('/')).then_some(t)
        })?;
    let rest = rest.trim_start_matches('/');
    Some(if rest.is_empty() {
        data.clone()
    } else {
        format!("{data}\\{}", rest.replace('/', "\\"))
    })
}
/// The app's install, which Android keeps at /data/app/<package>-1: the Android directory and the
/// Windows folder that holds `base.apk` and `lib/`.
static INSTALL: OnceLock<(String, String)> = OnceLock::new();
/// Sets the app's install: its package and the Windows folder holding `base.apk` and `lib/`.
pub fn set_install(package: &str, host_dir: String) {
    let _ = INSTALL.set((format!("/data/app/{package}-1"), host_dir));
}
/// The Android directory the app is installed in (`/data/app/<package>-1`).
pub fn install_dir() -> String {
    INSTALL
        .get()
        .map_or_else(|| "/data/app/unknown-1".to_string(), |(a, _)| a.clone())
}
/// The Android path of a loaded library, as `/proc/self/maps` and `dl_iterate_phdr` report it on a
/// device: app libraries under the install's `lib/<abi>`, replaced system libraries under
/// `/system/lib[64]`.
pub fn android_lib_path(name: &str, arm32: bool) -> String {
    if crate::elf::is_system(name) {
        return format!("/system/lib{}/{name}", if arm32 { "" } else { "64" });
    }
    format!(
        "{}/lib/{}/{name}",
        install_dir(),
        if arm32 { "arm" } else { "arm64" }
    )
}
/// An Android install path (/data/app/<package>-1/...) as a Windows path. The extracted native
/// library directory `lib/<abi>` is the Windows `lib` folder, which has no per-ABI level.
fn install_storage(p: &str) -> Option<String> {
    let (android, host) = INSTALL.get()?;
    let rest = p.strip_prefix(android.as_str())?;
    let rest = match rest {
        "" => return Some(host.clone()),
        r if r.starts_with('/') => r.trim_start_matches('/'),
        _ => return None,
    };
    // The extracted native library directory `lib/arm64` (or `lib/arm`) is the single Windows `lib`
    // folder, which has no per-ABI level: `lib/arm64/x` -> `lib\x`, `lib/arm64` -> `lib`.
    let rest = match rest {
        "lib/arm64" | "lib/arm" => "lib".to_string(),
        r => r
            .strip_prefix("lib/arm64/")
            .or_else(|| r.strip_prefix("lib/arm/"))
            .map_or_else(|| r.to_string(), |tail| format!("lib/{tail}")),
    };
    Some(format!("{host}\\{}", rest.replace('/', "\\")))
}
/// An Android path into shared storage (/sdcard/...) as a Windows path.
fn shared_storage(p: &str) -> Option<String> {
    const ROOTS: [&str; 6] = [
        "/sdcard",
        "/storage/emulated/0",
        "/storage/self/primary",
        "/mnt/sdcard",
        "/storage/emulated/legacy",
        "/mnt/user/0/primary",
    ];
    let (root, folders) = STORAGE.get()?;
    let rest = ROOTS.iter().find_map(|r| {
        let t = p.strip_prefix(r)?;
        (t.is_empty() || t.starts_with('/')).then_some(t)
    })?;
    let rest = rest.trim_start_matches('/');
    if rest.is_empty() {
        return Some(root.clone());
    }
    let (top, after) = rest.split_once('/').map_or((rest, ""), |(a, b)| (a, b));
    let base = folders
        .iter()
        .find(|(n, _)| n.eq_ignore_ascii_case(top))
        .map_or_else(|| format!("{root}\\{top}"), |(_, w)| w.clone());
    Some(if after.is_empty() {
        base
    } else {
        format!("{base}\\{}", after.replace('/', "\\"))
    })
}
/// readlink: only /proc/self/exe is a link, to the process Android apps run in.
fn readlink(c: &mut Cpu, path: u64, buf: u64, n: u64) -> R {
    let to: &[u8] = match cstr(path).as_str() {
        "/proc/self/exe" => b"/system/bin/app_process64",
        _ => {
            errno(22);
            return reti(c, -1);
        }
    };
    let k = to.len().min(n as usize);
    put(buf, &to[..k]);
    reti(c, k as i64)
}
/// dup2 and dup3. Console output stays with the log when a program redirects it (as Go's
/// mobile runtime does, into a pipe it copies to the log itself).
fn dup_to(c: &mut Cpu, old: i32, new: i32) -> R {
    if (0..=2).contains(&new) {
        return reti(c, new as i64);
    }
    let f = st().fds.get(&old).and_then(|f| f.try_clone().ok());
    match f {
        Some(f) => {
            st().fds.insert(new, f);
            reti(c, new as i64)
        }
        None => {
            errno(9);
            reti(c, -1)
        }
    }
}
fn st() -> std::sync::MutexGuard<'static, State> {
    static S: OnceLock<Mutex<State>> = OnceLock::new();
    S.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
/// Descriptors open now, files and in-process objects.
pub fn open_fds() -> Vec<i32> {
    let mut v: Vec<i32> = st().fds.keys().copied().collect();
    v.extend(crate::events::open_fds());
    v
}
/// Closes a descriptor for the system.
pub fn close_now(fd: i32) {
    if !crate::events::close(fd) {
        let mut s = st();
        s.fds.remove(&fd);
        s.dirfds.remove(&fd);
    }
}
/// Address standing for stdin, stdout or stderr.
pub fn std_stream(i: i32) -> u64 {
    let mut s = st();
    if s.std[i as usize] == 0 {
        let p = malloc(152, 16, true);
        s.std[i as usize] = p;
        s.streams.insert(
            p,
            Stream {
                fd: i,
                unget: None,
                eof: false,
                err: false,
                cb: None,
            },
        );
    }
    s.std[i as usize]
}
fn a(c: &Cpu, i: usize) -> u64 {
    c.x[i]
}
fn ret(c: &mut Cpu, v: u64) -> R {
    c.x[0] = v;
    Ok(())
}
fn reti(c: &mut Cpu, v: i64) -> R {
    ret(c, v as u64)
}
fn os(e: &std::io::Error) -> i32 {
    match e.kind() {
        ErrorKind::NotFound => 2,
        ErrorKind::PermissionDenied => 13,
        ErrorKind::AlreadyExists => 17,
        ErrorKind::InvalidInput => 22,
        _ => 5,
    }
}
fn result(c: &mut Cpu, r: std::io::Result<()>) -> R {
    match r {
        Ok(()) => reti(c, 0),
        Err(e) => {
            errno(os(&e));
            reti(c, -1)
        }
    }
}
impl State {
    fn add(&mut self, f: File) -> i32 {
        let mut fd = 3;
        while self.fds.contains_key(&fd) {
            fd += 1;
            if fd == crate::events::FIRST {
                fd = crate::events::FILES_HIGH;
            }
        }
        self.fds.insert(fd, f);
        fd
    }
    fn write(&mut self, fd: i32, b: &[u8]) -> Result<usize, i32> {
        if fd == 1 || fd == 2 {
            // Console output goes to the log, one line at a time.
            let l = &mut self.line[fd as usize - 1];
            l.extend_from_slice(b);
            while let Some(i) = l.iter().position(|c| *c == b'\n') {
                let rest = l.split_off(i + 1);
                let done = std::mem::replace(l, rest);
                let text = String::from_utf8_lossy(&done[..i]).into_owned();
                rt_log(4, if fd == 1 { "stdout" } else { "stderr" }, &text);
            }
            return Ok(b.len());
        }
        let f = self.fds.get_mut(&fd).ok_or(9)?;
        f.write_all(b).map_err(|e| os(&e))?;
        Ok(b.len())
    }
    fn read(&mut self, fd: i32, n: usize) -> Result<Vec<u8>, i32> {
        let f = match fd {
            0 => return Ok(vec![]),
            fd if crate::events::is_event(fd) => return crate::events::read_fd(fd, n),
            fd => self.fds.get_mut(&fd).ok_or(9)?,
        };
        let mut v = vec![];
        f.take(n as u64).read_to_end(&mut v).map_err(|e| os(&e))?;
        Ok(v)
    }
    fn sread(&mut self, p: u64, n: usize) -> Vec<u8> {
        let Some(s) = self.streams.get_mut(&p) else {
            return vec![];
        };
        let mut v: Vec<u8> = if n > 0 { s.unget.take() } else { None }
            .into_iter()
            .collect();
        let fd = s.fd;
        match self.read(fd, n - v.len()) {
            Ok(b) => v.extend(b),
            Err(_) => {
                if let Some(s) = self.streams.get_mut(&p) {
                    s.err = true;
                }
            }
        }
        if v.len() < n {
            if let Some(s) = self.streams.get_mut(&p) {
                s.eof = true;
            }
        }
        v
    }
    fn swrite(&mut self, p: u64, b: &[u8]) -> usize {
        let Some(fd) = self.streams.get(&p).map(|s| s.fd) else {
            return 0;
        };
        match self.write(fd, b) {
            Ok(n) => n,
            Err(e) => {
                errno(e);
                if let Some(s) = self.streams.get_mut(&p) {
                    s.err = true;
                }
                0
            }
        }
    }
}
/// Functions of a stream made by `funopen`.
fn callbacks(p: u64) -> Option<[u64; 5]> {
    st().streams.get(&p)?.cb
}
fn funopen(c: &mut Cpu) -> R {
    let x = c.x;
    let p = malloc(152, 16, true);
    let s = Stream {
        fd: -1,
        unget: None,
        eof: false,
        err: false,
        cb: Some([x[0], x[1], x[2], x[3], x[4]]),
    };
    st().streams.insert(p, s);
    ret(c, p)
}
/// Reads from a stream, through its callbacks if it has any.
fn pull(c: &mut Cpu, p: u64, n: usize) -> Result<Vec<u8>, Trap> {
    let Some(f) = callbacks(p) else {
        return Ok(st().sread(p, n));
    };
    let mut v: Vec<u8> = match st().streams.get_mut(&p) {
        Some(s) if n > 0 => s.unget.take().into_iter().collect(),
        _ => vec![],
    };
    let step = n.clamp(1, 1 << 16);
    let buf = malloc(step, 16, false);
    while v.len() < n && f[1] != 0 {
        let want = step.min(n - v.len());
        let k = c.call(f[1], &[f[0], buf, want as u64])? as i32;
        if k <= 0 {
            if let Some(s) = st().streams.get_mut(&p) {
                s.eof |= k == 0;
                s.err |= k < 0;
            }
            break;
        }
        v.extend(bytes(buf, (k as usize).min(want)));
    }
    crate::rt::free(buf);
    Ok(v)
}
/// Writes to a stream, through its callbacks if it has any.
fn push(c: &mut Cpu, p: u64, b: &[u8]) -> Result<usize, Trap> {
    let Some(f) = callbacks(p) else {
        return Ok(st().swrite(p, b));
    };
    let (buf, mut n) = (malloc(b.len().max(1), 16, false), 0);
    put(buf, b);
    while n < b.len() && f[2] != 0 {
        let k = c.call(f[2], &[f[0], buf + n as u64, (b.len() - n) as u64])? as i32;
        if k <= 0 {
            if let Some(s) = st().streams.get_mut(&p) {
                s.err = true;
            }
            break;
        }
        n += k as usize;
    }
    crate::rt::free(buf);
    Ok(n)
}
/// Moves in a `funopen` stream; None if the stream is an ordinary one.
fn seek_with(c: &mut Cpu, p: u64, off: i64, w: u64) -> Result<Option<i64>, Trap> {
    let Some(f) = callbacks(p) else {
        return Ok(None);
    };
    if f[3] == 0 {
        errno(29);
        return Ok(Some(-1));
    }
    if let Some(s) = st().streams.get_mut(&p) {
        s.eof = false;
        s.unget = None;
    }
    Ok(Some(c.call(f[3], &[f[0], off as u64, w])? as i64))
}
fn read_any(fd: i32, n: usize) -> Result<Vec<u8>, i32> {
    if crate::events::is_event(fd) {
        return crate::events::read_fd(fd, n);
    }
    st().read(fd, n)
}
/// Reads from a descriptor native code made, for Java that adopted it; blocks like `read`.
pub fn read_for_java(fd: i32, n: usize) -> Result<Vec<u8>, i32> {
    read_any(fd, n)
}
/// Writes to a descriptor native code made, for Java that adopted it.
pub fn write_for_java(fd: i32, b: &[u8]) -> Result<usize, i32> {
    write_any(fd, b)
}
/// Closes a descriptor native code made, for Java that adopted it.
pub fn close_for_java(fd: i32) {
    if !crate::events::close(fd) {
        let mut s = st();
        s.dirfds.remove(&fd);
        s.fds.remove(&fd);
    }
}
fn write_any(fd: i32, b: &[u8]) -> Result<usize, i32> {
    if crate::events::is_event(fd) {
        return crate::events::write_fd(fd, b);
    }
    st().write(fd, b)
}
/// Contents of the /proc files native code reads about its own process. Protection libraries
/// quit when /proc/self/maps cannot be opened or does not list their own library.
/// The process a /proc path is about and the rest of the path; None if it is no process of
/// this app. A forked child is a process of its own.
fn proc_who(path: &str) -> Option<(i32, &str)> {
    let (who, rest) = match path.strip_prefix("/proc/")?.split_once('/') {
        Some(x) => x,
        None => (path.strip_prefix("/proc/")?, ""),
    };
    let me = crate::fork::pid();
    let pid = match who {
        "self" | "thread-self" => me,
        _ => who.parse().ok()?,
    };
    let known = pid == std::process::id() as i32
        || pid == me
        || pid == crate::fork::ppid()
        || crate::fork::is_child(pid);
    known.then_some((pid, rest))
}
/// /proc/<pid>/task and /proc/<pid>/fd as directories.
fn proc_dir(path: &str) -> Option<Vec<(String, bool)>> {
    let (pid, rest) = proc_who(path.trim_end_matches('/'))?;
    let mut l = vec![(".".to_owned(), true), ("..".to_owned(), true)];
    match rest {
        "task" => {
            let mut t: Vec<u32> = crate::rt::threads(pid);
            if !t.contains(&(pid as u32)) {
                t.insert(0, pid as u32);
            }
            l.extend(t.into_iter().map(|t| (t.to_string(), true)));
        }
        "fd" => l.extend(open_fds().into_iter().map(|f| (f.to_string(), false))),
        _ => return None,
    }
    Some(l)
}
fn proc_file(path: &str) -> Option<Vec<u8>> {
    if path == "/proc/sys/kernel/yama/ptrace_scope" {
        return Some(b"1\n".to_vec());
    }
    let (pid, mut rest) = proc_who(path)?;
    if std::env::var_os("DROINE_PROC_TRACE").is_some() {
        crate::libc::rt_log(3, "proc", &format!("{path} (pid {pid}, caller {})", crate::fork::pid()));
    }
    // A thread: /proc/<pid>/task/<tid>/...
    let mut who = pid;
    if let Some(t) = rest.strip_prefix("task/") {
        let (tid, r) = t.split_once('/')?;
        who = tid.parse().ok()?;
        rest = r;
    }
    let ppid = if pid == std::process::id() as i32 {
        1
    } else {
        std::process::id() as i32
    };
    let tracer = crate::fork::tracer(who).max(if who == pid {
        0
    } else {
        crate::fork::tracer(pid)
    });
    let threads = crate::rt::threads(pid).len().max(1);
    let package = PRIVATE.get().map_or("app", |(p, _)| p.as_str());
    let comm = &package[package.len().saturating_sub(15)..];
    Some(match rest {
        "maps" | "smaps" => maps().into_bytes(),
        "cmdline" => format!("{package}\0").into_bytes(),
        "comm" => format!("{comm}\n").into_bytes(),
        "status" => format!(
            "Name:\t{comm}\nUmask:\t0077\nState:\t{}\nTgid:\t{pid}\nNgid:\t0\n\
             Pid:\t{who}\nPPid:\t{ppid}\nTracerPid:\t{tracer}\nUid:\t10000\t10000\t10000\t10000\n\
             Gid:\t10000\t10000\t10000\t10000\nFDSize:\t128\nThreads:\t{threads}\n\
             SigQ:\t0/31000\nSigPnd:\t0000000000000000\nShdPnd:\t0000000000000000\n\
             SigBlk:\t0000000000000000\nSigIgn:\t0000000000001000\nSigCgt:\t00000000000084f8\n\
             CapInh:\t0000000000000000\nCapPrm:\t0000000000000000\nCapEff:\t0000000000000000\n\
             Seccomp:\t2\n",
            if tracer != 0 {
                "S (sleeping)"
            } else {
                "R (running)"
            }
        )
        .into_bytes(),
        "stat" => format!(
            "{who} ({comm}) S {ppid} {pid} 0 0 -1 4194624 0 0 0 0 0 0 0 0 20 0 {threads} 0 0 0 0 \
             18446744073709551615 0 0 0 0 0 0 0 4612 34040 0 0 0 17 0 0 0 0 0 0 0 0 0 0 0 0 0\n"
        )
        .into_bytes(),
        "wchan" => b"0".to_vec(),
        _ => return None,
    })
}
/// /proc/self/maps: the loaded segments of each library, named by its file, and the stack of
/// the calling thread.
fn maps() -> String {
    let mut lines: Vec<(u64, String)> = Vec::new();
    for m in crate::elf::modules() {
        // The path a device shows: the extracted library, never the Windows file it loads from.
        let path = android_lib_path(&m.name, m.arm32);
        let (at, n) = m.phdr;
        let mut segs = Vec::new();
        for i in 0..n as u64 {
            // Type, flags, file offset, address and size in memory of a program header.
            let (ty, flags, off, va, size) = if m.arm32 {
                let h = at + i * 32;
                let r = |o: u64| read::<u32>(h + o) as u64;
                (r(0), r(24), r(4), r(8), r(20))
            } else {
                let h = at + i * 56;
                let r = |o: u64| read::<u64>(h + o);
                (r(0) & 0xffff_ffff, r(0) >> 32, r(8), r(16), r(40))
            };
            if ty == 1 && size != 0 {
                segs.push((flags, off & !4095, va & !4095, (va + size + 4095) & !4095));
            }
        }
        if segs.is_empty() {
            segs.push((5, 0, 0, m.size));
        }
        for (flags, off, lo, hi) in segs {
            let bit = |b: u64, ch: char| if flags & b != 0 { ch } else { '-' };
            let perm = format!("{}{}{}p", bit(4, 'r'), bit(2, 'w'), bit(1, 'x'));
            let (lo, hi) = (m.base + lo, m.base + hi);
            let inode = 100_000 + lines.len();
            lines.push((
                lo,
                format!("{lo:x}-{hi:x} {perm} {off:08x} fd:05 {inode:<10} {path}\n"),
            ));
        }
    }
    let (lo, hi) = crate::libc::stub_pages();
    let hi = (hi + 4095) & !4095;
    let libc = crate::libc::LIBC_PATH;
    lines.push((
        lo,
        format!("{lo:x}-{hi:x} r-xp 00000000 07:08 21         {libc}\n"),
    ));
    let (lo, n) = crate::rt::stack();
    if lo != 0 {
        let hi = lo + n;
        lines.push((
            lo,
            format!("{lo:x}-{hi:x} rw-p 00000000 00:00 0          [stack]\n"),
        ));
    }
    lines.sort_by_key(|l| l.0);
    lines.into_iter().map(|l| l.1).collect()
}
/// A temporary file with no contents, standing for a /proc directory.
fn empty_file() -> std::io::Result<File> {
    virtual_file(Vec::new())
}
/// getdents64(fd, buf, size): linux_dirent64 records of a directory opened as a descriptor.
fn getdents(c: &mut Cpu) -> R {
    let (fd, buf, size) = (a(c, 0) as i32, a(c, 1), a(c, 2) as usize);
    let mut s = st();
    let Some((l, i)) = s.dirfds.get_mut(&fd) else {
        drop(s);
        errno(if is_open(fd) { 20 } else { 9 });
        return reti(c, -1);
    };
    let mut out = Vec::new();
    while let Some((name, dir)) = l.get(*i) {
        let n = name.len().min(255);
        let len = (19 + n + 1 + 7) & !7;
        if out.len() + len > size {
            break;
        }
        let mut r = vec![0u8; len];
        r[..8].copy_from_slice(&(*i as u64 + 1).to_le_bytes());
        r[8..16].copy_from_slice(&(*i as u64 + 1).to_le_bytes());
        r[16..18].copy_from_slice(&(len as u16).to_le_bytes());
        r[18] = if *dir { 4 } else { 8 };
        r[19..19 + n].copy_from_slice(&name.as_bytes()[..n]);
        out.extend(r);
        *i += 1;
    }
    drop(s);
    if out.is_empty() && size > 0 && size < 280 {
        // Too small for the next record.
        errno(22);
        return reti(c, -1);
    }
    put(buf, &out);
    reti(c, out.len() as i64)
}
/// sendfile(out_fd, in_fd, *offset, count): copies up to `count` bytes between descriptors.
fn sendfile(c: &mut Cpu) -> R {
    let (out, inf, off_p, count) = (a(c, 0) as i32, a(c, 1) as i32, a(c, 2), a(c, 3) as usize);
    let data = if off_p != 0 {
        let off: u64 = read(off_p);
        match pread(inf, off, count) {
            Some(b) => {
                put(off_p, &(off + b.len() as u64).to_le_bytes());
                b
            }
            None => return rw(c, Err(9)),
        }
    } else {
        match st().read(inf, count) {
            Ok(b) => b,
            Err(e) => return rw(c, Err(e)),
        }
    };
    let r = st().write(out, &data);
    rw(c, r)
}
fn is_open(fd: i32) -> bool {
    st().fds.contains_key(&fd) || crate::events::is_event(fd)
}
/// A /proc file or the libc image opened for reading: its contents in a temporary file that
/// goes when it is closed.
fn virtual_open(path: &str, flags: u64) -> Option<std::io::Result<File>> {
    if flags & 3 != 0 {
        return None;
    }
    let body = match path {
        crate::libc::LIBC_PATH => crate::libc::libc_file(),
        _ => proc_file(path)?,
    };
    Some(virtual_file(body))
}
/// Bytes in a temporary file that goes when it is closed.
fn virtual_file(body: Vec<u8>) -> std::io::Result<File> {
    static N: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
    let n = N.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
    let tmp = std::env::temp_dir().join(format!("droine-proc-{}-{n}", std::process::id()));
    let mut o = OpenOptions::new();
    o.read(true).write(true).create(true).truncate(true);
    // FILE_FLAG_DELETE_ON_CLOSE
    #[cfg(windows)]
    std::os::windows::fs::OpenOptionsExt::custom_flags(&mut o, 0x0400_0000);
    (|| {
        let mut f = o.open(&tmp)?;
        #[cfg(not(windows))]
        let _ = fs::remove_file(&tmp);
        f.write_all(&body)?;
        f.seek(SeekFrom::Start(0))?;
        Ok(f)
    })()
}
fn open(path: &str, flags: u64) -> std::io::Result<File> {
    if let Some(f) = virtual_open(path, flags) {
        return f;
    }
    let mut o = OpenOptions::new();
    let w = flags & 3;
    o.read(w != 1).write(w != 0);
    if flags & 0x400 != 0 {
        o.append(true);
    }
    if flags & 0x40 != 0 && w != 0 {
        if flags & 0x80 != 0 {
            o.create_new(true);
        } else {
            o.create(true);
        }
    }
    if flags & 0x200 != 0 && w != 0 {
        o.truncate(true);
    }
    // Directories open too, as on Linux (SQLite syncs the folder of a database so).
    #[cfg(windows)]
    std::os::windows::fs::OpenOptionsExt::custom_flags(&mut o, 0x0200_0000);
    o.open(path)
}
/// Device and inode numbers: the volume serial and file index, which tell files apart as
/// SQLite needs (it keeps one lock table per file).
#[cfg(windows)]
fn identity(f: &File) -> (u64, u64) {
    use std::os::windows::io::AsRawHandle;
    use windows_sys::Win32::Storage::FileSystem::{
        GetFileInformationByHandle, BY_HANDLE_FILE_INFORMATION,
    };
    // SAFETY: an all-zero BY_HANDLE_FILE_INFORMATION is valid.
    let mut i: BY_HANDLE_FILE_INFORMATION = unsafe { std::mem::zeroed() };
    // SAFETY: the handle stays open during the call and `i` is a valid out pointer.
    if unsafe { GetFileInformationByHandle(f.as_raw_handle() as _, &mut i) } == 0 {
        return (0, 0);
    }
    (
        i.dwVolumeSerialNumber as u64,
        (i.nFileIndexHigh as u64) << 32 | i.nFileIndexLow as u64,
    )
}
#[cfg(not(windows))]
fn identity(f: &File) -> (u64, u64) {
    use std::os::unix::fs::MetadataExt;
    f.metadata().map_or((0, 0), |m| (m.dev(), m.ino()))
}
fn path_identity(p: &str) -> (u64, u64) {
    let mut o = OpenOptions::new();
    #[cfg(windows)]
    {
        use std::os::windows::fs::OpenOptionsExt;
        o.access_mode(0).custom_flags(0x0200_0000);
    }
    #[cfg(not(windows))]
    o.read(true);
    o.open(p).map_or((0, 0), |f| identity(&f))
}
fn do_open(c: &mut Cpu, path: u64, flags: u64) -> R {
    if let Some(fd) = crate::events::device(&hp(path)) {
        return reti(c, fd as i64);
    }
    let p = cstr(path);
    if let Some(l) = proc_dir(&p) {
        let f = match empty_file() {
            Ok(f) => f,
            Err(e) => {
                errno(os(&e));
                return reti(c, -1);
            }
        };
        let mut s = st();
        let fd = s.add(f);
        s.dirfds.insert(fd, (l, 0));
        return reti(c, fd as i64);
    }
    if p == "/dev/ptmx" || p.starts_with("/dev/pts/") || p == "/dev/tty" {
        crate::extra::no_programs("pseudo-terminals");
        errno(19); // ENODEV
        return reti(c, -1);
    }
    match open(&hp(path), flags) {
        Ok(f) => {
            let mut s = st();
            let fd = s.add(f);
            s.dirfds.remove(&fd);
            // O_DIRECTORY: entries for getdents64.
            if flags & 0x4000 != 0 {
                if let Ok(r) = fs::read_dir(hp(path)) {
                    let mut l = vec![(".".to_owned(), true), ("..".to_owned(), true)];
                    l.extend(r.flatten().map(|e| {
                        (
                            e.file_name().to_string_lossy().into_owned(),
                            e.path().is_dir(),
                        )
                    }));
                    s.dirfds.insert(fd, (l, 0));
                }
            }
            reti(c, fd as i64)
        }
        Err(e) => {
            errno(os(&e));
            reti(c, -1)
        }
    }
}
fn fopen(c: &mut Cpu) -> R {
    let (path, mode) = (hp(a(c, 0)), cstr(a(c, 1)));
    if let Some(fd) = crate::events::device(&path) {
        let p = new_stream(&mut st(), fd);
        return ret(c, p);
    }
    let plus = mode.contains('+');
    let flags = match mode.as_bytes().first() {
        Some(b'w') => 0x240 | if plus { 2 } else { 1 },
        Some(b'a') => 0x440 | if plus { 2 } else { 1 },
        _ => {
            if plus {
                2
            } else {
                0
            }
        }
    };
    match open(&path, flags) {
        Ok(f) => {
            let mut s = st();
            let fd = s.add(f);
            let p = new_stream(&mut s, fd);
            ret(c, p)
        }
        Err(e) => {
            errno(os(&e));
            ret(c, 0)
        }
    }
}
fn new_stream(s: &mut State, fd: i32) -> u64 {
    let p = malloc(152, 16, true);
    s.streams.insert(
        p,
        Stream {
            fd,
            unget: None,
            eof: false,
            err: false,
            cb: None,
        },
    );
    p
}
/// Reads file content at an offset, for mmap.
pub fn pread(fd: i32, off: u64, n: usize) -> Option<Vec<u8>> {
    let mut s = st();
    let f = s.fds.get_mut(&fd)?;
    let pos = f.stream_position().ok()?;
    f.seek(SeekFrom::Start(off)).ok()?;
    let mut v = vec![];
    f.take(n as u64).read_to_end(&mut v).ok()?;
    f.seek(SeekFrom::Start(pos)).ok()?;
    Some(v)
}
/// Replaces the trailing XXXXXX of the template with a new file's unique name and opens it.
fn mkstemp(c: &mut Cpu) -> R {
    let (t, s) = (a(c, 0), cstr(a(c, 0)));
    let Some(stem) = s.strip_suffix("XXXXXX") else {
        errno(22);
        return reti(c, -1);
    };
    let seed = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map_or(0, |d| d.as_nanos() as u64);
    for k in 0..100u64 {
        let mut x = seed.wrapping_add(k).wrapping_mul(0x9e37_79b9_7f4a_7c15);
        let tail: String = (0..6)
            .map(|_| {
                let ch = b"abcdefghijklmnopqrstuvwxyz0123456789"[(x % 36) as usize] as char;
                x /= 36;
                ch
            })
            .collect();
        let path = format!("{stem}{tail}");
        if let Ok(f) = OpenOptions::new()
            .read(true)
            .write(true)
            .create_new(true)
            .open(hp_str(&path))
        {
            put(t + stem.len() as u64, tail.as_bytes());
            let fd = st().add(f);
            return reti(c, fd as i64);
        }
    }
    errno(17);
    reti(c, -1)
}
/// Writes at an offset without moving the file position (SQLite writes its pages so).
fn pwrite(fd: i32, off: u64, b: &[u8]) -> Result<usize, i32> {
    let mut s = st();
    let f = s.fds.get_mut(&fd).ok_or(9)?;
    let io = |e: std::io::Error| os(&e);
    let pos = f.stream_position().map_err(io)?;
    f.seek(SeekFrom::Start(off)).map_err(io)?;
    let r = f.write_all(b).map(|_| b.len()).map_err(io);
    f.seek(SeekFrom::Start(pos)).map_err(io)?;
    r
}
fn seek(fd: i32, off: i64, whence: u64) -> Result<u64, i32> {
    let to = match whence {
        0 => SeekFrom::Start(off.max(0) as u64),
        1 => SeekFrom::Current(off),
        _ => SeekFrom::End(off),
    };
    let mut s = st();
    let f = s.fds.get_mut(&fd).ok_or(9)?;
    f.seek(to).map_err(|e| os(&e))
}
fn lseek(c: &mut Cpu) -> R {
    let (fd, off, w) = (a(c, 0) as i32, a(c, 1) as i64, a(c, 2));
    match seek(fd, off, w) {
        Ok(p) => ret(c, p),
        Err(e) => {
            errno(e);
            reti(c, -1)
        }
    }
}
fn fseek(c: &mut Cpu) -> R {
    let (p, mut off, w) = (a(c, 0), a(c, 1) as i64, a(c, 2));
    if let Some(r) = seek_with(c, p, off, w)? {
        return reti(c, if r < 0 { -1 } else { 0 });
    }
    let fd = {
        let mut s = st();
        let Some(x) = s.streams.get_mut(&p) else {
            return reti(c, -1);
        };
        x.eof = false;
        if x.unget.take().is_some() && w == 1 {
            off -= 1;
        }
        x.fd
    };
    let r = seek(fd, off, w);
    reti(c, if r.is_ok() { 0 } else { -1 })
}
fn ftell(c: &mut Cpu) -> R {
    let p = a(c, 0);
    if let Some(r) = seek_with(c, p, 0, 1)? {
        return reti(c, r);
    }
    let (fd, un) = match st().streams.get(&a(c, 0)) {
        Some(s) => (s.fd, s.unget.is_some() as u64),
        None => return reti(c, -1),
    };
    match seek(fd, 0, 1) {
        Ok(p) => ret(c, p - un),
        Err(_) => reti(c, -1),
    }
}
/// Writes a `struct stat` (arm64 layout).
fn stat_out(c: &mut Cpu, m: std::io::Result<fs::Metadata>, id: (u64, u64), p: u64) -> R {
    match m {
        Ok(m) => {
            put(p, &[0; 128]);
            put(p, &id.0.to_le_bytes());
            put(p + 8, &id.1.to_le_bytes());
            let mode: u32 = if m.is_dir() { 0o040_755 } else { 0o100_644 };
            let t = m
                .modified()
                .ok()
                .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
                .map_or(0, |d| d.as_secs());
            put(p + 16, &mode.to_le_bytes());
            put(p + 20, &1u32.to_le_bytes());
            put(p + 24, &10000u32.to_le_bytes());
            put(p + 48, &m.len().to_le_bytes());
            put(p + 56, &4096u32.to_le_bytes());
            put(p + 64, &m.len().div_ceil(512).to_le_bytes());
            for o in [72, 88, 104] {
                put(p + o, &t.to_le_bytes());
            }
            reti(c, 0)
        }
        Err(e) => {
            errno(os(&e));
            reti(c, -1)
        }
    }
}
fn stat_path(c: &mut Cpu, path: &str, p: u64) -> R {
    let m = fs::metadata(path);
    let id = if m.is_ok() {
        path_identity(path)
    } else {
        (0, 0)
    };
    stat_out(c, m, id, p)
}
fn stat(c: &mut Cpu) -> R {
    let (path, p) = (hp(a(c, 0)), a(c, 1));
    stat_path(c, &path, p)
}
/// `fstatat(dirfd, path, buf, flags)`: paths are absolute or relative to the current directory.
fn fstatat(c: &mut Cpu) -> R {
    let (path, p) = (hp(a(c, 1)), a(c, 2));
    stat_path(c, &path, p)
}
fn fstat(c: &mut Cpu) -> R {
    let p = a(c, 1);
    let (m, id) = match st().fds.get(&(a(c, 0) as i32)) {
        Some(f) => (f.metadata(), identity(f)),
        None => (Err(std::io::Error::from_raw_os_error(9)), (0, 0)),
    };
    stat_out(c, m, id, p)
}
fn fgets(c: &mut Cpu) -> R {
    let (d, n, p) = (a(c, 0), a(c, 1) as usize, a(c, 2));
    let mut v = vec![];
    while v.len() + 1 < n {
        match pull(c, p, 1)?.first() {
            Some(b) => {
                v.push(*b);
                if *b == b'\n' {
                    break;
                }
            }
            None => break,
        }
    }
    if v.is_empty() {
        return ret(c, 0);
    }
    put(d, &v);
    put(d + v.len() as u64, &[0]);
    ret(c, d)
}
fn fgetc(c: &mut Cpu) -> R {
    let p = a(c, 0);
    let r = pull(c, p, 1)?.first().map_or(-1, |b| *b as i64);
    reti(c, r)
}
fn fputc(c: &mut Cpu) -> R {
    let (b, p) = (a(c, 0) as u8, a(c, 1));
    push(c, p, &[b])?;
    ret(c, b as u64)
}
fn fwrite(c: &mut Cpu) -> R {
    let (sz, n, p) = (a(c, 1), a(c, 2), a(c, 3));
    let b = bytes(a(c, 0), (sz * n) as usize);
    let k = push(c, p, &b)? as u64;
    ret(c, k.checked_div(sz).unwrap_or(0))
}
fn out(c: &mut Cpu, p: u64, s: &[u8]) -> R {
    push(c, p, s)?;
    reti(c, s.len() as i64)
}
fn rw(c: &mut Cpu, r: Result<usize, i32>) -> R {
    match r {
        Ok(n) => ret(c, n as u64),
        Err(e) => {
            errno(e);
            reti(c, -1)
        }
    }
}
fn readdir(c: &mut Cpu) -> R {
    let d = a(c, 0);
    let mut s = st();
    let Some((l, i)) = s.dirs.get_mut(&d) else {
        return ret(c, 0);
    };
    let Some((name, dir)) = l.get(*i) else {
        return ret(c, 0);
    };
    // struct dirent: ino, off, reclen:u16, type:u8, name.
    put(d, &1u64.to_le_bytes());
    put(d + 16, &280u16.to_le_bytes());
    put(d + 18, &[if *dir { 4 } else { 8 }]);
    let n = name.len().min(255);
    put(d + 19, &name.as_bytes()[..n]);
    put(d + 19 + n as u64, &[0]);
    *i += 1;
    ret(c, d)
}
fn opendir(c: &mut Cpu) -> R {
    match fs::read_dir(hp(a(c, 0))) {
        Ok(r) => {
            let mut l = vec![(".".to_owned(), true), ("..".to_owned(), true)];
            l.extend(r.flatten().map(|e| {
                (
                    e.file_name().to_string_lossy().into_owned(),
                    e.path().is_dir(),
                )
            }));
            let p = malloc(288, 16, true);
            st().dirs.insert(p, (l, 0));
            ret(c, p)
        }
        Err(e) => {
            errno(os(&e));
            ret(c, 0)
        }
    }
}
fn fclose(c: &mut Cpu) -> R {
    let p = a(c, 0);
    if let Some(f) = callbacks(p) {
        st().streams.remove(&p);
        let r = if f[4] == 0 { 0 } else { c.call(f[4], &[f[0]])? };
        return reti(c, r as i32 as i64);
    }
    let mut s = st();
    if let Some(x) = s.streams.remove(&p) {
        s.fds.remove(&x.fd);
    }
    reti(c, 0)
}

/// File and stdio functions.
#[rustfmt::skip]
pub const TABLE: &[Entry] = &[
    ("open", |c| { let (p, f) = (a(c, 0), a(c, 1)); do_open(c, p, f) }), ("open64", |c| { let (p, f) = (a(c, 0), a(c, 1)); do_open(c, p, f) }), ("__open_2", |c| { let (p, f) = (a(c, 0), a(c, 1)); do_open(c, p, f) }),
    ("openat", |c| { let (p, f) = (a(c, 1), a(c, 2)); do_open(c, p, f) }), ("__openat_2", |c| { let (p, f) = (a(c, 1), a(c, 2)); do_open(c, p, f) }), ("creat", |c| { let p = a(c, 0); do_open(c, p, 0x241) }),
    ("close", |c| { if let Some(r) = crate::fork::close(a(c, 0) as i32) { return reti(c, r); }
        if crate::events::close(a(c, 0) as i32) { return reti(c, 0); } let r = { let mut s = st(); s.dirfds.remove(&(a(c, 0) as i32)); s.fds.remove(&(a(c, 0) as i32)) }; reti(c, if r.is_some() || a(c, 0) < 3 { 0 } else { -1 }) }),
    ("read", |c| { let (fd, p, n) = (a(c, 0) as i32, a(c, 1), a(c, 2) as usize); let r = read_any(fd, n).map(|b| { put(p, &b); b.len() }); rw(c, r) }),
    ("__read_chk", |c| { let (fd, p, n) = (a(c, 0) as i32, a(c, 1), a(c, 2) as usize); let r = read_any(fd, n).map(|b| { put(p, &b); b.len() }); rw(c, r) }),
    ("pwrite", |c| { let b = bytes(a(c, 1), a(c, 2) as usize); let r = pwrite(a(c, 0) as i32, a(c, 3), &b); rw(c, r) }),
    ("pwrite64", |c| { let b = bytes(a(c, 1), a(c, 2) as usize); let r = pwrite(a(c, 0) as i32, a(c, 3), &b); rw(c, r) }),
    ("truncate", |c| { let r = OpenOptions::new().write(true).open(hp(a(c, 0))).and_then(|f| f.set_len(a(c, 1))); result(c, r) }),
    // Times of files are left as Windows keeps them.
    ("utime", |c| { let r = fs::metadata(hp(a(c, 0))).map(drop); result(c, r) }), ("utimensat", |c| reti(c, 0)),
    // Paths are absolute or relative to the current directory (AT_FDCWD).
    ("unlinkat", |c| { let p = hp(a(c, 1)); let r = if a(c, 2) & 0x200 != 0 { fs::remove_dir(&p) } else { fs::remove_file(&p) }; result(c, r) }),
    ("mkstemp", mkstemp),
    ("write", |c| { let b = bytes(a(c, 1), a(c, 2) as usize); let r = write_any(a(c, 0) as i32, &b); rw(c, r) }),
    ("__write_chk", |c| { let b = bytes(a(c, 1), a(c, 2) as usize); let r = write_any(a(c, 0) as i32, &b); rw(c, r) }),
    ("writev", |c| { let mut b = vec![]; for i in 0..a(c, 2) { let p = a(c, 1) + 16 * i; b.extend(bytes(read(p), read::<u64>(p + 8) as usize)); } let r = write_any(a(c, 0) as i32, &b); rw(c, r) }),
    ("pread", |c| { let (p, n) = (a(c, 1), a(c, 2) as usize); let r = pread(a(c, 0) as i32, a(c, 3), n).map(|b| { put(p, &b); b.len() }).ok_or(9); rw(c, r) }),
    ("pread64", |c| { let (p, n) = (a(c, 1), a(c, 2) as usize); let r = pread(a(c, 0) as i32, a(c, 3), n).map(|b| { put(p, &b); b.len() }).ok_or(9); rw(c, r) }),
    ("lseek", lseek), ("lseek64", lseek),
    ("stat", stat), ("stat64", stat), ("lstat", stat), ("lstat64", stat), ("fstat", fstat), ("fstat64", fstat), ("fstatat", fstatat), ("fstatat64", fstatat), ("newfstatat", fstatat),
    ("access", |c| { let r = fs::metadata(hp(a(c, 0))).map(drop); result(c, r) }), ("faccessat", |c| { let r = fs::metadata(hp(a(c, 1))).map(drop); result(c, r) }),
    ("mkdir", |c| { let r = fs::create_dir(hp(a(c, 0))); result(c, r) }), ("mkdirat", |c| { let r = fs::create_dir(hp(a(c, 1))); result(c, r) }), ("rmdir", |c| { let r = fs::remove_dir(hp(a(c, 0))); result(c, r) }),
    ("unlink", |c| { let r = fs::remove_file(hp(a(c, 0))); result(c, r) }),
    ("remove", |c| { let p = hp(a(c, 0)); let r = fs::remove_file(&p).or_else(|_| fs::remove_dir(&p)); result(c, r) }),
    ("rename", |c| { let r = fs::rename(hp(a(c, 0)), hp(a(c, 1))); result(c, r) }), ("renameat", |c| { let r = fs::rename(hp(a(c, 1)), hp(a(c, 3))); result(c, r) }), ("renameat2", |c| { let r = fs::rename(hp(a(c, 1)), hp(a(c, 3))); result(c, r) }),
    ("ftruncate", |c| { let n = a(c, 1); let r = st().fds.get(&(a(c, 0) as i32)).map_or(Err(ErrorKind::InvalidInput.into()), |f| f.set_len(n)); result(c, r) }), ("ftruncate64", |c| { let n = a(c, 1); let r = st().fds.get(&(a(c, 0) as i32)).map_or(Err(ErrorKind::InvalidInput.into()), |f| f.set_len(n)); result(c, r) }),
    ("fsync", |c| { let r = st().fds.get(&(a(c, 0) as i32)).map_or(Ok(()), |f| f.sync_all().or_else(|e| if e.kind() == ErrorKind::PermissionDenied { Ok(()) } else { Err(e) })); result(c, r) }), ("fdatasync", |c| reti(c, 0)),
    ("dup", |c| { let f = st().fds.get(&(a(c, 0) as i32)).and_then(|f| f.try_clone().ok()); match f { Some(f) => { let fd = st().add(f); reti(c, fd as i64) } None => reti(c, -1) } }),
    ("isatty", |c| reti(c, 0)), ("chmod", |c| reti(c, 0)), ("fchmod", |c| reti(c, 0)), ("umask", |c| reti(c, 18)), ("utimes", |c| reti(c, 0)),
    ("getcwd", |c| { let p = std::env::current_dir().map(|p| p.to_string_lossy().into_owned()).unwrap_or_default(); if p.len() as u64 >= a(c, 1) { errno(34); return ret(c, 0); } put(a(c, 0), p.as_bytes()); put(a(c, 0) + p.len() as u64, &[0]); Ok(()) }),
    ("realpath", |c| { let p = hp(a(c, 0)); if fs::metadata(&p).is_err() { errno(2); return ret(c, 0); } let d = if a(c, 1) == 0 { malloc(4096, 16, true) } else { a(c, 1) }; put(d, p.as_bytes()); put(d + p.len() as u64, &[0]); ret(c, d) }),
    ("readlink", |c| { let (p, b, n) = (a(c, 0), a(c, 1), a(c, 2)); readlink(c, p, b, n) }),
    ("readlinkat", |c| { let (p, b, n) = (a(c, 1), a(c, 2), a(c, 3)); readlink(c, p, b, n) }),
    ("dup2", |c| { let (o, n) = (a(c, 0) as i32, a(c, 1) as i32); if o == n { return reti(c, n as i64) } dup_to(c, o, n) }),
    ("dup3", |c| { let (o, n) = (a(c, 0) as i32, a(c, 1) as i32); if o == n { errno(22); return reti(c, -1) } dup_to(c, o, n) }),
    ("getdents64", getdents), ("opendir", opendir), ("readdir", readdir), ("readdir64", readdir), ("rewinddir", |c| { if let Some(d) = st().dirs.get_mut(&a(c, 0)) { d.1 = 0; } Ok(()) }), ("closedir", |c| { st().dirs.remove(&a(c, 0)); crate::rt::free(a(c, 0)); reti(c, 0) }),
    ("sendfile", sendfile), ("sendfile64", sendfile),
    ("fopen", fopen), ("fopen64", fopen), ("fdopen", |c| { let fd = a(c, 0) as i32; let p = new_stream(&mut st(), fd); ret(c, p) }),
    ("funopen", funopen), ("funopen64", funopen), ("fclose", fclose), ("fflush", |c| reti(c, 0)), ("setvbuf", |c| reti(c, 0)), ("setbuf", |_| Ok(())), ("flockfile", |_| Ok(())), ("funlockfile", |_| Ok(())),
    ("__fread_chk", |c| { let (d, sz, n, p) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3)); let b = pull(c, p, (sz * n) as usize)?; put(d, &b); ret(c, (b.len() as u64).checked_div(sz).unwrap_or(0)) }), ("__fwrite_chk", fwrite),
    ("fread", |c| { let (d, sz, n, p) = (a(c, 0), a(c, 1), a(c, 2), a(c, 3)); let b = pull(c, p, (sz * n) as usize)?; put(d, &b); ret(c, (b.len() as u64).checked_div(sz).unwrap_or(0)) }),
    ("fwrite", fwrite), ("fgets", fgets), ("fgetc", fgetc), ("getc", fgetc), ("fputc", fputc), ("putc", fputc),
    ("ungetc", |c| { let (b, p) = (a(c, 0), a(c, 1)); if let Some(s) = st().streams.get_mut(&p) { s.unget = Some(b as u8); s.eof = false; } Ok(()) }),
    ("fputs", |c| { let s = cbytes(a(c, 0)); let p = a(c, 1); out(c, p, &s) }),
    ("puts", |c| { let mut s = cbytes(a(c, 0)); s.push(b'\n'); let p = std_stream(1); out(c, p, &s) }), ("putchar", |c| { let b = [a(c, 0) as u8]; let p = std_stream(1); out(c, p, &b) }),
    ("perror", |c| { let mut s = cbytes(a(c, 0)); s.push(b'\n'); let p = std_stream(2); out(c, p, &s) }),
    ("printf", |c| { let s = printf(&cbytes(a(c, 0)), &mut Va::regs(c, 1)); let p = std_stream(1); out(c, p, &s) }), ("vprintf", |c| { let s = printf(&cbytes(a(c, 0)), &mut Va::list(a(c, 1))); let p = std_stream(1); out(c, p, &s) }),
    ("fprintf", |c| { let s = printf(&cbytes(a(c, 1)), &mut Va::regs(c, 2)); let p = a(c, 0); out(c, p, &s) }), ("vfprintf", |c| { let s = printf(&cbytes(a(c, 1)), &mut Va::list(a(c, 2))); let p = a(c, 0); out(c, p, &s) }),
    ("fscanf", |c| { let mut l = vec![]; { let mut s = st(); while let Some(b) = s.sread(a(c, 0), 1).first() { l.push(*b); if *b == b'\n' { break; } } } let r = scanf(&l, &cbytes(a(c, 1)), &mut Va::regs(c, 2)); reti(c, r as i64) }),
    ("fseek", fseek), ("fseeko", fseek), ("fseeko64", fseek), ("ftell", ftell), ("ftello", ftell), ("ftello64", ftell), ("rewind", |c| { c.x[1] = 0; c.x[2] = 0; fseek(c) }),
    ("feof", |c| { let r = st().streams.get(&a(c, 0)).is_some_and(|s| s.eof); reti(c, r as i64) }), ("ferror", |c| { let r = st().streams.get(&a(c, 0)).is_some_and(|s| s.err); reti(c, r as i64) }), ("clearerr", |c| { if let Some(s) = st().streams.get_mut(&a(c, 0)) { s.eof = false; s.err = false; } Ok(()) }),
    ("fileno", |c| { let r = st().streams.get(&a(c, 0)).map_or(-1, |s| s.fd as i64); reti(c, r) }),
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn files_have_their_own_identity() {
        let d = std::env::temp_dir().join(format!("droine-ident-{}", std::process::id()));
        fs::create_dir_all(&d).unwrap();
        let (x, y) = (d.join("a.db"), d.join("b.db"));
        fs::write(&x, b"a").unwrap();
        fs::write(&y, b"b").unwrap();
        let s = |p: &std::path::Path| p.to_string_lossy().into_owned();
        let a1 = identity(&File::open(&x).unwrap());
        let a2 = path_identity(&s(&x));
        let b = identity(&File::open(&y).unwrap());
        assert_ne!(a1.1, 0);
        assert_eq!(a1, a2);
        assert_ne!(a1, b);
        // Folders open read-only, as SQLite opens them to sync.
        assert!(open(&s(&d), 0).is_ok());
        fs::remove_dir_all(&d).unwrap();
    }
    #[test]
    fn shared_storage_paths() {
        set_storage(
            r"C:\S".into(),
            vec![("DCIM".into(), r"C:\Users\u\Pictures".into())],
        );
        assert_eq!(hp_str("/sdcard"), r"C:\S");
        assert_eq!(
            hp_str("/storage/emulated/0/DCIM/Camera/a.jpg"),
            r"C:\Users\u\Pictures\Camera\a.jpg"
        );
        assert_eq!(hp_str("/sdcard/Music/b.mp3"), r"C:\S\Music\b.mp3");
        assert_eq!(hp_str("/sdcardx/c"), "/sdcardx/c");
        assert_eq!(hp_str("/C:/data/x"), "C:/data/x");
        set_app("com.a".into(), r"C:\D\com.a".into());
        assert_eq!(hp_str("/data/data/com.a"), r"C:\D\com.a");
        assert_eq!(
            hp_str("/data/user/0/com.a/files/usr/bin"),
            r"C:\D\com.a\files\usr\bin"
        );
        assert_eq!(hp_str("/data/data/com.ab/x"), "/data/data/com.ab/x");
        // The install directory: base.apk and the extracted lib/<abi> folder map to the Windows
        // app folder, so a device-shaped path the app reads still opens the real file.
        set_install("com.a", r"C:\A\com.a".into());
        assert_eq!(install_dir(), "/data/app/com.a-1");
        assert_eq!(hp_str("/data/app/com.a-1"), r"C:\A\com.a");
        assert_eq!(hp_str("/data/app/com.a-1/base.apk"), r"C:\A\com.a\base.apk");
        assert_eq!(hp_str("/data/app/com.a-1/lib/arm64"), r"C:\A\com.a\lib");
        assert_eq!(
            hp_str("/data/app/com.a-1/lib/arm64/libfoo.so"),
            r"C:\A\com.a\lib\libfoo.so"
        );
        assert_eq!(
            hp_str("/data/app/com.a-1/lib/arm/libfoo.so"),
            r"C:\A\com.a\lib\libfoo.so"
        );
        assert_eq!(hp_str("/data/app/com.ab-1/base.apk"), "/data/app/com.ab-1/base.apk");
        // android_lib_path: app libraries sit under the install, replaced system libraries under
        // /system, and neither reveals a Windows path.
        assert_eq!(
            android_lib_path("libsupercell.so", false),
            "/data/app/com.a-1/lib/arm64/libsupercell.so"
        );
        assert_eq!(android_lib_path("libc.so", false), "/system/lib64/libc.so");
        assert_eq!(android_lib_path("libc.so", true), "/system/lib/libc.so");
    }
}

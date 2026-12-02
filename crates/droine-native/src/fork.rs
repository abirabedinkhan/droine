//! `fork` inside one process.
//!
//! Droine runs an app's libraries in the app's own process, where guest pointers are host
//! pointers, so a child cannot have an address space of its own. A forked child is instead a host
//! thread that runs concurrently with its parent and sees memory through a private copy-on-write
//! overlay:
//!
//! - its stack and TLS block are copies of the parent's, moved to the child thread's own stack
//!   and TLS, with every word that pointed into the old ones moved along;
//! - the loaded libraries (code and data) are copied into the overlay when it forks, so the
//!   parent's later changes to globals stay out of the child's view;
//! - any other memory is read from the process until the child writes it, when the page is copied
//!   into the overlay;
//! - memory the child allocates is its own and accessed directly.
//!
//! The child runs in the interpreter, which goes through the overlay for every load, store and
//! instruction fetch; host functions go through it in [`crate::rt`]'s accessors. Its frees and
//! unmappings have no effect (the parent may still use those blocks). Descriptors are shared, as
//! after a real fork: a close by either side takes effect for the system when neither holds the
//! descriptor any more, so a pipe end stays open while the other process holds it.

use crate::cpu::{Cpu, Trap};
use crate::rt;
use std::cell::{Cell, RefCell};
use std::collections::{BTreeMap, HashMap, HashSet};
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicUsize, Ordering::SeqCst};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::Duration;

type R = Result<(), Trap>;
const PAGE: u64 = 4096;

/// Child threads that exist now: when zero, the accessors skip the overlay at once.
static ISOLATED: AtomicUsize = AtomicUsize::new(0);

#[derive(Default)]
struct Overlay {
    pages: HashMap<u64, Box<[u8; PAGE as usize]>>,
    /// Memory of the child's own, by start: end.
    owned: BTreeMap<u64, u64>,
}
impl Overlay {
    fn owns(&self, a: u64) -> bool {
        self.owned
            .range(..=a)
            .next_back()
            .is_some_and(|(_, e)| a < *e)
    }
    fn page(&mut self, p: u64) -> &mut [u8; PAGE as usize] {
        self.pages.entry(p).or_insert_with(|| {
            let mut b = Box::new([0u8; PAGE as usize]);
            if rt::readable(p * PAGE) {
                // SAFETY: the page is committed and readable.
                unsafe { std::ptr::copy((p * PAGE) as *const u8, b.as_mut_ptr(), PAGE as usize) };
            }
            b
        })
    }
}

/// A child, as its parent sees it.
struct Proc {
    pid: i32,
    /// Its parent's pid.
    parent: i32,
    /// Exit status as `wait` encodes it, once it ended.
    status: Mutex<Option<i32>>,
    killed: AtomicBool,
    /// Descriptors the child still holds from the fork.
    fds: Mutex<HashSet<i32>>,
}

thread_local! {
    /// This thread's process when it belongs to a forked child.
    static ME: RefCell<Option<Arc<Proc>>> = const { RefCell::new(None) };
    static OVERLAY: RefCell<Option<Overlay>> = const { RefCell::new(None) };
    /// The parent's pid as this child sees it.
    static PARENT: Cell<i32> = const { Cell::new(0) };
    /// The processes and threads this thread traces, and whether the stop of the attach is yet
    /// to be reported.
    static TRACEES: RefCell<HashMap<i32, bool>> = RefCell::new(HashMap::new());
}

fn procs() -> std::sync::MutexGuard<'static, Vec<Arc<Proc>>> {
    static P: OnceLock<Mutex<Vec<Arc<Proc>>>> = OnceLock::new();
    P.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
/// Descriptors closed by one side while the other still holds them.
fn pending() -> std::sync::MutexGuard<'static, HashSet<i32>> {
    static P: OnceLock<Mutex<HashSet<i32>>> = OnceLock::new();
    P.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}

/// True while this thread belongs to a forked child.
#[inline]
pub fn in_child() -> bool {
    ISOLATED.load(SeqCst) != 0 && ME.with(|m| m.borrow().is_some())
}
fn me() -> Option<Arc<Proc>> {
    if ISOLATED.load(SeqCst) == 0 {
        return None;
    }
    ME.with(|m| m.borrow().clone())
}

/// Reads `n` (at most 16) bytes as the child sees them, or None when memory is read directly.
#[inline]
pub fn load(a: u64, n: usize) -> Option<u128> {
    if ISOLATED.load(SeqCst) == 0 {
        return None;
    }
    load_slow(a, n)
}
#[cold]
fn load_slow(a: u64, n: usize) -> Option<u128> {
    OVERLAY.with(|o| {
        let o = o.borrow();
        let o = o.as_ref()?;
        if o.owns(a) {
            return None;
        }
        let (p0, p1) = (a / PAGE, (a + n as u64 - 1) / PAGE);
        if !o.pages.contains_key(&p0) && !o.pages.contains_key(&p1) {
            return None;
        }
        let mut b = [0u8; 16];
        for (i, x) in b.iter_mut().enumerate().take(n) {
            let at = a + i as u64;
            *x = match o.pages.get(&(at / PAGE)) {
                Some(pg) => pg[(at % PAGE) as usize],
                None => rt::raw_read::<u8>(at),
            };
        }
        Some(u128::from_le_bytes(b))
    })
}
/// Writes the low `n` (at most 16) bytes of `v` into the child's overlay; false when memory is
/// written directly.
#[inline]
pub fn store(a: u64, n: usize, v: u128) -> bool {
    if ISOLATED.load(SeqCst) == 0 {
        return false;
    }
    store_bytes(a, &v.to_le_bytes()[..n])
}
/// Writes bytes into the child's overlay; false when memory is written directly.
#[inline]
pub fn store_bytes(a: u64, b: &[u8]) -> bool {
    if ISOLATED.load(SeqCst) == 0 || b.is_empty() {
        return false;
    }
    store_slow(a, b)
}
#[cold]
fn store_slow(a: u64, b: &[u8]) -> bool {
    OVERLAY.with(|o| {
        let mut o = o.borrow_mut();
        let Some(o) = o.as_mut() else {
            return false;
        };
        if o.owns(a) {
            return false;
        }
        let mut i = 0;
        while i < b.len() {
            let at = a + i as u64;
            let off = (at % PAGE) as usize;
            let k = (b.len() - i).min(PAGE as usize - off);
            o.page(at / PAGE)[off..off + k].copy_from_slice(&b[i..i + k]);
            i += k;
        }
        true
    })
}
/// Copies `n` bytes as the child sees them; None when memory is read directly.
pub fn load_bytes(a: u64, n: usize) -> Option<Vec<u8>> {
    if ISOLATED.load(SeqCst) == 0 || n == 0 {
        return None;
    }
    OVERLAY.with(|o| {
        let o = o.borrow();
        let o = o.as_ref()?;
        if o.owns(a) {
            return None;
        }
        let (p0, p1) = (a / PAGE, (a + n as u64 - 1) / PAGE);
        if !(p0..=p1).any(|p| o.pages.contains_key(&p)) {
            return None;
        }
        let mut v = Vec::with_capacity(n);
        let mut i = 0;
        while i < n {
            let at = a + i as u64;
            let off = (at % PAGE) as usize;
            let k = (n - i).min(PAGE as usize - off);
            match o.pages.get(&(at / PAGE)) {
                Some(pg) => v.extend_from_slice(&pg[off..off + k]),
                None => v.extend(rt::raw_bytes(at, k)),
            }
            i += k;
        }
        Some(v)
    })
}
/// Notes memory the child allocated: it reads and writes it directly.
pub fn owned(a: u64, n: usize) {
    if ISOLATED.load(SeqCst) == 0 || a == 0 {
        return;
    }
    OVERLAY.with(|o| {
        if let Some(o) = o.borrow_mut().as_mut() {
            o.owned.insert(a, a + n as u64);
        }
    });
}

/// True when the child running on this thread was killed: it stops at the next chance.
pub fn killed() -> bool {
    me().is_some_and(|p| p.killed.load(SeqCst))
}

/// The process id the guest sees: the child's inside a child.
pub fn pid() -> i32 {
    me().map_or(std::process::id() as i32, |p| p.pid)
}
/// The parent's process id, as `getppid` reports it.
pub fn ppid() -> i32 {
    if me().is_some() {
        PARENT.with(|p| p.get())
    } else {
        1
    }
}

/// Rebases words in `[at, at + n)` that point into `[lo, lo + len)` by `delta`.
fn rebase(at: u64, n: u64, lo: u64, len: u64, delta: u64) {
    for i in (0..n).step_by(8) {
        let v: u64 = rt::raw_read(at + i);
        if v.wrapping_sub(lo) < len {
            rt::raw_write(at + i, &v.wrapping_add(delta).to_le_bytes());
        }
    }
}

/// `fork`, and `clone` without a shared address space. Returns the child's pid to the parent;
/// the child continues from the same place on a thread of its own with 0.
pub fn fork(c: &mut Cpu) -> R {
    static NEXT: AtomicI32 = AtomicI32::new(0);
    let pid = (std::process::id() as i32 % 30_000) + 2 + NEXT.fetch_add(1, SeqCst);
    let parent = pid_now();
    let (lo, n) = rt::stack();
    let tls = rt::tp() - 4096;
    let stack = rt::raw_bytes(lo, n as usize);
    let tls_bytes = rt::raw_bytes(tls, 8192);
    // Libraries as they are now, code and globals.
    let mut ov = Overlay::default();
    for m in crate::elf::modules() {
        for p in m.base / PAGE..(m.base + m.size).div_ceil(PAGE) {
            ov.page(p);
        }
    }
    // A child of a child sees its parent's overlay too.
    OVERLAY.with(|o| {
        if let Some(po) = o.borrow().as_ref() {
            for (p, b) in &po.pages {
                ov.pages.insert(*p, b.clone());
            }
        }
    });
    let fds = crate::files::open_fds();
    // Descriptors held by this process: a child does not inherit what its parent closed.
    let fds: HashSet<i32> = match me() {
        Some(p) => p.fds.lock().unwrap_or_else(|e| e.into_inner()).clone(),
        None => fds.into_iter().filter(|f| !pending().contains(f)).collect(),
    };
    let proc = Arc::new(Proc {
        pid,
        parent,
        status: Mutex::new(None),
        killed: AtomicBool::new(false),
        fds: Mutex::new(fds),
    });
    procs().push(proc.clone());
    crate::libc::rt_log(
        3,
        "droine-native",
        &format!("fork: child {pid} (from {})", crate::bridge::place(c.pc)),
    );
    let mut ch = c.clone();
    ch.x[0] = 0;
    ISOLATED.fetch_add(1, SeqCst);
    let spawned = std::thread::Builder::new()
        .name(format!("fork {pid}"))
        .stack_size(16 << 20)
        .spawn(move || {
            // The stack and TLS move to this thread's own, with pointers into them.
            let (clo, cn) = rt::stack();
            let ctls = rt::tp() - 4096;
            let n = n.min(cn);
            rt::raw_write(clo, &stack[stack.len() - n as usize..]);
            let (old, delta) = (
                lo + (stack.len() as u64 - n),
                clo.wrapping_sub(lo + (stack.len() as u64 - n)),
            );
            rt::raw_write(ctls, &tls_bytes);
            let tdelta = ctls.wrapping_sub(tls);
            rebase(clo, n, old, n, delta);
            rebase(ctls, 8192, old, n, delta);
            rebase(clo, n, tls, 8192, tdelta);
            rebase(ctls, 8192, tls, 8192, tdelta);
            for r in ch.x.iter_mut().chain([&mut ch.sp]) {
                if r.wrapping_sub(old) < n {
                    *r = r.wrapping_add(delta);
                } else if r.wrapping_sub(tls) < 8192 {
                    *r = r.wrapping_add(tdelta);
                }
            }
            ch.tp = rt::tp();
            ov.owned.insert(clo, clo + cn);
            ov.owned.insert(ctls, ctls + 8192);
            OVERLAY.with(|o| *o.borrow_mut() = Some(ov));
            ME.with(|m| *m.borrow_mut() = Some(proc.clone()));
            PARENT.with(|p| p.set(parent));
            rt::set_process(pid);
            rt::enter(ch.sp);
            let r = ch.resume();
            let status = match &r {
                Ok(()) | Err(Trap::ThreadExit(_)) => 0,
                Err(Trap::Exit(v)) => (v & 0xff) << 8,
                Err(Trap::Abort(s)) if s == "killed" => 9,
                Err(Trap::Abort(_)) => 6,
                Err(_) => 11,
            };
            crate::libc::rt_log(
                3,
                "droine-native",
                &format!(
                    "fork: child {} {}",
                    proc.pid,
                    match &r {
                        Ok(()) => "returned to the host".to_string(),
                        Err(Trap::Exit(v)) => format!("exited with {v}"),
                        Err(t) => format!("ended: {t}"),
                    }
                ),
            );
            ME.with(|m| *m.borrow_mut() = None);
            OVERLAY.with(|o| *o.borrow_mut() = None);
            ISOLATED.fetch_sub(1, SeqCst);
            let held: Vec<i32> = proc
                .fds
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .drain()
                .collect();
            for fd in held {
                release(fd);
            }
            *proc.status.lock().unwrap_or_else(|e| e.into_inner()) = Some(status);
        });
    if spawned.is_err() {
        ISOLATED.fetch_sub(1, SeqCst);
        procs().retain(|p| p.pid != pid);
        rt::errno(11);
        c.x[0] = u64::MAX;
        return Ok(());
    }
    c.x[0] = pid as u64;
    Ok(())
}
fn pid_now() -> i32 {
    pid()
}

/// Closes a descriptor for the system once no process holds it.
fn release(fd: i32) {
    let held = procs().iter().any(|p| {
        p.fds
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .contains(&fd)
    });
    if !held && pending().remove(&fd) {
        crate::files::close_now(fd);
    }
}

/// `close` from either side of a fork: Some(result) when the descriptor stays open for the
/// system because the other side holds it, None to close it now.
pub fn close(fd: i32) -> Option<i64> {
    if ISOLATED.load(SeqCst) == 0 && pending().is_empty() {
        return None;
    }
    if let Some(p) = me() {
        if !p.fds.lock().unwrap_or_else(|e| e.into_inner()).remove(&fd) {
            // Opened by the child itself.
            return None;
        }
        let parent_closed = pending().contains(&fd);
        if parent_closed {
            release(fd);
        }
        return Some(0);
    }
    let live = procs().iter().any(|p| {
        p.status.lock().unwrap_or_else(|e| e.into_inner()).is_none()
            && p.fds
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .contains(&fd)
    });
    if live {
        pending().insert(fd);
        return Some(0);
    }
    None
}

/// `waitpid(pid, status, options)` and `wait4`.
pub fn waitpid(c: &mut Cpu) -> R {
    let (want, st, opts) = (c.x[0] as i32, c.x[1], c.x[2]);
    let me_pid = pid();
    // A tracer waits for its tracees: the stop of the attach, then nothing, as they run on.
    let traced = TRACEES.with(|x| {
        let x = x.borrow();
        x.get(&want)
            .map(|s| (want, *s))
            .or_else(|| (want == -1).then(|| x.iter().find(|e| *e.1).map(|e| (*e.0, true)))?)
    });
    if let Some((t, true)) = traced {
        TRACEES.with(|x| x.borrow_mut().insert(t, false));
        if st != 0 {
            rt::write(st, &0x137fi32.to_le_bytes());
        }
        c.x[0] = t as u64;
        return Ok(());
    }
    // Tracees run on and never report again, so a tracer waiting for them waits until killed.
    let tracing = TRACEES.with(|x| {
        let x = x.borrow();
        if want == -1 {
            !x.is_empty()
        } else {
            x.contains_key(&want)
        }
    });
    loop {
        let mine: Vec<Arc<Proc>> = procs()
            .iter()
            .filter(|p| p.parent == me_pid && (want <= 0 || p.pid == want))
            .cloned()
            .collect();
        if mine.is_empty() && !tracing {
            rt::errno(10);
            c.x[0] = u64::MAX;
            return Ok(());
        }
        let done = mine.iter().find_map(|p| {
            (*p.status.lock().unwrap_or_else(|e| e.into_inner())).map(|s| (p.pid, s))
        });
        if let Some((p, s)) = done {
            procs().retain(|x| x.pid != p);
            if st != 0 {
                rt::write(st, &s.to_le_bytes());
            }
            c.x[0] = p as u64;
            return Ok(());
        }
        if killed() {
            rt::errno(4);
            c.x[0] = u64::MAX;
            return Ok(());
        }
        if opts & 1 != 0 {
            c.x[0] = 0;
            return Ok(());
        }
        std::thread::sleep(Duration::from_millis(2));
    }
}

/// `kill` of a child: Some(result) if `pid` is one. SIGKILL and SIGTERM end it.
pub fn kill(pid: i32, sig: i32) -> Option<i64> {
    let p = procs().iter().find(|p| p.pid == pid).cloned()?;
    if sig != 0 && p.status.lock().unwrap_or_else(|e| e.into_inner()).is_none() {
        p.killed.store(true, SeqCst);
    }
    Some(0)
}

/// `ptrace(request, pid, addr, data)`. A process may trace its parent or a child of its own;
/// the tracee keeps running, as one that is continued at once. Returns -errno on failure.
pub fn ptrace(req: u64, target: i32, addr: u64, data: u64, raw: bool) -> i64 {
    let parent = ppid();
    let known = me().is_some()
        && (target == parent || rt::threads(parent).contains(&(target as u32)))
        || procs().iter().any(|p| p.pid == target && p.parent == pid());
    match req {
        // TRACEME
        0 => 0,
        _ if !known => -3,
        // ATTACH: the tracee stops with SIGSTOP; SEIZE does not stop it.
        16 | 0x4206 => {
            let mut t = tracers();
            if t.get(&target).is_some_and(|p| *p != pid()) {
                return -1;
            }
            t.insert(target, pid());
            drop(t);
            TRACEES.with(|x| x.borrow_mut().insert(target, req == 16));
            0
        }
        // DETACH
        17 => {
            tracers().remove(&target);
            TRACEES.with(|x| x.borrow_mut().remove(&target));
            0
        }
        // PEEKTEXT, PEEKDATA: the raw call stores the word at `data`.
        1 | 2 => {
            if !rt::readable(addr) {
                return -5;
            }
            let v: u64 = rt::raw_read(addr);
            if raw {
                rt::write(data, &v.to_le_bytes());
                0
            } else {
                v as i64
            }
        }
        // POKETEXT, POKEDATA
        4 | 5 => {
            if !rt::readable(addr) {
                return -5;
            }
            rt::raw_write(addr, &data.to_le_bytes());
            crate::jit::flush();
            0
        }
        // GETREGSET, GETSIGINFO: registers and signal information read as zero.
        0x4204 => {
            if data != 0 {
                let (base, len): (u64, u64) = (rt::read(data), rt::read(data + 8));
                rt::write(base, &vec![0; len.min(1024) as usize]);
            }
            0
        }
        0x4202 => {
            rt::write(data, &[0; 128]);
            0
        }
        // GETEVENTMSG
        0x4201 => {
            rt::write(data, &0u64.to_le_bytes());
            0
        }
        // CONT, KILL, SINGLESTEP, SYSCALL, SETOPTIONS, SETREGSET, SETSIGINFO, INTERRUPT, LISTEN
        7 | 8 | 9 | 24 | 0x4200 | 0x4205 | 0x4203 | 0x4207 | 0x4208 => 0,
        _ => -5,
    }
}

/// Tracer of each traced process or thread.
fn tracers() -> std::sync::MutexGuard<'static, HashMap<i32, i32>> {
    static T: OnceLock<Mutex<HashMap<i32, i32>>> = OnceLock::new();
    T.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
/// The pid tracing a process or thread, as its /proc status reports; 0 if none.
pub fn tracer(pid: i32) -> i32 {
    let t = tracers().get(&pid).copied();
    // A tracer that ended no longer traces.
    t.filter(|p| {
        procs()
            .iter()
            .find(|x| x.pid == *p)
            .is_some_and(|x| x.status.lock().unwrap_or_else(|e| e.into_inner()).is_none())
    })
    .unwrap_or(0)
}

/// True if `pid` is a forked child that has not been reaped.
pub fn is_child(pid: i32) -> bool {
    procs().iter().any(|p| p.pid == pid)
}

//! Guest memory, threads and futexes.

use crate::cpu::{Cpu, Trap};
use std::alloc::{alloc, alloc_zeroed, dealloc, Layout};
use std::cell::{Cell, RefCell};
use std::collections::HashMap;
use std::sync::atomic::{AtomicU32, Ordering::SeqCst};
use std::sync::{Condvar, Mutex, OnceLock};
use std::time::{Duration, Instant};

/// True if the byte at an address can be read. Unwinders ask before they look at a frame.
#[cfg(windows)]
pub fn readable(a: u64) -> bool {
    use windows_sys::Win32::System::Memory as m;
    if !(0x1_0000..1 << 47).contains(&a) {
        return false;
    }
    // SAFETY: the structure is plain data that the call fills in.
    let mut i: m::MEMORY_BASIC_INFORMATION = unsafe { std::mem::zeroed() };
    let n = std::mem::size_of_val(&i);
    // SAFETY: querying any address is allowed; the buffer has the given size.
    let k = unsafe { m::VirtualQuery(a as *const _, &mut i, n) };
    k != 0 && i.State == m::MEM_COMMIT && i.Protect & (m::PAGE_NOACCESS | m::PAGE_GUARD) == 0
}
/// Only Windows hosts run apps.
#[cfg(not(windows))]
pub fn readable(a: u64) -> bool {
    (0x1_0000..1 << 47).contains(&a)
}
/// Memory at or close to `hint` (within 64 MiB), zeroed, or 0. Hooking code asks for pages near
/// the function it patches so that a 4-byte branch reaches them, as Linux gives when it can.
#[cfg(windows)]
pub fn map_near(hint: u64, len: usize) -> u64 {
    use windows_sys::Win32::System::Memory as m;
    const G: u64 = 0x1_0000;
    let base = hint & !(G - 1);
    for k in 0..2 * 1024u64 {
        let d = k.div_ceil(2) * G;
        let at = if k % 2 == 0 {
            base.wrapping_add(d)
        } else {
            base.wrapping_sub(d)
        };
        if !(0x100_0000..(1 << 47) - 0x100_0000).contains(&at) {
            continue;
        }
        // SAFETY: reserving and committing fresh pages at a free address touches nothing else.
        let p = unsafe {
            m::VirtualAlloc(
                at as *const _,
                len,
                m::MEM_RESERVE | m::MEM_COMMIT,
                m::PAGE_EXECUTE_READWRITE,
            )
        };
        if !p.is_null() {
            return p as u64;
        }
    }
    0
}
/// Frees memory from [`map_near`].
#[cfg(windows)]
pub fn unmap_near(p: u64) {
    use windows_sys::Win32::System::Memory as m;
    // SAFETY: `p` is the base of a region from map_near, released once.
    unsafe { m::VirtualFree(p as *mut _, 0, m::MEM_RELEASE) };
}
/// Only Windows hosts run apps.
#[cfg(not(windows))]
pub fn map_near(_: u64, _: usize) -> u64 {
    0
}
/// Only Windows hosts run apps.
#[cfg(not(windows))]
pub fn unmap_near(_: u64) {}
/// Reads a value from guest memory.
pub fn read<T: Copy>(a: u64) -> T {
    if std::mem::size_of::<T>() <= 16 {
        if let Some(v) = crate::fork::load(a, std::mem::size_of::<T>()) {
            // SAFETY: T is plain data of at most 16 bytes, read from the little-endian bytes.
            let b = v.to_le_bytes();
            return unsafe { (b.as_ptr() as *const T).read_unaligned() };
        }
    }
    raw_read(a)
}
/// Reads a value from process memory, past a forked child's view.
pub fn raw_read<T: Copy>(a: u64) -> T {
    // SAFETY: guest pointers are host pointers; a wild pointer faults as it would on Android.
    unsafe { (a as *const T).read_unaligned() }
}
/// Writes bytes to guest memory.
pub fn write(a: u64, b: &[u8]) {
    crate::cpu::watch(a, b.len() as u64, 0, "host", 0, 0);
    if crate::fork::store_bytes(a, b) {
        return;
    }
    raw_write(a, b)
}
/// Writes bytes to process memory, past a forked child's view.
pub fn raw_write(a: u64, b: &[u8]) {
    crate::cpu::watch(a, b.len() as u64, 0, "raw", 0, 0);
    // SAFETY: as for `read`. `copy` tolerates overlap with guest memory.
    unsafe { std::ptr::copy(b.as_ptr(), a as *mut u8, b.len()) }
}
/// Copies guest bytes out.
pub fn bytes(a: u64, n: usize) -> Vec<u8> {
    if let Some(v) = crate::fork::load_bytes(a, n) {
        return v;
    }
    raw_bytes(a, n)
}
/// Copies bytes out of process memory, past a forked child's view.
pub fn raw_bytes(a: u64, n: usize) -> Vec<u8> {
    let mut v = vec![0; n];
    if n > 0 {
        // SAFETY: as for `read`.
        unsafe { std::ptr::copy(a as *const u8, v.as_mut_ptr(), n) }
    }
    v
}
/// Length of a C string.
pub fn strlen(a: u64) -> usize {
    let mut n = 0;
    while read::<u8>(a + n as u64) != 0 {
        n += 1;
    }
    n
}
/// Copies a C string.
pub fn cbytes(a: u64) -> Vec<u8> {
    bytes(a, strlen(a))
}
/// Copies a C string as text.
pub fn cstr(a: u64) -> String {
    if a == 0 {
        return "(null)".into();
    }
    String::from_utf8_lossy(&cbytes(a)).into_owned()
}

/// Allocates zeroed memory that stays until [`unmap`].
pub fn map(size: usize, align: usize) -> u64 {
    if crate::a32::active() {
        return crate::a32::mem::map(size.min(u32::MAX as usize) as u32, align.max(4096) as u32)
            as u64;
    }
    let Ok(l) = Layout::from_size_align(size.max(1), align) else {
        return 0;
    };
    // SAFETY: the layout has a non-zero size.
    let p = unsafe { alloc_zeroed(l) as u64 };
    crate::fork::owned(p, size);
    p
}
/// Frees memory obtained with the same size and alignment.
pub fn unmap(a: u64, size: usize, align: usize) {
    // A forked child's releases are undone with its writes: keep the memory.
    if crate::fork::in_child() {
        return;
    }
    if crate::a32::active() {
        if a < 1 << 32 {
            crate::a32::mem::unmap(a as u32, size as u32);
        }
        return;
    }
    if let Ok(l) = Layout::from_size_align(size.max(1), align) {
        // SAFETY: the caller passes back what `map` returned.
        unsafe { dealloc(a as *mut u8, l) }
    }
}

const HEAD: usize = 16;

/// Allocates a block. A header in front holds the size and alignment.
pub fn malloc(size: usize, align: usize, zero: bool) -> u64 {
    if crate::a32::active() {
        let Ok(size) = u32::try_from(size) else {
            return 0;
        };
        return crate::a32::mem::malloc(size, align.max(16) as u32, zero) as u64;
    }
    let align = align.max(16);
    let Some(total) = size.checked_add(align) else {
        return 0;
    };
    let Ok(l) = Layout::from_size_align(total, align) else {
        return 0;
    };
    // SAFETY: the layout is non-empty; the header lies in the first `align` >= HEAD bytes.
    unsafe {
        let p = if zero { alloc_zeroed(l) } else { alloc(l) };
        if p.is_null() {
            return 0;
        }
        let u = p.add(align);
        (u.sub(HEAD) as *mut usize).write(size);
        (u.sub(8) as *mut usize).write(align | MAGIC);
        crate::fork::owned(p as u64, total);
        crate::cpu::watch_alloc(u as u64, size);
        u as u64
    }
}
/// Marks the alignment word of a live block, so that frees of other pointers and second frees
/// are refused instead of handing memory still in use back to the host's heap.
const MAGIC: usize = 0xd801_a11c << 32;
/// Size and alignment of a live block from [`malloc`].
fn head(p: u64) -> Option<(usize, usize)> {
    if p & 15 != 0 || !readable(p - HEAD as u64) {
        return None;
    }
    let (s, a): (usize, usize) = (read(p - HEAD as u64), read(p - 8));
    (a >> 32 << 32 == MAGIC && (a as u32).is_power_of_two() && a as u32 >= 16 && s < 1 << 47)
        .then_some((s, a as u32 as usize))
}
/// Size of a block from [`malloc`]; 0 for other pointers.
pub fn msize(p: u64) -> usize {
    if crate::a32::active() {
        return if p < 1 << 32 {
            crate::a32::mem::msize(p as u32) as usize
        } else {
            0
        };
    }
    head(p).map_or(0, |h| h.0)
}
/// Frees a block. False when `p` is not a live block (freed already, or never allocated by
/// [`malloc`]); nothing is freed then.
pub fn free(p: u64) -> bool {
    if crate::a32::active() {
        return p < 1 << 32 && crate::a32::mem::free(p as u32);
    }
    if p == 0 {
        return true;
    }
    if crate::fork::in_child() {
        return head(p).is_some();
    }
    let Some((s, a)) = head(p) else {
        return false;
    };
    write(p - 8, &(a as u64).to_le_bytes());
    unmap(p - a as u64, s + a, a);
    true
}
/// Resizes a block.
pub fn realloc(p: u64, size: usize) -> u64 {
    if crate::a32::active() {
        return crate::a32::mem::realloc(p as u32, size.min(u32::MAX as usize) as u32) as u64;
    }
    if p == 0 {
        return malloc(size, 16, false);
    }
    let n = malloc(size, 16, false);
    if n != 0 {
        let old = msize(p).min(size);
        // SAFETY: both blocks hold at least `old` bytes and are distinct.
        unsafe { std::ptr::copy_nonoverlapping(p as *const u8, n as *mut u8, old) };
        let _ = free(p);
    }
    n
}

// ---- futexes ----

struct Stripe(Mutex<()>, Condvar);
fn stripe(a: u64) -> &'static Stripe {
    static S: OnceLock<Vec<Stripe>> = OnceLock::new();
    let s = S.get_or_init(|| {
        (0..256)
            .map(|_| Stripe(Mutex::new(()), Condvar::new()))
            .collect()
    });
    &s[((a >> 2).wrapping_mul(0x9e37_79b9) >> 8) as usize % 256]
}
/// Atomic view of a guest word.
pub fn word(a: u64) -> &'static AtomicU32 {
    // SAFETY: futex words are aligned and live while any guest thread uses them.
    unsafe { &*(a as *const AtomicU32) }
}
/// Waits while `*a == v`. Returns false on timeout. May wake spuriously.
pub fn futex_wait(a: u64, v: u32, timeout: Option<Duration>) -> bool {
    let s = stripe(a);
    let g = s.0.lock().unwrap_or_else(|e| e.into_inner());
    if word(a).load(SeqCst) != v {
        return true;
    }
    match timeout {
        None => {
            drop(s.1.wait(g));
            true
        }
        Some(t) => match s.1.wait_timeout(g, t) {
            Ok((_, r)) => !r.timed_out(),
            Err(_) => true,
        },
    }
}
/// Wakes all waiters of a word.
pub fn futex_wake(a: u64) {
    let s = stripe(a);
    drop(s.0.lock());
    s.1.notify_all();
}
/// Three-state futex mutex.
pub fn lock(a: u64, deadline: Option<Instant>) -> bool {
    let w = word(a);
    if w.compare_exchange(0, 1, SeqCst, SeqCst).is_ok() {
        return true;
    }
    while w.swap(2, SeqCst) != 0 {
        let left = deadline.map(|d| d.saturating_duration_since(Instant::now()));
        if left == Some(Duration::ZERO) {
            return false;
        }
        futex_wait(a, 2, left);
    }
    true
}
/// Releases a mutex taken with [`lock`].
pub fn unlock(a: u64) {
    if word(a).swap(0, SeqCst) == 2 {
        futex_wake(a);
    }
}

// ---- threads ----

const STACK: usize = 4 << 20;
/// Offset of errno from the thread pointer.
pub const ERRNO: u64 = 2048;

/// Per-host-thread guest state.
struct Thread {
    tp: u64,
    tls: u64,
    stack: u64,
    sp: Cell<u64>,
    tid: u32,
    keys: RefCell<HashMap<u32, u64>>,
    modules: RefCell<HashMap<u64, u64>>,
}
impl Thread {
    fn new() -> Self {
        static NEXT: AtomicU32 = AtomicU32::new(1000);
        static FIRST: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(true);
        let stack = map(STACK, 4096);
        let tls = map(8192, 4096);
        let tp = tls + 4096;
        // Slot 5 is bionic's stack guard.
        write(tp + 40, &0x5bd1_e995_c0de_0000u64.to_le_bytes());
        // Linux gives the main thread a tid equal to the process id, and lists it in
        // /proc/<pid>/task; only the threads after it get fresh ids. The first guest thread to run
        // is the main thread, so it takes the pid.
        let tid = if FIRST.swap(false, SeqCst) {
            crate::fork::pid() as u32
        } else {
            NEXT.fetch_add(1, SeqCst)
        };
        registry().insert(tid, crate::fork::pid());
        Thread {
            tp,
            tls,
            stack,
            sp: Cell::new(stack + STACK as u64 - 4096),
            tid,
            keys: RefCell::default(),
            modules: RefCell::default(),
        }
    }
}
/// Guest threads by id, with the process each belongs to.
fn registry() -> std::sync::MutexGuard<'static, HashMap<u32, i32>> {
    static R: OnceLock<Mutex<HashMap<u32, i32>>> = OnceLock::new();
    R.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
/// Ids of the guest threads of a process, as /proc/<pid>/task lists them.
pub fn threads(pid: i32) -> Vec<u32> {
    let mut v: Vec<u32> = registry()
        .iter()
        .filter(|(_, p)| **p == pid)
        .map(|(t, _)| *t)
        .collect();
    v.sort_unstable();
    v
}
/// Moves this thread to another process (a forked child).
pub fn set_process(pid: i32) {
    let t = tid();
    registry().insert(t, pid);
}
impl Drop for Thread {
    fn drop(&mut self) {
        registry().remove(&self.tid);
        unmap(self.stack, STACK, 4096);
        unmap(self.tls, 8192, 4096);
    }
}
thread_local! {
    static T: Thread = Thread::new();
}

/// A fresh register file on this thread's guest stack, below any active guest frame.
pub fn cpu() -> Cpu {
    T.with(|t| Cpu {
        sp: (t.sp.get() - 512) & !15,
        tp: t.tp,
        ..Cpu::default()
    })
}
/// Records the guest stack pointer when entering a host function; returns the previous value.
pub fn enter(sp: u64) -> u64 {
    T.with(|t| t.sp.replace(sp))
}
/// Guest thread id.
pub fn tid() -> u32 {
    T.with(|t| t.tid)
}
/// Guest stack bounds of this thread: lowest address and size.
pub fn stack() -> (u64, u64) {
    T.with(|t| (t.stack, STACK as u64))
}
/// Sets errno.
pub fn errno(v: i32) {
    T.with(|t| write(t.tp + ERRNO, &v.to_le_bytes()));
}
/// Address of errno.
pub fn errno_ptr() -> u64 {
    T.with(|t| t.tp + ERRNO)
}
/// Thread-specific value.
pub fn getspecific(k: u32) -> u64 {
    T.with(|t| t.keys.borrow().get(&k).copied().unwrap_or(0))
}
/// Sets a thread-specific value.
pub fn setspecific(k: u32, v: u64) {
    T.with(|t| t.keys.borrow_mut().insert(k, v));
}
/// Address of this thread's copy of a module's TLS block (`id` counts from 1).
pub fn tls_block(id: u64) -> u64 {
    T.with(|t| {
        if let Some(a) = t.modules.borrow().get(&id) {
            return *a;
        }
        let m = crate::elf::modules().get(id as usize - 1).cloned();
        let (src, f, n) = m.and_then(|m| m.tls).unwrap_or((0, 0, 0));
        let a = malloc(n.max(16) as usize, 64, true);
        write(a, &bytes(src, f as usize));
        t.modules.borrow_mut().insert(id, a);
        a
    })
}
/// Thread pointer.
pub fn tp() -> u64 {
    T.with(|t| t.tp)
}
/// Runs pthread key destructors and releases TLS blocks at guest thread exit.
pub fn thread_exit(dtors: &dyn Fn(u32) -> u64) {
    for _ in 0..4 {
        let live: Vec<(u32, u64)> = T.with(|t| t.keys.borrow_mut().drain().collect());
        if live.is_empty() {
            break;
        }
        for (k, v) in live {
            let d = dtors(k);
            if d != 0 && v != 0 {
                let _: Result<u64, Trap> = cpu().call(d, &[v]);
            }
        }
    }
    let blocks: Vec<u64> = T.with(|t| t.modules.borrow_mut().drain().map(|x| x.1).collect());
    blocks.into_iter().for_each(|b| {
        free(b);
    });
}

#[cfg(test)]
mod readable_tests {
    #[test]
    fn only_mapped_memory() {
        let x = 5u8;
        assert!(super::readable(&x as *const u8 as u64));
        assert!(!super::readable(0));
        assert!(!super::readable(0xe_ffff_ffff_fff0));
    }
}

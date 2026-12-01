//! Translation of guest code into x86-64 ("JIT").
//!
//! [`run`] replaces [`Cpu::step`] in the execution loop: it runs translated blocks, which jump
//! to each other directly once both are translated, and returns to the loop at indirect
//! branches, host functions and instructions it leaves to the interpreter. Instructions without
//! a translation run in the interpreter from inside the block, so the two always agree.
//! `DROINE_JIT=0` turns translation off.
//!
//! Code memory is never freed: a flush only forgets translations and unlinks blocks, since
//! another thread may still be running in them.

pub(crate) mod emit;
pub(crate) mod x64;

use crate::cpu::{Cpu, Trap};
use std::cell::{Cell, RefCell};
use std::collections::BTreeMap;
use std::sync::atomic::{AtomicU32, AtomicU64, Ordering};
use std::sync::{Mutex, MutexGuard, OnceLock};

/// True if guest code is translated.
pub fn enabled() -> bool {
    static ON: OnceLock<bool> = OnceLock::new();
    *ON.get_or_init(|| {
        cfg!(all(windows, target_arch = "x86_64"))
            && std::env::var("DROINE_JIT").map_or(true, |v| v != "0")
            && code().is_some()
    })
}

/// Executable memory, allocated in chunks.
struct Chunk {
    base: usize,
    used: usize,
    cap: usize,
}
const CHUNK: usize = 16 << 20;

struct Code {
    chunks: Vec<Chunk>,
    /// Entry trampoline: `extern "C" fn(*mut Cpu, body) -> u32`.
    entry: usize,
    /// Guest address to translated body; 0 for addresses the interpreter runs.
    map: BTreeMap<u64, usize>,
    /// Patched jumps and their original displacement, to undo on flush.
    links: Vec<(usize, u32)>,
}

pub(crate) fn alloc(n: usize) -> Option<usize> {
    #[cfg(windows)]
    {
        use windows_sys::Win32::System::Memory::{
            VirtualAlloc, MEM_COMMIT, MEM_RESERVE, PAGE_EXECUTE_READWRITE,
        };
        // SAFETY: plain allocation; the memory is owned by the code cache for the process's life.
        let p = unsafe {
            VirtualAlloc(
                std::ptr::null(),
                n,
                MEM_COMMIT | MEM_RESERVE,
                PAGE_EXECUTE_READWRITE,
            )
        };
        (!p.is_null()).then_some(p as usize)
    }
    #[cfg(not(windows))]
    {
        let _ = n;
        None
    }
}

impl Code {
    fn new() -> Option<Code> {
        let mut c = Code {
            chunks: vec![],
            entry: 0,
            map: BTreeMap::new(),
            links: vec![],
        };
        let mut a = x64::Asm::default();
        emit::entry(&mut a);
        c.entry = c.place(&a.b)?;
        Some(c)
    }
    /// Copies code into executable memory; returns its address.
    fn place(&mut self, b: &[u8]) -> Option<usize> {
        if self
            .chunks
            .last()
            .is_none_or(|c| c.cap - c.used < b.len() + 16)
        {
            let cap = CHUNK.max(b.len() + 16);
            self.chunks.push(Chunk {
                base: alloc(cap)?,
                used: 0,
                cap,
            });
        }
        let c = self.chunks.last_mut()?;
        let at = c.base + c.used;
        // SAFETY: the range lies in the chunk's committed, unused part.
        unsafe { std::ptr::copy_nonoverlapping(b.as_ptr(), at as *mut u8, b.len()) };
        c.used = (c.used + b.len() + 15) & !15;
        Some(at)
    }
    /// The body for `pc`, translated now if needed; 0 if the interpreter runs it.
    fn get(&mut self, pc: u64) -> usize {
        if let Some(&b) = self.map.get(&pc) {
            return b;
        }
        let read = |a: u64| {
            // SAFETY: blocks stay in the page of an instruction the guest is executing.
            unsafe { (a as *const u32).read_unaligned() }
        };
        let body = match emit::block(pc, emit::MAX, interp as *const () as usize as u64, read) {
            None => 0,
            Some(mut b) => {
                // Absolute positions are known only once placed: place, then patch in place.
                match self.place(&b.asm.b) {
                    None => 0,
                    Some(base) => {
                        for &i in &b.imms {
                            let v = u64::from_le_bytes(
                                b.asm.b[i..i + 8].try_into().unwrap_or_default(),
                            );
                            let p = (base + i) as *mut u64;
                            // SAFETY: inside the block just placed.
                            unsafe { p.write_unaligned(base as u64 + v) };
                        }
                        b.asm.b.clear();
                        stats(b.len, b.native);
                        base
                    }
                }
            }
        };
        self.map.insert(pc, body);
        body
    }
    /// Points the jump at `slot` to `body`, if it can reach it.
    fn link(&mut self, slot: usize, body: usize) {
        let rel = body as i64 - (slot as i64 + 4);
        if i32::try_from(rel).is_err() || !slot.is_multiple_of(4) {
            return;
        }
        // SAFETY: `slot` is the 4-aligned displacement of a jump in a placed block; the store is
        // atomic, so a thread executing it takes either the old or the new target.
        let a = unsafe { &*(slot as *const AtomicU32) };
        let old = a.swap(rel as i32 as u32, Ordering::SeqCst);
        self.links.push((slot, old));
    }
    fn flush(&mut self) {
        self.map.clear();
        for (slot, old) in self.links.drain(..) {
            // SAFETY: as in `link`.
            unsafe { &*(slot as *const AtomicU32) }.store(old, Ordering::SeqCst);
        }
        EPOCH.fetch_add(1, Ordering::SeqCst);
    }
}

fn code() -> Option<MutexGuard<'static, Code>> {
    static C: OnceLock<Option<Mutex<Code>>> = OnceLock::new();
    let m = C.get_or_init(|| Code::new().map(Mutex::new)).as_ref()?;
    Some(m.lock().unwrap_or_else(|e| e.into_inner()))
}

static EPOCH: AtomicU64 = AtomicU64::new(0);
const FAST: usize = 4096;
struct Fast {
    epoch: u64,
    tab: Vec<(u64, usize)>,
}
thread_local! {
    static TABLE: RefCell<Fast> = RefCell::new(Fast { epoch: u64::MAX, tab: vec![(u64::MAX, 0); FAST] });
    static TRAP: Cell<Option<Trap>> = const { Cell::new(None) };
    static PANIC: Cell<Option<Box<dyn std::any::Any + Send>>> = const { Cell::new(None) };
}

fn lookup(pc: u64) -> usize {
    let e = EPOCH.load(Ordering::Acquire);
    let i = (pc >> 2) as usize % FAST;
    let hit = TABLE.with_borrow_mut(|t| {
        if t.epoch != e {
            t.tab.fill((u64::MAX, 0));
            t.epoch = e;
        }
        (t.tab[i].0 == pc).then_some(t.tab[i].1)
    });
    if let Some(b) = hit {
        return b;
    }
    let Some(mut c) = code() else { return 0 };
    let b = c.get(pc);
    drop(c);
    TABLE.with_borrow_mut(|t| {
        if t.epoch == e {
            t.tab[i] = (pc, b);
        }
    });
    b
}

/// Forgets all translations; called when guest code may have changed.
pub fn flush() {
    if enabled() {
        if let Some(mut c) = code() {
            c.flush();
        }
    }
}
/// Called when memory is unmapped: forgets translations if code lay there.
pub fn unmapped(at: u64, len: u64) {
    crate::a32::jit_unmapped(at, len);
    if !enabled() {
        return;
    }
    if let Some(mut c) = code() {
        if c.map.range(at..at.saturating_add(len)).next().is_some() {
            c.flush();
        }
    }
}

/// Runs the instruction in the interpreter, for code that has no translation of it.
extern "C" fn interp(cpu: *mut Cpu, pc: u64) -> u32 {
    // SAFETY: generated code passes the Cpu it was entered with, which `run` borrows mutably
    // for the whole call and does not touch meanwhile.
    let c = unsafe { &mut *cpu };
    c.pc = pc;
    match std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| c.step())) {
        Ok(Ok(())) => emit::EXIT_OK,
        Ok(Err(t)) => {
            TRAP.set(Some(t));
            emit::EXIT_TRAP
        }
        Err(p) => {
            // Unwinding through generated code is not possible: carry the panic out.
            PANIC.set(Some(p));
            TRAP.set(Some(Trap::Abort("panic in the interpreter".into())));
            emit::EXIT_TRAP
        }
    }
}

fn stats(len: usize, native: usize) {
    static BLOCKS: AtomicU64 = AtomicU64::new(0);
    static INSNS: AtomicU64 = AtomicU64::new(0);
    static NATIVE: AtomicU64 = AtomicU64::new(0);
    let b = BLOCKS.fetch_add(1, Ordering::Relaxed) + 1;
    let i = INSNS.fetch_add(len as u64, Ordering::Relaxed) + len as u64;
    let n = NATIVE.fetch_add(native as u64, Ordering::Relaxed) + native as u64;
    if b.is_power_of_two() && b >= 1024 {
        crate::libc::rt_log(
            4,
            "droine-jit",
            &format!(
                "{b} blocks, {i} instructions, {}% translated directly",
                n * 100 / i.max(1)
            ),
        );
    }
}

/// Runs guest code from `c.pc` until it leaves translated code.
pub fn run(c: &mut Cpu) -> Result<(), Trap> {
    let pc = c.pc;
    if pc.wrapping_sub(0x1_0000) >= (1 << 47) - 0x1_0000 {
        return c.step();
    }
    let body = lookup(pc);
    if body == 0 {
        return c.step();
    }
    static ENTRY: OnceLock<usize> = OnceLock::new();
    let entry = *ENTRY.get_or_init(|| code().map_or(0, |k| k.entry));
    if entry == 0 {
        return c.step();
    }
    // SAFETY: `entry` is the trampoline built by `emit::entry` and `body` a placed block; both
    // follow the Windows x64 convention, and generated code only touches the Cpu and the guest
    // memory the guest addresses, as the interpreter would.
    let f: extern "C" fn(*mut Cpu, usize) -> u32 = unsafe { std::mem::transmute(entry) };
    let r = f(c as *mut Cpu, body);
    match r {
        emit::EXIT_OK => {
            let slot = std::mem::take(&mut c.jit[1]);
            if slot != 0 {
                let to = c.pc;
                let b = lookup(to);
                if b != 0 {
                    if let Some(mut k) = code() {
                        // Only link into the current translations.
                        if k.map.get(&to) == Some(&b) {
                            k.link(slot as usize, b);
                        }
                    }
                }
            }
            Ok(())
        }
        emit::EXIT_FAULT => Err(Trap::Null(c.jit[0], c.pc)),
        _ => {
            if let Some(p) = PANIC.take() {
                std::panic::resume_unwind(p);
            }
            Err(TRAP
                .take()
                .unwrap_or(Trap::Abort("translated code failed".into())))
        }
    }
}

#[cfg(test)]
mod tests;

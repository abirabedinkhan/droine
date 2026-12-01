//! L4 for 32-bit ARM libraries (`armeabi`, `armeabi-v7a`).
//!
//! [`cpu`] and [`thumb`] interpret A32 and T32 code, [`jit`] translates it into x86-64,
//! [`elf`] loads shared objects, [`libc`] and [`jni`] connect them with the host. Everything
//! the guest addresses lives below 4 GiB ([`mem`]); once a 32-bit library is loaded, Droine's
//! own guest allocations ([`crate::rt::malloc`], [`crate::rt::map`]) come from there too, so
//! that host functions shared with 64-bit guests hand out addresses 32-bit code can hold.
//! A process runs libraries of one kind only, as on Android.

pub mod cpu;
pub mod elf;
mod emit;
mod jit;
pub mod jni;
pub mod libc;
pub mod mem;
mod neon;
mod thumb;
mod vfp;

pub use cpu::Cpu32;

use crate::cpu::Trap;
use cpu::R;
use std::cell::{Cell, RefCell};
use std::collections::HashMap;
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering::SeqCst};

/// The ABIs of 32-bit ARM libraries, preferred first.
pub const ABIS: [&str; 2] = ["armeabi-v7a", "armeabi"];

static ACTIVE: AtomicBool = AtomicBool::new(false);
/// True once a 32-bit library was loaded: guest memory then comes from below 4 GiB.
pub fn active() -> bool {
    ACTIVE.load(SeqCst)
}
/// Switches the process to 32-bit guests. False if the host cannot provide such memory.
pub fn activate() -> bool {
    if mem::available() {
        ACTIVE.store(true, SeqCst);
        true
    } else {
        false
    }
}

/// Forgets translated code in an unmapped range.
pub fn jit_unmapped(at: u64, len: u64) {
    if active() {
        jit::unmapped(at, len);
    }
}
/// Forgets all translated code, as `cacheflush` asks.
pub fn jit_flush() {
    jit::flush();
}

/// The address that ends [`Cpu32::call`]: the first hook slot.
pub fn return_addr() -> u32 {
    mem::hooks()
}
/// The address of hook slot `i`.
pub fn hook(i: u32) -> u32 {
    mem::hooks() + 4 * i
}
/// The hook slot of an address, if it is one.
pub fn hook_index(pc: u32) -> Option<u32> {
    let b = mem::hooks();
    (pc >= b && pc < b + 4 * mem::HOOKS).then(|| (pc - b) / 4)
}
/// First of the kernel's user helpers at the top of the address space (ARMv5 code calls them).
const KUSER: u32 = 0xffff_0f00;

const STACK: u32 = 2 << 20;

struct Thread {
    stack: u32,
    sp: Cell<u32>,
    tls: u32,
    keys: RefCell<HashMap<u32, u32>>,
}
impl Thread {
    fn new() -> Thread {
        let stack = mem::map(STACK, 4096);
        let tls = mem::map(4096, 4096);
        // TLS slot 0 points to itself, as bionic's does.
        crate::rt::write(tls as u64, &tls.to_le_bytes());
        Thread {
            stack,
            sp: Cell::new(stack + STACK - 256),
            tls,
            keys: RefCell::default(),
        }
    }
}
impl Drop for Thread {
    fn drop(&mut self) {
        mem::unmap(self.stack, STACK);
        mem::unmap(self.tls, 4096);
    }
}
thread_local! {
    static T: Thread = Thread::new();
}

/// A fresh register file on this thread's guest stack, below any active guest frame.
pub fn cpu() -> Cpu32 {
    T.with(|t| Cpu32 {
        r: {
            let mut r = [0; 16];
            r[13] = (t.sp.get() - 256) & !7;
            r
        },
        tp: t.tls,
        ..Cpu32::default()
    })
}
/// Records the guest stack pointer while a host function runs; returns the previous value.
pub fn enter_host(sp: u32) -> u32 {
    T.with(|t| t.sp.replace(sp))
}
/// Guest stack of this thread: lowest address and size.
pub fn stack() -> (u32, u32) {
    T.with(|t| (t.stack, STACK))
}
/// Thread-specific values of pthread keys.
pub fn getspecific(k: u32) -> u32 {
    T.with(|t| t.keys.borrow().get(&k).copied().unwrap_or(0))
}
/// Sets a thread-specific value.
pub fn setspecific(k: u32, v: u32) {
    T.with(|t| {
        t.keys.borrow_mut().insert(k, v);
    });
}
/// Takes all thread-specific values, for destructors at thread exit.
pub fn take_specific() -> Vec<(u32, u32)> {
    T.with(|t| t.keys.borrow_mut().drain().collect())
}

/// Instructions executed, for speed reports.
pub static STEPS: AtomicU32 = AtomicU32::new(0);

impl Cpu32 {
    /// Calls `f` (bit 0 selects Thumb) with integer arguments under AAPCS; returns r0.
    pub fn call(&mut self, f: u32, args: &[u32]) -> R<u32> {
        Ok(self.call64(f, args)? as u32)
    }
    /// As [`call`](Self::call), returning r1:r0.
    pub fn call64(&mut self, f: u32, args: &[u32]) -> R<u64> {
        let saved = (
            self.pc, self.npc, self.thumb, self.it, self.r[14], self.r[13],
        );
        let n = args.len().min(4);
        self.r[..n].copy_from_slice(&args[..n]);
        let extra = &args[n..];
        let mut sp = (self.r[13] - 4 * extra.len() as u32) & !7;
        self.r[13] = sp;
        for a in extra {
            self.st(sp, 4, *a)?;
            sp += 4;
        }
        self.it = 0;
        let r = self.enter(f);
        let v = self.r[0] as u64 | (self.r[1] as u64) << 32;
        (
            self.pc, self.npc, self.thumb, self.it, self.r[14], self.r[13],
        ) = saved;
        r.map(|_| v)
    }

    /// Runs `f` with the registers as they are until it returns to the host.
    pub fn enter(&mut self, f: u32) -> R {
        let ret = return_addr();
        self.r[14] = ret;
        self.bx(f);
        self.pc = self.npc;
        crate::fault::install();
        loop {
            let pc = self.pc;
            if pc == ret {
                return Ok(());
            }
            if let Some(i) = hook_index(pc) {
                let lr = self.r[14];
                self.bx(lr);
                self.pc = self.npc;
                let outer =
                    crate::fault::enter(pc as u64, lr as u64, self.r[0] as u64, self.r[1] as u64);
                let prev = enter_host(self.r[13]);
                let r = libc::dispatch(self, i);
                enter_host(prev);
                crate::fault::leave(outer);
                r?;
                continue;
            }
            if pc >= KUSER {
                self.kuser(pc)?;
                continue;
            }
            let r = if jit::enabled() {
                jit::run(self)
            } else {
                self.step()
            };
            if let Err(e) = r {
                self.report(&e);
                return Err(e);
            }
        }
    }

    /// The kernel's user helpers: get_tls, cmpxchg, memory_barrier, cmpxchg64.
    fn kuser(&mut self, pc: u32) -> R {
        use std::sync::atomic::{AtomicU64, Ordering};
        match pc {
            0xffff_0fe0 => self.r[0] = self.tp,
            0xffff_0fc0 => {
                let (old, new, p) = (self.r[0], self.r[1], self.r[2]);
                self.chk(p)?;
                // SAFETY: a guest word, aligned as the helper requires.
                let a = unsafe { &*(p as u64 as *const AtomicU32) };
                let ok = a
                    .compare_exchange(old, new, Ordering::SeqCst, Ordering::SeqCst)
                    .is_ok();
                self.r[0] = !ok as u32;
                self.nzcv[2] = ok;
            }
            0xffff_0fa0 => std::sync::atomic::fence(Ordering::SeqCst),
            0xffff_0f60 => {
                let (old, new, p) = (self.ld64(self.r[0])?, self.ld64(self.r[1])?, self.r[2]);
                self.chk(p)?;
                // SAFETY: a guest doubleword, aligned as the helper requires.
                let a = unsafe { &*(p as u64 as *const AtomicU64) };
                let ok = a
                    .compare_exchange(old, new, Ordering::SeqCst, Ordering::SeqCst)
                    .is_ok();
                self.r[0] = !ok as u32;
                self.nzcv[2] = ok;
            }
            _ => {
                return Err(Trap::Abort(format!(
                    "jump to {pc:#x} (lr {})",
                    crate::bridge::place(self.r[14] as u64)
                )))
            }
        }
        let lr = self.r[14];
        self.bx(lr);
        self.pc = self.npc;
        Ok(())
    }

    /// Logs the registers when guest code failed.
    fn report(&self, e: &Trap) {
        if !matches!(e, Trap::Undefined(..) | Trap::Abort(_) | Trap::Null(..)) {
            return;
        }
        let at = |v: u32| crate::bridge::place(v as u64);
        let mut s = format!(
            "{} at {} ({}) lr={} sp={:#x}",
            crate::bridge::describe(e),
            at(self.pc),
            if self.thumb { "Thumb" } else { "ARM" },
            at(self.r[14]),
            self.r[13]
        );
        for (i, r) in self.r.iter().enumerate().take(13) {
            s += &format!(" r{i}={r:#x}");
        }
        crate::libc::rt_log(6, "droine-native", &s);
    }
}

#[cfg(all(test, windows))]
mod tests;

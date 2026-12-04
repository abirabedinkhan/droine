//! Signals the guest raises for itself: `brk` and `raise`, delivered to the handler installed with
//! `sigaction`, as Linux would. Protection code installs a `SIGTRAP` handler and then traps on
//! purpose, so that the handler does work for it and resumes after the `brk`.
//!
//! Faults and signals sent by other processes are not delivered.

use crate::cpu::{Cpu, Trap};

type R = Result<(), Trap>;
use crate::rt::{read, write};
use std::cell::RefCell;
use std::sync::Mutex;

/// `sa_flags` bit: the handler takes `siginfo_t` and `ucontext_t`.
const SA_SIGINFO: u64 = 4;
/// `si_code` of a `brk`.
const TRAP_BRKPT: u32 = 1;
const SIGILL: u64 = 4;
const ILL_ILLOPC: u32 = 1;
const SIGTRAP: u64 = 5;
const SIGNALS: usize = 65;

/// Handler and flags per signal.
static ACTIONS: Mutex<[(u64, u64); SIGNALS]> = Mutex::new([(0, 0); SIGNALS]);

/// Layout of `ucontext_t` on arm64.
const UC_FAULT: u64 = 176;
const UC_REGS: u64 = 184;
const UC_SP: u64 = 432;
const UC_PC: u64 = 440;
const UC_PSTATE: u64 = 448;
/// The frame the kernel builds: `siginfo_t` (128 bytes), then `ucontext_t` with its 4 KiB of
/// vector state. Unwinders find the `ucontext_t` 128 bytes above the handler's stack pointer.
const FRAME: u64 = 0x1800;
const UC_AT: u64 = 128;

/// Code that returns from a handler, as the kernel's `__kernel_rt_sigreturn`: `mov x8, #139;
/// svc #0`. Unwinders recognise a signal frame by reading these instructions at the return
/// address, so they must be real code.
fn trampoline() -> u64 {
    static T: std::sync::OnceLock<u64> = std::sync::OnceLock::new();
    *T.get_or_init(|| {
        let p = crate::rt::malloc(16, 16, true);
        write(p, &0xd280_1168u32.to_le_bytes());
        write(p + 4, &0xd400_0001u32.to_le_bytes());
        p
    })
}

thread_local! {
    /// What the signals being handled interrupted: the vector registers and the stack frame.
    static SAVED: RefCell<Vec<([u128; 32], u64)>> = const { RefCell::new(Vec::new()) };
}

/// Installs or reads an action. `kernel` is the layout of the `rt_sigaction` system call, else
/// that of `sigaction` in bionic.
pub fn sigaction(sig: u64, act: u64, old: u64, kernel: bool) -> i32 {
    if sig == 0 || sig as usize >= SIGNALS || sig == 9 || sig == 19 {
        return -22;
    }
    let (h_at, f_at) = if kernel { (0, 8) } else { (8, 0) };
    let mut l = ACTIONS.lock().unwrap_or_else(|e| e.into_inner());
    let (oh, of) = l[sig as usize];
    if old != 0 {
        write(old, &[0; 32]);
        write(old + h_at, &oh.to_le_bytes());
        write(old + f_at, &(of as u32).to_le_bytes());
    }
    if act != 0 {
        l[sig as usize] = (read::<u64>(act + h_at), read::<u32>(act + f_at) as u64);
    }
    0
}

/// `signal(2)`: installs a handler and returns the previous one.
pub fn signal(sig: u64, handler: u64) -> u64 {
    if sig == 0 || sig as usize >= SIGNALS {
        return u64::MAX;
    }
    std::mem::replace(
        &mut ACTIONS.lock().unwrap_or_else(|e| e.into_inner())[sig as usize],
        (handler, 0),
    )
    .0
}

/// The handler the guest installed for `sig`, if it is code rather than default or ignore.
fn handler(sig: u64) -> Option<(u64, u64)> {
    let (h, f) = *ACTIONS.lock().unwrap_or_else(|e| e.into_inner()).get(sig as usize)?;
    (h > 1).then_some((h, f))
}

impl Cpu {
    /// Delivers a synchronous signal raised at `at` to the guest's handler, as the kernel does:
    /// the registers go to a `ucontext_t` on the stack, the handler runs with its return address
    /// at `sigreturn`, and what the handler left in the `ucontext_t` becomes the registers again.
    /// False if the guest has no handler.
    pub fn raise_signal(&mut self, sig: u64, code: u32, at: u64) -> bool {
        let Some((h, flags)) = handler(sig) else {
            return false;
        };
        let ret = trampoline();
        let frame = self.sp.wrapping_sub(FRAME) & !15;
        write(frame, &vec![0; FRAME as usize]);
        let si = frame;
        let uc = frame + UC_AT;
        write(si, &(sig as u32).to_le_bytes());
        write(si + 8, &code.to_le_bytes());
        write(si + 16, &at.to_le_bytes());
        write(uc + UC_FAULT, &at.to_le_bytes());
        for (i, r) in self.x.iter().enumerate() {
            write(uc + UC_REGS + 8 * i as u64, &r.to_le_bytes());
        }
        write(uc + UC_SP, &self.sp.to_le_bytes());
        write(uc + UC_PC, &at.to_le_bytes());
        let [n, z, c, v] = self.nzcv;
        let pstate = (n as u64) << 31 | (z as u64) << 30 | (c as u64) << 29 | (v as u64) << 28;
        write(uc + UC_PSTATE, &pstate.to_le_bytes());
        SAVED.with(|s| s.borrow_mut().push((self.v, uc)));
        self.x[0] = sig;
        self.x[1] = if flags & SA_SIGINFO != 0 { si } else { 0 };
        self.x[2] = if flags & SA_SIGINFO != 0 { uc } else { 0 };
        self.x[30] = ret;
        self.sp = frame;
        self.pc = h;
        true
    }

    /// `brk`: SIGTRAP to the guest's handler if it has one.
    pub fn trap_signal(&mut self, at: u64) -> bool {
        self.raise_signal(SIGTRAP, TRAP_BRKPT, at)
    }

    /// An undefined instruction: SIGILL to the guest's handler if it has one, as the kernel does.
    /// Crash reporters (Breakpad) poison a function's first instruction with an illegal word and a
    /// SIGILL handler that records the call and recovers; without this they would abort Droine.
    pub fn illegal_signal(&mut self, at: u64) -> bool {
        self.raise_signal(SIGILL, ILL_ILLOPC, at)
    }
}

/// `rt_sigreturn`, where the handler returns to: puts back the registers from the `ucontext_t`.
pub fn sigreturn(c: &mut Cpu) -> R {
    let Some((v, uc)) = SAVED.with(|s| s.borrow_mut().pop()) else {
        return Err(Trap::Abort("sigreturn without a signal".into()));
    };
    for i in 0..31 {
        c.x[i] = read::<u64>(uc + UC_REGS + 8 * i as u64);
    }
    c.sp = read::<u64>(uc + UC_SP);
    c.pc = read::<u64>(uc + UC_PC);
    let p = read::<u64>(uc + UC_PSTATE);
    c.nzcv = [p >> 31 & 1 != 0, p >> 30 & 1 != 0, p >> 29 & 1 != 0, p >> 28 & 1 != 0];
    c.v = v;
    Ok(())
}

//! AArch64 user-mode interpreter: integer, branch, system and load/store instructions.
//! Spec: Arm Architecture Reference Manual for A-profile, chapter C4.
//!
//! Guest pointers are host pointers. Host functions are reached by jumping to addresses at or
//! above [`HOOK_BASE`], which no real mapping uses.

use crate::simd;
use std::sync::atomic::{fence, AtomicU16, AtomicU32, AtomicU64, AtomicU8, Ordering::SeqCst};

/// First address that denotes a host function.
pub const HOOK_BASE: u64 = 0x00f0_0000_0000_0000;
/// Return address that ends [`Cpu::call`].
pub const RETURN: u64 = HOOK_BASE - 16;

/// Why guest execution stopped abnormally.
#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error)]
pub enum Trap {
    /// Instruction the interpreter does not know.
    #[error("unsupported ARM instruction {0:#010x} at {1:#x}")]
    Undefined(u32, u64),
    /// Access to the null page or outside user space.
    #[error("bad pointer {0:#x} at {1:#x}")]
    Null(u64, u64),
    /// A symbol nobody provides was called.
    #[error("native function {0} is not implemented")]
    Missing(String),
    /// abort, failed assertion or `brk`.
    #[error("native code aborted: {0}")]
    Abort(String),
    /// The guest called `exit`.
    #[error("native code called exit({0})")]
    Exit(i32),
    /// The guest thread called `pthread_exit`.
    #[error("thread exit")]
    ThreadExit(u64),
}

pub(crate) type R<T = ()> = Result<T, Trap>;

/// Register state of one guest thread.
#[derive(Clone, Default)]
pub struct Cpu {
    /// General registers.
    pub x: [u64; 31],
    /// Stack pointer.
    pub sp: u64,
    /// Program counter.
    pub pc: u64,
    /// N, Z, C, V.
    pub nzcv: [bool; 4],
    /// Vector registers.
    pub v: [u128; 32],
    /// Thread pointer.
    pub tp: u64,
    /// Floating-point control (kept, rounding mode not honoured).
    pub fpcr: u64,
    pub(crate) excl: Option<(u64, u128)>,
    /// Scratch of translated code: the faulting address, and the exit to chain.
    pub(crate) jit: [u64; 2],
}

/// # Safety
/// Guest memory is process memory: `a` must be readable for `T`, which only holds for well-behaved
/// guest code. The null page is rejected by the callers.
#[inline(always)]
unsafe fn rd<T: Copy>(a: u64) -> T {
    (a as *const T).read_unaligned()
}
/// # Safety
/// As for [`rd`], but writable.
#[inline(always)]
unsafe fn wr<T>(a: u64, v: T) {
    (a as *mut T).write_unaligned(v)
}

/// With `DROINE_WATCH=<offset>` (hex, into the first library whose name contains `supercell`),
/// logs every guest or host store that touches those 8 bytes. `DROINE_WATCH_PTR=<offset>+<delta>`
/// follows a pointer instead: the 8-byte word at `offset` is watched, and so is `delta` bytes into
/// whatever it is set to point at. Guest stores are only seen by the interpreter (`DROINE_JIT=0`).
#[inline(always)]
pub(crate) fn watch(a: u64, len: u64, v: u64, how: &str, pc: u64, lr: u64) {
    static W: std::sync::OnceLock<(Option<u64>, Option<(u64, u64)>)> = std::sync::OnceLock::new();
    static DYN: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    let (fixed, ptr) = *W.get_or_init(|| {
        let hex = |s: &str| u64::from_str_radix(s.trim_start_matches("0x"), 16).ok();
        let fixed = std::env::var("DROINE_WATCH").ok().and_then(|s| hex(&s));
        let ptr = std::env::var("DROINE_WATCH_PTR").ok().and_then(|s| {
            let (o, d) = s.split_once('+')?;
            Some((hex(o)?, hex(d)?))
        });
        (fixed, ptr)
    });
    let allocs = alloc_watch();
    if fixed.is_none() && ptr.is_none() && allocs.is_none() {
        return;
    }
    if let Some((_, _, list)) = allocs {
        let hits = list.lock().unwrap().iter().any(|&t| a < t + 8 && a + len > t);
        if hits {
            eprintln!(
                "watch: heap {how} {a:#x} <- {v:#x} ({len} bytes) pc={} lr={}",
                crate::bridge::place(pc),
                crate::bridge::place(lr)
            );
        }
    }
    let mods = crate::elf::modules();
    let want = std::env::var("DROINE_WATCH_MODULE").unwrap_or_else(|_| "supercell".into());
    let Some(m) = mods.iter().find(|m| m.name.contains(&want)) else {
        return;
    };
    let hit = |at: u64| a < at + 8 && a + len > at;
    let say = |what: &str| {
        eprintln!(
            "watch: {what} {how} {a:#x} <- {v:#x} ({len} bytes) pc={} lr={}",
            crate::bridge::place(pc),
            crate::bridge::place(lr)
        )
    };
    if fixed.is_some_and(|o| hit(m.base + o)) {
        say("word");
    }
    if let Some((o, d)) = ptr {
        if hit(m.base + o) {
            if len == 8 {
                DYN.store(v.wrapping_add(d), std::sync::atomic::Ordering::SeqCst);
                if v != 0 && crate::rt::readable(v + d) {
                    eprintln!("watch: target now holds {:#x}", crate::rt::read::<u64>(v + d));
                }
            }
            say("pointer");
        }
        let t = DYN.load(std::sync::atomic::Ordering::SeqCst);
        if t != 0 && hit(t) {
            say("target");
        }
    }
}
/// With `DROINE_TRACE_PC=<offset>,...` (hex, into the first library whose name contains
/// `supercell`), logs the registers whenever the interpreter reaches one of those addresses
/// (`DROINE_JIT=0`).
#[inline(always)]
fn trace_pc(c: &Cpu) {
    static P: std::sync::OnceLock<Vec<u64>> = std::sync::OnceLock::new();
    let p = P.get_or_init(|| {
        std::env::var("DROINE_TRACE_PC")
            .map(|s| s.split(',').filter_map(|o| u64::from_str_radix(o.trim_start_matches("0x"), 16).ok()).collect())
            .unwrap_or_default()
    });
    if p.is_empty() {
        return;
    }
    static BASE: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    let mut base = BASE.load(std::sync::atomic::Ordering::Relaxed);
    if base == 0 {
        let mods = crate::elf::modules();
        match mods.iter().find(|m| m.name.contains("supercell")) {
            Some(m) => base = m.base,
            None => return,
        }
        BASE.store(base, std::sync::atomic::Ordering::Relaxed);
    }
    if c.pc >= base && p.contains(&(c.pc - base)) {
        let r: Vec<String> = (0..31).map(|i| format!("x{i}={:#x}", c.x[i])).collect();
        if let Ok(spec) = std::env::var("DROINE_TRACE_DUMP") {
            // `<register>:<length>`: the bytes at the address in a register, then, for each
            // pointer in its first words, the bytes behind that.
            if let Some((r, n)) = spec.split_once(':') {
                let r: usize = r.parse().unwrap_or(0);
                let n: u64 = n.parse().unwrap_or(64);
                let a = c.x[r];
                let hex = |a: u64| -> String {
                    (0..n)
                        .map(|i| {
                            if crate::rt::readable(a + i) {
                                format!("{:02x}", crate::rt::read::<u8>(a + i))
                            } else {
                                "??".into()
                            }
                        })
                        .collect()
                };
                eprintln!("pc-trace: dump x{r}={a:#x}: {}", hex(a));
                for w in 0..4 {
                    if crate::rt::readable(a + 8 * w) {
                        let q = crate::rt::read::<u64>(a + 8 * w);
                        if q > 0x10000 && crate::rt::readable(q) {
                            eprintln!("pc-trace:   [{w}]={q:#x}: {}", hex(q));
                        }
                    }
                }
            }
        }
        if let Some(o) = std::env::var("DROINE_TRACE_ABS")
            .ok()
            .and_then(|s| u64::from_str_radix(s.trim_start_matches("0x"), 16).ok())
        {
            eprintln!("pc-trace: [lib+{o:#x}] = {:#x}", crate::rt::read::<u64>(base + o));
        }
        if let Some(d) = std::env::var("DROINE_TRACE_MEM")
            .ok()
            .and_then(|s| u64::from_str_radix(s.trim_start_matches("0x"), 16).ok())
        {
            if crate::rt::readable(c.x[0] + d) {
                eprintln!("pc-trace: [x0+{d:#x}] = {:#x}", crate::rt::read::<u64>(c.x[0] + d));
            }
        }
        eprintln!(
            "pc-trace: {} lr={} x9={} {}",
            crate::bridge::place(c.pc),
            crate::bridge::place(c.x[30]),
            crate::bridge::place(c.x[9]),
            r.join(" ")
        );
    }
}
type AllocWatch = (u64, u64, std::sync::Mutex<Vec<u64>>);
/// `DROINE_WATCH_ALLOC=<minimum size>+<delta>` (hex): follows `delta` bytes into every block of at
/// least that size from `malloc`/`calloc`.
fn alloc_watch() -> Option<&'static AllocWatch> {
    static A: std::sync::OnceLock<Option<AllocWatch>> = std::sync::OnceLock::new();
    A.get_or_init(|| {
        let s = std::env::var("DROINE_WATCH_ALLOC").ok()?;
        let (m, d) = s.split_once('+')?;
        let hex = |s: &str| u64::from_str_radix(s.trim_start_matches("0x"), 16).ok();
        Some((hex(m)?, hex(d)?, std::sync::Mutex::new(Vec::new())))
    })
    .as_ref()
}
/// True if any watch is configured, so the JIT should leave guest stores to the interpreter
/// (which calls [`watch`]); zero cost when no watch is set.
pub(crate) fn watching() -> bool {
    static F: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
    *F.get_or_init(|| {
        std::env::var_os("DROINE_WATCH").is_some()
            || std::env::var_os("DROINE_WATCH_PTR").is_some()
            || std::env::var_os("DROINE_WATCH_ALLOC").is_some()
    })
}
/// Notes a new block for `DROINE_WATCH_ALLOC`.
pub(crate) fn watch_alloc(p: u64, size: usize) {
    if let Some((min, delta, list)) = alloc_watch() {
        if size as u64 >= *min && p != 0 {
            let mut l = list.lock().unwrap();
            // A reused address starts over.
            if l.len() > 4096 {
                l.clear();
            }
            l.push(p + delta);
            eprintln!("watch: block {p:#x} of {size:#x} bytes");
        }
    }
}
/// Debug probe: `DROINE_SET=<offset>:<register number>=<value>` (hex offset, decimal register,
/// hex value) sets a register when the interpreter reaches the address in the `supercell` library.
#[inline(always)]
fn probe_set(c: &mut Cpu) {
    static P: std::sync::OnceLock<Option<(u64, usize, u64)>> = std::sync::OnceLock::new();
    let Some((off, reg, val)) = *P.get_or_init(|| {
        let s = std::env::var("DROINE_SET").unwrap_or("0:0=0".into());
        let (o, rest) = s.split_once(':')?;
        let (r, v) = rest.split_once('=')?;
        Some((
            u64::from_str_radix(o, 16).ok()?,
            r.parse().ok()?,
            u64::from_str_radix(v.trim_start_matches("0x"), 16).ok()?,
        ))
    }) else {
        return;
    };
    static BASE: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    let mut base = BASE.load(std::sync::atomic::Ordering::Relaxed);
    if base == 0 {
        let mods = crate::elf::modules();
        match mods.iter().find(|m| m.name.contains("supercell")) {
            Some(m) => base = m.base,
            None => return,
        }
        BASE.store(base, std::sync::atomic::Ordering::Relaxed);
        // `DROINE_POKE=<offset>=<32-bit value>,...` writes words once the library is loaded.
        if let Ok(l) = std::env::var("DROINE_POKE") {
            for e in l.split(',') {
                if let Some((o, v)) = e.split_once('=') {
                    if let (Ok(o), Ok(v)) = (u64::from_str_radix(o, 16), u32::from_str_radix(v, 16)) {
                        crate::rt::write(base + o, &v.to_le_bytes());
                    }
                }
            }
        }
    }
    if c.pc == base + off {
        c.x[reg] = val;
    }
    // `DROINE_RET=<offset>,...`: the function there returns 0 at once.
    static RET: std::sync::OnceLock<Vec<u64>> = std::sync::OnceLock::new();
    let r = RET.get_or_init(|| {
        std::env::var("DROINE_RET")
            .map(|s| s.split(',').filter_map(|o| u64::from_str_radix(o, 16).ok()).collect())
            .unwrap_or_default()
    });
    if !r.is_empty() && c.pc >= base && r.contains(&(c.pc - base)) {
        crate::libc::rt_log(5, "droine-native", &format!("skipping function at {}", crate::bridge::place(c.pc)));
        c.x[0] = 0;
        c.pc = c.x[30];
    }
}
/// True if host calls are logged: `DROINE_HOOK_TRACE` for every thread, `DROINE_FORK_TRACE` for
/// forked children.
pub(crate) fn trace_hooks(child: bool) -> bool {
    static T: std::sync::OnceLock<(bool, bool)> = std::sync::OnceLock::new();
    let (all, fork) = *T.get_or_init(|| {
        (
            std::env::var_os("DROINE_HOOK_TRACE").is_some(),
            std::env::var_os("DROINE_FORK_TRACE").is_some(),
        )
    });
    all || child && fork
}
/// With `DROINE_DUMP` set to a folder, writes each loaded library's memory there as
/// `<name>.<base>.bin` (unreadable pages as zeros): code that decrypts itself can then be read.
fn dump_modules() {
    let Some(dir) = std::env::var_os("DROINE_DUMP") else {
        return;
    };
    let dir = std::path::PathBuf::from(dir);
    let _ = std::fs::create_dir_all(&dir);
    for m in crate::elf::modules() {
        let mut b = vec![0u8; m.size as usize];
        for (i, page) in b.chunks_mut(4096).enumerate() {
            let at = m.base + i as u64 * 4096;
            if crate::rt::readable(at) {
                page.copy_from_slice(&crate::rt::raw_bytes(at, page.len()));
            }
        }
        let _ = std::fs::write(dir.join(format!("{}.{:x}.bin", m.name, m.base)), b);
    }
}
/// A printable C string at `p` for traces, as ` "text"`, or nothing.
fn text_at(p: u64) -> String {
    if !crate::rt::readable(p) || !crate::rt::readable(p + 63) {
        return String::new();
    }
    let b = crate::rt::bytes(p, 64);
    let n = b.iter().position(|c| *c == 0).unwrap_or(64);
    if n < 3 || !b[..n].iter().all(|c| (0x20..0x7f).contains(c)) {
        return String::new();
    }
    format!(" {:?}", String::from_utf8_lossy(&b[..n]))
}
/// Reads `1 << sz` bytes of process memory.
fn rd_any(a: u64, sz: u32) -> u64 {
    // SAFETY: see `rd`; the caller checked the address.
    unsafe {
        match sz {
            0 => rd::<u8>(a) as u64,
            1 => rd::<u16>(a) as u64,
            2 => rd::<u32>(a) as u64,
            _ => rd::<u64>(a),
        }
    }
}

#[inline(always)]
fn bits(w: u32, lo: u32, n: u32) -> u32 {
    (w >> lo) & ((1 << n) - 1)
}
#[inline(always)]
fn sx(v: u64, n: u32) -> u64 {
    (((v << (64 - n)) as i64) >> (64 - n)) as u64
}

/// Decodes a logical immediate.
pub(crate) fn bitmask(n: u32, imms: u32, immr: u32, sf: bool) -> Option<u64> {
    let len = 31 - ((n << 6) | (!imms & 0x3f)).leading_zeros().min(31);
    if (n << 6 | (!imms & 0x3f)) == 0 || len == 0 {
        return None;
    }
    let size = 1u32 << len;
    if !sf && size > 32 {
        return None;
    }
    let (s, r) = (imms & (size - 1), immr & (size - 1));
    if s == size - 1 {
        return None;
    }
    let ones = (1u64 << (s + 1)) - 1;
    let mask = if size == 64 {
        u64::MAX
    } else {
        (1 << size) - 1
    };
    let mut e = if r == 0 {
        ones
    } else {
        (ones >> r | ones << (size - r)) & mask
    };
    let mut k = size;
    while k < 64 {
        e |= e << k;
        k *= 2;
    }
    Some(if sf { e } else { e & 0xffff_ffff })
}

fn shift(v: u64, kind: u32, n: u32, sf: bool) -> u64 {
    if sf {
        match kind {
            0 => v << n,
            1 => v >> n,
            2 => ((v as i64) >> n) as u64,
            _ => v.rotate_right(n),
        }
    } else {
        let v = v as u32;
        (match kind {
            0 => v << (n & 31),
            1 => v >> (n & 31),
            2 => ((v as i32) >> (n & 31)) as u32,
            _ => v.rotate_right(n & 31),
        }) as u64
    }
}

fn crc32(mut crc: u32, v: u64, bytes: u32, poly: u32) -> u32 {
    for i in 0..bytes {
        crc ^= (v >> (8 * i)) as u8 as u32;
        for _ in 0..8 {
            crc = crc >> 1 ^ if crc & 1 != 0 { poly } else { 0 };
        }
    }
    crc
}

/// Host calls kept for reports of a thread's end.
const TRAIL: usize = 24;

impl Cpu {
    /// Reads Xn (31 is zero).
    #[inline(always)]
    pub fn r(&self, n: u32) -> u64 {
        if n == 31 {
            0
        } else {
            self.x[n as usize]
        }
    }
    #[inline(always)]
    fn w(&mut self, n: u32, v: u64, sf: bool) {
        if n != 31 {
            self.x[n as usize] = if sf { v } else { v & 0xffff_ffff };
        }
    }
    #[inline(always)]
    fn rsp(&self, n: u32) -> u64 {
        if n == 31 {
            self.sp
        } else {
            self.x[n as usize]
        }
    }
    #[inline(always)]
    fn wsp(&mut self, n: u32, v: u64) {
        if n == 31 {
            self.sp = v
        } else {
            self.x[n as usize] = v
        }
    }
    #[inline(always)]
    fn chk(&self, a: u64) -> R {
        // User space of Windows and of arm64 Android ends below 2^47 on the hosts Droine runs on.
        if a.wrapping_sub(0x1_0000) >= (1 << 47) - 0x1_0000 {
            return Err(Trap::Null(a, self.pc));
        }
        Ok(())
    }
    /// Loads `1 << sz` bytes.
    #[inline(always)]
    pub fn ld(&self, a: u64, sz: u32) -> R<u64> {
        self.chk(a)?;
        if let Some(v) = crate::fork::load(a, 1 << sz) {
            return Ok(v as u64);
        }
        // SAFETY: see `rd`.
        Ok(unsafe {
            match sz {
                0 => rd::<u8>(a) as u64,
                1 => rd::<u16>(a) as u64,
                2 => rd::<u32>(a) as u64,
                _ => rd::<u64>(a),
            }
        })
    }
    /// Stores `1 << sz` bytes.
    #[inline(always)]
    pub fn st(&self, a: u64, sz: u32, v: u64) -> R {
        self.chk(a)?;
        watch(a, 1 << sz, v, "store", self.pc, self.x[30]);
        if crate::fork::store(a, 1 << sz, v as u128) {
            return Ok(());
        }
        // SAFETY: see `wr`.
        unsafe {
            match sz {
                0 => wr(a, v as u8),
                1 => wr(a, v as u16),
                2 => wr(a, v as u32),
                _ => wr(a, v),
            }
        }
        Ok(())
    }
    fn ldv(&self, a: u64, sz: u32) -> R<u128> {
        if sz == 4 {
            self.chk(a)?;
            if let Some(v) = crate::fork::load(a, 16) {
                return Ok(v);
            }
            // SAFETY: see `rd`.
            return Ok(unsafe { rd::<u128>(a) });
        }
        Ok(self.ld(a, sz)? as u128)
    }
    fn stv(&self, a: u64, sz: u32, v: u128) -> R {
        if sz == 4 {
            self.chk(a)?;
            if crate::fork::store(a, 16, v) {
                return Ok(());
            }
            // SAFETY: see `wr`.
            watch(a, 16, v as u64, "vstore", self.pc, self.x[30]);
            unsafe { wr(a, v) };
            return Ok(());
        }
        self.st(a, sz, v as u64)
    }

    /// Evaluates a condition code.
    #[inline(always)]
    pub fn cond(&self, c: u32) -> bool {
        let [n, z, cf, v] = self.nzcv;
        let r = match c >> 1 {
            0 => z,
            1 => cf,
            2 => n,
            3 => v,
            4 => cf && !z,
            5 => n == v,
            6 => n == v && !z,
            _ => return true,
        };
        r != (c & 1 != 0)
    }

    fn add(&mut self, a: u64, b: u64, carry: bool, sf: bool, flags: bool) -> u64 {
        if sf {
            let (r, c1) = a.overflowing_add(b);
            let (r, c2) = r.overflowing_add(carry as u64);
            if flags {
                let v = (!(a ^ b) & (a ^ r)) >> 63 != 0;
                self.nzcv = [(r as i64) < 0, r == 0, c1 || c2, v];
            }
            r
        } else {
            let (a, b) = (a as u32, b as u32);
            let (r, c1) = a.overflowing_add(b);
            let (r, c2) = r.overflowing_add(carry as u32);
            if flags {
                let v = (!(a ^ b) & (a ^ r)) >> 31 != 0;
                self.nzcv = [(r as i32) < 0, r == 0, c1 || c2, v];
            }
            r as u64
        }
    }
    fn addsub(&mut self, a: u64, b: u64, sub: bool, sf: bool, flags: bool) -> u64 {
        if sub {
            self.add(a, !b, true, sf, flags)
        } else {
            self.add(a, b, false, sf, flags)
        }
    }
    fn logic_flags(&mut self, r: u64, sf: bool) {
        let n = if sf { (r as i64) < 0 } else { (r as i32) < 0 };
        let z = if sf { r == 0 } else { r as u32 == 0 };
        self.nzcv = [n, z, false, false];
    }
    fn extend(&self, m: u32, opt: u32, amt: u32) -> u64 {
        let v = self.r(m);
        let e = match opt {
            0 => v as u8 as u64,
            1 => v as u16 as u64,
            2 => v as u32 as u64,
            4 => v as i8 as u64,
            5 => v as i16 as u64,
            6 => v as i32 as u64,
            _ => v,
        };
        e << amt
    }

    /// Executes one instruction. `pc` must not be a hook address.
    #[inline(always)]
    pub fn step(&mut self) -> R {
        let pc = self.pc;
        self.chk(pc)?;
        // SAFETY: pc is inside a loaded module unless the guest jumped astray.
        let w: u32 = match crate::fork::load(pc, 4) {
            Some(v) => v as u32,
            None => unsafe { rd(pc) },
        };
        self.pc = pc.wrapping_add(4);
        let r = self.exec(w, pc);
        match r {
            // Report faults at the faulting instruction.
            Err(Trap::Undefined(w, _)) => Err(Trap::Undefined(w, pc)),
            Err(Trap::Null(a, _)) => Err(Trap::Null(a, pc)),
            r => r,
        }
    }

    fn dp_imm(&mut self, w: u32, pc: u64) -> R {
        let (rd, rn, sf) = (w & 31, bits(w, 5, 5), w >> 31 != 0);
        match bits(w, 23, 3) {
            0 | 1 => {
                let imm = sx((bits(w, 5, 19) << 2 | bits(w, 29, 2)) as u64, 21);
                let v = if sf {
                    (pc & !0xfff).wrapping_add(imm << 12)
                } else {
                    pc.wrapping_add(imm)
                };
                self.w(rd, v, true);
            }
            2 => {
                let imm = (bits(w, 10, 12) as u64) << if w >> 22 & 1 != 0 { 12 } else { 0 };
                let (sub, flags) = (w >> 30 & 1 != 0, w >> 29 & 1 != 0);
                let r = self.addsub(self.rsp(rn), imm, sub, sf, flags);
                let r = if sf { r } else { r as u32 as u64 };
                if flags {
                    self.w(rd, r, sf);
                } else {
                    self.wsp(rd, r);
                }
            }
            4 => {
                let m = bitmask(bits(w, 22, 1), bits(w, 10, 6), bits(w, 16, 6), sf)
                    .ok_or(Trap::Undefined(w, pc))?;
                let a = self.r(rn);
                let r = match bits(w, 29, 2) {
                    1 => a | m,
                    2 => a ^ m,
                    _ => a & m,
                };
                let r = if sf { r } else { r as u32 as u64 };
                if bits(w, 29, 2) == 3 {
                    self.logic_flags(r, sf);
                    self.w(rd, r, sf);
                } else {
                    self.wsp(rd, r);
                }
            }
            5 => {
                let sh = bits(w, 21, 2) * 16;
                let imm = (bits(w, 5, 16) as u64) << sh;
                let v = match bits(w, 29, 2) {
                    0 => !imm,
                    2 => imm,
                    3 => self.r(rd) & !(0xffff << sh) | imm,
                    _ => return Err(Trap::Undefined(w, pc)),
                };
                self.w(rd, v, sf);
            }
            6 => {
                let (r, s) = (bits(w, 16, 6), bits(w, 10, 6));
                let size = if sf { 64 } else { 32 };
                if r >= size || s >= size {
                    return Err(Trap::Undefined(w, pc));
                }
                let src = self.r(rn);
                let src = if sf { src } else { src as u32 as u64 };
                let opc = bits(w, 29, 2);
                // Field of `len` bits taken from `from` and placed at `to`.
                let (from, to, len) = if s >= r {
                    (r, 0, s - r + 1)
                } else {
                    (0, size - r, s + 1)
                };
                let mask = if len >= 64 { u64::MAX } else { (1 << len) - 1 };
                let f = src >> from & mask;
                let v = match opc {
                    0 => sx(f, len) << to,
                    1 => self.r(rd) & !(mask << to) | f << to,
                    _ => f << to,
                };
                self.w(rd, v, sf);
            }
            7 => {
                let (n, m, s) = (self.r(rn), self.r(bits(w, 16, 5)), bits(w, 10, 6));
                let v = if sf {
                    ((n as u128) << 64 | m as u128) >> s
                } else {
                    (((n as u32 as u64) << 32 | m as u32 as u64) >> s) as u128
                };
                self.w(rd, v as u64, sf);
            }
            _ => return Err(Trap::Undefined(w, pc)),
        }
        Ok(())
    }

    fn branch(&mut self, w: u32, pc: u64) -> R {
        let rt = w & 31;
        let rel = |imm: u32, n: u32| pc.wrapping_add(sx((imm as u64) << 2, n + 2));
        if w & 0x7c00_0000 == 0x1400_0000 {
            if w >> 31 != 0 {
                self.x[30] = pc + 4;
            }
            self.pc = rel(bits(w, 0, 26), 26);
        } else if w & 0x7e00_0000 == 0x3400_0000 {
            let v = self.r(rt);
            let zero = if w >> 31 != 0 { v == 0 } else { v as u32 == 0 };
            if zero != (w >> 24 & 1 != 0) {
                self.pc = rel(bits(w, 5, 19), 19);
            }
        } else if w & 0x7e00_0000 == 0x3600_0000 {
            let b = bits(w, 31, 1) << 5 | bits(w, 19, 5);
            if (self.r(rt) >> b & 1 != 0) == (w >> 24 & 1 != 0) {
                self.pc = rel(bits(w, 5, 14), 14);
            }
        } else if w & 0xff00_0000 == 0x5400_0000 {
            if self.cond(w & 15) {
                self.pc = rel(bits(w, 5, 19), 19);
            }
        } else if w & 0xfe00_0000 == 0xd600_0000 {
            // Pointer authentication variants behave as plain branches.
            let op = bits(w, 21, 4) & 7;
            let to = self.r(bits(w, 5, 5));
            match op {
                0 => self.pc = to,
                1 => {
                    self.x[30] = pc + 4;
                    self.pc = to;
                }
                2 if w & 0x800 != 0 => self.pc = self.x[30],
                2 => self.pc = to,
                _ => return self.undefined(w, pc),
            }
        } else if w & 0xffc0_0000 == 0xd500_0000 {
            self.system(w)?;
        } else if w & 0xffe0_001f == 0xd400_0001 {
            return crate::libc::syscall(self);
        } else if w & 0xffe0_001f == 0xd420_0000 {
            // The guest may have a SIGTRAP handler that does the work of this instruction.
            if bits(w, 5, 16) == 1 && std::env::var_os("DROINE_SKIP_BRK").is_some() {
                crate::libc::rt_log(5, "droine-native", &format!("skipping brk at {}", crate::bridge::place(pc)));
                return Ok(());
            }
            if bits(w, 5, 16) == 1 && self.trap_signal(pc) {
                return Ok(());
            }
            return Err(Trap::Abort(format!(
                "brk #{} ({})",
                bits(w, 5, 16),
                crate::bridge::place(pc)
            )));
        } else {
            return self.undefined(w, pc);
        }
        Ok(())
    }

    /// A genuinely unallocated encoding that no decoder matched: as the kernel does for an
    /// illegal instruction, deliver SIGILL to the guest if it installed a handler (crash
    /// reporters such as Breakpad poison a function's first word and catch the SIGILL to record
    /// and recover); otherwise report it, so a decoder gap for a real instruction stays loud.
    /// Decodes and runs one instruction word at `pc`; `self.pc` is already `pc + 4`.
    fn exec(&mut self, w: u32, pc: u64) -> R {
        match w >> 25 & 15 {
            8 | 9 => self.dp_imm(w, pc),
            10 | 11 => self.branch(w, pc),
            4 | 6 | 12 | 14 => self.mem(w, pc),
            5 | 13 => self.dp_reg(w),
            7 | 15 => simd::exec(self, w),
            _ => self.undefined(w, pc),
        }
    }

    /// A word no decoder matched. A crash reporter may have poisoned a function's first
    /// instruction in memory with an illegal word (Breakpad writes `0xf4ccffcc`) and rely on a
    /// SIGILL handler to record the call, unpoison and resume — a handshake Droine does not run.
    /// The file still holds the original instruction, so if memory was patched (the file differs)
    /// run the original and carry on, as Droine already does for a broken patch on a libc stub.
    /// Otherwise it is genuinely illegal: SIGILL to the guest if it has a handler, else report it,
    /// so a decoder gap for a real instruction stays loud.
    fn undefined(&mut self, w: u32, pc: u64) -> R {
        if let Some(o) = crate::elf::original_code(pc) {
            if o != w {
                return self.exec(o, pc);
            }
        }
        if self.illegal_signal(pc) {
            Ok(())
        } else {
            Err(Trap::Undefined(w, pc))
        }
    }

    fn system(&mut self, w: u32) -> R {
        let rt = w & 31;
        match w & 0xffff_ffe0 {
            0xd53b_d040 => self.w(rt, self.tp, true),
            0xd51b_d040 => self.tp = self.r(rt),
            0xd53b_4400 => self.w(rt, self.fpcr, true),
            0xd51b_4400 => self.fpcr = self.r(rt),
            0xd53b_4200 => {
                let [n, z, c, v] = self.nzcv.map(u64::from);
                self.w(rt, n << 31 | z << 30 | c << 29 | v << 28, true);
            }
            0xd51b_4200 => {
                let v = self.r(rt);
                self.nzcv = [31, 30, 29, 28].map(|b| v >> b & 1 != 0);
            }
            0xd53b_e040 | 0xd53b_e020 => {
                let t = crate::libc::monotonic_nanos();
                self.w(rt, t, true)
            }
            0xd53b_e000 => self.w(rt, 1_000_000_000, true),
            0xd53b_0020 => self.w(rt, 0x8444_c004, true),
            0xd53b_00e0 => self.w(rt, 0x10, true), // DC ZVA prohibited
            0xd503_3040 | 0xd503_3f40 | 0xd503_3e40 => self.excl = None,
            // IC IVAU: code changed, translations are stale.
            0xd50b_7520 => crate::jit::flush(),
            // Remaining identification and status registers read as zero.
            _ if w & 0xfff0_0000 == 0xd530_0000 => self.w(rt, 0, true),
            _ => {
                if w & 0xffff_f0e0 == 0xd503_3080 || w & 0xffff_f0e0 == 0xd503_30a0 {
                    fence(SeqCst); // DSB, DMB
                }
                // Hints, barriers, cache maintenance and other MSR have no effect here.
            }
        }
        Ok(())
    }

    fn dp_reg(&mut self, w: u32) -> R {
        let (d, n, m, sf) = (w & 31, bits(w, 5, 5), bits(w, 16, 5), w >> 31 != 0);
        let und = Err(Trap::Undefined(w, 0));
        if w & 0x1f00_0000 == 0x0a00_0000 {
            let mut b = shift(self.r(m), bits(w, 22, 2), bits(w, 10, 6), sf);
            if w >> 21 & 1 != 0 {
                b = !b;
            }
            let a = self.r(n);
            let r = match bits(w, 29, 2) {
                1 => a | b,
                2 => a ^ b,
                _ => a & b,
            };
            if bits(w, 29, 2) == 3 {
                self.logic_flags(r, sf);
            }
            self.w(d, r, sf);
        } else if w & 0x1f20_0000 == 0x0b00_0000 {
            let b = shift(self.r(m), bits(w, 22, 2), bits(w, 10, 6), sf);
            let r = self.addsub(self.r(n), b, w >> 30 & 1 != 0, sf, w >> 29 & 1 != 0);
            self.w(d, r, sf);
        } else if w & 0x1f20_0000 == 0x0b20_0000 {
            let b = self.extend(m, bits(w, 13, 3), bits(w, 10, 3));
            let flags = w >> 29 & 1 != 0;
            let r = self.addsub(self.rsp(n), b, w >> 30 & 1 != 0, sf, flags);
            let r = if sf { r } else { r as u32 as u64 };
            if flags {
                self.w(d, r, sf);
            } else {
                self.wsp(d, r);
            }
        } else if w & 0x1fe0_fc00 == 0x1a00_0000 {
            let b = self.r(m);
            let b = if w >> 30 & 1 != 0 { !b } else { b };
            let c = self.nzcv[2];
            let r = self.add(self.r(n), b, c, sf, w >> 29 & 1 != 0);
            self.w(d, r, sf);
        } else if w & 0x1fe0_0000 == 0x1a40_0000 {
            if self.cond(bits(w, 12, 4)) {
                let b = if w >> 11 & 1 != 0 {
                    m as u64
                } else {
                    self.r(m)
                };
                self.addsub(self.r(n), b, w >> 30 & 1 != 0, sf, true);
            } else {
                self.nzcv = [3, 2, 1, 0].map(|b| w >> b & 1 != 0);
            }
        } else if w & 0x1fe0_0000 == 0x1a80_0000 {
            let v = if self.cond(bits(w, 12, 4)) {
                self.r(n)
            } else {
                let b = self.r(m);
                match (w >> 30 & 1, w >> 10 & 1) {
                    (0, 0) => b,
                    (0, _) => b.wrapping_add(1),
                    (_, 0) => !b,
                    _ => b.wrapping_neg(),
                }
            };
            self.w(d, v, sf);
        } else if w & 0x5fe0_0000 == 0x1ac0_0000 {
            let (a, b) = (self.r(n), self.r(m));
            let sh = if sf { b as u32 & 63 } else { b as u32 & 31 };
            let v = match bits(w, 10, 6) {
                2 if sf => a.checked_div(b).unwrap_or(0),
                2 => (a as u32).checked_div(b as u32).unwrap_or(0) as u64,
                3 if sf => match b {
                    0 => 0,
                    _ => (a as i64).wrapping_div(b as i64) as u64,
                },
                3 => match b as u32 {
                    0 => 0,
                    _ => (a as i32).wrapping_div(b as i32) as u32 as u64,
                },
                k @ 8..=11 => shift(a, k - 8, sh, sf),
                k @ 16..=19 => crc32(a as u32, b, 1 << (k - 16), 0xedb8_8320) as u64,
                k @ 20..=23 => crc32(a as u32, b, 1 << (k - 20), 0x82f6_3b78) as u64,
                _ => return und,
            };
            self.w(d, v, sf);
        } else if w & 0x5fe0_0000 == 0x5ac0_0000 {
            let a = self.r(n);
            if m != 0 {
                // Pointer authentication is not modelled: signing and checking are no-ops.
                return Ok(());
            }
            let v = match (bits(w, 10, 6), sf) {
                (0, true) => a.reverse_bits(),
                (0, _) => (a as u32).reverse_bits() as u64,
                (1, _) => (a >> 8 & 0x00ff_00ff_00ff_00ff) | (a & 0x00ff_00ff_00ff_00ff) << 8,
                (2, true) => a.swap_bytes().rotate_left(32),
                (2, _) => (a as u32).swap_bytes() as u64,
                (3, _) => a.swap_bytes(),
                (4, true) => a.leading_zeros() as u64,
                (4, _) => (a as u32).leading_zeros() as u64,
                (5, true) => ((a ^ (a as i64 >> 1) as u64).leading_zeros() as u64).wrapping_sub(1),
                (5, _) => {
                    let a = a as u32;
                    ((a ^ (a as i32 >> 1) as u32).leading_zeros()).wrapping_sub(1) as u64
                }
                _ => return und,
            };
            self.w(d, v, sf);
        } else if w & 0x1f00_0000 == 0x1b00_0000 {
            let (a, b, c) = (self.r(n), self.r(m), self.r(bits(w, 10, 5)));
            let sub = w >> 15 & 1 != 0;
            let acc = |p: u64| {
                if sub {
                    c.wrapping_sub(p)
                } else {
                    c.wrapping_add(p)
                }
            };
            let v = match bits(w, 21, 3) {
                0 => acc(a.wrapping_mul(b)),
                1 => acc((a as i32 as i64).wrapping_mul(b as i32 as i64) as u64),
                2 => ((a as i64 as i128 * b as i64 as i128) >> 64) as u64,
                5 => acc((a as u32 as u64) * (b as u32 as u64)),
                6 => ((a as u128 * b as u128) >> 64) as u64,
                _ => return und,
            };
            self.w(d, v, sf);
        } else {
            return und;
        }
        Ok(())
    }

    /// Load of `1 << sz` bytes into a general register, `opc` as encoded (1 zero-extends, 2
    /// sign-extends to 64 bits, 3 to 32), or a store when `opc` is 0.
    fn ldst(&mut self, a: u64, sz: u32, opc: u32, t: u32) -> R {
        match opc {
            0 => self.st(a, sz, self.r(t))?,
            1 => {
                let v = self.ld(a, sz)?;
                self.w(t, v, true);
            }
            _ if sz == 3 => {} // prefetch
            _ => {
                let v = sx(self.ld(a, sz)?, 8 << sz);
                self.w(t, v, opc == 2);
            }
        }
        Ok(())
    }

    fn mem(&mut self, w: u32, pc: u64) -> R {
        let (t, n, sz, v) = (w & 31, bits(w, 5, 5), w >> 30, w >> 26 & 1 != 0);
        if w & 0x3b00_0000 == 0x3900_0000 || w & 0x3b00_0000 == 0x3800_0000 {
            let opc = bits(w, 22, 2);
            let scale = if v && opc & 2 != 0 { 4 } else { sz };
            let base = self.rsp(n);
            let mut back = None;
            let a = if w >> 24 & 1 != 0 {
                base.wrapping_add((bits(w, 10, 12) as u64) << scale)
            } else if w >> 21 & 1 == 0 {
                let off = base.wrapping_add(sx(bits(w, 12, 9) as u64, 9));
                match bits(w, 10, 2) {
                    0 | 2 => off,
                    1 => {
                        back = Some(off);
                        base
                    }
                    _ => {
                        back = Some(off);
                        off
                    }
                }
            } else {
                match bits(w, 10, 2) {
                    2 => {
                        let s = if w >> 12 & 1 != 0 { scale } else { 0 };
                        base.wrapping_add(self.extend(bits(w, 16, 5), bits(w, 13, 3), s))
                    }
                    0 if !v => return self.atomic(w),
                    _ if !v && sz == 3 => {
                        // LDRAA/LDRAB without authentication.
                        let imm = bits(w, 22, 1) << 9 | bits(w, 12, 9);
                        let a = base.wrapping_add(sx((imm as u64) << 3, 13));
                        let x = self.ld(a, 3)?;
                        if w >> 11 & 1 != 0 {
                            self.wsp(n, a);
                        }
                        self.w(t, x, true);
                        return Ok(());
                    }
                    _ => return Err(Trap::Undefined(w, pc)),
                }
            };
            if v {
                if opc & 1 != 0 {
                    self.v[t as usize] = self.ldv(a, scale)?;
                } else {
                    self.stv(a, scale, self.v[t as usize])?;
                }
            } else {
                self.ldst(a, sz, opc, t)?;
            }
            if let Some(b) = back {
                self.wsp(n, b);
            }
        } else if w & 0x3a00_0000 == 0x2800_0000 {
            let (t2, load) = (bits(w, 10, 5), w >> 22 & 1 != 0);
            let scale = if v { 2 + sz } else { 2 + (sz >> 1) };
            if scale > 4 {
                return Err(Trap::Undefined(w, pc));
            }
            let off = sx(bits(w, 15, 7) as u64, 7) << scale;
            let base = self.rsp(n);
            let mode = bits(w, 23, 2);
            let a = if mode == 1 {
                base
            } else {
                base.wrapping_add(off)
            };
            let b = a.wrapping_add(1 << scale);
            if v {
                if load {
                    let (x, y) = (self.ldv(a, scale)?, self.ldv(b, scale)?);
                    self.v[t as usize] = x;
                    self.v[t2 as usize] = y;
                } else {
                    self.stv(a, scale, self.v[t as usize])?;
                    self.stv(b, scale, self.v[t2 as usize])?;
                }
            } else if load {
                let (mut x, mut y) = (self.ld(a, scale)?, self.ld(b, scale)?);
                if sz == 1 {
                    (x, y) = (sx(x, 32), sx(y, 32));
                }
                self.w(t, x, true);
                self.w(t2, y, true);
            } else {
                self.st(a, scale, self.r(t))?;
                self.st(b, scale, self.r(t2))?;
            }
            if mode & 1 != 0 {
                self.wsp(n, base.wrapping_add(off));
            }
        } else if w & 0x3b00_0000 == 0x1800_0000 {
            let a = pc.wrapping_add(sx((bits(w, 5, 19) as u64) << 2, 21));
            match (v, sz) {
                (true, 3) => return Err(Trap::Undefined(w, pc)),
                (true, s) => self.v[t as usize] = self.ldv(a, 2 + s)?,
                (_, 0) => {
                    let x = self.ld(a, 2)?;
                    self.w(t, x, true)
                }
                (_, 1) => {
                    let x = self.ld(a, 3)?;
                    self.w(t, x, true)
                }
                (_, 2) => {
                    let x = sx(self.ld(a, 2)?, 32);
                    self.w(t, x, true)
                }
                _ => {}
            }
        } else if w & 0x3f20_0c00 == 0x1900_0000 {
            let a = self.rsp(n).wrapping_add(sx(bits(w, 12, 9) as u64, 9));
            fence(SeqCst);
            self.ldst(a, sz, bits(w, 22, 2), t)?;
        } else if w & 0x3f00_0000 == 0x0800_0000 {
            return self.exclusive(w);
        } else if w & 0xbe00_0000 == 0x0c00_0000 {
            return self.structs(w);
        } else {
            return Err(Trap::Undefined(w, pc));
        }
        Ok(())
    }

    /// Exclusive, acquire/release and compare-and-swap. Exclusives compare the loaded value, so an
    /// ABA change goes unnoticed, as with other emulators built on compare-and-swap.
    fn exclusive(&mut self, w: u32) -> R {
        let (t, n, s, t2) = (w & 31, bits(w, 5, 5), bits(w, 16, 5), bits(w, 10, 5));
        let (sz, o2, l, o1) = (w >> 30, w >> 23 & 1, w >> 22 & 1, w >> 21 & 1);
        let a = self.rsp(n);
        self.chk(a)?;
        match (o2, o1) {
            (0, 0) => {
                if l != 0 {
                    let x = self.atomic_load(a, sz);
                    self.excl = Some((a, x as u128));
                    self.w(t, x, true);
                } else {
                    let ok = match self.excl.take() {
                        Some((ea, old)) if ea == a => self.cas(a, sz, old as u64, self.r(t)).1,
                        _ => false,
                    };
                    self.w(s, !ok as u64, true);
                }
            }
            (0, _) if sz >= 2 => {
                // Pair of words or doublewords. Guarded by one lock: x86-64 has no 128-bit atomic
                // reachable from stable Rust.
                static LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());
                let _g = LOCK.lock().unwrap_or_else(|e| e.into_inner());
                let es = sz;
                let step = 1u64 << es;
                let cur = |c: &Cpu| -> R<u128> {
                    Ok(c.ld(a, es)? as u128 | (c.ld(a + step, es)? as u128) << 64)
                };
                if l != 0 {
                    let x = cur(self)?;
                    self.excl = Some((a, x));
                    self.w(t, x as u64, true);
                    self.w(t2, (x >> 64) as u64, true);
                } else {
                    let ok = match self.excl.take() {
                        Some((ea, old)) => ea == a && cur(self)? == old,
                        None => false,
                    };
                    if ok {
                        self.st(a, es, self.r(t))?;
                        self.st(a + step, es, self.r(t2))?;
                    }
                    self.w(s, !ok as u64, true);
                }
            }
            (0, _) => {
                // CASP: registers s, s+1 compare; t, t+1 swap.
                static LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());
                let _g = LOCK.lock().unwrap_or_else(|e| e.into_inner());
                let es = 2 + (sz & 1);
                let step = 1u64 << es;
                let (x, y) = (self.ld(a, es)?, self.ld(a + step, es)?);
                let m = if es == 2 { 0xffff_ffff } else { u64::MAX };
                if x == self.r(s) & m && y == self.r(s + 1) & m {
                    self.st(a, es, self.r(t))?;
                    self.st(a + step, es, self.r(t + 1))?;
                }
                self.w(s, x, true);
                self.w(s + 1, y, true);
            }
            (_, 0) => {
                if l != 0 {
                    let x = self.ld(a, sz)?;
                    fence(SeqCst);
                    self.w(t, x, true);
                } else {
                    fence(SeqCst);
                    self.st(a, sz, self.r(t))?;
                    fence(SeqCst);
                }
            }
            _ => {
                let (old, _) = self.cas(a, sz, self.r(s), self.r(t));
                self.w(s, old, true);
            }
        }
        Ok(())
    }

    /// Compare-and-swap; returns the previous value and whether it was replaced.
    fn cas(&self, a: u64, sz: u32, old: u64, new: u64) -> (u64, bool) {
        if let Some(cur) = crate::fork::load(a, 1 << sz) {
            let m = if sz == 3 {
                u64::MAX
            } else {
                (1u64 << (8 << sz)) - 1
            };
            let cur = cur as u64 & m;
            let ok = cur == old & m;
            if ok {
                watch(a, 1 << sz, new, "cas", self.pc, self.x[30]);
                crate::fork::store(a, 1 << sz, new as u128);
            }
            return (cur, ok);
        }
        if crate::fork::in_child() && crate::fork::store(a, 1 << sz, rd_any(a, sz) as u128) {
            return self.cas(a, sz, old, new);
        }
        watch(a, 1 << sz, new, "cas", self.pc, self.x[30]);
        macro_rules! go {
            ($t:ty, $at:ty) => {{
                // SAFETY: the guest guarantees that atomics are aligned and valid (as ARM requires).
                let p = unsafe { &*(a as *const $at) };
                match p.compare_exchange(old as $t, new as $t, SeqCst, SeqCst) {
                    Ok(v) => (v as u64, true),
                    Err(v) => (v as u64, false),
                }
            }};
        }
        match sz {
            0 => go!(u8, AtomicU8),
            1 => go!(u16, AtomicU16),
            2 => go!(u32, AtomicU32),
            _ => go!(u64, AtomicU64),
        }
    }
    fn atomic_load(&self, a: u64, sz: u32) -> u64 {
        if let Some(v) = crate::fork::load(a, 1 << sz) {
            return v as u64;
        }
        // SAFETY: see `cas`.
        unsafe {
            match sz {
                0 => (*(a as *const AtomicU8)).load(SeqCst) as u64,
                1 => (*(a as *const AtomicU16)).load(SeqCst) as u64,
                2 => (*(a as *const AtomicU32)).load(SeqCst) as u64,
                _ => (*(a as *const AtomicU64)).load(SeqCst),
            }
        }
    }
    /// Atomic read-modify-write; returns the previous value.
    fn amo(&self, a: u64, sz: u32, f: impl Fn(u64) -> u64) -> u64 {
        let mut cur = self.atomic_load(a, sz);
        loop {
            match self.cas(a, sz, cur, f(cur)) {
                (v, true) => return v,
                (v, false) => cur = v,
            }
        }
    }

    fn atomic(&mut self, w: u32) -> R {
        let (t, n, s, sz) = (w & 31, bits(w, 5, 5), bits(w, 16, 5), w >> 30);
        let a = self.rsp(n);
        self.chk(a)?;
        let op = bits(w, 12, 4);
        if op == 12 {
            // LDAPR
            let x = self.atomic_load(a, sz);
            self.w(t, x, true);
            return Ok(());
        }
        let b = self.r(s);
        let nb = 8 << sz;
        let old = self.amo(a, sz, |x| match op {
            0 => x.wrapping_add(b),
            1 => x & !b,
            2 => x ^ b,
            3 => x | b,
            4 => std::cmp::max(sx(x, nb) as i64, sx(b, nb) as i64) as u64,
            5 => std::cmp::min(sx(x, nb) as i64, sx(b, nb) as i64) as u64,
            6 => x.max(b << (64 - nb) >> (64 - nb)),
            7 => x.min(b << (64 - nb) >> (64 - nb)),
            _ => b,
        });
        if op > 8 {
            return Err(Trap::Undefined(w, 0));
        }
        self.w(t, old, true);
        Ok(())
    }

    /// LD1-4/ST1-4, multiple and single structures.
    fn structs(&mut self, w: u32) -> R {
        let (t, n, q, load) = (w & 31, bits(w, 5, 5), w >> 30 & 1, w >> 22 & 1 != 0);
        let (op, size, m) = (bits(w, 12, 4), bits(w, 10, 2), bits(w, 16, 5));
        let post = w >> 23 & 1 != 0;
        let base = self.rsp(n);
        let mut a = base;
        let rg = |k: u32| ((t + k) % 32) as usize;
        if w >> 24 & 1 == 0 {
            let (regs, sel) = match op {
                0 => (1, 4),
                2 => (4, 1),
                4 => (1, 3),
                6 => (3, 1),
                7 => (1, 1),
                8 => (1, 2),
                10 => (2, 1),
                _ => return Err(Trap::Undefined(w, 0)),
            };
            let lanes = (8 << q) >> size;
            if sel == 1 {
                // LD1 and ST1 move whole registers: lanes lie in memory as in the register.
                let (sz, n) = (3 + q, 8u64 << q);
                for k in 0..regs {
                    let at = a.wrapping_add(k as u64 * n);
                    if load {
                        self.v[rg(k)] = self.ldv(at, sz)?;
                    } else {
                        self.stv(at, sz, self.v[rg(k)])?;
                    }
                }
                if post {
                    let off = if m == 31 { regs as u64 * n } else { self.r(m) };
                    self.wsp(bits(w, 5, 5), base.wrapping_add(off));
                }
                return Ok(());
            }
            let mut out = self.v;
            for rep in 0..regs {
                if load {
                    for k in 0..sel {
                        out[rg(rep + k)] = 0;
                    }
                }
                for e in 0..lanes {
                    for k in 0..sel {
                        let r = rg(rep + k);
                        if load {
                            let x = self.ld(a, size)?;
                            simd::put(&mut out[r], e, size, x);
                        } else {
                            self.st(a, size, simd::get(self.v[r], e, size))?;
                        }
                        a += 1 << size;
                    }
                }
            }
            if load {
                self.v = out;
            }
        } else {
            let sel = (bits(w, 13, 1) << 1 | bits(w, 21, 1)) + 1;
            let s = bits(w, 12, 1);
            let (esz, idx, rep) = match op >> 2 {
                0 => (0, q << 3 | s << 2 | size, false),
                1 => (1, q << 2 | s << 1 | size >> 1, false),
                2 if size & 1 == 0 => (2, q << 1 | s, false),
                2 => (3, q, false),
                _ => (size, 0, true),
            };
            for k in 0..sel {
                let r = rg(k);
                if rep {
                    let x = self.ld(a, esz)?;
                    self.v[r] = simd::dup(x, esz, q != 0);
                } else if load {
                    let x = self.ld(a, esz)?;
                    simd::put(&mut self.v[r], idx, esz, x);
                } else {
                    self.st(a, esz, simd::get(self.v[r], idx, esz))?;
                }
                a += 1 << esz;
            }
        }
        if post {
            let next = if m == 31 {
                a
            } else {
                base.wrapping_add(self.r(m))
            };
            self.wsp(n, next);
        }
        Ok(())
    }

    /// Calls a guest function and runs until it returns.
    pub fn call(&mut self, f: u64, args: &[u64]) -> R<u64> {
        let (pc, lr, sp) = (self.pc, self.x[30], self.sp);
        self.x[..args.len().min(8)].copy_from_slice(&args[..args.len().min(8)]);
        self.sp &= !15;
        for a in args.iter().skip(8).rev() {
            // Keep the stack 16-byte aligned once all arguments are in place.
            self.sp -= 8;
            self.st(self.sp, 3, *a)?;
        }
        if args.len() > 8 && args.len() % 2 == 1 {
            return Err(Trap::Abort("caller must pad stack arguments".into()));
        }
        self.enter(f)?;
        self.pc = pc;
        self.x[30] = lr;
        self.sp = sp;
        Ok(self.x[0])
    }

    /// Runs `f` with the registers as they are until it returns to the host.
    pub fn enter(&mut self, f: u64) -> R {
        self.x[30] = RETURN;
        self.pc = f;
        self.resume()
    }

    /// Runs from `pc` with the registers as they are until the guest returns to the host
    /// (a forked child continues from the fork this way).
    pub fn resume(&mut self) -> R {
        crate::fault::install();
        let child = crate::fork::in_child();
        let mut steps = 0u32;
        let tracing = trace_hooks(child);
        // The last host functions called and where they returned to, for reports of jumps astray.
        let mut trail = [(0u64, 0u64, 0u64, 0u64); TRAIL];
        let mut n = 0usize;
        let r = (|| loop {
            if self.pc >= RETURN {
                if self.pc == RETURN {
                    return Ok(());
                }
                let hook = self.pc;
                // Hooks return to lr unless they change pc themselves (longjmp).
                self.pc = self.x[30];
                let outer = crate::fault::enter(hook, self.x[30], self.x[0], self.x[1]);
                if tracing {
                    crate::libc::rt_log(
                        3,
                        "hook-trace",
                        &format!(
                            "{} {} x0={:#x} x1={:#x} x2={:#x} lr={}{}",
                            crate::fork::pid(),
                            crate::libc::hook_name(hook),
                            self.x[0],
                            self.x[1],
                            self.x[2],
                            crate::bridge::place(self.x[30]),
                            (0..4).map(|i| text_at(self.x[i])).collect::<String>()
                        ),
                    );
                }
                let d = crate::libc::dispatch(self, hook);
                crate::fault::leave(outer);
                d?;
                trail[n % TRAIL] = (hook, self.x[30], self.pc, self.x[0]);
                n += 1;
                continue;
            }
            if child {
                steps = steps.wrapping_add(1);
                if steps.is_multiple_of(4096) && crate::fork::killed() {
                    return Err(Trap::Abort("killed".into()));
                }
            }
            let r = if crate::jit::enabled() && !child {
                crate::jit::run(self)
            } else {
                trace_pc(self);
                probe_set(self);
                self.step()
            };
            if let Err(Trap::Undefined(_, at)) = r {
                if let Some(h) = crate::libc::stub_hook(at) {
                    self.pc = h;
                    continue;
                }
            }
            r?;
        })();
        if let Err(Trap::Undefined(..) | Trap::Abort(_) | Trap::Null(..)) = &r {
            if matches!(&r, Err(Trap::Abort(s)) if s == "killed") {
                return r;
            }
            self.report(&trail, n);
        }
        r
    }

    /// Logs the registers and the recent host calls when the guest ran into something that is
    /// not ARM64 code.
    fn report(&self, trail: &[(u64, u64, u64, u64); TRAIL], n: usize) {
        let at = crate::bridge::place;
        let mut s = format!("lr={} sp={:#x}", at(self.x[30]), self.sp);
        s += &format!(
            " pc in {}",
            crate::libc::region(self.pc).unwrap_or_else(|| "no mapping".into())
        );
        if crate::rt::readable(self.pc) {
            let w: Vec<String> = (0..4)
                .map(|i| format!("{:08x}", crate::rt::read::<u32>(self.pc + 4 * i)))
                .collect();
            s += &format!(" [{}]", w.join(" "));
        }
        for (i, r) in self.x.iter().enumerate().take(30) {
            if crate::elf::modules()
                .iter()
                .any(|m| *r >= m.base && *r < m.base + m.size)
            {
                s += &format!(" x{i}={}", at(*r));
            }
        }
        s += "; last host calls:";
        for k in (n.saturating_sub(TRAIL)..n).rev() {
            let (h, lr, to, x0) = trail[k % TRAIL];
            s += &format!(
                " {} = {:#x} (lr {}, to {});",
                crate::libc::hook_name(h),
                x0,
                at(lr),
                at(to)
            );
        }
        crate::libc::rt_log(6, "droine-native", &s);
        dump_modules();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stub_with_a_broken_patch_still_calls_the_function() {
        let f = crate::libc::symbol("strlen").expect("strlen");
        // A crash reporter's out-of-range branch, as Instagram's breakpad writes.
        crate::rt::write(f, &0xf4cc_ffccu32.to_le_bytes());
        let text = crate::rt::malloc(16, 16, true);
        crate::rt::write(text, b"droine\0");
        let stack = crate::rt::map(1 << 16, 16);
        let mut c = Cpu {
            sp: stack + (1 << 16),
            ..Cpu::default()
        };
        assert_eq!(c.call(f, &[text]), Ok(6));
    }

    #[test]
    fn pwrite_writes_at_the_offset_and_keeps_the_position() {
        let f = |n: &str| crate::libc::symbol(n).expect(n);
        let dir = std::env::temp_dir().join(format!("droine-pwrite-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let path = dir.join("db");
        let name = crate::rt::malloc(512, 16, true);
        crate::rt::write(name, format!("{}\0", path.display()).as_bytes());
        let buf = crate::rt::malloc(16, 16, true);
        crate::rt::write(buf, b"page");
        let stack = crate::rt::map(1 << 16, 16);
        let mut c = Cpu {
            sp: stack + (1 << 16),
            ..Cpu::default()
        };
        let fd = c.call(f("open"), &[name, 0o102, 0o644]).unwrap();
        assert!((fd as i64) >= 0);
        assert_eq!(c.call(f("pwrite64"), &[fd, buf, 4, 4]), Ok(4));
        assert_eq!(c.call(f("lseek"), &[fd, 0, 1]), Ok(0));
        assert_eq!(c.call(f("close"), &[fd]), Ok(0));
        assert_eq!(std::fs::read(&path).unwrap(), b"\0\0\0\0page");
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn logical_immediates() {
        assert_eq!(bitmask(1, 0, 0, true), Some(1));
        assert_eq!(bitmask(0, 0b111100, 0, true), Some(0x5555_5555_5555_5555));
        assert_eq!(bitmask(1, 31, 0, true), Some(0xffff_ffff));
        assert_eq!(bitmask(0, 7, 0, false), Some(0xff));
        assert_eq!(bitmask(1, 63, 0, true), None);
    }

    #[test]
    fn flags() {
        let mut c = Cpu::default();
        c.addsub(1, 2, true, true, true);
        assert_eq!(c.nzcv, [true, false, false, false]);
        c.addsub(0x7fff_ffff, 1, false, false, true);
        assert_eq!(c.nzcv, [true, false, false, true]);
        assert!(c.cond(4) && c.cond(6));
    }
}

//! ARMv7-A user-mode interpreter: A32 and T32 integer instructions, VFP and the calls between
//! guest and host. Spec: Arm Architecture Reference Manual ARMv7-A/R (DDI 0406), chapters A5,
//! A6 and A8.
//!
//! Guest pointers are host pointers below 4 GiB. Host functions are reached by branching to
//! the hook range of [`super::mem::hooks`]; [`RETURN`] there ends [`Cpu32::call`].

use super::{thumb, vfp};
use crate::cpu::Trap;
use std::sync::atomic::{fence, AtomicU16, AtomicU32, AtomicU64, AtomicU8, Ordering::SeqCst};

pub(crate) type R<T = ()> = Result<T, Trap>;

/// Register state of one 32-bit guest thread.
#[derive(Clone, Default)]
#[repr(C)]
pub struct Cpu32 {
    /// r0 to r14; r15 is not kept here (see `pc`).
    pub r: [u32; 16],
    /// N, Z, C, V.
    pub nzcv: [bool; 4],
    /// Sticky saturation flag.
    pub q: bool,
    /// GE flags of the parallel instructions.
    pub ge: u8,
    /// Executing Thumb code.
    pub thumb: bool,
    /// IT state: base condition and mask, as ITSTATE.
    pub it: u8,
    /// Address of the instruction being executed, or of the next one between instructions.
    pub pc: u32,
    /// Address of the instruction that follows; branches change it.
    pub npc: u32,
    /// Thread pointer (TPIDRURO).
    pub tp: u32,
    /// VFP status and control.
    pub fpscr: u32,
    /// VFP/NEON registers d0-d31.
    pub d: [u64; 32],
    pub(crate) excl: Option<(u32, u64)>,
    /// Scratch of translated code: the faulting address, and the exit to chain.
    pub(crate) jit: [u64; 2],
}

pub(crate) fn bits(w: u32, lo: u32, n: u32) -> u32 {
    (w >> lo) & ((1u32 << n) - 1)
}
pub(crate) fn sx(v: u32, n: u32) -> u32 {
    (((v << (32 - n)) as i32) >> (32 - n)) as u32
}

/// Result and carry of a shift. `ty`: 0 LSL, 1 LSR, 2 ASR, 3 ROR, 4 RRX; `n` is the amount.
pub(crate) fn shift_c(v: u32, ty: u32, n: u32, c: bool) -> (u32, bool) {
    if n == 0 && ty != 4 {
        return (v, c);
    }
    match ty {
        0 => match n {
            1..=31 => (v << n, v >> (32 - n) & 1 != 0),
            32 => (0, v & 1 != 0),
            _ => (0, false),
        },
        1 => match n {
            1..=31 => (v >> n, v >> (n - 1) & 1 != 0),
            32 => (0, v >> 31 != 0),
            _ => (0, false),
        },
        2 => {
            if n >= 32 {
                let s = ((v as i32) >> 31) as u32;
                (s, s & 1 != 0)
            } else {
                (((v as i32) >> n) as u32, v >> (n - 1) & 1 != 0)
            }
        }
        3 => {
            let r = v.rotate_right(n & 31);
            (r, r >> 31 != 0)
        }
        _ => ((c as u32) << 31 | v >> 1, v & 1 != 0),
    }
}
/// Type and amount of an immediate shift field (DecodeImmShift).
pub(crate) fn imm_shift(ty: u32, imm5: u32) -> (u32, u32) {
    match (ty, imm5) {
        (0, n) => (0, n),
        (1 | 2, 0) => (ty, 32),
        (3, 0) => (4, 1),
        (t, n) => (t, n),
    }
}
/// Sum with carry: result, carry out, overflow.
pub(crate) fn adc(x: u32, y: u32, c: bool) -> (u32, bool, bool) {
    let u = x as u64 + y as u64 + c as u64;
    let s = x as i32 as i64 + y as i32 as i64 + c as i64;
    let r = u as u32;
    (r, u >> 32 != 0, r as i32 as i64 != s)
}

/// Data-processing operations of A32 and T32.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub(crate) enum Op {
    And,
    Eor,
    Sub,
    Rsb,
    Add,
    Adc,
    Sbc,
    Rsc,
    Tst,
    Teq,
    Cmp,
    Cmn,
    Orr,
    Mov,
    Bic,
    Mvn,
    Orn,
}
impl Op {
    pub(crate) fn a32(op: u32) -> Op {
        use Op::*;
        [
            And, Eor, Sub, Rsb, Add, Adc, Sbc, Rsc, Tst, Teq, Cmp, Cmn, Orr, Mov, Bic, Mvn,
        ][op as usize & 15]
    }
    pub(crate) fn writes(self) -> bool {
        !matches!(self, Op::Tst | Op::Teq | Op::Cmp | Op::Cmn)
    }
}

/// Lowest address the guest may access; below it lies the null page.
pub const LOW: u32 = 0x1_0000;

impl Cpu32 {
    /// Value of a register as an operand: r15 reads as the instruction's address plus 8 (A32)
    /// or 4 (T32).
    pub(crate) fn rr(&self, n: u32) -> u32 {
        if n == 15 {
            self.pc.wrapping_add(if self.thumb { 4 } else { 8 })
        } else {
            self.r[n as usize]
        }
    }
    /// Branch with a change of instruction set chosen by bit 0 (BXWritePC).
    pub(crate) fn bx(&mut self, v: u32) {
        self.thumb = v & 1 != 0;
        self.npc = if self.thumb { v & !1 } else { v & !3 };
    }
    /// Branch within the instruction set (BranchWritePC).
    pub(crate) fn branch(&mut self, v: u32) {
        self.npc = if self.thumb { v & !1 } else { v & !3 };
    }
    /// Result of a data-processing instruction (ALUWritePC for r15).
    pub(crate) fn wr_alu(&mut self, n: u32, v: u32) {
        if n == 15 {
            if self.thumb {
                self.branch(v)
            } else {
                self.bx(v)
            }
        } else {
            self.r[n as usize] = v;
        }
    }
    /// Result of a load (LoadWritePC for r15).
    pub(crate) fn wr_load(&mut self, n: u32, v: u32) {
        if n == 15 {
            self.bx(v)
        } else {
            self.r[n as usize] = v;
        }
    }
    pub(crate) fn c(&self) -> bool {
        self.nzcv[2]
    }
    pub(crate) fn set_nz(&mut self, v: u32) {
        self.nzcv[0] = v >> 31 != 0;
        self.nzcv[1] = v == 0;
    }
    /// True if condition `c` holds.
    pub fn cond(&self, c: u32) -> bool {
        let [n, z, cy, v] = self.nzcv;
        let r = match c >> 1 {
            0 => z,
            1 => cy,
            2 => n,
            3 => v,
            4 => cy && !z,
            5 => n == v,
            6 => !z && n == v,
            _ => true,
        };
        if c & 1 != 0 && c != 15 {
            !r
        } else {
            r
        }
    }
    /// The status register as MRS reads it.
    pub(crate) fn apsr(&self) -> u32 {
        let [n, z, c, v] = self.nzcv;
        (n as u32) << 31
            | (z as u32) << 30
            | (c as u32) << 29
            | (v as u32) << 28
            | (self.q as u32) << 27
            | (self.ge as u32 & 15) << 16
            | 0x10
            | (self.thumb as u32) << 5
    }
    pub(crate) fn set_apsr(&mut self, v: u32, flags: bool, ge: bool) {
        if flags {
            self.nzcv = [
                v >> 31 != 0,
                v >> 30 & 1 != 0,
                v >> 29 & 1 != 0,
                v >> 28 & 1 != 0,
            ];
            self.q = v >> 27 & 1 != 0;
        }
        if ge {
            self.ge = (v >> 16 & 15) as u8;
        }
    }

    // ---- memory ----

    pub(crate) fn chk(&self, a: u32) -> R {
        if a < LOW {
            return Err(Trap::Null(a as u64, self.pc as u64));
        }
        Ok(())
    }
    pub(crate) fn ld(&self, a: u32, size: u32) -> R<u32> {
        self.chk(a)?;
        let p = a as u64;
        Ok(match size {
            1 => crate::rt::read::<u8>(p) as u32,
            2 => crate::rt::read::<u16>(p) as u32,
            _ => crate::rt::read::<u32>(p),
        })
    }
    pub(crate) fn ld64(&self, a: u32) -> R<u64> {
        self.chk(a)?;
        Ok(crate::rt::read::<u64>(a as u64))
    }
    pub(crate) fn st(&self, a: u32, size: u32, v: u32) -> R {
        self.chk(a)?;
        let p = a as u64;
        match size {
            1 => crate::rt::write(p, &[v as u8]),
            2 => crate::rt::write(p, &(v as u16).to_le_bytes()),
            _ => crate::rt::write(p, &v.to_le_bytes()),
        }
        Ok(())
    }
    pub(crate) fn st64(&self, a: u32, v: u64) -> R {
        self.chk(a)?;
        crate::rt::write(a as u64, &v.to_le_bytes());
        Ok(())
    }

    // ---- shared operations ----

    /// A data-processing instruction with its second operand and the shifter's carry.
    pub(crate) fn dp(&mut self, op: Op, s: bool, rd: u32, a: u32, b: u32, sc: bool) {
        use Op::*;
        let c = self.c();
        let (r, cv) = match op {
            And | Tst => (a & b, None),
            Eor | Teq => (a ^ b, None),
            Orr => (a | b, None),
            Orn => (a | !b, None),
            Mov => (b, None),
            Bic => (a & !b, None),
            Mvn => (!b, None),
            Sub | Cmp => {
                let (r, c, v) = adc(a, !b, true);
                (r, Some((c, v)))
            }
            Rsb => {
                let (r, c, v) = adc(b, !a, true);
                (r, Some((c, v)))
            }
            Add | Cmn => {
                let (r, c, v) = adc(a, b, false);
                (r, Some((c, v)))
            }
            Adc => {
                let (r, c, v) = adc(a, b, c);
                (r, Some((c, v)))
            }
            Sbc => {
                let (r, c, v) = adc(a, !b, c);
                (r, Some((c, v)))
            }
            Rsc => {
                let (r, c, v) = adc(b, !a, c);
                (r, Some((c, v)))
            }
        };
        if op.writes() {
            self.wr_alu(rd, r);
        }
        if s && !(op.writes() && rd == 15) {
            self.set_nz(r);
            match cv {
                Some((c, v)) => {
                    self.nzcv[2] = c;
                    self.nzcv[3] = v;
                }
                None => self.nzcv[2] = sc,
            }
        }
    }

    /// LDM/STM: `list` of registers at `start`, ascending.
    pub(crate) fn block(
        &mut self,
        load: bool,
        rn: u32,
        list: u32,
        start: u32,
        wb: Option<u32>,
    ) -> R {
        let mut a = start;
        let base_in_list = list >> rn & 1 != 0;
        if load {
            let mut vals = [0u32; 16];
            for (i, v) in vals.iter_mut().enumerate() {
                if list >> i & 1 != 0 {
                    *v = self.ld(a, 4)?;
                    a = a.wrapping_add(4);
                }
            }
            if let Some(w) = wb {
                self.r[rn as usize] = w;
            }
            for (i, v) in vals.iter().enumerate() {
                if list >> i & 1 != 0 {
                    self.wr_load(i as u32, *v);
                }
            }
        } else {
            for i in 0..16 {
                if list >> i & 1 != 0 {
                    self.st(a, 4, self.rr(i))?;
                    a = a.wrapping_add(4);
                }
            }
            if let Some(w) = wb {
                let _ = base_in_list;
                self.r[rn as usize] = w;
            }
        }
        Ok(())
    }

    /// Load or store of one item at `addr`, then writeback. `kind`: size 1, 2 or 4, signed.
    #[allow(clippy::too_many_arguments)]
    pub(crate) fn single(
        &mut self,
        load: bool,
        size: u32,
        signed: bool,
        rt: u32,
        rn: u32,
        addr: u32,
        wb: Option<u32>,
    ) -> R {
        if load {
            let mut v = self.ld(addr, size)?;
            if signed {
                v = sx(v, size * 8);
            }
            if let Some(w) = wb {
                self.r[rn as usize] = w;
            }
            self.wr_load(rt, v);
        } else {
            self.st(addr, size, self.rr(rt))?;
            if let Some(w) = wb {
                self.r[rn as usize] = w;
            }
        }
        Ok(())
    }

    /// LDRD/STRD.
    pub(crate) fn dual(
        &mut self,
        load: bool,
        rt: u32,
        rt2: u32,
        rn: u32,
        addr: u32,
        wb: Option<u32>,
    ) -> R {
        if load {
            let (a, b) = (self.ld(addr, 4)?, self.ld(addr.wrapping_add(4), 4)?);
            if let Some(w) = wb {
                self.r[rn as usize] = w;
            }
            self.wr_load(rt, a);
            self.wr_load(rt2, b);
        } else {
            self.st(addr, 4, self.rr(rt))?;
            self.st(addr.wrapping_add(4), 4, self.rr(rt2))?;
            if let Some(w) = wb {
                self.r[rn as usize] = w;
            }
        }
        Ok(())
    }

    /// LDREX family: size 1, 2, 4 or 8 (into rt and rt2).
    pub(crate) fn ldrex(&mut self, size: u32, rt: u32, rt2: u32, a: u32) -> R {
        self.chk(a)?;
        let p = a as u64;
        // SAFETY: guest pointers are host pointers; exclusive accesses are aligned.
        let v = unsafe {
            match size {
                1 => (*(p as *const AtomicU8)).load(SeqCst) as u64,
                2 => (*(p as *const AtomicU16)).load(SeqCst) as u64,
                4 => (*(p as *const AtomicU32)).load(SeqCst) as u64,
                _ => (*(p as *const AtomicU64)).load(SeqCst),
            }
        };
        self.excl = Some((a, v));
        self.r[rt as usize] = v as u32;
        if size == 8 {
            self.r[rt2 as usize] = (v >> 32) as u32;
        }
        Ok(())
    }
    /// STREX family; rd receives 0 on success.
    pub(crate) fn strex(&mut self, size: u32, rd: u32, rt: u32, rt2: u32, a: u32) -> R {
        self.chk(a)?;
        let new = if size == 8 {
            self.r[rt as usize] as u64 | (self.r[rt2 as usize] as u64) << 32
        } else {
            self.r[rt as usize] as u64
        };
        let ok = match self.excl.take() {
            Some((x, old)) if x == a => {
                let p = a as u64;
                // SAFETY: as in `ldrex`.
                unsafe {
                    match size {
                        1 => (*(p as *const AtomicU8))
                            .compare_exchange(old as u8, new as u8, SeqCst, SeqCst)
                            .is_ok(),
                        2 => (*(p as *const AtomicU16))
                            .compare_exchange(old as u16, new as u16, SeqCst, SeqCst)
                            .is_ok(),
                        4 => (*(p as *const AtomicU32))
                            .compare_exchange(old as u32, new as u32, SeqCst, SeqCst)
                            .is_ok(),
                        _ => (*(p as *const AtomicU64))
                            .compare_exchange(old, new, SeqCst, SeqCst)
                            .is_ok(),
                    }
                }
            }
            _ => false,
        };
        self.r[rd as usize] = !ok as u32;
        Ok(())
    }

    /// Saturates a signed value to `n` bits: value and whether it saturated.
    pub(crate) fn ssat(v: i64, n: u32) -> (u32, bool) {
        let (lo, hi) = (-(1i64 << (n - 1)), (1i64 << (n - 1)) - 1);
        if v < lo {
            (lo as u32, true)
        } else if v > hi {
            (hi as u32, true)
        } else {
            (v as u32, false)
        }
    }
    pub(crate) fn usat(v: i64, n: u32) -> (u32, bool) {
        let hi = if n == 32 {
            u32::MAX as i64
        } else {
            (1i64 << n) - 1
        };
        if v < 0 {
            (0, true)
        } else if v > hi {
            (hi as u32, true)
        } else {
            (v as u32, false)
        }
    }

    /// Parallel add and subtract. `kind`: 1 signed, 2 signed saturating, 3 signed halving,
    /// 5 unsigned, 6 unsigned saturating, 7 unsigned halving; `op`: 0 ADD16, 1 ASX, 2 SAX,
    /// 3 SUB16, 4 ADD8, 7 SUB8.
    pub(crate) fn parallel(&mut self, kind: u32, op: u32, a: u32, b: u32) -> Option<u32> {
        let signed = kind < 4;
        let mode = kind & 3; // 1 modular, 2 saturating, 3 halving
        if mode == 0 || !matches!(op, 0..=4 | 7) {
            return None;
        }
        let (lanes, w) = if op >= 4 { (4, 8) } else { (2, 16) };
        let lane = |v: u32, i: u32| -> i64 {
            let x = v >> (i * w) & ((1 << w) - 1);
            if signed {
                sx(x, w) as i32 as i64
            } else {
                x as i64
            }
        };
        let mut out = 0u32;
        let mut ge = 0u8;
        for i in 0..lanes {
            let (x, y, add) = match op {
                1 => {
                    // ASX: top = a.top + b.bottom, bottom = a.bottom - b.top
                    if i == 0 {
                        (lane(a, 0), lane(b, 1), false)
                    } else {
                        (lane(a, 1), lane(b, 0), true)
                    }
                }
                2 => {
                    if i == 0 {
                        (lane(a, 0), lane(b, 1), true)
                    } else {
                        (lane(a, 1), lane(b, 0), false)
                    }
                }
                0 | 4 => (lane(a, i), lane(b, i), true),
                _ => (lane(a, i), lane(b, i), false),
            };
            let s = if add { x + y } else { x - y };
            let r = match mode {
                1 => {
                    let set = if signed {
                        s >= 0
                    } else if add {
                        s >= 1 << w
                    } else {
                        s >= 0
                    };
                    if set {
                        ge |= if w == 8 { 1 << i } else { 3 << (2 * i) };
                    }
                    s as u32
                }
                2 => {
                    if signed {
                        Self::ssat(s, w).0
                    } else {
                        Self::usat(s, w).0
                    }
                }
                _ => (s >> 1) as u32,
            };
            out |= (r & ((1 << w) - 1)) << (i * w);
        }
        if mode == 1 {
            self.ge = ge;
        }
        Some(out)
    }

    /// Extension with rotation: 0 SXTB16, 2 SXTB, 3 SXTH, 4 UXTB16, 6 UXTB, 7 UXTH.
    pub(crate) fn extend(kind: u32, v: u32, rot: u32, add: u32) -> Option<u32> {
        let v = v.rotate_right(rot);
        Some(match kind {
            0 => {
                let lo = (sx(v & 0xff, 8) as u16).wrapping_add(add as u16);
                let hi = (sx(v >> 16 & 0xff, 8) as u16).wrapping_add((add >> 16) as u16);
                lo as u32 | (hi as u32) << 16
            }
            2 => sx(v & 0xff, 8).wrapping_add(add),
            3 => sx(v & 0xffff, 16).wrapping_add(add),
            4 => {
                let lo = ((v & 0xff) as u16).wrapping_add(add as u16);
                let hi = ((v >> 16 & 0xff) as u16).wrapping_add((add >> 16) as u16);
                lo as u32 | (hi as u32) << 16
            }
            6 => (v & 0xff).wrapping_add(add),
            7 => (v & 0xffff).wrapping_add(add),
            _ => return None,
        })
    }

    /// Dual 16-bit multiplies: SMUAD/SMLAD (sub false), SMUSD/SMLSD (sub true); `x` swaps
    /// the halves of the second operand. Sets Q on overflow of the accumulation.
    pub(crate) fn dual_mul(&mut self, a: u32, b: u32, x: bool, sub: bool) -> (i64, i64) {
        let b = if x { b.rotate_right(16) } else { b };
        let p1 = (a as i16 as i64) * (b as i16 as i64);
        let p2 = ((a >> 16) as i16 as i64) * ((b >> 16) as i16 as i64);
        (p1, if sub { -p2 } else { p2 })
    }

    /// Q-flag arithmetic: QADD, QSUB, QDADD, QDSUB.
    pub(crate) fn qarith(&mut self, op: u32, m: u32, n: u32) -> u32 {
        let (mut n, m) = (n as i32 as i64, m as i32 as i64);
        if op & 2 != 0 {
            let (d, q) = Self::ssat(2 * n, 32);
            self.q |= q;
            n = d as i32 as i64;
        }
        let (r, q) = Self::ssat(if op & 1 != 0 { m - n } else { m + n }, 32);
        self.q |= q;
        r
    }

    /// Signed multiply of halfwords and words used by SMULxy, SMLAxy, SMULWy...
    pub(crate) fn half(v: u32, top: bool) -> i64 {
        (if top { (v >> 16) as i16 } else { v as i16 }) as i64
    }

    // ---- execution ----

    /// Executes one instruction.
    pub fn step(&mut self) -> R {
        let pc = self.pc;
        self.chk(pc)?;
        let r = if self.thumb {
            let h1 = crate::rt::read::<u16>(pc as u64) as u32;
            if h1 >> 11 >= 0b11101 {
                let h2 = crate::rt::read::<u16>(pc as u64 + 2) as u32;
                self.npc = pc.wrapping_add(4);
                thumb::exec32(self, h1, h2)
            } else {
                self.npc = pc.wrapping_add(2);
                thumb::exec16(self, h1)
            }
        } else {
            let w = crate::rt::read::<u32>(pc as u64);
            self.npc = pc.wrapping_add(4);
            self.a32(w)
        };
        match r {
            Ok(()) => {
                self.pc = self.npc;
                Ok(())
            }
            Err(Trap::Undefined(w, _)) => Err(Trap::Undefined(w, pc as u64)),
            Err(Trap::Null(a, _)) => Err(Trap::Null(a, pc as u64)),
            Err(e) => Err(e),
        }
    }

    fn undef(&self, w: u32) -> R {
        Err(Trap::Undefined(w, self.pc as u64))
    }

    /// An A32 instruction.
    pub(crate) fn a32(&mut self, w: u32) -> R {
        let cond = w >> 28;
        if cond == 15 {
            return self.a32_uncond(w);
        }
        if cond != 14 && !self.cond(cond) {
            return Ok(());
        }
        let (rn, rd, rm) = (bits(w, 16, 4), bits(w, 12, 4), w & 15);
        match bits(w, 25, 3) {
            0 => {
                if w & 0x90 == 0x90 && bits(w, 5, 2) != 0 {
                    return self.a32_extra(w);
                }
                if w & 0xf0 == 0x90 {
                    return if w >> 24 & 1 == 0 {
                        self.a32_mul(w)
                    } else {
                        self.a32_sync(w)
                    };
                }
                if bits(w, 23, 2) == 2 && w >> 20 & 1 == 0 {
                    return self.a32_misc(w);
                }
                let (b, sc) = if w >> 4 & 1 == 0 {
                    let (ty, n) = imm_shift(bits(w, 5, 2), bits(w, 7, 5));
                    shift_c(self.rr(rm), ty, n, self.c())
                } else {
                    let n = self.rr(bits(w, 8, 4)) & 0xff;
                    let ty = bits(w, 5, 2);
                    if ty == 3 && n != 0 {
                        let k = n & 31;
                        let v = self.rr(rm);
                        if k == 0 {
                            (v, v >> 31 != 0)
                        } else {
                            shift_c(v, 3, k, self.c())
                        }
                    } else {
                        shift_c(self.rr(rm), ty, n, self.c())
                    }
                };
                self.dp(
                    Op::a32(bits(w, 21, 4)),
                    w >> 20 & 1 != 0,
                    rd,
                    self.rr(rn),
                    b,
                    sc,
                );
                Ok(())
            }
            1 => {
                if bits(w, 23, 2) == 2 && w >> 20 & 1 == 0 {
                    let imm16 = bits(w, 16, 4) << 12 | (w & 0xfff);
                    return match bits(w, 21, 2) {
                        0 => {
                            self.wr_alu(rd, imm16);
                            Ok(())
                        }
                        2 => {
                            self.r[rd as usize] = self.r[rd as usize] & 0xffff | imm16 << 16;
                            Ok(())
                        }
                        _ => {
                            // MSR immediate, or hints (NOP, YIELD, WFE, WFI, SEV, DBG).
                            if bits(w, 16, 4) != 0 {
                                let v = (w & 0xff).rotate_right(bits(w, 8, 4) * 2);
                                self.set_apsr(v, w >> 19 & 1 != 0, w >> 18 & 1 != 0);
                            }
                            Ok(())
                        }
                    };
                }
                let rot = bits(w, 8, 4) * 2;
                let b = (w & 0xff).rotate_right(rot);
                let sc = if rot == 0 { self.c() } else { b >> 31 != 0 };
                self.dp(
                    Op::a32(bits(w, 21, 4)),
                    w >> 20 & 1 != 0,
                    rd,
                    self.rr(rn),
                    b,
                    sc,
                );
                Ok(())
            }
            2 | 3 => {
                if w >> 25 & 1 == 1 && w >> 4 & 1 == 1 {
                    return self.a32_media(w);
                }
                let off = if w >> 25 & 1 == 0 {
                    w & 0xfff
                } else {
                    let (ty, n) = imm_shift(bits(w, 5, 2), bits(w, 7, 5));
                    shift_c(self.rr(rm), ty, n, self.c()).0
                };
                let (p, u, b, wbit, l) = (
                    w >> 24 & 1 != 0,
                    w >> 23 & 1 != 0,
                    w >> 22 & 1 != 0,
                    w >> 21 & 1 != 0,
                    w >> 20 & 1 != 0,
                );
                let base = self.rr(rn);
                let oa = if u {
                    base.wrapping_add(off)
                } else {
                    base.wrapping_sub(off)
                };
                let addr = if p { oa } else { base };
                let wb = (!p || wbit).then_some(oa);
                self.single(l, if b { 1 } else { 4 }, false, rd, rn, addr, wb)
            }
            4 => {
                let (p, u, wbit, l) = (
                    w >> 24 & 1 != 0,
                    w >> 23 & 1 != 0,
                    w >> 21 & 1 != 0,
                    w >> 20 & 1 != 0,
                );
                let list = w & 0xffff;
                let n = list.count_ones();
                let base = self.r[rn as usize];
                let start = match (p, u) {
                    (false, true) => base,
                    (true, true) => base.wrapping_add(4),
                    (false, false) => base.wrapping_sub(4 * n).wrapping_add(4),
                    (true, false) => base.wrapping_sub(4 * n),
                };
                let wb = wbit.then(|| {
                    if u {
                        base.wrapping_add(4 * n)
                    } else {
                        base.wrapping_sub(4 * n)
                    }
                });
                self.block(l, rn, list, start, wb)
            }
            5 => {
                let off = sx((w & 0xff_ffff) << 2, 26);
                if w >> 24 & 1 != 0 {
                    self.r[14] = self.pc.wrapping_add(4);
                }
                self.branch(self.rr(15).wrapping_add(off));
                Ok(())
            }
            6 => vfp::exec(self, w),
            _ => {
                if w >> 24 & 1 != 0 {
                    return self.svc();
                }
                // MRC p15, 0, Rt, c13, c0, 3: the thread pointer.
                if w & 0x0fff_0fff == 0x0e1d_0f70 {
                    let tp = self.tp;
                    self.wr_load(rd, tp);
                    return Ok(());
                }
                vfp::exec(self, w)
            }
        }
    }

    pub(crate) fn svc(&mut self) -> R {
        Err(Trap::Missing(format!("system call {} (svc)", self.r[7])))
    }

    fn a32_uncond(&mut self, w: u32) -> R {
        if bits(w, 25, 3) == 5 {
            // BLX immediate.
            let off = sx((w & 0xff_ffff) << 2 | (w >> 24 & 1) << 1, 26);
            self.r[14] = self.pc.wrapping_add(4);
            let t = self.rr(15).wrapping_add(off);
            self.bx(t | 1);
            return Ok(());
        }
        match w {
            0xf57f_f01f => {
                self.excl = None;
                return Ok(());
            }
            _ if w & 0xffff_fff0 == 0xf57f_f040
                || w & 0xffff_fff0 == 0xf57f_f050
                || w & 0xffff_fff0 == 0xf57f_f060 =>
            {
                fence(SeqCst);
                return Ok(());
            }
            _ => {}
        }
        // Preload hints.
        if bits(w, 26, 2) == 1 && bits(w, 12, 4) == 15 && w >> 20 & 1 == 1 {
            return Ok(());
        }
        if bits(w, 25, 3) == 1 || w >> 24 & 0xff == 0xf4 {
            return super::neon::exec(self, w);
        }
        self.undef(w)
    }

    fn a32_extra(&mut self, w: u32) -> R {
        let (rn, rt, rm) = (bits(w, 16, 4), bits(w, 12, 4), w & 15);
        let (p, u, i, wbit, l) = (
            w >> 24 & 1 != 0,
            w >> 23 & 1 != 0,
            w >> 22 & 1 != 0,
            w >> 21 & 1 != 0,
            w >> 20 & 1 != 0,
        );
        let off = if i {
            bits(w, 8, 4) << 4 | (w & 15)
        } else {
            self.rr(rm)
        };
        let base = self.rr(rn);
        let oa = if u {
            base.wrapping_add(off)
        } else {
            base.wrapping_sub(off)
        };
        let addr = if p { oa } else { base };
        let wb = (!p || wbit).then_some(oa);
        match (bits(w, 5, 2), l) {
            (1, _) => self.single(l, 2, false, rt, rn, addr, wb),
            (2, true) => self.single(true, 1, true, rt, rn, addr, wb),
            (3, true) => self.single(true, 2, true, rt, rn, addr, wb),
            (2, false) => self.dual(true, rt, rt + 1, rn, addr, wb),
            _ => self.dual(false, rt, rt + 1, rn, addr, wb),
        }
    }

    fn a32_mul(&mut self, w: u32) -> R {
        let (rd, ra, rm, rn) = (bits(w, 16, 4), bits(w, 12, 4), bits(w, 8, 4), w & 15);
        let s = w >> 20 & 1 != 0;
        let (a, b) = (self.rr(rn), self.rr(rm));
        match bits(w, 21, 3) {
            0 | 1 => {
                let mut v = a.wrapping_mul(b);
                if w >> 21 & 1 != 0 {
                    v = v.wrapping_add(self.rr(ra));
                }
                self.r[rd as usize] = v;
                if s {
                    self.set_nz(v);
                }
            }
            3 => self.r[rd as usize] = self.rr(ra).wrapping_sub(a.wrapping_mul(b)),
            op => {
                let (lo, hi) = (ra, rd);
                let acc = (self.r[hi as usize] as u64) << 32 | self.r[lo as usize] as u64;
                let v = match op {
                    2 => (a as u64 * b as u64)
                        .wrapping_add(self.r[lo as usize] as u64)
                        .wrapping_add(self.r[hi as usize] as u64),
                    4 => a as u64 * b as u64,
                    5 => (a as u64 * b as u64).wrapping_add(acc),
                    6 => (a as i32 as i64 * b as i32 as i64) as u64,
                    _ => ((a as i32 as i64 * b as i32 as i64) as u64).wrapping_add(acc),
                };
                self.r[lo as usize] = v as u32;
                self.r[hi as usize] = (v >> 32) as u32;
                if s && op != 2 {
                    self.nzcv[0] = v >> 63 != 0;
                    self.nzcv[1] = v == 0;
                }
            }
        }
        Ok(())
    }

    fn a32_sync(&mut self, w: u32) -> R {
        let (rn, rd, rt) = (bits(w, 16, 4), bits(w, 12, 4), w & 15);
        let a = self.rr(rn);
        match bits(w, 20, 4) {
            0 | 4 => {
                // SWP, SWPB.
                let size = if w >> 22 & 1 != 0 { 1 } else { 4 };
                self.chk(a)?;
                let new = self.rr(rt);
                // SAFETY: guest pointer, aligned as SWP requires.
                let old = unsafe {
                    if size == 1 {
                        (*(a as u64 as *const AtomicU8)).swap(new as u8, SeqCst) as u32
                    } else {
                        (*(a as u64 as *const AtomicU32)).swap(new, SeqCst)
                    }
                };
                self.r[rd as usize] = old;
                Ok(())
            }
            8 => self.strex(4, rd, rt, 0, a),
            9 => self.ldrex(4, rd, 0, a),
            10 => self.strex(8, rd, rt, rt + 1, a),
            11 => self.ldrex(8, rd, rd + 1, a),
            12 => self.strex(1, rd, rt, 0, a),
            13 => self.ldrex(1, rd, 0, a),
            14 => self.strex(2, rd, rt, 0, a),
            15 => self.ldrex(2, rd, 0, a),
            _ => self.undef(w),
        }
    }

    fn a32_misc(&mut self, w: u32) -> R {
        let (op, op2) = (bits(w, 21, 2), bits(w, 4, 3));
        let (rn, rd, rm) = (bits(w, 16, 4), bits(w, 12, 4), w & 15);
        if w >> 7 & 1 == 1 && w >> 4 & 1 == 0 {
            // Halfword multiplies.
            let (x, y) = (w >> 5 & 1 != 0, w >> 6 & 1 != 0);
            let (rd, ra, rs, rn) = (bits(w, 16, 4), bits(w, 12, 4), bits(w, 8, 4), w & 15);
            let (n, m) = (self.rr(rn), self.rr(rs));
            match op {
                0 => {
                    let p = Self::half(n, x) * Self::half(m, y) + self.rr(ra) as i32 as i64;
                    self.q |= p != p as i32 as i64;
                    self.r[rd as usize] = p as u32;
                }
                1 => {
                    let p = (n as i32 as i64 * Self::half(m, y)) >> 16;
                    if !x {
                        let s = p + self.rr(ra) as i32 as i64;
                        self.q |= s != s as i32 as i64;
                        self.r[rd as usize] = s as u32;
                    } else {
                        self.r[rd as usize] = p as u32;
                    }
                }
                2 => {
                    let acc =
                        ((self.r[rd as usize] as u64) << 32 | self.r[ra as usize] as u64) as i64;
                    let v = acc.wrapping_add(Self::half(n, x) * Self::half(m, y));
                    self.r[ra as usize] = v as u32;
                    self.r[rd as usize] = (v >> 32) as u32;
                }
                _ => self.r[rd as usize] = (Self::half(n, x) * Self::half(m, y)) as u32,
            }
            return Ok(());
        }
        match op2 {
            0 => {
                if op & 1 == 0 {
                    self.r[rd as usize] = self.apsr();
                } else {
                    let v = self.rr(rm);
                    self.set_apsr(v, w >> 19 & 1 != 0, w >> 18 & 1 != 0);
                }
                Ok(())
            }
            1 if op == 1 => {
                let v = self.rr(rm);
                self.bx(v);
                Ok(())
            }
            1 if op == 3 => {
                self.r[rd as usize] = self.rr(rm).leading_zeros();
                Ok(())
            }
            2 if op == 1 => {
                let v = self.rr(rm);
                self.bx(v);
                Ok(())
            }
            3 if op == 1 => {
                let v = self.rr(rm);
                self.r[14] = self.pc.wrapping_add(4);
                self.bx(v);
                Ok(())
            }
            5 => {
                let v = self.qarith(op, self.rr(rm), self.rr(rn));
                self.r[rd as usize] = v;
                Ok(())
            }
            7 if op == 1 => Err(Trap::Abort(format!(
                "breakpoint (bkpt {:#x})",
                bits(w, 8, 12) << 4 | (w & 15)
            ))),
            _ => self.undef(w),
        }
    }

    fn a32_media(&mut self, w: u32) -> R {
        let op1 = bits(w, 20, 8);
        let (rn, rd, rm) = (bits(w, 16, 4), bits(w, 12, 4), w & 15);
        let low = bits(w, 4, 4);
        if op1 >> 3 == 0b01100 {
            // Parallel add and subtract.
            let kind = op1 & 7;
            match self.parallel(kind, bits(w, 5, 3), self.rr(rn), self.rr(rm)) {
                Some(v) => {
                    self.r[rd as usize] = v;
                    return Ok(());
                }
                None => return self.undef(w),
            }
        }
        if op1 >> 3 == 0b01101 {
            match (op1, low) {
                (0x68, l) if l & 3 == 1 => {
                    // PKHBT, PKHTB.
                    let tb = w >> 6 & 1 != 0;
                    let n5 = bits(w, 7, 5);
                    let (ty, n) = imm_shift(if tb { 2 } else { 0 }, n5);
                    let m = shift_c(self.rr(rm), ty, n, false).0;
                    let a = self.rr(rn);
                    self.r[rd as usize] = if tb {
                        a & 0xffff_0000 | m & 0xffff
                    } else {
                        a & 0xffff | m & 0xffff_0000
                    };
                    return Ok(());
                }
                (0x68, 0xb) => {
                    let (a, b) = (self.rr(rn), self.rr(rm));
                    let mut v = 0;
                    for i in 0..4 {
                        let src = if self.ge >> i & 1 != 0 { a } else { b };
                        v |= src & 0xff << (8 * i);
                    }
                    self.r[rd as usize] = v;
                    return Ok(());
                }
                (_, 7) => {
                    let kind = op1 & 7;
                    let add = if rn == 15 { 0 } else { self.rr(rn) };
                    match Self::extend(kind, self.rr(rm), bits(w, 10, 2) * 8, add) {
                        Some(v) => {
                            self.r[rd as usize] = v;
                            return Ok(());
                        }
                        None => return self.undef(w),
                    }
                }
                (0x6a | 0x6b | 0x6e | 0x6f, l) if l & 3 == 1 => {
                    // SSAT, USAT.
                    let sat = bits(w, 16, 5);
                    let (ty, n) = imm_shift(bits(w, 6, 1) << 1, bits(w, 7, 5));
                    let v = shift_c(self.rr(rm), ty, n, false).0 as i32 as i64;
                    let (r, q) = if op1 & 4 == 0 {
                        Self::ssat(v, sat + 1)
                    } else {
                        Self::usat(v, sat)
                    };
                    self.q |= q;
                    self.r[rd as usize] = r;
                    return Ok(());
                }
                (0x6a | 0x6e, 3) => {
                    let sat = bits(w, 16, 4);
                    let v = self.rr(rm);
                    let mut out = 0;
                    for i in 0..2 {
                        let h = (v >> (16 * i)) as i16 as i64;
                        let (r, q) = if op1 == 0x6a {
                            Self::ssat(h, sat + 1)
                        } else {
                            Self::usat(h, sat)
                        };
                        self.q |= q;
                        out |= (r & 0xffff) << (16 * i);
                    }
                    self.r[rd as usize] = out;
                    return Ok(());
                }
                (0x6b, 3) => self.r[rd as usize] = self.rr(rm).swap_bytes(),
                (0x6b, 0xb) => {
                    let v = self.rr(rm);
                    self.r[rd as usize] = (v & 0x00ff_00ff) << 8 | (v >> 8) & 0x00ff_00ff;
                }
                (0x6f, 3) => self.r[rd as usize] = self.rr(rm).reverse_bits(),
                (0x6f, 0xb) => {
                    let v = self.rr(rm);
                    self.r[rd as usize] = sx(((v & 0xff) << 8) | (v >> 8 & 0xff), 16);
                }
                _ => return self.undef(w),
            }
            return Ok(());
        }
        if op1 >> 3 == 0b01110 {
            // Signed multiplies and divides: Rd is bits 19:16, Ra 15:12, Rm 11:8, Rn 3:0.
            let (rd, ra, rm, rn) = (bits(w, 16, 4), bits(w, 12, 4), bits(w, 8, 4), w & 15);
            let (n, m) = (self.rr(rn), self.rr(rm));
            let x = w >> 5 & 1 != 0;
            match (op1 & 7, bits(w, 5, 3)) {
                (0, 0..=3) => {
                    let (p1, p2) = self.dual_mul(n, m, x, w >> 6 & 1 != 0);
                    let mut s = p1 + p2;
                    if ra != 15 {
                        s += self.rr(ra) as i32 as i64;
                    }
                    if w >> 6 & 1 == 0 {
                        self.q |= s != s as i32 as i64;
                    }
                    self.r[rd as usize] = s as u32;
                }
                (1, 0) => {
                    let (a, b) = (n as i32, m as i32);
                    self.r[rd as usize] = if b == 0 { 0 } else { a.wrapping_div(b) as u32 };
                }
                (3, 0) => self.r[rd as usize] = n.checked_div(m).unwrap_or(0),
                (4, 0..=3) => {
                    let (p1, p2) = self.dual_mul(n, m, x, w >> 6 & 1 != 0);
                    let acc =
                        ((self.r[rd as usize] as u64) << 32 | self.r[ra as usize] as u64) as i64;
                    let v = acc.wrapping_add(p1 + p2);
                    self.r[ra as usize] = v as u32;
                    self.r[rd as usize] = (v >> 32) as u32;
                }
                (5, 0 | 1 | 6 | 7) => {
                    let r = w >> 5 & 1 != 0;
                    let p = (n as i32 as i64) * (m as i32 as i64);
                    let acc = if ra == 15 {
                        0
                    } else {
                        (self.rr(ra) as i64) << 32
                    };
                    let mut v = if w >> 6 & 1 != 0 {
                        acc.wrapping_sub(p)
                    } else {
                        acc.wrapping_add(p)
                    };
                    if r {
                        v = v.wrapping_add(0x8000_0000);
                    }
                    self.r[rd as usize] = (v >> 32) as u32;
                }
                _ => return self.undef(w),
            }
            return Ok(());
        }
        match (op1, low & 7) {
            (0x78, 1) => {
                let (rd, ra, rm, rn) = (bits(w, 16, 4), bits(w, 12, 4), bits(w, 8, 4), w & 15);
                let (a, b) = (self.rr(rn), self.rr(rm));
                let mut s = if ra == 15 { 0 } else { self.rr(ra) };
                for i in 0..4 {
                    let (x, y) = ((a >> (8 * i)) & 0xff, (b >> (8 * i)) & 0xff);
                    s = s.wrapping_add(x.abs_diff(y));
                }
                self.r[rd as usize] = s;
            }
            (0x7a | 0x7b | 0x7e | 0x7f, 5) => {
                let (lsb, wm1) = (bits(w, 7, 5), bits(w, 16, 5));
                let v = self.rr(rm) >> lsb;
                let width = wm1 + 1;
                let r = if width >= 32 {
                    v
                } else {
                    v & ((1 << width) - 1)
                };
                self.r[rd as usize] = if op1 & 4 == 0 {
                    sx(r, width.min(32))
                } else {
                    r
                };
            }
            (0x7c | 0x7d, 1) => {
                let (lsb, msb) = (bits(w, 7, 5), bits(w, 16, 5));
                if msb >= lsb {
                    let width = msb - lsb + 1;
                    let mask = (if width >= 32 {
                        u32::MAX
                    } else {
                        (1 << width) - 1
                    }) << lsb;
                    let src = if rm == 15 { 0 } else { self.rr(rm) << lsb };
                    self.r[rd as usize] = self.r[rd as usize] & !mask | src & mask;
                }
            }
            _ => return self.undef(w),
        }
        Ok(())
    }
}

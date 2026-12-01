//! Translation of one block of A32 or T32 code into x86-64.
//!
//! As for AArch64 ([`crate::jit`]), generated code keeps guest state in [`Cpu32`]: rbx points to
//! it and every instruction loads its operands and stores its results, so the state is exact
//! at every helper call and exit. Instructions without a translation call the interpreter for
//! that one instruction; if it branched (pc is not the next instruction) or opened an IT block,
//! the block ends there, so any instruction can be left to the interpreter. IT blocks always
//! run in the interpreter.

use super::cpu::{bits, imm_shift, sx, Cpu32, LOW};
use super::thumb::expand_imm;
use crate::jit::x64::{cc, Alu, Asm, Label, Reg, Rm, Sh, R8, RAX, RBX, RCX, RDX};
use std::mem::offset_of;

/// Longest block, in instructions.
pub const MAX: usize = 64;
pub const EXIT_OK: u32 = 0;
pub const EXIT_FAULT: u32 = 1;
pub const EXIT_TRAP: u32 = 2;

fn r(n: u32) -> i32 {
    (offset_of!(Cpu32, r) + 4 * n as usize) as i32
}
fn pc_off() -> i32 {
    offset_of!(Cpu32, pc) as i32
}
fn thumb_off() -> i32 {
    offset_of!(Cpu32, thumb) as i32
}
fn it_off() -> i32 {
    offset_of!(Cpu32, it) as i32
}
pub fn fault_off() -> i32 {
    offset_of!(Cpu32, jit) as i32
}
pub fn link_off() -> i32 {
    offset_of!(Cpu32, jit) as i32 + 8
}
fn flag(i: i32) -> Rm {
    Rm::M(RBX, offset_of!(Cpu32, nzcv) as i32 + i)
}
const N: i32 = 0;
const Z: i32 = 1;
const C: i32 = 2;
const V: i32 = 3;

/// A translated block before it is placed.
pub struct Block {
    pub asm: Asm,
    /// Positions of 64-bit immediates holding a position in the block.
    pub imms: Vec<usize>,
    pub len: usize,
    pub native: usize,
}

/// Where the carry of the shifter comes from, for logical instructions that set flags.
#[derive(Clone, Copy)]
enum Carry {
    Same,
    Const(bool),
    /// In dl.
    Dl,
}

struct T {
    a: Asm,
    epilogue: Label,
    trap: Label,
    faults: Vec<(Label, u32)>,
    exits: Vec<(Label, u32, bool, usize)>,
    helper: u64,
    native: usize,
    thumb: bool,
}

enum Step {
    Next,
    End,
}

/// The entry: `extern "C" fn(cpu, code) -> u32`, with rbx set up for the code.
pub fn entry(a: &mut Asm) {
    crate::jit::emit::entry(a);
}

/// Translates the block at `pc` in the instruction set `thumb`. `helper` runs one instruction
/// in the interpreter. None if the first instruction cannot start a block.
pub fn block(pc: u32, thumb: bool, helper: u64) -> Option<Block> {
    let mut a = Asm::default();
    let epilogue = a.label();
    let trap = a.label();
    let mut t = T {
        a,
        epilogue,
        trap,
        faults: vec![],
        exits: vec![],
        helper,
        native: 0,
        thumb,
    };
    let mut at = pc;
    let mut n = 0;
    let read16 = |a: u32| crate::rt::read::<u16>(a as u64) as u32;
    loop {
        // Stop before an instruction that may cross into the next page.
        if (at & 0xfff) > 0xffc && n > 0 {
            t.exit_to(at, thumb);
            break;
        }
        let (len, step) = if thumb {
            let h1 = read16(at);
            if h1 >> 11 >= 0b11101 {
                let h2 = read16(at + 2);
                (4, t.t32(h1, h2, at))
            } else {
                (2, t.t16(h1, at))
            }
        } else {
            (4, t.a32(crate::rt::read::<u32>(at as u64), at))
        };
        n += 1;
        at = at.wrapping_add(len);
        if matches!(step, Step::End) {
            break;
        }
        if n >= MAX || at & 0xfff == 0 {
            t.exit_to(at, thumb);
            break;
        }
    }
    for (l, pc) in std::mem::take(&mut t.faults) {
        t.a.bind(l);
        t.a.store(3, Rm::M(RBX, fault_off()), RAX);
        t.set_pc(pc);
        t.leave(EXIT_FAULT);
    }
    let mut imms = vec![];
    for (l, to, th, disp) in std::mem::take(&mut t.exits) {
        t.a.bind(l);
        t.set_pc(to);
        if th != t.thumb {
            t.a.store_b(Rm::M(RBX, thumb_off()), th as u8);
        }
        imms.push(t.a.mov_ri64(RAX, disp as u64));
        t.a.store(3, Rm::M(RBX, link_off()), RAX);
        t.leave(EXIT_OK);
    }
    t.a.bind(t.trap);
    t.a.mov_ri(RAX, EXIT_TRAP as u64);
    t.a.bind(t.epilogue);
    crate::jit::emit::epilogue(&mut t.a);
    t.a.finish();
    Some(Block {
        asm: t.a,
        imms,
        len: n,
        native: t.native,
    })
}

impl T {
    // ---- state ----

    /// Register `n` as an operand; r15 reads as `pcv`.
    fn get(&mut self, x: Reg, n: u32, pcv: u32) {
        if n == 15 {
            self.a.mov_ri(x, pcv as u64);
        } else {
            self.a.mov(false, x, Rm::M(RBX, r(n)));
        }
    }
    fn put(&mut self, n: u32, x: Reg) {
        self.a.store(2, Rm::M(RBX, r(n)), x);
    }
    fn set_pc(&mut self, v: u32) {
        self.a.mov_ri(RAX, v as u64);
        self.a.store(2, Rm::M(RBX, pc_off()), RAX);
    }
    fn leave(&mut self, code: u32) {
        self.a.mov_ri(RAX, code as u64);
        self.a.jmp(self.epilogue);
    }
    /// Continues at a fixed address in instruction set `th`: a jump patched to the block there
    /// once it is translated.
    fn exit_to(&mut self, to: u32, th: bool) {
        if th != self.thumb {
            self.a.store_b(Rm::M(RBX, thumb_off()), th as u8);
        }
        let l = self.a.label();
        let disp = self.a.jmp_patchable(l);
        self.exits.push((l, to, th, disp));
    }
    /// Continues at the address in eax, with bit 0 selecting Thumb (BX).
    fn exit_bx(&mut self) {
        self.a.mov(false, RCX, Rm::R(RAX));
        self.a.alu_i(false, Alu::And, Rm::R(RCX), 1);
        self.a.store(0, Rm::M(RBX, thumb_off()), RCX);
        self.a.alu_i(false, Alu::And, Rm::R(RAX), !1);
        self.a.store(2, Rm::M(RBX, pc_off()), RAX);
        self.leave(EXIT_OK);
    }
    /// Faults unless eax is an address the guest may use.
    fn check(&mut self, pc: u32) {
        self.a.alu_i(false, Alu::Cmp, Rm::R(RAX), LOW as i32);
        let l = self.a.label();
        self.a.jcc(cc::C, l);
        self.faults.push((l, pc));
    }

    fn flags_nz(&mut self) {
        self.a.setcc(cc::S, flag(N));
        self.a.setcc(cc::Z, flag(Z));
    }
    fn flags_add(&mut self) {
        self.flags_nz();
        self.a.setcc(cc::C, flag(C));
        self.a.setcc(cc::O, flag(V));
    }
    fn flags_sub(&mut self) {
        self.flags_nz();
        self.a.setcc(cc::NC, flag(C));
        self.a.setcc(cc::O, flag(V));
    }
    fn carry(&mut self, c: Carry) {
        match c {
            Carry::Same => {}
            Carry::Const(b) => self.a.store_b(flag(C), b as u8),
            Carry::Dl => self.a.store(0, flag(C), RDX),
        }
    }
    /// al = condition `c` holds (rcx is clobbered).
    fn cond(&mut self, c: u32) {
        let a = &mut self.a;
        match c >> 1 {
            0 => a.load(0, RAX, flag(Z)),
            1 => a.load(0, RAX, flag(C)),
            2 => a.load(0, RAX, flag(N)),
            3 => a.load(0, RAX, flag(V)),
            4 => {
                a.load(0, RAX, flag(Z));
                a.alu_bi(Alu::Xor, Rm::R(RAX), 1);
                a.alu_b(Alu::And, RAX, flag(C));
            }
            5 | 6 => {
                a.load(0, RAX, flag(N));
                a.alu_b(Alu::Xor, RAX, flag(V));
                a.alu_bi(Alu::Xor, Rm::R(RAX), 1);
                if c >> 1 == 6 {
                    a.load(0, RCX, flag(Z));
                    a.alu_bi(Alu::Xor, Rm::R(RCX), 1);
                    a.alu_b(Alu::And, RAX, Rm::R(RCX));
                }
            }
            _ => {
                a.mov_ri(RAX, 1);
                return;
            }
        }
        if c & 1 != 0 {
            a.alu_bi(Alu::Xor, Rm::R(RAX), 1);
        }
    }
    /// Jumps to the returned label unless condition `c` holds.
    fn skip_unless(&mut self, c: u32) -> Label {
        self.cond(c);
        self.a.test_b(RAX, RAX);
        let l = self.a.label();
        self.a.jcc(cc::Z, l);
        l
    }

    /// Runs the instruction at `pc` in the interpreter; ends the block if it branched or
    /// started an IT block.
    fn interp(&mut self, pc: u32, next: u32) -> Step {
        self.a.mov(true, RCX, Rm::R(RBX));
        self.a.mov_ri(RDX, pc as u64);
        self.a.mov_ri(RAX, self.helper);
        self.a.call_r(RAX);
        self.a.test(false, RAX, RAX);
        let t = self.trap;
        self.a.jcc(cc::NZ, t);
        let out = self.a.label();
        let on = self.a.label();
        self.a.load(2, RAX, Rm::M(RBX, pc_off()));
        self.a.alu_i(false, Alu::Cmp, Rm::R(RAX), next as i32);
        self.a.jcc(cc::NZ, out);
        self.a.load(0, RAX, Rm::M(RBX, it_off()));
        self.a.test_b(RAX, RAX);
        self.a.jcc(cc::Z, on);
        self.a.bind(out);
        self.leave(EXIT_OK);
        self.a.bind(on);
        Step::Next
    }

    // ---- shared operations ----

    /// ecx = register `rm` shifted by an immediate; the carry for logical flags.
    fn shifted(
        &mut self,
        rm: u32,
        ty: u32,
        imm5: u32,
        pcv: u32,
        want_carry: bool,
    ) -> Option<Carry> {
        let (ty, n) = imm_shift(ty, imm5);
        self.get(RCX, rm, pcv);
        if n == 0 {
            return Some(Carry::Same);
        }
        if ty == 4 || n == 32 {
            return None;
        }
        let op = match ty {
            0 => Sh::Shl,
            1 => Sh::Shr,
            2 => Sh::Sar,
            _ => Sh::Ror,
        };
        self.a.shift_i(false, op, RCX, n as u8);
        if want_carry {
            if ty == 3 {
                self.a.bt_i(false, RCX, 31);
            }
            self.a.setcc(cc::C, Rm::R(RDX));
            return Some(Carry::Dl);
        }
        Some(Carry::Same)
    }

    /// A data-processing operation on eax (first operand) and ecx (second); `rd` of None does
    /// not write. False if it is left to the interpreter.
    fn dp(&mut self, op: u32, s: bool, rd: Option<u32>, carry: Carry) -> bool {
        // A32 opcode numbering; 16 is ORN.
        let a = &mut self.a;
        match op {
            0 | 8 => a.alu(false, Alu::And, RAX, Rm::R(RCX)),
            1 | 9 => a.alu(false, Alu::Xor, RAX, Rm::R(RCX)),
            12 => a.alu(false, Alu::Or, RAX, Rm::R(RCX)),
            14 => {
                a.not(false, RCX);
                a.alu(false, Alu::And, RAX, Rm::R(RCX));
            }
            16 => {
                a.not(false, RCX);
                a.alu(false, Alu::Or, RAX, Rm::R(RCX));
            }
            13 => {
                a.mov(false, RAX, Rm::R(RCX));
                if s {
                    a.test(false, RAX, RAX);
                }
            }
            15 => {
                a.not(false, RCX);
                a.mov(false, RAX, Rm::R(RCX));
                if s {
                    a.test(false, RAX, RAX);
                }
            }
            2 | 10 => a.alu(false, Alu::Sub, RAX, Rm::R(RCX)),
            4 | 11 => a.alu(false, Alu::Add, RAX, Rm::R(RCX)),
            5 | 6 => {
                // ADC adds C; SBC subtracts NOT C, which is x86's borrow.
                a.load(0, RDX, flag(C));
                if op == 6 {
                    a.alu_i(false, Alu::Xor, Rm::R(RDX), 1);
                }
                a.bt_i(false, RDX, 0);
                a.alu(
                    false,
                    if op == 5 { Alu::Adc } else { Alu::Sbb },
                    RAX,
                    Rm::R(RCX),
                );
            }
            3 => {
                a.alu(false, Alu::Sub, RCX, Rm::R(RAX));
                a.mov(false, RAX, Rm::R(RCX));
            }
            _ => return false,
        }
        if s {
            match op {
                2 | 3 | 6 | 10 => self.flags_sub(),
                4 | 5 | 11 => self.flags_add(),
                _ => {
                    self.flags_nz();
                    self.carry(carry);
                }
            }
        }
        if let Some(d) = rd {
            self.put(d, RAX);
        }
        true
    }

    /// Load or store of `size` bytes (1, 2, 4) at eax; `rt` is the data register.
    fn mem(&mut self, load: bool, size: u32, signed: bool, rt: u32, pc: u32, pcv: u32) {
        self.check(pc);
        let sz = size.trailing_zeros();
        if load {
            if signed {
                self.a.load_sx(sz, false, RCX, Rm::M(RAX, 0));
            } else {
                self.a.load(sz, RCX, Rm::M(RAX, 0));
            }
            self.put(rt, RCX);
        } else {
            self.get(RCX, rt, pcv);
            self.a.store(sz, Rm::M(RAX, 0), RCX);
        }
    }

    /// LDM/STM of `list` from eax upwards; the caller checked writeback. Ends the block when
    /// pc is loaded.
    fn multi(&mut self, load: bool, list: u32, pc: u32, pcv: u32) -> Step {
        self.check(pc);
        let mut k = 0;
        for i in 0..16 {
            if list >> i & 1 == 0 {
                continue;
            }
            if load {
                self.a.load(2, RCX, Rm::M(RAX, 4 * k));
                if i == 15 {
                    self.a.mov(false, R8, Rm::R(RCX));
                } else {
                    self.put(i, RCX);
                }
            } else {
                self.get(RCX, i, pcv);
                self.a.store(2, Rm::M(RAX, 4 * k), RCX);
            }
            k += 1;
        }
        if load && list >> 15 & 1 != 0 {
            self.a.mov(false, RAX, Rm::R(R8));
            self.exit_bx();
            return Step::End;
        }
        Step::Next
    }

    // ---- A32 ----

    fn a32(&mut self, w: u32, pc: u32) -> Step {
        let next = pc.wrapping_add(4);
        let cond = w >> 28;
        if cond == 15 {
            return self.interp(pc, next);
        }
        let op1 = bits(w, 25, 3);
        // Branches end the block whatever their condition.
        if op1 == 5 {
            let to = pc
                .wrapping_add(8)
                .wrapping_add(sx((w & 0xff_ffff) << 2, 26));
            let skip = (cond != 14).then(|| self.skip_unless(cond));
            if w >> 24 & 1 != 0 {
                self.a.mov_ri(RAX, next as u64);
                self.put(14, RAX);
            }
            self.exit_to(to, false);
            if let Some(l) = skip {
                self.a.bind(l);
                self.exit_to(next, false);
            }
            self.native += 1;
            return Step::End;
        }
        // BX, BLX register.
        if w & 0x0fff_ffd0 == 0x012f_ff10 {
            let skip = (cond != 14).then(|| self.skip_unless(cond));
            self.get(RAX, w & 15, pc + 8);
            if w >> 5 & 1 != 0 {
                self.a.mov_ri(RCX, next as u64);
                self.put(14, RCX);
            }
            self.exit_bx();
            if let Some(l) = skip {
                self.a.bind(l);
                self.exit_to(next, false);
            }
            self.native += 1;
            return Step::End;
        }
        let skip = (cond != 14).then(|| self.skip_unless(cond));
        let done = self.a32_body(w, pc);
        let step = match done {
            Some(s) => {
                self.native += 1;
                s
            }
            None => self.interp(pc, next),
        };
        if let Some(l) = skip {
            self.a.bind(l);
            if matches!(step, Step::End) {
                self.exit_to(next, false);
            }
        }
        step
    }

    fn a32_body(&mut self, w: u32, pc: u32) -> Option<Step> {
        let pcv = pc.wrapping_add(8);
        let (rn, rd, rm) = (bits(w, 16, 4), bits(w, 12, 4), w & 15);
        let s = w >> 20 & 1 != 0;
        match bits(w, 25, 3) {
            0 => {
                if w & 0x90 == 0x90 {
                    if bits(w, 5, 2) == 0 && w >> 24 & 1 == 0 && bits(w, 21, 3) <= 1 {
                        // MUL, MLA.
                        let (rd, ra, rs) = (bits(w, 16, 4), bits(w, 12, 4), bits(w, 8, 4));
                        if rd == 15 {
                            return None;
                        }
                        self.get(RAX, rm, pcv);
                        self.get(RCX, rs, pcv);
                        self.a.imul(false, RAX, Rm::R(RCX));
                        if w >> 21 & 1 != 0 {
                            self.get(RCX, ra, pcv);
                            self.a.alu(false, Alu::Add, RAX, Rm::R(RCX));
                        }
                        if s {
                            self.a.test(false, RAX, RAX);
                            self.flags_nz();
                        }
                        self.put(rd, RAX);
                        return Some(Step::Next);
                    }
                    if bits(w, 5, 2) == 0 && w >> 24 & 1 == 0 && bits(w, 21, 3) >= 4 {
                        // UMULL, UMLAL, SMULL, SMLAL.
                        let (hi, lo, rs) = (bits(w, 16, 4), bits(w, 12, 4), bits(w, 8, 4));
                        if lo == 15 || hi == 15 || lo == hi || s {
                            return None;
                        }
                        let o = bits(w, 21, 3);
                        self.long_mul(o & 2 != 0, o & 1 != 0, rm, rs, lo, hi, pcv);
                        return Some(Step::Next);
                    }
                    if bits(w, 5, 2) == 0 {
                        return None;
                    }
                    // Halfword and signed loads and stores with an immediate offset.
                    let (p, u, i, wb, l) = (
                        w >> 24 & 1 != 0,
                        w >> 23 & 1 != 0,
                        w >> 22 & 1 != 0,
                        w >> 21 & 1 != 0,
                        w >> 20 & 1 != 0,
                    );
                    let kind = bits(w, 5, 2);
                    if !i || !p || wb || rd == 15 || (!l && kind != 1) {
                        return None;
                    }
                    let off = (bits(w, 8, 4) << 4 | (w & 15)) as i32;
                    self.get(RAX, rn, pcv);
                    self.a
                        .alu_i(false, Alu::Add, Rm::R(RAX), if u { off } else { -off });
                    let (size, signed) = match kind {
                        1 => (2, false),
                        2 => (1, true),
                        _ => (2, true),
                    };
                    self.mem(l, size, signed, rd, pc, pcv);
                    return Some(Step::Next);
                }
                if bits(w, 23, 2) == 2 && !s {
                    return None;
                }
                if w >> 4 & 1 != 0 || rd == 15 && Self::writes(bits(w, 21, 4)) {
                    return None;
                }
                let op = bits(w, 21, 4);
                let carry = self.shifted(rm, bits(w, 5, 2), bits(w, 7, 5), pcv, s)?;
                self.get(RAX, rn, pcv);
                let dest = Self::writes(op).then_some(rd);
                self.dp(op, s, dest, carry).then_some(Step::Next)
            }
            1 => {
                if bits(w, 23, 2) == 2 && !s {
                    let imm16 = bits(w, 16, 4) << 12 | (w & 0xfff);
                    if rd == 15 {
                        return None;
                    }
                    match bits(w, 21, 2) {
                        0 => {
                            self.a.mov_ri(RAX, imm16 as u64);
                            self.put(rd, RAX);
                        }
                        2 => {
                            self.get(RAX, rd, pcv);
                            self.a.alu_i(false, Alu::And, Rm::R(RAX), 0xffff);
                            self.a
                                .alu_i(false, Alu::Or, Rm::R(RAX), (imm16 << 16) as i32);
                            self.put(rd, RAX);
                        }
                        _ => return None,
                    }
                    return Some(Step::Next);
                }
                let op = bits(w, 21, 4);
                if rd == 15 && Self::writes(op) {
                    return None;
                }
                let rot = bits(w, 8, 4) * 2;
                let v = (w & 0xff).rotate_right(rot);
                let carry = if rot == 0 {
                    Carry::Same
                } else {
                    Carry::Const(v >> 31 != 0)
                };
                self.a.mov_ri(RCX, v as u64);
                self.get(RAX, rn, pcv);
                let dest = Self::writes(op).then_some(rd);
                self.dp(op, s, dest, carry).then_some(Step::Next)
            }
            2 | 3 => {
                if w >> 25 & 1 == 1 && w >> 4 & 1 == 1 {
                    return None;
                }
                let (p, u, b, wb, l) = (
                    w >> 24 & 1 != 0,
                    w >> 23 & 1 != 0,
                    w >> 22 & 1 != 0,
                    w >> 21 & 1 != 0,
                    w >> 20 & 1 != 0,
                );
                if rd == 15 || (!p && wb) || ((!p || wb) && (rn == rd || rn == 15)) {
                    return None;
                }
                // Address and new base: base in eax, offset in ecx.
                self.get(RAX, rn, pcv);
                if w >> 25 & 1 == 0 {
                    self.a.mov_ri(RCX, (w & 0xfff) as u64);
                } else {
                    self.shifted(rm, bits(w, 5, 2), bits(w, 7, 5), pcv, false)?;
                }
                if !u {
                    self.a.neg(false, RCX);
                }
                self.a.alu(false, Alu::Add, RCX, Rm::R(RAX));
                if p {
                    self.a.mov(false, RAX, Rm::R(RCX));
                }
                if !p || wb {
                    self.put(rn, RCX);
                }
                self.mem(l, if b { 1 } else { 4 }, false, rd, pc, pcv);
                Some(Step::Next)
            }
            4 => {
                let (p, u, wb, l) = (
                    w >> 24 & 1 != 0,
                    w >> 23 & 1 != 0,
                    w >> 21 & 1 != 0,
                    w >> 20 & 1 != 0,
                );
                let list = w & 0xffff;
                if rn == 15 || list == 0 || (wb && list >> rn & 1 != 0) || w >> 22 & 1 != 0 {
                    return None;
                }
                let n = 4 * list.count_ones() as i32;
                self.get(RAX, rn, pcv);
                let start = match (p, u) {
                    (false, true) => 0,
                    (true, true) => 4,
                    (false, false) => 4 - n,
                    (true, false) => -n,
                };
                if wb {
                    self.a.lea(RCX, Rm::M(RAX, if u { n } else { -n }));
                    self.put(rn, RCX);
                }
                if start != 0 {
                    self.a.alu_i(false, Alu::Add, Rm::R(RAX), start);
                }
                Some(self.multi(l, list, pc, pcv))
            }
            _ => None,
        }
    }

    fn writes(op: u32) -> bool {
        !(8..=11).contains(&op)
    }

    // ---- T16 ----

    fn t16(&mut self, h: u32, pc: u32) -> Step {
        let next = pc.wrapping_add(2);
        match self.t16_body(h, pc) {
            Some(s) => {
                self.native += 1;
                s
            }
            None => self.interp(pc, next),
        }
    }

    fn t16_body(&mut self, h: u32, pc: u32) -> Option<Step> {
        let pcv = pc.wrapping_add(4);
        let next = pc.wrapping_add(2);
        let (r0, r3, r6, r8) = (h & 7, h >> 3 & 7, h >> 6 & 7, h >> 8 & 7);
        match h >> 11 {
            0..=2 => {
                let n = h >> 6 & 31;
                self.get(RAX, r3, pcv);
                if n == 0 {
                    if h >> 11 != 0 {
                        return None;
                    }
                    self.a.test(false, RAX, RAX);
                    self.flags_nz();
                } else {
                    let op = [Sh::Shl, Sh::Shr, Sh::Sar][(h >> 11) as usize];
                    self.a.shift_i(false, op, RAX, n as u8);
                    self.a.setcc(cc::C, flag(C));
                    self.a.test(false, RAX, RAX);
                    self.flags_nz();
                }
                self.put(r0, RAX);
            }
            3 => {
                self.get(RAX, r3, pcv);
                if h >> 10 & 1 != 0 {
                    self.a.mov_ri(RCX, r6 as u64);
                } else {
                    self.get(RCX, r6, pcv);
                }
                let op = if h >> 9 & 1 != 0 { 2 } else { 4 };
                self.dp(op, true, Some(r0), Carry::Same);
            }
            4 => {
                let v = h & 0xff;
                self.a.mov_ri(RAX, v as u64);
                self.put(r8, RAX);
                self.a.store_b(flag(N), 0);
                self.a.store_b(flag(Z), (v == 0) as u8);
            }
            5..=7 => {
                self.get(RAX, r8, pcv);
                self.a.mov_ri(RCX, (h & 0xff) as u64);
                let (op, dest) = match h >> 11 {
                    5 => (10, None),
                    6 => (4, Some(r8)),
                    _ => (2, Some(r8)),
                };
                self.dp(op, true, dest, Carry::Same);
            }
            8 => {
                if h >> 10 & 1 == 0 {
                    // AND EOR LSL LSR ASR ADC SBC ROR TST NEG CMP CMN ORR MUL BIC MVN
                    let (rd, rm) = (r0, r3);
                    let op = h >> 6 & 15;
                    self.get(RAX, rd, pcv);
                    self.get(RCX, rm, pcv);
                    match op {
                        0 => self.dp(0, true, Some(rd), Carry::Same),
                        1 => self.dp(1, true, Some(rd), Carry::Same),
                        5 => self.dp(5, true, Some(rd), Carry::Same),
                        6 => self.dp(6, true, Some(rd), Carry::Same),
                        8 => self.dp(8, true, None, Carry::Same),
                        9 => {
                            self.a.alu(false, Alu::Xor, RAX, Rm::R(RAX));
                            self.dp(2, true, Some(rd), Carry::Same)
                        }
                        10 => self.dp(10, true, None, Carry::Same),
                        11 => self.dp(11, true, None, Carry::Same),
                        12 => self.dp(12, true, Some(rd), Carry::Same),
                        13 => {
                            self.a.imul(false, RAX, Rm::R(RCX));
                            self.a.test(false, RAX, RAX);
                            self.flags_nz();
                            self.put(rd, RAX);
                            true
                        }
                        14 => self.dp(14, true, Some(rd), Carry::Same),
                        15 => self.dp(15, true, Some(rd), Carry::Same),
                        _ => false,
                    }
                    .then_some(())?;
                    return Some(Step::Next);
                }
                let rd = (h >> 4 & 8) | r0;
                let rm = h >> 3 & 15;
                match h >> 8 & 3 {
                    0 if rd != 15 => {
                        self.get(RAX, rd, pcv);
                        self.get(RCX, rm, pcv);
                        self.a.alu(false, Alu::Add, RAX, Rm::R(RCX));
                        self.put(rd, RAX);
                    }
                    1 => {
                        self.get(RAX, rd, pcv);
                        self.get(RCX, rm, pcv);
                        self.dp(10, true, None, Carry::Same);
                    }
                    2 if rd != 15 => {
                        self.get(RAX, rm, pcv);
                        self.put(rd, RAX);
                    }
                    3 => {
                        self.get(RAX, rm, pcv);
                        if h >> 7 & 1 != 0 {
                            self.a.mov_ri(RCX, (next | 1) as u64);
                            self.put(14, RCX);
                        }
                        self.exit_bx();
                        return Some(Step::End);
                    }
                    _ => return None,
                }
            }
            9 => {
                let a = (pcv & !3).wrapping_add((h & 0xff) * 4);
                if a < LOW {
                    return None;
                }
                self.a.mov_ri(RAX, a as u64);
                self.mem(true, 4, false, r8, pc, pcv);
            }
            10 | 11 => {
                let (load, size, signed) = match h >> 9 & 7 {
                    0 => (false, 4, false),
                    1 => (false, 2, false),
                    2 => (false, 1, false),
                    3 => (true, 1, true),
                    4 => (true, 4, false),
                    5 => (true, 2, false),
                    6 => (true, 1, false),
                    _ => (true, 2, true),
                };
                self.get(RAX, r3, pcv);
                self.get(RCX, r6, pcv);
                self.a.alu(false, Alu::Add, RAX, Rm::R(RCX));
                self.mem(load, size, signed, r0, pc, pcv);
            }
            12..=17 => {
                let (size, scale) = match h >> 11 {
                    12 | 13 => (4, 4),
                    14 | 15 => (1, 1),
                    _ => (2, 2),
                };
                self.get(RAX, r3, pcv);
                let off = (h >> 6 & 31) * scale;
                if off != 0 {
                    self.a.alu_i(false, Alu::Add, Rm::R(RAX), off as i32);
                }
                self.mem(h >> 11 & 1 != 0, size, false, r0, pc, pcv);
            }
            18 | 19 => {
                self.get(RAX, 13, pcv);
                let off = (h & 0xff) * 4;
                if off != 0 {
                    self.a.alu_i(false, Alu::Add, Rm::R(RAX), off as i32);
                }
                self.mem(h >> 11 & 1 != 0, 4, false, r8, pc, pcv);
            }
            20 => {
                self.a
                    .mov_ri(RAX, (pcv & !3).wrapping_add((h & 0xff) * 4) as u64);
                self.put(r8, RAX);
            }
            21 => {
                self.get(RAX, 13, pcv);
                self.a
                    .alu_i(false, Alu::Add, Rm::R(RAX), ((h & 0xff) * 4) as i32);
                self.put(r8, RAX);
            }
            22 | 23 => return self.misc16(h, pc),
            24 | 25 => {
                let list = h & 0xff;
                let load = h >> 11 & 1 != 0;
                if list == 0 || (!load && list >> r8 & 1 != 0) {
                    return None;
                }
                self.get(RAX, r8, pcv);
                if !(load && list >> r8 & 1 != 0) {
                    self.a.lea(RCX, Rm::M(RAX, 4 * list.count_ones() as i32));
                    self.put(r8, RCX);
                }
                return Some(self.multi(load, list, pc, pcv));
            }
            26 | 27 => {
                let cond = h >> 8 & 15;
                if cond >= 14 {
                    return None;
                }
                let to = pcv.wrapping_add(sx((h & 0xff) << 1, 9));
                let skip = self.skip_unless(cond);
                self.exit_to(to, true);
                self.a.bind(skip);
                self.exit_to(next, true);
                return Some(Step::End);
            }
            28 => {
                let to = pcv.wrapping_add(sx((h & 0x7ff) << 1, 12));
                self.exit_to(to, true);
                return Some(Step::End);
            }
            _ => return None,
        }
        Some(Step::Next)
    }

    fn misc16(&mut self, h: u32, pc: u32) -> Option<Step> {
        let pcv = pc.wrapping_add(4);
        let next = pc.wrapping_add(2);
        let (r0, r3) = (h & 7, h >> 3 & 7);
        match h >> 8 & 15 {
            0 => {
                let v = ((h & 0x7f) * 4) as i32;
                self.get(RAX, 13, pcv);
                self.a.alu_i(
                    false,
                    Alu::Add,
                    Rm::R(RAX),
                    if h >> 7 & 1 == 0 { v } else { -v },
                );
                self.put(13, RAX);
            }
            1 | 3 | 9 | 11 => {
                let off = (h >> 9 & 1) << 6 | (h >> 3 & 31) << 1;
                let to = pcv.wrapping_add(off);
                self.get(RAX, r0, pcv);
                self.a.test(false, RAX, RAX);
                let other = self.a.label();
                // CBZ branches on zero, CBNZ on non-zero.
                self.a
                    .jcc(if h >> 11 & 1 != 0 { cc::Z } else { cc::NZ }, other);
                self.exit_to(to, true);
                self.a.bind(other);
                self.exit_to(next, true);
                return Some(Step::End);
            }
            2 => {
                self.get(RAX, r3, pcv);
                match h >> 6 & 3 {
                    0 => self.a.load_sx(1, false, RAX, Rm::R(RAX)),
                    1 => self.a.load_sx(0, false, RAX, Rm::R(RAX)),
                    2 => self.a.load(1, RAX, Rm::R(RAX)),
                    _ => self.a.load(0, RAX, Rm::R(RAX)),
                }
                self.put(r0, RAX);
            }
            4 | 5 => {
                let list = h & 0xff | (h >> 8 & 1) << 14;
                let n = 4 * list.count_ones() as i32;
                self.get(RAX, 13, pcv);
                self.a.alu_i(false, Alu::Sub, Rm::R(RAX), n);
                self.put(13, RAX);
                return Some(self.multi(false, list, pc, pcv));
            }
            10 => {
                self.get(RAX, r3, pcv);
                match h >> 6 & 3 {
                    0 => self.a.bswap(false, RAX),
                    _ => return None,
                }
                self.put(r0, RAX);
            }
            12 | 13 => {
                let list = h & 0xff | (h >> 8 & 1) << 15;
                let n = 4 * list.count_ones() as i32;
                self.get(RAX, 13, pcv);
                self.a.lea(RCX, Rm::M(RAX, n));
                self.put(13, RCX);
                return Some(self.multi(true, list, pc, pcv));
            }
            _ => return None,
        }
        Some(Step::Next)
    }

    // ---- T32 ----

    fn t32(&mut self, h1: u32, h2: u32, pc: u32) -> Step {
        let next = pc.wrapping_add(4);
        match self.t32_body(h1, h2, pc) {
            Some(s) => {
                self.native += 1;
                s
            }
            None => self.interp(pc, next),
        }
    }

    fn t32_body(&mut self, h1: u32, h2: u32, pc: u32) -> Option<Step> {
        let pcv = pc.wrapping_add(4);
        let next = pc.wrapping_add(4);
        let op2 = h1 >> 4 & 0x7f;
        match h1 >> 11 & 3 {
            1 => {
                if op2 & 0x64 == 0 {
                    // LDM/STM (PUSH.W, POP.W), increment after or decrement before.
                    let (rn, wb, load) = (h1 & 15, h1 >> 5 & 1 != 0, h1 >> 4 & 1 != 0);
                    let list = h2 & if load { 0xdfff } else { 0x5fff };
                    let mode = h1 >> 7 & 3;
                    if rn == 15
                        || list == 0
                        || !(1..=2).contains(&mode)
                        || (wb && list >> rn & 1 != 0)
                    {
                        return None;
                    }
                    let n = 4 * list.count_ones() as i32;
                    self.get(RAX, rn, pcv);
                    if mode == 2 {
                        self.a.alu_i(false, Alu::Sub, Rm::R(RAX), n);
                        if wb {
                            self.put(rn, RAX);
                        }
                    } else if wb {
                        self.a.lea(RCX, Rm::M(RAX, n));
                        self.put(rn, RCX);
                    }
                    return Some(self.multi(load, list, pc, pcv));
                }
                if op2 & 0x64 == 4 {
                    // LDRD, STRD with an immediate offset and no writeback.
                    let (o1, o2) = (h1 >> 7 & 3, h1 >> 4 & 3);
                    let (p, u, wb) = (h1 >> 8 & 1 != 0, h1 >> 7 & 1 != 0, h1 >> 5 & 1 != 0);
                    let dual = (o1 >> 1 == 0 && o2 >> 1 == 1) || o1 >> 1 == 1;
                    let (rn, rt, rt2) = (h1 & 15, h2 >> 12, h2 >> 8 & 15);
                    if !dual || !p || wb || rn == 15 || rt == 15 || rt2 == 15 {
                        return None;
                    }
                    let load = h1 >> 4 & 1 != 0;
                    let off = ((h2 & 0xff) * 4) as i32;
                    self.get(RAX, rn, pcv);
                    if off != 0 {
                        self.a
                            .alu_i(false, Alu::Add, Rm::R(RAX), if u { off } else { -off });
                    }
                    self.check(pc);
                    if load {
                        self.a.load(2, RCX, Rm::M(RAX, 0));
                        self.a.load(2, RDX, Rm::M(RAX, 4));
                        self.put(rt, RCX);
                        self.put(rt2, RDX);
                    } else {
                        self.get(RCX, rt, pcv);
                        self.a.store(2, Rm::M(RAX, 0), RCX);
                        self.get(RCX, rt2, pcv);
                        self.a.store(2, Rm::M(RAX, 4), RCX);
                    }
                    return Some(Step::Next);
                }
                if op2 & 0x60 == 0x20 {
                    // Data processing with a shifted register.
                    let (op, s, rn) = (h1 >> 5 & 15, h1 >> 4 & 1 != 0, h1 & 15);
                    let (rd, rm) = (h2 >> 8 & 15, h2 & 15);
                    let imm5 = (h2 >> 12 & 7) << 2 | (h2 >> 6 & 3);
                    let carry = self.shifted(rm, h2 >> 4 & 3, imm5, pcv, s)?;
                    return self.dp32(op, s, rn, rd, carry, pcv);
                }
                None
            }
            2 => {
                if h2 >> 15 == 1 {
                    return self.branch32(h1, h2, pc);
                }
                let rn = h1 & 15;
                let rd = h2 >> 8 & 15;
                let imm12 = (h1 >> 10 & 1) << 11 | (h2 >> 12 & 7) << 8 | (h2 & 0xff);
                if op2 & 0x20 == 0 {
                    let (op, s) = (h1 >> 5 & 15, h1 >> 4 & 1 != 0);
                    let (v, c) = expand_imm(imm12, false);
                    let carry = if imm12 >> 10 == 0 {
                        Carry::Same
                    } else {
                        Carry::Const(c)
                    };
                    self.a.mov_ri(RCX, v as u64);
                    return self.dp32(op, s, rn, rd, carry, pcv);
                }
                if rd == 15 {
                    return None;
                }
                match h1 >> 4 & 31 {
                    0 | 10 => {
                        if rn == 15 {
                            let base = pcv & !3;
                            let v = if h1 >> 4 & 31 == 0 {
                                base.wrapping_add(imm12)
                            } else {
                                base.wrapping_sub(imm12)
                            };
                            self.a.mov_ri(RAX, v as u64);
                        } else {
                            self.get(RAX, rn, pcv);
                            let d = if h1 >> 4 & 31 == 0 {
                                imm12 as i32
                            } else {
                                -(imm12 as i32)
                            };
                            self.a.alu_i(false, Alu::Add, Rm::R(RAX), d);
                        }
                        self.put(rd, RAX);
                    }
                    4 => {
                        self.a.mov_ri(RAX, (rn << 12 | imm12) as u64);
                        self.put(rd, RAX);
                    }
                    12 => {
                        self.get(RAX, rd, pcv);
                        self.a.alu_i(false, Alu::And, Rm::R(RAX), 0xffff);
                        self.a.alu_i(
                            false,
                            Alu::Or,
                            Rm::R(RAX),
                            ((rn << 12 | imm12) << 16) as i32,
                        );
                        self.put(rd, RAX);
                    }
                    k @ (20 | 28) => {
                        // SBFX, UBFX.
                        let lsb = (h2 >> 12 & 7) << 2 | (h2 >> 6 & 3);
                        let width = (h2 & 31) + 1;
                        if lsb + width > 32 {
                            return None;
                        }
                        self.get(RAX, rn, pcv);
                        self.a
                            .shift_i(false, Sh::Shl, RAX, (32 - lsb - width) as u8);
                        self.a.shift_i(
                            false,
                            if k == 20 { Sh::Sar } else { Sh::Shr },
                            RAX,
                            (32 - width) as u8,
                        );
                        self.put(rd, RAX);
                    }
                    _ => return None,
                }
                Some(Step::Next)
            }
            _ => {
                if op2 & 0x71 == 0 || op2 & 0x67 == 1 || op2 & 0x67 == 3 || op2 & 0x67 == 5 {
                    return self.mem32(h1, h2, pc, op2 & 1 != 0);
                }
                if op2 & 0x78 == 0x30 && h1 >> 4 & 7 == 0 && h2 >> 4 & 15 == 0 {
                    // MUL, MLA.
                    let (rn, ra, rd, rm) = (h1 & 15, h2 >> 12, h2 >> 8 & 15, h2 & 15);
                    if rd == 15 {
                        return None;
                    }
                    self.get(RAX, rn, pcv);
                    self.get(RCX, rm, pcv);
                    self.a.imul(false, RAX, Rm::R(RCX));
                    if ra != 15 {
                        self.get(RCX, ra, pcv);
                        self.a.alu(false, Alu::Add, RAX, Rm::R(RCX));
                    }
                    self.put(rd, RAX);
                    return Some(Step::Next);
                }
                if op2 & 0x78 == 0x38 && h2 >> 4 & 15 == 0 && matches!(h1 >> 4 & 7, 0 | 2 | 4 | 6) {
                    // SMULL, UMULL, SMLAL, UMLAL.
                    let o = h1 >> 4 & 7;
                    let (rn, lo, hi, rm) = (h1 & 15, h2 >> 12, h2 >> 8 & 15, h2 & 15);
                    if lo == 15 || hi == 15 || lo == hi {
                        return None;
                    }
                    self.long_mul(o & 2 == 0, o & 4 != 0, rn, rm, lo, hi, pcv);
                    return Some(Step::Next);
                }
                let _ = next;
                None
            }
        }
    }

    /// rdhi:rdlo = rn * rm (+ rdhi:rdlo), signed or unsigned.
    #[allow(clippy::too_many_arguments)]
    fn long_mul(&mut self, signed: bool, acc: bool, rn: u32, rm: u32, lo: u32, hi: u32, pcv: u32) {
        if signed {
            self.get(RAX, rn, pcv);
            self.a.load_sx(2, true, RAX, Rm::R(RAX));
            self.get(RCX, rm, pcv);
            self.a.load_sx(2, true, RCX, Rm::R(RCX));
        } else {
            self.get(RAX, rn, pcv);
            self.get(RCX, rm, pcv);
        }
        self.a.imul(true, RAX, Rm::R(RCX));
        if acc {
            self.get(RCX, lo, pcv);
            self.get(RDX, hi, pcv);
            self.a.shift_i(true, Sh::Shl, RDX, 32);
            self.a.alu(true, Alu::Or, RCX, Rm::R(RDX));
            self.a.alu(true, Alu::Add, RAX, Rm::R(RCX));
        }
        self.put(lo, RAX);
        self.a.shift_i(true, Sh::Shr, RAX, 32);
        self.put(hi, RAX);
    }

    /// Data processing with T32 opcode `op` on rn and ecx.
    fn dp32(&mut self, op: u32, s: bool, rn: u32, rd: u32, carry: Carry, pcv: u32) -> Option<Step> {
        let (a32op, dest) = match op {
            0 if rd == 15 && s => (8, None),
            0 => (0, Some(rd)),
            1 => (14, Some(rd)),
            2 if rn == 15 => (13, Some(rd)),
            2 => (12, Some(rd)),
            3 if rn == 15 => (15, Some(rd)),
            3 => (16, Some(rd)),
            4 if rd == 15 && s => (9, None),
            4 => (1, Some(rd)),
            8 if rd == 15 && s => (11, None),
            8 => (4, Some(rd)),
            10 => (5, Some(rd)),
            11 => (6, Some(rd)),
            13 if rd == 15 && s => (10, None),
            13 => (2, Some(rd)),
            14 => (3, Some(rd)),
            _ => return None,
        };
        if dest == Some(15) {
            return None;
        }
        if rn == 15 {
            self.a.alu(false, Alu::Xor, RAX, Rm::R(RAX));
        } else {
            self.get(RAX, rn, pcv);
        }
        self.dp(a32op, s, dest, carry).then_some(Step::Next)
    }

    fn branch32(&mut self, h1: u32, h2: u32, pc: u32) -> Option<Step> {
        let pcv = pc.wrapping_add(4);
        let next = pc.wrapping_add(4);
        let s = h1 >> 10 & 1;
        let (j1, j2) = (h2 >> 13 & 1, h2 >> 11 & 1);
        match h2 >> 12 & 5 {
            0 => {
                let op = h1 >> 4 & 0x7f;
                if op & 0x38 == 0x38 {
                    return None;
                }
                let cond = h1 >> 6 & 15;
                let imm = s << 20 | j2 << 19 | j1 << 18 | (h1 & 0x3f) << 12 | (h2 & 0x7ff) << 1;
                let to = pcv.wrapping_add(sx(imm, 21));
                let skip = self.skip_unless(cond);
                self.exit_to(to, true);
                self.a.bind(skip);
                self.exit_to(next, true);
                Some(Step::End)
            }
            1 | 4 | 5 => {
                let (i1, i2) = (!(j1 ^ s) & 1, !(j2 ^ s) & 1);
                let imm = sx(
                    s << 24 | i1 << 23 | i2 << 22 | (h1 & 0x3ff) << 12 | (h2 & 0x7ff) << 1,
                    25,
                );
                match h2 >> 12 & 5 {
                    1 => self.exit_to(pcv.wrapping_add(imm), true),
                    5 => {
                        self.a.mov_ri(RAX, (next | 1) as u64);
                        self.put(14, RAX);
                        self.exit_to(pcv.wrapping_add(imm), true);
                    }
                    _ => {
                        self.a.mov_ri(RAX, (next | 1) as u64);
                        self.put(14, RAX);
                        self.exit_to((pcv & !3).wrapping_add(imm & !3), false);
                    }
                }
                Some(Step::End)
            }
            _ => None,
        }
    }

    /// Loads and stores of one item.
    fn mem32(&mut self, h1: u32, h2: u32, pc: u32, load: bool) -> Option<Step> {
        let pcv = pc.wrapping_add(4);
        let rn = h1 & 15;
        let rt = h2 >> 12;
        let size = 1 << (h1 >> 5 & 3);
        if size > 4 || rt == 15 {
            return None;
        }
        let signed = load && h1 >> 8 & 1 != 0;
        if rn == 15 {
            if !load {
                return None;
            }
            let base = pcv & !3;
            let off = h2 & 0xfff;
            let a = if h1 >> 7 & 1 != 0 {
                base.wrapping_add(off)
            } else {
                base.wrapping_sub(off)
            };
            if a < LOW {
                return None;
            }
            self.a.mov_ri(RAX, a as u64);
            self.mem(true, size, signed, rt, pc, pcv);
            return Some(Step::Next);
        }
        self.get(RAX, rn, pcv);
        if h1 >> 7 & 1 != 0 {
            let off = h2 & 0xfff;
            if off != 0 {
                self.a.alu_i(false, Alu::Add, Rm::R(RAX), off as i32);
            }
        } else if h2 >> 11 & 1 != 0 {
            let (p, u, wb) = (h2 >> 10 & 1 != 0, h2 >> 9 & 1 != 0, h2 >> 8 & 1 != 0);
            let off = (h2 & 0xff) as i32;
            let d = if u { off } else { -off };
            if !p || wb {
                if rn == rt {
                    return None;
                }
                self.a.lea(RCX, Rm::M(RAX, d));
                self.put(rn, RCX);
                if p {
                    self.a.mov(false, RAX, Rm::R(RCX));
                }
            } else if d != 0 {
                self.a.alu_i(false, Alu::Add, Rm::R(RAX), d);
            }
        } else if h2 >> 6 & 63 == 0 {
            self.get(RCX, h2 & 15, pcv);
            let sh = h2 >> 4 & 3;
            if sh != 0 {
                self.a.shift_i(false, Sh::Shl, RCX, sh as u8);
            }
            self.a.alu(false, Alu::Add, RAX, Rm::R(RCX));
        } else {
            return None;
        }
        self.mem(load, size, signed, rt, pc, pcv);
        Some(Step::Next)
    }
}

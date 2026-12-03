//! Translation of one block of AArch64 code into x86-64.
//!
//! Generated code keeps guest state in [`Cpu`]: rbx points to it and every instruction loads
//! its operands and stores its results, so the state is exact at every helper call and exit.
//! r12 holds the bound of user addresses for pointer checks. Instructions without a
//! translation call the interpreter for that one instruction.

use super::x64::{cc, Alu, Asm, Label, Reg, Rm, Sh, R11, R12, R8, R9, RAX, RBX, RCX, RDX};
use crate::cpu::Cpu;
use std::mem::offset_of;

/// Longest block, in instructions.
pub const MAX: usize = 64;
/// Exit codes of generated code.
pub const EXIT_OK: u32 = 0;
pub const EXIT_FAULT: u32 = 1;
pub const EXIT_TRAP: u32 = 2;

fn x(n: u32) -> i32 {
    (offset_of!(Cpu, x) + 8 * n as usize) as i32
}
fn sp() -> i32 {
    offset_of!(Cpu, sp) as i32
}
pub fn pc_off() -> i32 {
    offset_of!(Cpu, pc) as i32
}
fn flag(i: i32) -> Rm {
    Rm::M(RBX, offset_of!(Cpu, nzcv) as i32 + i)
}
const N: i32 = 0;
const Z: i32 = 1;
const C: i32 = 2;
const V: i32 = 3;
fn tp() -> i32 {
    offset_of!(Cpu, tp) as i32
}
pub fn fault_off() -> i32 {
    offset_of!(Cpu, jit) as i32
}
pub fn link_off() -> i32 {
    offset_of!(Cpu, jit) as i32 + 8
}

#[inline(always)]
fn bits(w: u32, lo: u32, n: u32) -> u32 {
    w >> lo & ((1 << n) - 1)
}
fn sx(v: u64, n: u32) -> u64 {
    let s = 64 - n;
    ((v << s) as i64 >> s) as u64
}

/// How a block ends.
enum End {
    /// At a known address; such exits are chained to the next block.
    To(u64),
    /// At the address already stored in Cpu::pc.
    Dynamic,
    /// The exits were emitted with the last instruction.
    Done,
}

/// A translated block before it is placed.
pub struct Block {
    pub asm: Asm,
    /// Positions of 64-bit immediates that hold a position in the block; placement adds the
    /// block's address to them.
    pub imms: Vec<usize>,
    /// Instructions in the block.
    pub len: usize,
    /// Of those, translated directly rather than through the interpreter.
    pub native: usize,
}

struct T {
    a: Asm,
    epilogue: Label,
    faults: Vec<(Label, Reg, u64)>,
    exits: Vec<(Label, u64, usize)>,
    trap: Label,
    helper: u64,
    native: usize,
}

/// Bytes the dispatcher's entry pushes and reserves; the block's epilogue undoes them.
pub fn epilogue(a: &mut Asm) {
    a.alu_i(true, Alu::Add, Rm::R(super::x64::RSP), 40);
    a.pop(R12);
    a.pop(RBX);
    a.ret();
}
/// The entry: `extern "C" fn(cpu, code) -> u32`, with rbx and r12 set up for the code.
pub fn entry(a: &mut Asm) {
    a.push(RBX);
    a.push(R12);
    a.alu_i(true, Alu::Sub, Rm::R(super::x64::RSP), 40);
    a.mov(true, RBX, Rm::R(RCX));
    a.mov_ri(R12, (1 << 47) - 0x1_0000);
    a.jmp_r(RDX);
}

/// Translates the block at `pc`, of at most `max` instructions. `helper` is the address of the
/// interpreter call. None if the first instruction cannot be in a block: the interpreter
/// runs it.
pub fn block(pc: u64, max: usize, helper: u64, read: impl Fn(u64) -> u32) -> Option<Block> {
    let mut a = Asm::default();
    let epilogue = a.label();
    let trap = a.label();
    let mut t = T {
        a,
        epilogue,
        faults: vec![],
        exits: vec![],
        trap,
        helper,
        native: 0,
    };
    let mut at = pc;
    let mut n = 0;
    let end = loop {
        match t.one(read(at), at) {
            Some(Step::Next) => {}
            Some(Step::End(e)) => {
                n += 1;
                break e;
            }
            None if n == 0 => return None,
            None => break End::To(at),
        }
        n += 1;
        at += 4;
        // Stop at page ends: the next page may not be mapped.
        if n >= max || at & 0xfff == 0 {
            break End::To(at);
        }
    };
    match end {
        End::To(to) => t.exit_to(to),
        End::Dynamic => t.leave(EXIT_OK),
        End::Done => {}
    }
    for (l, r, at) in std::mem::take(&mut t.faults) {
        t.a.bind(l);
        t.a.store(3, Rm::M(RBX, fault_off()), r);
        t.set_pc(at);
        t.leave(EXIT_FAULT);
    }
    let mut imms = vec![];
    for (l, to, disp) in std::mem::take(&mut t.exits) {
        t.a.bind(l);
        t.set_pc(to);
        // The link names the jump to patch once the target is translated.
        imms.push(t.a.mov_ri64(RAX, disp as u64));
        t.a.store(3, Rm::M(RBX, link_off()), RAX);
        t.leave(EXIT_OK);
    }
    t.a.bind(t.trap);
    t.a.mov_ri(RAX, EXIT_TRAP as u64);
    t.a.bind(t.epilogue);
    self::epilogue(&mut t.a);
    t.a.finish();
    Some(Block {
        asm: t.a,
        imms,
        len: n,
        native: t.native,
    })
}

enum Step {
    Next,
    End(End),
}

impl T {
    // Guest registers.
    fn get(&mut self, r: Reg, n: u32) {
        if n == 31 {
            self.a.alu(false, Alu::Xor, r, Rm::R(r));
        } else {
            self.a.mov(true, r, Rm::M(RBX, x(n)));
        }
    }
    fn get_sp(&mut self, r: Reg, n: u32) {
        let o = if n == 31 { sp() } else { x(n) };
        self.a.mov(true, r, Rm::M(RBX, o));
    }
    fn put(&mut self, n: u32, r: Reg) {
        if n != 31 {
            self.a.store(3, Rm::M(RBX, x(n)), r);
        }
    }
    fn put_sp(&mut self, n: u32, r: Reg) {
        let o = if n == 31 { sp() } else { x(n) };
        self.a.store(3, Rm::M(RBX, o), r);
    }
    fn set_pc(&mut self, v: u64) {
        self.a.mov_ri(RAX, v);
        self.a.store(3, Rm::M(RBX, pc_off()), RAX);
    }
    fn leave(&mut self, code: u32) {
        self.a.mov_ri(RAX, code as u64);
        self.a.jmp(self.epilogue);
    }
    /// Jumps to the block at `to`: a patchable jump that first goes to an exit.
    fn exit_to(&mut self, to: u64) {
        let l = self.a.label();
        let disp = self.a.jmp_patchable(l);
        self.exits.push((l, to, disp));
    }
    /// Truncates rax to 32 bits unless `sf`.
    fn trunc(&mut self, sf: bool, r: Reg) {
        if !sf {
            self.a.mov(false, r, Rm::R(r));
        }
    }
    /// Loads a constant into `r` and applies `op` with it.
    fn alu_c(&mut self, sf: bool, op: Alu, r: Reg, v: u64) {
        let v = if sf { v } else { v as u32 as u64 };
        if !sf || (v as i64 >= i32::MIN as i64 && v as i64 <= i32::MAX as i64) {
            self.a.alu_i(sf, op, Rm::R(r), v as u32 as i32);
        } else {
            self.a.mov_ri(R8, v);
            self.a.alu(sf, op, r, Rm::R(R8));
        }
    }

    // Flags from the last x86 operation.
    fn flags_add(&mut self) {
        self.a.setcc(cc::S, flag(N));
        self.a.setcc(cc::Z, flag(Z));
        self.a.setcc(cc::C, flag(C));
        self.a.setcc(cc::O, flag(V));
    }
    fn flags_sub(&mut self) {
        self.a.setcc(cc::S, flag(N));
        self.a.setcc(cc::Z, flag(Z));
        self.a.setcc(cc::NC, flag(C));
        self.a.setcc(cc::O, flag(V));
    }
    fn flags_logic(&mut self) {
        self.a.setcc(cc::S, flag(N));
        self.a.setcc(cc::Z, flag(Z));
        self.a.store_b(flag(C), 0);
        self.a.store_b(flag(V), 0);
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

    /// Runs one instruction in the interpreter.
    fn interp(&mut self, pc: u64) {
        self.a.mov(true, RCX, Rm::R(RBX));
        self.a.mov_ri(RDX, pc);
        self.a.mov_ri(RAX, self.helper);
        self.a.call_r(RAX);
        self.a.test(false, RAX, RAX);
        let t = self.trap;
        self.a.jcc(cc::NZ, t);
    }
    /// Jumps to a fault exit unless the address in `r` is a user address.
    fn check(&mut self, r: Reg, pc: u64) {
        self.a.lea(R11, Rm::M(r, -0x1_0000));
        self.a.alu(true, Alu::Cmp, R11, Rm::R(R12));
        let l = self.a.label();
        self.a.jcc(cc::NC, l);
        self.faults.push((l, r, pc));
    }

    /// Translates `w` at `pc`. None: it cannot be in a block.
    fn one(&mut self, w: u32, pc: u64) -> Option<Step> {
        let done = match w >> 25 & 15 {
            8 | 9 => self.dp_imm(w, pc),
            5 | 13 => self.dp_reg(w),
            4 | 6 | 12 | 14 => self.mem(w, pc),
            10 | 11 => return self.branch(w, pc),
            _ => false,
        };
        if done {
            self.native += 1;
        } else {
            // Undefined instructions end the block; the interpreter reports them.
            if w >> 25 & 15 < 4 {
                return None;
            }
            self.interp(pc);
        }
        Some(Step::Next)
    }

    fn dp_imm(&mut self, w: u32, pc: u64) -> bool {
        let (rd, rn, sf) = (w & 31, bits(w, 5, 5), w >> 31 != 0);
        match bits(w, 23, 3) {
            0 | 1 => {
                let imm = sx((bits(w, 5, 19) << 2 | bits(w, 29, 2)) as u64, 21);
                let v = if sf {
                    (pc & !0xfff).wrapping_add(imm << 12)
                } else {
                    pc.wrapping_add(imm)
                };
                if rd != 31 {
                    self.a.mov_ri(RAX, v);
                    self.put(rd, RAX);
                }
            }
            2 => {
                let imm = (bits(w, 10, 12) as i32) << if w >> 22 & 1 != 0 { 12 } else { 0 };
                let (sub, flags) = (w >> 30 & 1 != 0, w >> 29 & 1 != 0);
                self.get_sp(RAX, rn);
                self.a
                    .alu_i(sf, if sub { Alu::Sub } else { Alu::Add }, Rm::R(RAX), imm);
                if flags {
                    if sub {
                        self.flags_sub()
                    } else {
                        self.flags_add()
                    }
                    self.put(rd, RAX);
                } else {
                    self.put_sp(rd, RAX);
                }
            }
            4 => {
                let Some(m) =
                    crate::cpu::bitmask(bits(w, 22, 1), bits(w, 10, 6), bits(w, 16, 6), sf)
                else {
                    return false;
                };
                let opc = bits(w, 29, 2);
                self.get(RAX, rn);
                let op = match opc {
                    1 => Alu::Or,
                    2 => Alu::Xor,
                    _ => Alu::And,
                };
                self.alu_c(sf, op, RAX, m);
                if opc == 3 {
                    self.flags_logic();
                    self.put(rd, RAX);
                } else {
                    self.trunc(sf, RAX);
                    self.put_sp(rd, RAX);
                }
            }
            5 => {
                let sh = bits(w, 21, 2) * 16;
                let imm = (bits(w, 5, 16) as u64) << sh;
                match bits(w, 29, 2) {
                    0 | 2 => {
                        let v = if bits(w, 29, 2) == 0 { !imm } else { imm };
                        let v = if sf { v } else { v as u32 as u64 };
                        if rd != 31 {
                            self.a.mov_ri(RAX, v);
                            self.put(rd, RAX);
                        }
                    }
                    3 => {
                        if !sf && sh >= 32 {
                            return false;
                        }
                        self.get(RAX, rd);
                        self.alu_c(true, Alu::And, RAX, !(0xffff << sh));
                        self.alu_c(true, Alu::Or, RAX, imm);
                        self.trunc(sf, RAX);
                        self.put(rd, RAX);
                    }
                    _ => return false,
                }
            }
            6 => {
                let (r, s) = (bits(w, 16, 6), bits(w, 10, 6));
                let size = if sf { 64 } else { 32 };
                if !sf && (r >= 32 || s >= 32) {
                    return false;
                }
                let opc = bits(w, 29, 2);
                let (from, to, len) = if s >= r {
                    (r, 0, s - r + 1)
                } else {
                    (0, size - r, s + 1)
                };
                let mask: u64 = if len >= 64 { u64::MAX } else { (1 << len) - 1 };
                self.get(RAX, rn);
                self.trunc(sf, RAX);
                if opc == 0 {
                    let up = 64 - from - len;
                    if up > 0 {
                        self.a.shift_i(true, Sh::Shl, RAX, up as u8);
                    }
                    if len < 64 {
                        self.a.shift_i(true, Sh::Sar, RAX, (64 - len) as u8);
                    }
                } else {
                    if from > 0 {
                        self.a.shift_i(true, Sh::Shr, RAX, from as u8);
                    }
                    if len < 64 {
                        self.alu_c(true, Alu::And, RAX, mask);
                    }
                }
                if to > 0 {
                    self.a.shift_i(true, Sh::Shl, RAX, to as u8);
                }
                if opc == 1 {
                    self.get(RCX, rd);
                    self.alu_c(true, Alu::And, RCX, !(mask << to));
                    self.a.alu(true, Alu::Or, RAX, Rm::R(RCX));
                }
                self.trunc(sf, RAX);
                self.put(rd, RAX);
            }
            7 => {
                let s = bits(w, 10, 6);
                if !sf && s >= 32 {
                    return false;
                }
                self.get(RAX, bits(w, 16, 5));
                if s != 0 {
                    self.get(RCX, rn);
                    self.a.shrd(sf, RAX, RCX, s as u8);
                }
                self.trunc(sf, RAX);
                self.put(rd, RAX);
            }
            _ => return false,
        }
        true
    }

    /// rcx = Xm shifted as the shifted-register forms do.
    fn shifted(&mut self, m: u32, kind: u32, amt: u32, sf: bool) -> bool {
        if !sf && amt >= 32 {
            return false;
        }
        self.get(RCX, m);
        if amt > 0 {
            let op = match kind {
                0 => Sh::Shl,
                1 => Sh::Shr,
                2 => Sh::Sar,
                _ => Sh::Ror,
            };
            self.a.shift_i(sf, op, RCX, amt as u8);
        }
        true
    }

    fn dp_reg(&mut self, w: u32) -> bool {
        let (d, n, m, sf) = (w & 31, bits(w, 5, 5), bits(w, 16, 5), w >> 31 != 0);
        if w & 0x1f00_0000 == 0x0a00_0000 {
            if !self.shifted(m, bits(w, 22, 2), bits(w, 10, 6), sf) {
                return false;
            }
            if w >> 21 & 1 != 0 {
                self.a.not(true, RCX);
            }
            self.get(RAX, n);
            let opc = bits(w, 29, 2);
            let op = match opc {
                1 => Alu::Or,
                2 => Alu::Xor,
                _ => Alu::And,
            };
            self.a.alu(sf, op, RAX, Rm::R(RCX));
            if opc == 3 {
                self.flags_logic();
            }
            self.put(d, RAX);
        } else if w & 0x1f20_0000 == 0x0b00_0000 {
            if bits(w, 22, 2) == 3 || !self.shifted(m, bits(w, 22, 2), bits(w, 10, 6), sf) {
                return false;
            }
            self.get(RAX, n);
            self.addsub(w, sf);
            self.put(d, RAX);
        } else if w & 0x1f20_0000 == 0x0b20_0000 {
            let (opt, amt) = (bits(w, 13, 3), bits(w, 10, 3));
            if amt > 4 {
                return false;
            }
            if m == 31 {
                self.a.alu(false, Alu::Xor, RCX, Rm::R(RCX));
            } else {
                let at = Rm::M(RBX, x(m));
                match opt {
                    0 => self.a.load(0, RCX, at),
                    1 => self.a.load(1, RCX, at),
                    2 => self.a.load(2, RCX, at),
                    4 => self.a.load_sx(0, true, RCX, at),
                    5 => self.a.load_sx(1, true, RCX, at),
                    6 => self.a.load_sx(2, true, RCX, at),
                    _ => self.a.load(3, RCX, at),
                }
            }
            if amt > 0 {
                self.a.shift_i(true, Sh::Shl, RCX, amt as u8);
            }
            self.get_sp(RAX, n);
            let flags = self.addsub(w, sf);
            if flags {
                self.put(d, RAX);
            } else {
                self.put_sp(d, RAX);
            }
        } else if w & 0x1fe0_fc00 == 0x1a00_0000 {
            // ADC, SBC: a + (b or !b) + C.
            self.get(RAX, n);
            self.get(RCX, m);
            if w >> 30 & 1 != 0 {
                self.a.not(true, RCX);
            }
            self.a.load(0, RDX, flag(C));
            self.a.bt_i(false, RDX, 0);
            self.a.alu(sf, Alu::Adc, RAX, Rm::R(RCX));
            if w >> 29 & 1 != 0 {
                self.flags_add();
            }
            self.put(d, RAX);
        } else if w & 0x1fe0_0000 == 0x1a40_0000 {
            // CCMP, CCMN.
            let (yes, done) = (self.a.label(), self.a.label());
            self.cond(bits(w, 12, 4));
            self.a.test_b(RAX, RAX);
            self.a.jcc(cc::NZ, yes);
            for (i, b) in [3, 2, 1, 0].into_iter().enumerate() {
                self.a.store_b(flag(i as i32), (w >> b & 1) as u8);
            }
            self.a.jmp(done);
            self.a.bind(yes);
            if w >> 11 & 1 != 0 {
                self.a.mov_ri(RCX, m as u64);
            } else {
                self.get(RCX, m);
            }
            self.get(RAX, n);
            if w >> 30 & 1 != 0 {
                self.a.alu(sf, Alu::Sub, RAX, Rm::R(RCX));
                self.flags_sub();
            } else {
                self.a.alu(sf, Alu::Add, RAX, Rm::R(RCX));
                self.flags_add();
            }
            self.a.bind(done);
        } else if w & 0x1fe0_0000 == 0x1a80_0000 {
            // CSEL, CSINC, CSINV, CSNEG.
            self.cond(bits(w, 12, 4));
            self.a.mov(false, R9, Rm::R(RAX));
            self.get(RCX, n);
            self.get(RDX, m);
            match (w >> 30 & 1, w >> 10 & 1) {
                (0, 0) => {}
                (0, _) => self.a.alu_i(true, Alu::Add, Rm::R(RDX), 1),
                (_, 0) => self.a.not(true, RDX),
                _ => self.a.neg(true, RDX),
            }
            self.a.test_b(R9, R9);
            self.a.cmov(sf, cc::Z, RCX, RDX);
            self.trunc(sf, RCX);
            self.put(d, RCX);
        } else if w & 0x5fe0_0000 == 0x1ac0_0000 {
            let op = bits(w, 10, 6);
            if !(8..=11).contains(&op) {
                return false;
            }
            self.get(RAX, n);
            self.get(RCX, m);
            let s = [Sh::Shl, Sh::Shr, Sh::Sar, Sh::Ror][(op - 8) as usize];
            self.a.shift_cl(sf, s, RAX);
            self.put(d, RAX);
        } else if w & 0x5fe0_0000 == 0x5ac0_0000 {
            if m != 0 {
                return true; // pointer authentication: no effect
            }
            match (bits(w, 10, 6), sf) {
                (3, true) | (2, false) => {
                    self.get(RAX, n);
                    self.a.bswap(sf, RAX);
                    self.put(d, RAX);
                }
                (4, _) => {
                    self.get(RAX, n);
                    let nz = self.a.label();
                    self.a.bsr(sf, RCX, RAX);
                    self.a.jcc(cc::NZ, nz);
                    self.a.mov_ri(RCX, u32::MAX as u64);
                    self.a.bind(nz);
                    self.a.mov_ri(RAX, if sf { 63 } else { 31 });
                    self.a.alu(false, Alu::Sub, RAX, Rm::R(RCX));
                    self.trunc(sf, RAX);
                    if sf {
                        // -1 as a 32-bit value became 0xffffffff; 63 - that wraps in 32 bits.
                        self.a.mov(false, RAX, Rm::R(RAX));
                    }
                    self.put(d, RAX);
                }
                _ => return false,
            }
        } else if w & 0x1f00_0000 == 0x1b00_0000 {
            let a = bits(w, 10, 5);
            let sub = w >> 15 & 1 != 0;
            match bits(w, 21, 3) {
                0 => {
                    self.get(RAX, n);
                    self.get(RCX, m);
                    self.a.imul(sf, RAX, Rm::R(RCX));
                    self.acc(sf, a, sub);
                }
                1 | 5 => {
                    let signed = bits(w, 21, 3) == 1;
                    for (r, k) in [(RAX, n), (RCX, m)] {
                        if k == 31 {
                            self.a.alu(false, Alu::Xor, r, Rm::R(r));
                        } else if signed {
                            self.a.load_sx(2, true, r, Rm::M(RBX, x(k)));
                        } else {
                            self.a.load(2, r, Rm::M(RBX, x(k)));
                        }
                    }
                    self.a.imul(true, RAX, Rm::R(RCX));
                    self.acc(true, a, sub);
                }
                2 | 6 => {
                    self.get(RAX, n);
                    self.get(RCX, m);
                    self.a.mul_wide(bits(w, 21, 3) == 2, RCX);
                    self.a.mov(true, RAX, Rm::R(RDX));
                }
                _ => return false,
            }
            self.trunc(sf, RAX);
            self.put(d, RAX);
        } else {
            return false;
        }
        true
    }
    /// rax = Xa ± rax.
    fn acc(&mut self, sf: bool, a: u32, sub: bool) {
        self.get(RDX, a);
        if sub {
            self.a.alu(sf, Alu::Sub, RDX, Rm::R(RAX));
            self.a.mov(true, RAX, Rm::R(RDX));
        } else {
            self.a.alu(sf, Alu::Add, RAX, Rm::R(RDX));
        }
    }
    /// rax = rax ± rcx with flags if the S bit is set; returns that bit.
    fn addsub(&mut self, w: u32, sf: bool) -> bool {
        let (sub, flags) = (w >> 30 & 1 != 0, w >> 29 & 1 != 0);
        self.a
            .alu(sf, if sub { Alu::Sub } else { Alu::Add }, RAX, Rm::R(RCX));
        if flags {
            if sub {
                self.flags_sub()
            } else {
                self.flags_add()
            }
        }
        flags
    }

    /// Load (opc 1 zero-extends, 2 sign-extends to 64, 3 to 32) or store (opc 0) at [rax].
    fn ldst(&mut self, sz: u32, opc: u32, t: u32, pc: u64) {
        self.check(RAX, pc);
        let at = Rm::M(RAX, 0);
        match opc {
            0 => {
                self.get(RCX, t);
                self.a.store(sz, at, RCX);
            }
            1 => {
                self.a.load(sz, RCX, at);
                self.put(t, RCX);
            }
            _ => {
                self.a.load_sx(sz, opc == 2, RCX, at);
                self.put(t, RCX);
            }
        }
    }

    fn mem(&mut self, w: u32, pc: u64) -> bool {
        let (t, n, sz, v) = (w & 31, bits(w, 5, 5), w >> 30, w >> 26 & 1 != 0);
        if v {
            return false;
        }
        if w & 0x3b00_0000 == 0x3900_0000 || w & 0x3b00_0000 == 0x3800_0000 {
            let opc = bits(w, 22, 2);
            // A configured watch needs every store to go through the interpreter, which reports it.
            if opc == 0 && crate::cpu::watching() {
                return false;
            }
            let prefetch = opc >= 2 && sz == 3;
            // rax: address; rdx: the base to write back.
            let mut back = false;
            self.get_sp(RAX, n);
            if w >> 24 & 1 != 0 {
                let off = (bits(w, 10, 12) as i32) << sz;
                if off != 0 {
                    self.a.alu_i(true, Alu::Add, Rm::R(RAX), off);
                }
            } else if w >> 21 & 1 == 0 {
                let off = sx(bits(w, 12, 9) as u64, 9) as i64 as i32;
                match bits(w, 10, 2) {
                    0 | 2 => self.a.alu_i(true, Alu::Add, Rm::R(RAX), off),
                    1 => {
                        self.a.lea(RDX, Rm::M(RAX, off));
                        back = true;
                    }
                    _ => {
                        self.a.alu_i(true, Alu::Add, Rm::R(RAX), off);
                        self.a.mov(true, RDX, Rm::R(RAX));
                        back = true;
                    }
                }
            } else if bits(w, 10, 2) == 2 {
                let (m, opt) = (bits(w, 16, 5), bits(w, 13, 3));
                let s = if w >> 12 & 1 != 0 { sz } else { 0 };
                if m == 31 {
                    self.a.alu(false, Alu::Xor, RCX, Rm::R(RCX));
                } else {
                    let at = Rm::M(RBX, x(m));
                    match opt {
                        2 => self.a.load(2, RCX, at),
                        6 => self.a.load_sx(2, true, RCX, at),
                        3 | 7 => self.a.load(3, RCX, at),
                        _ => return self.undo(),
                    }
                }
                if s > 0 {
                    self.a.shift_i(true, Sh::Shl, RCX, s as u8);
                }
                self.a.alu(true, Alu::Add, RAX, Rm::R(RCX));
            } else {
                return self.undo();
            }
            if !prefetch {
                if back {
                    // The address register must survive the access: keep the base in r9.
                    self.a.mov(true, R9, Rm::R(RDX));
                }
                self.ldst(sz, opc, t, pc);
            } else if back {
                self.a.mov(true, R9, Rm::R(RDX));
            }
            if back {
                self.put_sp(n, R9);
            }
        } else if w & 0x3a00_0000 == 0x2800_0000 {
            let (t2, load) = (bits(w, 10, 5), w >> 22 & 1 != 0);
            let scale = 2 + (sz >> 1);
            if scale > 3 || (sz == 1 && !load) {
                return false;
            }
            // A configured watch needs every store (STP) to run in the interpreter.
            if !load && crate::cpu::watching() {
                return false;
            }
            let off = (sx(bits(w, 15, 7) as u64, 7) << scale) as i64 as i32;
            let mode = bits(w, 23, 2);
            self.get_sp(RAX, n);
            self.a.lea(R9, Rm::M(RAX, off));
            if mode != 1 {
                self.a.mov(true, RAX, Rm::R(R9));
            }
            self.check(RAX, pc);
            self.a.lea(RDX, Rm::M(RAX, 1 << scale));
            if load {
                if sz == 1 {
                    self.a.load_sx(2, true, RCX, Rm::M(RAX, 0));
                } else {
                    self.a.load(scale, RCX, Rm::M(RAX, 0));
                }
                self.check(RDX, pc);
                if sz == 1 {
                    self.a.load_sx(2, true, R8, Rm::M(RDX, 0));
                } else {
                    self.a.load(scale, R8, Rm::M(RDX, 0));
                }
                self.put(t, RCX);
                self.put(t2, R8);
            } else {
                self.get(RCX, t);
                self.a.store(scale, Rm::M(RAX, 0), RCX);
                self.check(RDX, pc);
                self.get(RCX, t2);
                self.a.store(scale, Rm::M(RDX, 0), RCX);
            }
            if mode & 1 != 0 {
                self.put_sp(n, R9);
            }
        } else if w & 0x3b00_0000 == 0x1800_0000 {
            let a = pc.wrapping_add(sx((bits(w, 5, 19) as u64) << 2, 21));
            let (s, opc) = match sz {
                0 => (2, 1),
                1 => (3, 1),
                2 => (2, 2),
                _ => return true, // prefetch
            };
            self.a.mov_ri(RAX, a);
            self.ldst(s, opc, t, pc);
        } else {
            return false;
        }
        true
    }
    /// Abandons a partly emitted instruction whose operands were already loaded; harmless,
    /// since nothing was stored. The interpreter then runs it.
    fn undo(&mut self) -> bool {
        false
    }

    fn branch(&mut self, w: u32, pc: u64) -> Option<Step> {
        let rt = w & 31;
        let rel = |imm: u32, n: u32| pc.wrapping_add(sx((imm as u64) << 2, n + 2));
        let two = |s: &mut Self, c: u8, to: u64| {
            let l = s.a.label();
            s.a.jcc(c, l);
            s.exit_to(pc + 4);
            s.a.bind(l);
            s.exit_to(to);
        };
        if w & 0x7c00_0000 == 0x1400_0000 {
            if w >> 31 != 0 {
                self.a.mov_ri(RAX, pc + 4);
                self.put(30, RAX);
            }
            self.native += 1;
            return Some(Step::End(End::To(rel(bits(w, 0, 26), 26))));
        } else if w & 0x7e00_0000 == 0x3400_0000 {
            let sf = w >> 31 != 0;
            self.get(RAX, rt);
            self.a.test(sf, RAX, RAX);
            two(
                self,
                if w >> 24 & 1 != 0 { cc::NZ } else { cc::Z },
                rel(bits(w, 5, 19), 19),
            );
        } else if w & 0x7e00_0000 == 0x3600_0000 {
            let b = bits(w, 31, 1) << 5 | bits(w, 19, 5);
            self.get(RAX, rt);
            self.a.bt_i(true, RAX, b as u8);
            two(
                self,
                if w >> 24 & 1 != 0 { cc::C } else { cc::NC },
                rel(bits(w, 5, 14), 14),
            );
        } else if w & 0xff00_0000 == 0x5400_0000 {
            self.cond(w & 15);
            self.a.test_b(RAX, RAX);
            two(self, cc::NZ, rel(bits(w, 5, 19), 19));
        } else if w & 0xfe00_0000 == 0xd600_0000 {
            let op = bits(w, 21, 4) & 7;
            match op {
                0 | 1 => {
                    self.get(RAX, bits(w, 5, 5));
                    if op == 1 {
                        self.a.mov_ri(RCX, pc + 4);
                        self.put(30, RCX);
                    }
                }
                2 if w & 0x800 != 0 => self.get(RAX, 30),
                2 => self.get(RAX, bits(w, 5, 5)),
                _ => return None,
            }
            self.a.store(3, Rm::M(RBX, pc_off()), RAX);
            self.native += 1;
            return Some(Step::End(End::Dynamic));
        } else if w & 0xffc0_0000 == 0xd500_0000 {
            let rt = w & 31;
            match w & 0xffff_ffe0 {
                0xd53b_d040 => {
                    if rt != 31 {
                        self.a.mov(true, RAX, Rm::M(RBX, tp()));
                        self.put(rt, RAX);
                    }
                }
                0xd51b_d040 => {
                    self.get(RAX, rt);
                    self.a.store(3, Rm::M(RBX, tp()), RAX);
                }
                // Instruction cache maintenance may mean new code: leave it to the dispatcher.
                0xd50b_7520 => return None,
                _ if w & 0xffff_f01f == 0xd503_201f => {} // hints
                _ if w & 0xffff_f0ff == 0xd503_30bf => self.a.mfence(), // DMB
                _ => {
                    self.interp(pc);
                    return Some(Step::Next);
                }
            }
            self.native += 1;
            return Some(Step::Next);
        } else {
            // SVC, BRK and the rest: the interpreter runs them between blocks.
            return None;
        }
        self.native += 1;
        Some(Step::End(End::Done))
    }
}

//! A small x86-64 assembler: the instructions the translator needs, in the forms it uses.
//! Operands are registers and `[base + disp32]`. Spec: Intel SDM volume 2.

/// A general register, numbered as in the encoding.
pub type Reg = u8;
pub const RAX: Reg = 0;
pub const RCX: Reg = 1;
pub const RDX: Reg = 2;
pub const RBX: Reg = 3;
pub const RSP: Reg = 4;
pub const R8: Reg = 8;
pub const R9: Reg = 9;
pub const R11: Reg = 11;
pub const R12: Reg = 12;

/// Condition codes.
pub mod cc {
    pub const O: u8 = 0;
    pub const C: u8 = 2;
    pub const NC: u8 = 3;
    pub const Z: u8 = 4;
    pub const NZ: u8 = 5;
    pub const S: u8 = 8;
}

/// A register or memory operand.
#[derive(Clone, Copy)]
pub enum Rm {
    R(Reg),
    M(Reg, i32),
}

/// Arithmetic group: the `/digit` of opcodes 0x81 and 0x83, and the base of the r/m, r forms.
#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Alu {
    Add = 0,
    Or = 1,
    Adc = 2,
    Sbb = 3,
    And = 4,
    Sub = 5,
    Xor = 6,
    Cmp = 7,
}

/// Shift group: the `/digit` of 0xc1 and 0xd3.
#[derive(Clone, Copy)]
pub enum Sh {
    Ror = 1,
    Shl = 4,
    Shr = 5,
    Sar = 7,
}

/// A position to jump to, bound once.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Label(usize);

#[derive(Default)]
pub struct Asm {
    pub b: Vec<u8>,
    labels: Vec<Option<usize>>,
    /// (position of a rel32, label)
    fix: Vec<(usize, Label)>,
}

impl Asm {
    pub fn pos(&self) -> usize {
        self.b.len()
    }
    pub fn label(&mut self) -> Label {
        self.labels.push(None);
        Label(self.labels.len() - 1)
    }
    pub fn bind(&mut self, l: Label) {
        self.labels[l.0] = Some(self.b.len());
    }
    /// Resolves jumps to labels. All labels used must be bound.
    pub fn finish(&mut self) {
        for &(at, l) in &self.fix {
            let to = self.labels[l.0].expect("unbound label");
            let rel = to as i64 - (at as i64 + 4);
            self.b[at..at + 4].copy_from_slice(&(rel as i32).to_le_bytes());
        }
        self.fix.clear();
    }
    fn byte(&mut self, v: u8) {
        self.b.push(v);
    }
    fn d32(&mut self, v: u32) {
        self.b.extend_from_slice(&v.to_le_bytes());
    }

    /// Emits prefix, REX, opcode and ModRM for `reg` and `rm`. `byte` asks for 8-bit registers.
    fn op(&mut self, pre: Option<u8>, w: bool, opc: &[u8], reg: u8, rm: Rm, byte: bool) {
        if let Some(p) = pre {
            self.byte(p);
        }
        let (b, x) = match rm {
            Rm::R(r) | Rm::M(r, _) => (r, 0u8),
        };
        let byte_rex =
            byte && (matches!(rm, Rm::R(r) if (4..8).contains(&r)) || (4..8).contains(&reg));
        let rex = 0x40 | (w as u8) << 3 | (reg >> 3 & 1) << 2 | x << 1 | (b >> 3 & 1);
        if rex != 0x40 || byte_rex {
            self.byte(rex);
        }
        self.b.extend_from_slice(opc);
        match rm {
            Rm::R(r) => self.byte(0xc0 | (reg & 7) << 3 | (r & 7)),
            Rm::M(r, d) => {
                self.byte(0x80 | (reg & 7) << 3 | (r & 7));
                if r & 7 == 4 {
                    self.byte(0x24);
                }
                self.d32(d as u32);
            }
        }
    }

    // Moves.
    /// mov r, imm: the shortest form for the value.
    pub fn mov_ri(&mut self, r: Reg, v: u64) {
        if v <= u32::MAX as u64 {
            if r >= 8 {
                self.byte(0x41);
            }
            self.byte(0xb8 + (r & 7));
            self.d32(v as u32);
        } else if v as i64 >= i32::MIN as i64 && (v as i64) < 0 {
            self.op(None, true, &[0xc7], 0, Rm::R(r), false);
            self.d32(v as u32);
        } else {
            self.byte(0x48 | (r >> 3 & 1));
            self.byte(0xb8 + (r & 7));
            self.b.extend_from_slice(&v.to_le_bytes());
        }
    }
    /// mov r, imm64 always in the 10-byte form; returns the position of the immediate.
    pub fn mov_ri64(&mut self, r: Reg, v: u64) -> usize {
        self.byte(0x48 | (r >> 3 & 1));
        self.byte(0xb8 + (r & 7));
        let at = self.pos();
        self.b.extend_from_slice(&v.to_le_bytes());
        at
    }
    /// mov dst, src with 64 or 32 bits; 32 bits clear the upper half.
    pub fn mov(&mut self, w: bool, dst: Reg, src: Rm) {
        self.op(None, w, &[0x8b], dst, src, false);
    }
    /// mov [m], r of 1, 2, 4 or 8 bytes (`sz` as a power of two).
    pub fn store(&mut self, sz: u32, m: Rm, r: Reg) {
        match sz {
            0 => self.op(None, false, &[0x88], r, m, true),
            1 => self.op(Some(0x66), false, &[0x89], r, m, false),
            2 => self.op(None, false, &[0x89], r, m, false),
            _ => self.op(None, true, &[0x89], r, m, false),
        }
    }
    /// Zero-extending load of 1, 2, 4 or 8 bytes.
    pub fn load(&mut self, sz: u32, r: Reg, m: Rm) {
        match sz {
            0 => self.op(None, false, &[0x0f, 0xb6], r, m, false),
            1 => self.op(None, false, &[0x0f, 0xb7], r, m, false),
            2 => self.op(None, false, &[0x8b], r, m, false),
            _ => self.op(None, true, &[0x8b], r, m, false),
        }
    }
    /// Sign-extending load of 1, 2 or 4 bytes into 64 (or with `w` false, 32) bits.
    pub fn load_sx(&mut self, sz: u32, w: bool, r: Reg, m: Rm) {
        match sz {
            0 => self.op(None, w, &[0x0f, 0xbe], r, m, false),
            1 => self.op(None, w, &[0x0f, 0xbf], r, m, false),
            _ if w => self.op(None, true, &[0x63], r, m, false),
            _ => self.op(None, false, &[0x8b], r, m, false),
        }
    }
    /// mov byte [m], imm8
    pub fn store_b(&mut self, m: Rm, v: u8) {
        self.op(None, false, &[0xc6], 0, m, true);
        self.byte(v);
    }
    pub fn lea(&mut self, r: Reg, m: Rm) {
        self.op(None, true, &[0x8d], r, m, false);
    }

    // Arithmetic.
    /// op dst, src
    pub fn alu(&mut self, w: bool, op: Alu, dst: Reg, src: Rm) {
        self.op(None, w, &[(op as u8) << 3 | 3], dst, src, false);
    }
    /// op dst, imm (sign-extended 32 bits).
    pub fn alu_i(&mut self, w: bool, op: Alu, dst: Rm, v: i32) {
        if (-128..128).contains(&v) {
            self.op(None, w, &[0x83], op as u8, dst, false);
            self.byte(v as u8);
        } else {
            self.op(None, w, &[0x81], op as u8, dst, false);
            self.d32(v as u32);
        }
    }
    /// op byte dst, src
    pub fn alu_b(&mut self, op: Alu, dst: Reg, src: Rm) {
        self.op(None, false, &[(op as u8) << 3 | 2], dst, src, true);
    }
    /// op byte dst, imm8
    pub fn alu_bi(&mut self, op: Alu, dst: Rm, v: u8) {
        self.op(None, false, &[0x80], op as u8, dst, true);
        self.byte(v);
    }
    pub fn test(&mut self, w: bool, a: Reg, b: Reg) {
        self.op(None, w, &[0x85], b, Rm::R(a), false);
    }
    pub fn test_b(&mut self, a: Reg, b: Reg) {
        self.op(None, false, &[0x84], b, Rm::R(a), true);
    }
    pub fn shift_i(&mut self, w: bool, op: Sh, r: Reg, n: u8) {
        self.op(None, w, &[0xc1], op as u8, Rm::R(r), false);
        self.byte(n);
    }
    /// Shift by cl.
    pub fn shift_cl(&mut self, w: bool, op: Sh, r: Reg) {
        self.op(None, w, &[0xd3], op as u8, Rm::R(r), false);
    }
    /// shrd dst, src, n: the low half of (src:dst) >> n.
    pub fn shrd(&mut self, w: bool, dst: Reg, src: Reg, n: u8) {
        self.op(None, w, &[0x0f, 0xac], src, Rm::R(dst), false);
        self.byte(n);
    }
    /// imul dst, src
    pub fn imul(&mut self, w: bool, dst: Reg, src: Rm) {
        self.op(None, w, &[0x0f, 0xaf], dst, src, false);
    }
    /// rdx:rax = rax * src, unsigned (mul) or signed (imul).
    pub fn mul_wide(&mut self, signed: bool, src: Reg) {
        self.op(
            None,
            true,
            &[0xf7],
            if signed { 5 } else { 4 },
            Rm::R(src),
            false,
        );
    }
    pub fn not(&mut self, w: bool, r: Reg) {
        self.op(None, w, &[0xf7], 2, Rm::R(r), false);
    }
    pub fn neg(&mut self, w: bool, r: Reg) {
        self.op(None, w, &[0xf7], 3, Rm::R(r), false);
    }
    pub fn bswap(&mut self, w: bool, r: Reg) {
        let rex = 0x40 | (w as u8) << 3 | (r >> 3 & 1);
        if rex != 0x40 {
            self.byte(rex);
        }
        self.b.extend_from_slice(&[0x0f, 0xc8 + (r & 7)]);
    }
    /// bsr dst, src: index of the highest set bit; ZF if src is zero.
    pub fn bsr(&mut self, w: bool, dst: Reg, src: Reg) {
        self.op(None, w, &[0x0f, 0xbd], dst, Rm::R(src), false);
    }
    /// bt r, n: CF = bit n of r.
    pub fn bt_i(&mut self, w: bool, r: Reg, n: u8) {
        self.op(None, w, &[0x0f, 0xba], 4, Rm::R(r), false);
        self.byte(n);
    }
    /// setcc byte rm
    pub fn setcc(&mut self, c: u8, rm: Rm) {
        self.op(None, false, &[0x0f, 0x90 + c], 0, rm, true);
    }
    /// cmovcc dst, src
    pub fn cmov(&mut self, w: bool, c: u8, dst: Reg, src: Reg) {
        self.op(None, w, &[0x0f, 0x40 + c], dst, Rm::R(src), false);
    }

    // Control.
    pub fn jmp(&mut self, l: Label) {
        self.byte(0xe9);
        self.fix.push((self.pos(), l));
        self.d32(0);
    }
    pub fn jcc(&mut self, c: u8, l: Label) {
        self.b.extend_from_slice(&[0x0f, 0x80 + c]);
        self.fix.push((self.pos(), l));
        self.d32(0);
    }
    /// jmp rel32 with the displacement 4-aligned so that it can be patched atomically; returns
    /// the position of the displacement, which initially points to `l`.
    pub fn jmp_patchable(&mut self, l: Label) -> usize {
        while !(self.pos() + 1).is_multiple_of(4) {
            self.byte(0x90);
        }
        self.jmp(l);
        self.pos() - 4
    }
    pub fn call_r(&mut self, r: Reg) {
        self.op(None, false, &[0xff], 2, Rm::R(r), false);
    }
    pub fn jmp_r(&mut self, r: Reg) {
        self.op(None, false, &[0xff], 4, Rm::R(r), false);
    }
    pub fn push(&mut self, r: Reg) {
        if r >= 8 {
            self.byte(0x41);
        }
        self.byte(0x50 + (r & 7));
    }
    pub fn pop(&mut self, r: Reg) {
        if r >= 8 {
            self.byte(0x41);
        }
        self.byte(0x58 + (r & 7));
    }
    pub fn ret(&mut self) {
        self.byte(0xc3);
    }
    pub fn mfence(&mut self) {
        self.b.extend_from_slice(&[0x0f, 0xae, 0xf0]);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encodings() {
        let mut a = Asm::default();
        a.mov(true, RAX, Rm::M(RBX, 8));
        assert_eq!(a.b, [0x48, 0x8b, 0x83, 8, 0, 0, 0]);
        let mut a = Asm::default();
        a.mov(true, R12, Rm::M(RSP, 0));
        assert_eq!(a.b, [0x4c, 0x8b, 0xa4, 0x24, 0, 0, 0, 0]);
        let mut a = Asm::default();
        a.alu(false, Alu::Sub, RCX, Rm::R(R9));
        assert_eq!(a.b, [0x41, 0x2b, 0xc9]);
        let mut a = Asm::default();
        a.setcc(cc::Z, Rm::M(RBX, 0x100));
        assert_eq!(a.b, [0x0f, 0x94, 0x83, 0, 1, 0, 0]);
        let mut a = Asm::default();
        a.mov_ri(R11, 0x1234_5678_9abc);
        assert_eq!(a.b, [0x49, 0xbb, 0xbc, 0x9a, 0x78, 0x56, 0x34, 0x12, 0, 0]);
        let mut a = Asm::default();
        a.store(1, Rm::M(RAX, 0), RDX);
        assert_eq!(a.b, [0x66, 0x89, 0x90, 0, 0, 0, 0]);
    }
}

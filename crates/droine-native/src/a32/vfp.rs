//! VFPv3 floating point and the register transfers shared with Advanced SIMD (DDI 0406,
//! chapter A7). Takes instructions in A32 form; T32 ones are converted by the caller.

use super::cpu::{bits, Cpu32, R};
use crate::cpu::Trap;

const DEFAULT_NAN32: u32 = 0x7fc0_0000;
const DEFAULT_NAN64: u64 = 0x7ff8_0000_0000_0000;

impl Cpu32 {
    pub(crate) fn s(&self, i: u32) -> u32 {
        (self.d[(i / 2) as usize] >> (32 * (i & 1))) as u32
    }
    pub(crate) fn set_s(&mut self, i: u32, v: u32) {
        let d = &mut self.d[(i / 2) as usize];
        let sh = 32 * (i & 1);
        *d = *d & !(0xffff_ffffu64 << sh) | (v as u64) << sh;
    }
}

fn undef(c: &Cpu32, w: u32) -> R {
    Err(Trap::Undefined(w, c.pc as u64))
}

/// ARM's result NaN: an input NaN made quiet, else the default NaN.
fn nan32(r: f32, ins: &[f32]) -> u32 {
    if !r.is_nan() {
        return r.to_bits();
    }
    for x in ins {
        if x.is_nan() {
            return x.to_bits() | 0x0040_0000;
        }
    }
    DEFAULT_NAN32
}
fn nan64(r: f64, ins: &[f64]) -> u64 {
    if !r.is_nan() {
        return r.to_bits();
    }
    for x in ins {
        if x.is_nan() {
            return x.to_bits() | 0x0008_0000_0000_0000;
        }
    }
    DEFAULT_NAN64
}

/// Rounds by FPSCR's mode (or toward zero) and saturates, as VCVT to integer does.
fn to_int(v: f64, signed: bool, rmode: u32) -> u32 {
    if v.is_nan() {
        return 0;
    }
    let r = match rmode {
        0 => v.round_ties_even(),
        1 => v.ceil(),
        2 => v.floor(),
        _ => v.trunc(),
    };
    if signed {
        r.clamp(i32::MIN as f64, i32::MAX as f64) as i32 as u32
    } else {
        r.clamp(0.0, u32::MAX as f64) as u32
    }
}

/// Executes a coprocessor 10/11 instruction.
pub(crate) fn exec(c: &mut Cpu32, w: u32) -> R {
    let cp = bits(w, 8, 4);
    if cp & 0xe != 0xa {
        return undef(c, w);
    }
    let dbl = cp == 11;
    match bits(w, 24, 4) {
        0xc | 0xd => {
            if bits(w, 21, 7) == 0x62 {
                return transfer64(c, w, dbl);
            }
            loadstore(c, w, dbl)
        }
        0xe => {
            if w >> 4 & 1 == 0 {
                data(c, w, dbl)
            } else {
                transfer(c, w, dbl)
            }
        }
        _ => undef(c, w),
    }
}

fn transfer64(c: &mut Cpu32, w: u32, dbl: bool) -> R {
    let (load, rt2, rt) = (w >> 20 & 1 != 0, bits(w, 16, 4), bits(w, 12, 4));
    let m = bits(w, 0, 4);
    let mb = w >> 5 & 1;
    if dbl {
        let i = (mb << 4 | m) as usize;
        if load {
            c.r[rt as usize] = c.d[i] as u32;
            c.r[rt2 as usize] = (c.d[i] >> 32) as u32;
        } else {
            c.d[i] = c.r[rt as usize] as u64 | (c.r[rt2 as usize] as u64) << 32;
        }
    } else {
        let i = m << 1 | mb;
        if load {
            c.r[rt as usize] = c.s(i);
            c.r[rt2 as usize] = c.s(i + 1);
        } else {
            let (a, b) = (c.r[rt as usize], c.r[rt2 as usize]);
            c.set_s(i, a);
            c.set_s(i + 1, b);
        }
    }
    Ok(())
}

fn loadstore(c: &mut Cpu32, w: u32, dbl: bool) -> R {
    let (p, u, wb, load) = (
        w >> 24 & 1 != 0,
        w >> 23 & 1 != 0,
        w >> 21 & 1 != 0,
        w >> 20 & 1 != 0,
    );
    let rn = bits(w, 16, 4);
    let dbit = w >> 22 & 1;
    let vd = bits(w, 12, 4);
    let imm = (w & 0xff) * 4;
    let first = if dbl { dbit << 4 | vd } else { vd << 1 | dbit };
    let base = if rn == 15 {
        c.rr(15) & !3
    } else {
        c.r[rn as usize]
    };
    if p && !wb {
        // VLDR, VSTR.
        let a = if u {
            base.wrapping_add(imm)
        } else {
            base.wrapping_sub(imm)
        };
        if dbl {
            if load {
                c.d[first as usize] = c.ld64(a)?;
            } else {
                c.st64(a, c.d[first as usize])?;
            }
        } else if load {
            let v = c.ld(a, 4)?;
            c.set_s(first, v);
        } else {
            c.st(a, 4, c.s(first))?;
        }
        return Ok(());
    }
    if p == u {
        return undef(c, w);
    }
    // VLDM, VSTM (VPUSH, VPOP).
    let start = if u { base } else { base.wrapping_sub(imm) };
    let n = if dbl { (w & 0xff) / 2 } else { w & 0xff };
    let mut a = start;
    for k in 0..n {
        if dbl {
            let i = ((first + k) & 31) as usize;
            if load {
                c.d[i] = c.ld64(a)?;
            } else {
                c.st64(a, c.d[i])?;
            }
            a = a.wrapping_add(8);
        } else {
            let i = (first + k) & 63;
            if load {
                let v = c.ld(a, 4)?;
                c.set_s(i, v);
            } else {
                c.st(a, 4, c.s(i))?;
            }
            a = a.wrapping_add(4);
        }
    }
    if wb {
        c.r[rn as usize] = if u {
            base.wrapping_add(imm)
        } else {
            base.wrapping_sub(imm)
        };
    }
    Ok(())
}

fn transfer(c: &mut Cpu32, w: u32, dbl: bool) -> R {
    let (a, load, rt) = (bits(w, 21, 3), w >> 20 & 1 != 0, bits(w, 12, 4));
    let vn = bits(w, 16, 4);
    let nb = w >> 7 & 1;
    if !dbl {
        match a {
            0 => {
                let i = vn << 1 | nb;
                if load {
                    c.r[rt as usize] = c.s(i);
                } else {
                    let v = c.r[rt as usize];
                    c.set_s(i, v);
                }
                return Ok(());
            }
            7 => {
                if load {
                    let v = match vn {
                        1 => c.fpscr,
                        0 => 0x4103_3093,
                        6 => 0x1111_1111,
                        7 => 0x1011_0222,
                        8 => 0x4000_0000,
                        _ => return undef(c, w),
                    };
                    if rt == 15 {
                        c.nzcv = [
                            v >> 31 != 0,
                            v >> 30 & 1 != 0,
                            v >> 29 & 1 != 0,
                            v >> 28 & 1 != 0,
                        ];
                    } else {
                        c.r[rt as usize] = v;
                    }
                } else if vn == 1 {
                    c.fpscr = c.r[rt as usize];
                }
                return Ok(());
            }
            _ => return undef(c, w),
        }
    }
    let di = (nb << 4 | vn) as usize;
    if w >> 23 & 1 == 0 || load {
        // VMOV between a core register and a scalar.
        let opc = bits(w, 21, 2) << 2 | bits(w, 5, 2);
        let (size, idx) = if opc & 8 != 0 {
            (8, opc & 7)
        } else if opc & 1 != 0 {
            (16, opc >> 1 & 3)
        } else if opc & 3 == 0 {
            (32, opc >> 2 & 1)
        } else {
            return undef(c, w);
        };
        let sh = size * idx;
        let mask = if size == 32 {
            0xffff_ffffu64
        } else {
            (1u64 << size) - 1
        };
        if load {
            let v = (c.d[di] >> sh & mask) as u32;
            let signed = w >> 23 & 1 == 0;
            c.r[rt as usize] = if signed && size < 32 {
                super::cpu::sx(v, size)
            } else {
                v
            };
        } else {
            let v = c.r[rt as usize] as u64 & mask;
            c.d[di] = c.d[di] & !(mask << sh) | v << sh;
        }
        return Ok(());
    }
    // VDUP from a core register.
    let (b, e, q) = (w >> 22 & 1, w >> 5 & 1, w >> 21 & 1);
    let v = c.r[rt as usize] as u64;
    let lane = match (b, e) {
        (0, 0) => v | v << 32,
        (0, 1) => (v & 0xffff) * 0x0001_0001_0001_0001,
        (1, 0) => (v & 0xff) * 0x0101_0101_0101_0101,
        _ => return undef(c, w),
    };
    c.d[di] = lane;
    if q == 1 {
        c.d[(di + 1) & 31] = lane;
    }
    Ok(())
}

fn expand_imm(imm8: u32, dbl: bool) -> u64 {
    let (s, b6) = ((imm8 >> 7) as u64, (imm8 >> 6 & 1) as u64);
    let rest = (imm8 & 0x3f) as u64;
    if dbl {
        s << 63 | (b6 ^ 1) << 62 | (if b6 == 1 { 0xff } else { 0 }) << 54 | rest << 48
    } else {
        s << 31 | (b6 ^ 1) << 30 | (if b6 == 1 { 0x1f } else { 0 }) << 25 | rest << 19
    }
}

fn compare(c: &mut Cpu32, a: f64, b: f64) {
    let f = if a.is_nan() || b.is_nan() {
        0b0011
    } else if a == b {
        0b0110
    } else if a < b {
        0b1000
    } else {
        0b0010
    };
    c.fpscr = c.fpscr & 0x0fff_ffff | f << 28;
}

fn data(c: &mut Cpu32, w: u32, dbl: bool) -> R {
    let (db, nb, mb) = (w >> 22 & 1, w >> 7 & 1, w >> 5 & 1);
    let (vd, vn, vm) = (bits(w, 12, 4), bits(w, 16, 4), bits(w, 0, 4));
    let (d, n, m) = if dbl {
        (db << 4 | vd, nb << 4 | vn, mb << 4 | vm)
    } else {
        (vd << 1 | db, vn << 1 | nb, vm << 1 | mb)
    };
    let opc = (w >> 21 & 4) | (w >> 20 & 3);
    let op = w >> 6 & 1 != 0;
    if opc != 7 {
        if dbl {
            let (x, y, a) = (
                f64::from_bits(c.d[n as usize]),
                f64::from_bits(c.d[m as usize]),
                f64::from_bits(c.d[d as usize]),
            );
            let r = match (opc, op) {
                (0, false) => a + x * y,
                (0, true) => a - x * y,
                (1, false) => -a + x * y,
                (1, true) => -a - x * y,
                (2, false) => x * y,
                (2, true) => -(x * y),
                (3, false) => x + y,
                (3, true) => x - y,
                (4, false) => x / y,
                (5, false) => x.mul_add(y, -a),
                (5, true) => (-x).mul_add(y, -a),
                (6, false) => x.mul_add(y, a),
                (6, true) => (-x).mul_add(y, a),
                _ => return undef(c, w),
            };
            c.d[d as usize] = nan64(r, &[a, x, y]);
        } else {
            let (x, y, a) = (
                f32::from_bits(c.s(n)),
                f32::from_bits(c.s(m)),
                f32::from_bits(c.s(d)),
            );
            let r = match (opc, op) {
                (0, false) => a + x * y,
                (0, true) => a - x * y,
                (1, false) => -a + x * y,
                (1, true) => -a - x * y,
                (2, false) => x * y,
                (2, true) => -(x * y),
                (3, false) => x + y,
                (3, true) => x - y,
                (4, false) => x / y,
                (5, false) => x.mul_add(y, -a),
                (5, true) => (-x).mul_add(y, -a),
                (6, false) => x.mul_add(y, a),
                (6, true) => (-x).mul_add(y, a),
                _ => return undef(c, w),
            };
            c.set_s(d, nan32(r, &[a, x, y]));
        }
        return Ok(());
    }
    if w >> 6 & 1 == 0 {
        let v = expand_imm(vn << 4 | vm, dbl);
        if dbl {
            c.d[d as usize] = v;
        } else {
            c.set_s(d, v as u32);
        }
        return Ok(());
    }
    let opc2 = vn;
    let hi = w >> 7 & 1 != 0;
    let rmode = c.fpscr >> 22 & 3;
    match opc2 {
        0 | 1 => {
            if dbl {
                let x = c.d[m as usize];
                c.d[d as usize] = match (opc2, hi) {
                    (0, false) => x,
                    (0, true) => x & !(1 << 63),
                    (1, false) => x ^ 1 << 63,
                    _ => {
                        let f = f64::from_bits(x);
                        nan64(f.sqrt(), &[f])
                    }
                };
            } else {
                let x = c.s(m);
                let v = match (opc2, hi) {
                    (0, false) => x,
                    (0, true) => x & !(1 << 31),
                    (1, false) => x ^ 1 << 31,
                    _ => {
                        let f = f32::from_bits(x);
                        nan32(f.sqrt(), &[f])
                    }
                };
                c.set_s(d, v);
            }
        }
        4 | 5 => {
            let (a, b) = if dbl {
                (
                    f64::from_bits(c.d[d as usize]),
                    if opc2 == 5 {
                        0.0
                    } else {
                        f64::from_bits(c.d[m as usize])
                    },
                )
            } else {
                (
                    f32::from_bits(c.s(d)) as f64,
                    if opc2 == 5 {
                        0.0
                    } else {
                        f32::from_bits(c.s(m)) as f64
                    },
                )
            };
            compare(c, a, b);
        }
        7 if hi => {
            if dbl {
                // Double to single: the destination is a single register.
                let f = f64::from_bits(c.d[m as usize]);
                let r = f as f32;
                let v = if f.is_nan() {
                    (r.to_bits()) | 0x0040_0000
                } else {
                    r.to_bits()
                };
                c.set_s(vd << 1 | db, v);
            } else {
                let f = f32::from_bits(c.s(m));
                let v = if f.is_nan() {
                    (f as f64).to_bits() | 0x0008_0000_0000_0000
                } else {
                    (f as f64).to_bits()
                };
                c.d[(db << 4 | vd) as usize] = v;
            }
        }
        8 => {
            // Integer to float: the source is a single register.
            let x = c.s(vm << 1 | mb);
            let f = if hi { x as i32 as f64 } else { x as f64 };
            if dbl {
                c.d[d as usize] = f.to_bits();
            } else {
                c.set_s(d, (f as f32).to_bits());
            }
        }
        12 | 13 => {
            // Float to integer: the destination is a single register.
            let f = if dbl {
                f64::from_bits(c.d[m as usize])
            } else {
                f32::from_bits(c.s(m)) as f64
            };
            let v = to_int(f, opc2 == 13, if hi { 3 } else { rmode });
            c.set_s(vd << 1 | db, v);
        }
        10 | 11 | 14 | 15 => {
            // Fixed point, in place: opc2 bit 1 converts to fixed.
            let (to_fixed, unsigned, size) =
                (opc2 & 4 != 0, w >> 16 & 1 != 0, if hi { 32 } else { 16 });
            let frac = size - ((vm << 1 | mb) as i32);
            let scale = 2f64.powi(frac);
            if to_fixed {
                let f = if dbl {
                    f64::from_bits(c.d[d as usize])
                } else {
                    f32::from_bits(c.s(d)) as f64
                };
                let x = (f * scale).trunc();
                let v = if f.is_nan() {
                    0
                } else if unsigned {
                    x.clamp(0.0, ((1u64 << size) - 1) as f64) as u32
                } else {
                    let lim = (1i64 << (size - 1)) as f64;
                    (x.clamp(-lim, lim - 1.0) as i32 as u32)
                        & if size == 16 { 0xffff } else { u32::MAX }
                };
                if dbl {
                    c.d[d as usize] = v as u64;
                } else {
                    c.set_s(d, v);
                }
            } else {
                let raw = if dbl { c.d[d as usize] as u32 } else { c.s(d) };
                let x = match (unsigned, size) {
                    (true, 16) => (raw & 0xffff) as f64,
                    (true, _) => raw as f64,
                    (false, 16) => raw as i16 as f64,
                    _ => raw as i32 as f64,
                };
                let f = x / scale;
                if dbl {
                    c.d[d as usize] = f.to_bits();
                } else {
                    c.set_s(d, (f as f32).to_bits());
                }
            }
        }
        _ => return undef(c, w),
    }
    Ok(())
}

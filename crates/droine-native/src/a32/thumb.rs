//! T32: 16-bit Thumb and 32-bit Thumb-2 instructions (DDI 0406, chapter A6).

use super::cpu::{imm_shift, shift_c, sx, Cpu32, Op, R};
use crate::cpu::Trap;
use std::sync::atomic::{fence, Ordering::SeqCst};

fn undef(c: &Cpu32, w: u32) -> R {
    Err(Trap::Undefined(w, c.pc as u64))
}

/// Result and carry of a shift by a register amount.
pub(crate) fn shift_reg(v: u32, ty: u32, n: u32, c: bool) -> (u32, bool) {
    let n = n & 0xff;
    if ty == 3 {
        if n == 0 {
            return (v, c);
        }
        let k = n & 31;
        return if k == 0 {
            (v, v >> 31 != 0)
        } else {
            shift_c(v, 3, k, c)
        };
    }
    shift_c(v, ty, n, c)
}

/// True while an IT block is active.
pub(crate) fn in_it(c: &Cpu32) -> bool {
    c.it & 0xf != 0
}
/// Checks and consumes the IT condition of the instruction about to run: false if it is
/// skipped.
pub(crate) fn it_step(c: &mut Cpu32) -> bool {
    if !in_it(c) {
        return true;
    }
    let pass = c.cond((c.it >> 4) as u32);
    c.it = if c.it & 7 == 0 {
        0
    } else {
        c.it & 0xe0 | (c.it << 1) & 0x1f
    };
    pass
}

/// ThumbExpandImm_C: value and carry.
pub(crate) fn expand_imm(imm12: u32, c: bool) -> (u32, bool) {
    if imm12 >> 10 == 0 {
        let b = imm12 & 0xff;
        let v = match imm12 >> 8 & 3 {
            0 => b,
            1 => b << 16 | b,
            2 => b << 24 | b << 8,
            _ => b * 0x0101_0101,
        };
        (v, c)
    } else {
        let v = (0x80 | imm12 & 0x7f).rotate_right(imm12 >> 7);
        (v, v >> 31 != 0)
    }
}

/// A 16-bit instruction.
pub(crate) fn exec16(c: &mut Cpu32, h: u32) -> R {
    // IT itself is never conditional.
    if h & 0xff00 == 0xbf00 && h & 0xf != 0 {
        c.it = (h & 0xff) as u8;
        return Ok(());
    }
    let setflags = !in_it(c);
    if !it_step(c) {
        return Ok(());
    }
    let (r0, r3, r6, r8) = (h & 7, h >> 3 & 7, h >> 6 & 7, h >> 8 & 7);
    match h >> 11 {
        0..=2 => {
            let (ty, n) = imm_shift(h >> 11, h >> 6 & 31);
            let (v, cy) = shift_c(c.r[r3 as usize], ty, n, c.c());
            c.r[r0 as usize] = v;
            if setflags {
                c.set_nz(v);
                c.nzcv[2] = cy;
            }
        }
        3 => {
            let b = if h >> 10 & 1 != 0 {
                r6
            } else {
                c.r[r6 as usize]
            };
            let op = if h >> 9 & 1 != 0 { Op::Sub } else { Op::Add };
            c.dp(op, setflags, r0, c.r[r3 as usize], b, false);
        }
        4 => {
            let v = h & 0xff;
            c.r[r8 as usize] = v;
            if setflags {
                c.set_nz(v);
            }
        }
        5 => c.dp(Op::Cmp, true, 0, c.r[r8 as usize], h & 0xff, false),
        6 => c.dp(Op::Add, setflags, r8, c.r[r8 as usize], h & 0xff, false),
        7 => c.dp(Op::Sub, setflags, r8, c.r[r8 as usize], h & 0xff, false),
        8 => {
            if h >> 10 & 1 == 0 {
                return dp16(c, h, setflags);
            }
            let rd = (h >> 4 & 8) | r0;
            let rm = h >> 3 & 15;
            match h >> 8 & 3 {
                0 => {
                    let v = c.rr(rd).wrapping_add(c.rr(rm));
                    c.wr_alu(rd, v);
                }
                1 => c.dp(Op::Cmp, true, 0, c.rr(rd), c.rr(rm), false),
                2 => {
                    let v = c.rr(rm);
                    c.wr_alu(rd, v);
                }
                _ => {
                    let v = c.rr(rm);
                    if h >> 7 & 1 != 0 {
                        c.r[14] = c.pc.wrapping_add(2) | 1;
                    }
                    c.bx(v);
                }
            }
        }
        9 => {
            let a = (c.rr(15) & !3).wrapping_add((h & 0xff) * 4);
            let v = c.ld(a, 4)?;
            c.wr_load(r8, v);
        }
        10 | 11 => {
            let a = c.r[r3 as usize].wrapping_add(c.r[r6 as usize]);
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
            c.single(load, size, signed, r0, r3, a, None)?;
        }
        12..=17 => {
            let (size, scale) = match h >> 11 {
                12 | 13 => (4, 4),
                14 | 15 => (1, 1),
                _ => (2, 2),
            };
            let a = c.r[r3 as usize].wrapping_add((h >> 6 & 31) * scale);
            c.single(h >> 11 & 1 != 0, size, false, r0, r3, a, None)?;
        }
        18 | 19 => {
            let a = c.r[13].wrapping_add((h & 0xff) * 4);
            c.single(h >> 11 & 1 != 0, 4, false, r8, 13, a, None)?;
        }
        20 => c.r[r8 as usize] = (c.rr(15) & !3).wrapping_add((h & 0xff) * 4),
        21 => c.r[r8 as usize] = c.r[13].wrapping_add((h & 0xff) * 4),
        22 | 23 => return misc16(c, h),
        24 => {
            let list = h & 0xff;
            let base = c.r[r8 as usize];
            let wb = base.wrapping_add(4 * list.count_ones());
            c.block(false, r8, list, base, Some(wb))?;
        }
        25 => {
            let list = h & 0xff;
            let base = c.r[r8 as usize];
            let wb = (list >> r8 & 1 == 0).then(|| base.wrapping_add(4 * list.count_ones()));
            c.block(true, r8, list, base, wb)?;
        }
        26 | 27 => {
            let cond = h >> 8 & 15;
            match cond {
                14 => {
                    return Err(Trap::Abort(format!(
                        "undefined instruction (udf #{})",
                        h & 0xff
                    )))
                }
                15 => return c.svc(),
                _ => {
                    if c.cond(cond) {
                        let t = c.rr(15).wrapping_add(sx((h & 0xff) << 1, 9));
                        c.branch(t);
                    }
                }
            }
        }
        28 => {
            let t = c.rr(15).wrapping_add(sx((h & 0x7ff) << 1, 12));
            c.branch(t);
        }
        _ => return undef(c, h),
    }
    Ok(())
}

fn dp16(c: &mut Cpu32, h: u32, s: bool) -> R {
    let (rd, rm) = (h & 7, h >> 3 & 7);
    let (a, b) = (c.r[rd as usize], c.r[rm as usize]);
    match h >> 6 & 15 {
        0 => c.dp(Op::And, s, rd, a, b, c.c()),
        1 => c.dp(Op::Eor, s, rd, a, b, c.c()),
        k @ (2 | 3 | 4 | 7) => {
            let ty = match k {
                2 => 0,
                3 => 1,
                4 => 2,
                _ => 3,
            };
            let (v, cy) = shift_reg(a, ty, b, c.c());
            c.r[rd as usize] = v;
            if s {
                c.set_nz(v);
                c.nzcv[2] = cy;
            }
        }
        5 => c.dp(Op::Adc, s, rd, a, b, false),
        6 => c.dp(Op::Sbc, s, rd, a, b, false),
        8 => c.dp(Op::Tst, true, rd, a, b, c.c()),
        9 => c.dp(Op::Rsb, s, rd, b, 0, false),
        10 => c.dp(Op::Cmp, true, rd, a, b, false),
        11 => c.dp(Op::Cmn, true, rd, a, b, false),
        12 => c.dp(Op::Orr, s, rd, a, b, c.c()),
        13 => {
            let v = a.wrapping_mul(b);
            c.r[rd as usize] = v;
            if s {
                c.set_nz(v);
            }
        }
        14 => c.dp(Op::Bic, s, rd, a, b, c.c()),
        _ => c.dp(Op::Mvn, s, rd, a, b, c.c()),
    }
    Ok(())
}

fn misc16(c: &mut Cpu32, h: u32) -> R {
    let (r0, r3) = (h & 7, h >> 3 & 7);
    match h >> 8 & 15 {
        0 => {
            let v = (h & 0x7f) * 4;
            c.r[13] = if h >> 7 & 1 == 0 {
                c.r[13].wrapping_add(v)
            } else {
                c.r[13].wrapping_sub(v)
            };
        }
        1 | 3 | 9 | 11 => {
            let off = (h >> 9 & 1) << 6 | (h >> 3 & 31) << 1;
            let zero = c.r[r0 as usize] == 0;
            if zero != (h >> 11 & 1 != 0) {
                let t = c.rr(15).wrapping_add(off);
                c.branch(t);
            }
        }
        2 => {
            let kind = [3, 2, 7, 6][(h >> 6 & 3) as usize];
            c.r[r0 as usize] = Cpu32::extend(kind, c.r[r3 as usize], 0, 0).unwrap_or(0);
        }
        4 | 5 => {
            let list = h & 0xff | (h >> 8 & 1) << 14;
            let n = list.count_ones();
            let start = c.r[13].wrapping_sub(4 * n);
            c.block(false, 13, list, start, Some(start))?;
        }
        10 => {
            let v = c.r[r3 as usize];
            c.r[r0 as usize] = match h >> 6 & 3 {
                0 => v.swap_bytes(),
                1 => (v & 0x00ff_00ff) << 8 | (v >> 8) & 0x00ff_00ff,
                3 => sx((v & 0xff) << 8 | (v >> 8 & 0xff), 16),
                _ => return undef(c, h),
            };
        }
        12 | 13 => {
            let list = h & 0xff | (h >> 8 & 1) << 15;
            let base = c.r[13];
            c.block(
                true,
                13,
                list,
                base,
                Some(base.wrapping_add(4 * list.count_ones())),
            )?;
        }
        14 => return Err(Trap::Abort(format!("breakpoint (bkpt #{})", h & 0xff))),
        15 => {} // hints; IT was handled before
        _ => return undef(c, h),
    }
    Ok(())
}

/// A 32-bit instruction made of halfwords `h1` and `h2`.
pub(crate) fn exec32(c: &mut Cpu32, h1: u32, h2: u32) -> R {
    if !it_step(c) {
        return Ok(());
    }
    let w = h1 << 16 | h2;
    let op2 = h1 >> 4 & 0x7f;
    match h1 >> 11 & 3 {
        1 => {
            if op2 & 0x64 == 0 {
                ldm(c, h1, h2, w)
            } else if op2 & 0x64 == 4 {
                dual(c, h1, h2, w)
            } else if op2 & 0x60 == 0x20 {
                dp_shifted(c, h1, h2, w)
            } else {
                coproc(c, h1, w)
            }
        }
        2 => {
            if h2 >> 15 == 1 {
                branch(c, h1, h2, w)
            } else if op2 & 0x20 == 0 {
                dp_mod_imm(c, h1, h2, w)
            } else {
                dp_plain_imm(c, h1, h2, w)
            }
        }
        _ => {
            if op2 & 0x71 == 0 {
                mem(c, h1, h2, w, false)
            } else if op2 & 0x67 == 1 || op2 & 0x67 == 3 || op2 & 0x67 == 5 {
                mem(c, h1, h2, w, true)
            } else if op2 & 0x71 == 0x10 {
                // Advanced SIMD element and structure loads and stores: A32 form 1111 0100.
                super::neon::exec(c, 0xf400_0000 | (w & 0x00ff_ffff))
            } else if op2 & 0x70 == 0x20 {
                dp_reg(c, h1, h2, w)
            } else if op2 & 0x78 == 0x30 {
                mul(c, h1, h2, w)
            } else if op2 & 0x78 == 0x38 {
                long_mul(c, h1, h2, w)
            } else if op2 & 0x40 != 0 {
                coproc(c, h1, w)
            } else {
                undef(c, w)
            }
        }
    }
}

fn ldm(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let (rn, wbit, load) = (h1 & 15, h1 >> 5 & 1 != 0, h1 >> 4 & 1 != 0);
    let list = h2 & if load { 0xdfff } else { 0x5fff };
    let n = list.count_ones();
    let base = c.r[rn as usize];
    match h1 >> 7 & 3 {
        1 => {
            let wb = (wbit && !(load && list >> rn & 1 != 0)).then(|| base.wrapping_add(4 * n));
            c.block(load, rn, list, base, wb)
        }
        2 => {
            let start = base.wrapping_sub(4 * n);
            let wb = (wbit && !(load && list >> rn & 1 != 0)).then_some(start);
            c.block(load, rn, list, start, wb)
        }
        _ => undef(c, w),
    }
}

fn dual(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let (o1, o2, o3) = (h1 >> 7 & 3, h1 >> 4 & 3, h2 >> 4 & 15);
    let rn = h1 & 15;
    let (rt, rt2, rd) = (h2 >> 12, h2 >> 8 & 15, h2 & 15);
    if (o1 >> 1 == 0 && o2 >> 1 == 1) || o1 >> 1 == 1 {
        let (p, u, wbit) = (h1 >> 8 & 1 != 0, h1 >> 7 & 1 != 0, h1 >> 5 & 1 != 0);
        let off = (h2 & 0xff) * 4;
        let base = if rn == 15 {
            c.rr(15) & !3
        } else {
            c.r[rn as usize]
        };
        let oa = if u {
            base.wrapping_add(off)
        } else {
            base.wrapping_sub(off)
        };
        let addr = if p { oa } else { base };
        return c.dual(o2 & 1 != 0, rt, rt2, rn, addr, wbit.then_some(oa));
    }
    let base = c.rr(rn);
    match (o1, o2) {
        (0, 0) => c.strex(4, rt2, rt, 0, base.wrapping_add((h2 & 0xff) * 4)),
        (0, 1) => c.ldrex(4, rt, 0, base.wrapping_add((h2 & 0xff) * 4)),
        (1, 0) => match o3 {
            4 => c.strex(1, rd, rt, 0, base),
            5 => c.strex(2, rd, rt, 0, base),
            7 => c.strex(8, rd, rt, rt2, base),
            _ => undef(c, w),
        },
        (1, 1) => match o3 {
            0 | 1 => {
                let m = c.rr(rd);
                let off = if o3 == 0 {
                    c.ld(base.wrapping_add(m), 1)?
                } else {
                    c.ld(base.wrapping_add(m << 1), 2)?
                };
                let t = c.rr(15).wrapping_add(off * 2);
                c.branch(t);
                Ok(())
            }
            4 => c.ldrex(1, rt, 0, base),
            5 => c.ldrex(2, rt, 0, base),
            7 => c.ldrex(8, rt, rt2, base),
            _ => undef(c, w),
        },
        _ => undef(c, w),
    }
}

/// Data processing with T32 opcode `op`; `rn`/`rd` of 15 select the compare and move forms.
#[allow(clippy::too_many_arguments)]
fn dp32(c: &mut Cpu32, w: u32, op: u32, s: bool, rn: u32, rd: u32, b: u32, sc: bool) -> R {
    let o = match op {
        0 if rd == 15 && s => Op::Tst,
        0 => Op::And,
        1 => Op::Bic,
        2 if rn == 15 => Op::Mov,
        2 => Op::Orr,
        3 if rn == 15 => Op::Mvn,
        3 => Op::Orn,
        4 if rd == 15 && s => Op::Teq,
        4 => Op::Eor,
        8 if rd == 15 && s => Op::Cmn,
        8 => Op::Add,
        10 => Op::Adc,
        11 => Op::Sbc,
        13 if rd == 15 && s => Op::Cmp,
        13 => Op::Sub,
        14 => Op::Rsb,
        _ => return undef(c, w),
    };
    let a = if rn == 15 { 0 } else { c.r[rn as usize] };
    c.dp(o, s, rd, a, b, sc);
    Ok(())
}

fn dp_shifted(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let (op, s, rn) = (h1 >> 5 & 15, h1 >> 4 & 1 != 0, h1 & 15);
    let (rd, rm) = (h2 >> 8 & 15, h2 & 15);
    let imm5 = (h2 >> 12 & 7) << 2 | (h2 >> 6 & 3);
    let (ty, n) = imm_shift(h2 >> 4 & 3, imm5);
    if op == 6 {
        // PKHBT, PKHTB.
        let tb = h2 >> 5 & 1 != 0;
        let m = shift_c(c.r[rm as usize], ty, n, false).0;
        let a = c.r[rn as usize];
        c.r[rd as usize] = if tb {
            a & 0xffff_0000 | m & 0xffff
        } else {
            a & 0xffff | m & 0xffff_0000
        };
        return Ok(());
    }
    let (b, sc) = shift_c(c.r[rm as usize], ty, n, c.c());
    dp32(c, w, op, s, rn, rd, b, sc)
}

fn dp_mod_imm(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let (op, s, rn) = (h1 >> 5 & 15, h1 >> 4 & 1 != 0, h1 & 15);
    let rd = h2 >> 8 & 15;
    let imm12 = (h1 >> 10 & 1) << 11 | (h2 >> 12 & 7) << 8 | (h2 & 0xff);
    let (b, sc) = expand_imm(imm12, c.c());
    dp32(c, w, op, s, rn, rd, b, sc)
}

fn dp_plain_imm(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let rn = h1 & 15;
    let rd = h2 >> 8 & 15;
    let imm12 = (h1 >> 10 & 1) << 11 | (h2 >> 12 & 7) << 8 | (h2 & 0xff);
    let imm5 = (h2 >> 12 & 7) << 2 | (h2 >> 6 & 3);
    match h1 >> 4 & 31 {
        0 => {
            let base = if rn == 15 {
                c.rr(15) & !3
            } else {
                c.r[rn as usize]
            };
            c.r[rd as usize] = base.wrapping_add(imm12);
        }
        10 => {
            let base = if rn == 15 {
                c.rr(15) & !3
            } else {
                c.r[rn as usize]
            };
            c.r[rd as usize] = base.wrapping_sub(imm12);
        }
        4 => c.r[rd as usize] = rn << 12 | imm12,
        12 => c.r[rd as usize] = c.r[rd as usize] & 0xffff | (rn << 12 | imm12) << 16,
        k @ (16 | 18 | 24 | 26) => {
            let sat = h2 & 31;
            let unsigned = k >= 24;
            if k & 2 != 0 && imm5 == 0 {
                // SSAT16, USAT16.
                let v = c.r[rn as usize];
                let mut out = 0;
                for i in 0..2 {
                    let x = (v >> (16 * i)) as i16 as i64;
                    let (r, q) = if unsigned {
                        Cpu32::usat(x, sat & 15)
                    } else {
                        Cpu32::ssat(x, (sat & 15) + 1)
                    };
                    c.q |= q;
                    out |= (r & 0xffff) << (16 * i);
                }
                c.r[rd as usize] = out;
            } else {
                let (ty, n) = imm_shift((k >> 1 & 1) << 1, imm5);
                let v = shift_c(c.r[rn as usize], ty, n, false).0 as i32 as i64;
                let (r, q) = if unsigned {
                    Cpu32::usat(v, sat)
                } else {
                    Cpu32::ssat(v, sat + 1)
                };
                c.q |= q;
                c.r[rd as usize] = r;
            }
        }
        k @ (20 | 28) => {
            let width = (h2 & 31) + 1;
            let v = c.r[rn as usize] >> imm5;
            let r = if width >= 32 {
                v
            } else {
                v & ((1 << width) - 1)
            };
            c.r[rd as usize] = if k == 20 { sx(r, width.min(32)) } else { r };
        }
        22 => {
            let msb = h2 & 31;
            if msb >= imm5 {
                let width = msb - imm5 + 1;
                let mask = (if width >= 32 {
                    u32::MAX
                } else {
                    (1 << width) - 1
                }) << imm5;
                let src = if rn == 15 {
                    0
                } else {
                    c.r[rn as usize] << imm5
                };
                c.r[rd as usize] = c.r[rd as usize] & !mask | src & mask;
            }
        }
        _ => return undef(c, w),
    }
    Ok(())
}

fn branch(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let op = h1 >> 4 & 0x7f;
    let s = h1 >> 10 & 1;
    let (j1, j2) = (h2 >> 13 & 1, h2 >> 11 & 1);
    match h2 >> 12 & 5 {
        0 => {
            if op & 0x38 != 0x38 {
                let cond = h1 >> 6 & 15;
                let imm = s << 20 | j2 << 19 | j1 << 18 | (h1 & 0x3f) << 12 | (h2 & 0x7ff) << 1;
                if c.cond(cond) {
                    let t = c.rr(15).wrapping_add(sx(imm, 21));
                    c.branch(t);
                }
                return Ok(());
            }
            let rn = h1 & 15;
            let rd = h2 >> 8 & 15;
            match op {
                0x38 | 0x39 => {
                    let v = c.r[rn as usize];
                    c.set_apsr(v, h2 >> 11 & 1 != 0, h2 >> 10 & 1 != 0);
                }
                0x3a => {} // hints
                0x3b => match h2 >> 4 & 15 {
                    2 => c.excl = None,
                    4..=6 => fence(SeqCst),
                    _ => return undef(c, w),
                },
                0x3c => {
                    let v = c.r[rn as usize];
                    c.bx(v);
                }
                0x3e | 0x3f => c.r[rd as usize] = c.apsr(),
                _ => return undef(c, w),
            }
            Ok(())
        }
        1 | 4 | 5 => {
            let (i1, i2) = (!(j1 ^ s) & 1, !(j2 ^ s) & 1);
            let imm = sx(
                s << 24 | i1 << 23 | i2 << 22 | (h1 & 0x3ff) << 12 | (h2 & 0x7ff) << 1,
                25,
            );
            match h2 >> 12 & 5 {
                1 => {
                    let t = c.rr(15).wrapping_add(imm);
                    c.branch(t);
                }
                5 => {
                    c.r[14] = c.npc | 1;
                    let t = c.rr(15).wrapping_add(imm);
                    c.branch(t);
                }
                _ => {
                    c.r[14] = c.npc | 1;
                    let t = (c.rr(15) & !3).wrapping_add(imm & !3);
                    c.bx(t);
                }
            }
            Ok(())
        }
        _ => undef(c, w),
    }
}

/// Loads and stores of one item.
fn mem(c: &mut Cpu32, h1: u32, h2: u32, w: u32, load: bool) -> R {
    let rn = h1 & 15;
    let rt = h2 >> 12;
    let size = 1 << (h1 >> 5 & 3);
    if size > 4 {
        return undef(c, w);
    }
    let signed = load && h1 >> 8 & 1 != 0;
    if load && rt == 15 && size < 4 {
        return Ok(()); // PLD, PLI
    }
    if rn == 15 {
        if !load {
            return undef(c, w);
        }
        let base = c.rr(15) & !3;
        let off = h2 & 0xfff;
        let a = if h1 >> 7 & 1 != 0 {
            base.wrapping_add(off)
        } else {
            base.wrapping_sub(off)
        };
        return c.single(true, size, signed, rt, rn, a, None);
    }
    let base = c.r[rn as usize];
    if h1 >> 7 & 1 != 0 {
        return c.single(
            load,
            size,
            signed,
            rt,
            rn,
            base.wrapping_add(h2 & 0xfff),
            None,
        );
    }
    if h2 >> 11 & 1 != 0 {
        let (p, u, wbit) = (h2 >> 10 & 1 != 0, h2 >> 9 & 1 != 0, h2 >> 8 & 1 != 0);
        let off = h2 & 0xff;
        let oa = if u {
            base.wrapping_add(off)
        } else {
            base.wrapping_sub(off)
        };
        let addr = if p { oa } else { base };
        return c.single(load, size, signed, rt, rn, addr, (!p || wbit).then_some(oa));
    }
    if h2 >> 6 & 63 == 0 {
        let off = c.r[(h2 & 15) as usize] << (h2 >> 4 & 3);
        return c.single(load, size, signed, rt, rn, base.wrapping_add(off), None);
    }
    undef(c, w)
}

fn dp_reg(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let (o1, o2) = (h1 >> 4 & 15, h2 >> 4 & 15);
    let (rn, rd, rm) = (h1 & 15, h2 >> 8 & 15, h2 & 15);
    if h2 >> 12 != 15 {
        return undef(c, w);
    }
    if o2 == 0 && o1 < 8 {
        let (v, cy) = shift_reg(c.r[rn as usize], o1 >> 1, c.r[rm as usize], c.c());
        c.r[rd as usize] = v;
        if o1 & 1 != 0 {
            c.set_nz(v);
            c.nzcv[2] = cy;
        }
        return Ok(());
    }
    if o2 & 8 != 0 && o1 < 6 {
        let kind = [3, 7, 0, 4, 2, 6][o1 as usize];
        let add = if rn == 15 { 0 } else { c.r[rn as usize] };
        c.r[rd as usize] =
            Cpu32::extend(kind, c.r[rm as usize], (h2 >> 4 & 3) * 8, add).unwrap_or(0);
        return Ok(());
    }
    if o1 & 8 != 0 && o2 & 8 == 0 {
        let op = match o1 & 7 {
            1 => 0,
            2 => 1,
            6 => 2,
            5 => 3,
            0 => 4,
            4 => 7,
            _ => return undef(c, w),
        };
        let kind = if o2 & 4 == 0 { 1 } else { 5 } + (o2 & 3);
        return match c.parallel(kind, op, c.r[rn as usize], c.r[rm as usize]) {
            Some(v) => {
                c.r[rd as usize] = v;
                Ok(())
            }
            None => undef(c, w),
        };
    }
    if o1 & 0xc == 8 && o2 & 0xc == 8 {
        let v = c.r[rm as usize];
        let r = match (o1 & 3, o2 & 3) {
            (0, k) => {
                let op = [0, 2, 1, 3][k as usize];
                c.qarith(op, v, c.r[rn as usize])
            }
            (1, 0) => v.swap_bytes(),
            (1, 1) => (v & 0x00ff_00ff) << 8 | (v >> 8) & 0x00ff_00ff,
            (1, 2) => v.reverse_bits(),
            (1, 3) => sx((v & 0xff) << 8 | (v >> 8 & 0xff), 16),
            (2, 0) => {
                let (a, b) = (c.r[rn as usize], v);
                let mut r = 0;
                for i in 0..4 {
                    let src = if c.ge >> i & 1 != 0 { a } else { b };
                    r |= src & 0xff << (8 * i);
                }
                r
            }
            (3, 0) => v.leading_zeros(),
            _ => return undef(c, w),
        };
        c.r[rd as usize] = r;
        return Ok(());
    }
    undef(c, w)
}

fn mul(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let (o1, o2) = (h1 >> 4 & 7, h2 >> 4 & 3);
    let (rn, ra, rd, rm) = (h1 & 15, h2 >> 12, h2 >> 8 & 15, h2 & 15);
    let (n, m) = (c.r[rn as usize], c.r[rm as usize]);
    let acc = if ra == 15 { 0 } else { c.r[ra as usize] };
    let r = match (o1, o2) {
        (0, 0) => n.wrapping_mul(m).wrapping_add(acc),
        (0, 1) => acc.wrapping_sub(n.wrapping_mul(m)),
        (1, _) => {
            let p = Cpu32::half(n, o2 & 2 != 0) * Cpu32::half(m, o2 & 1 != 0) + acc as i32 as i64;
            c.q |= ra != 15 && p != p as i32 as i64;
            p as u32
        }
        (2 | 4, 0 | 1) => {
            let (p1, p2) = c.dual_mul(n, m, o2 & 1 != 0, o1 == 4);
            let s = p1 + p2 + acc as i32 as i64;
            if o1 == 2 {
                c.q |= s != s as i32 as i64;
            }
            s as u32
        }
        (3, 0 | 1) => {
            let p = (n as i32 as i64 * Cpu32::half(m, o2 & 1 != 0)) >> 16;
            let s = p + acc as i32 as i64;
            c.q |= ra != 15 && s != s as i32 as i64;
            s as u32
        }
        (5 | 6, 0 | 1) => {
            let p = (n as i32 as i64) * (m as i32 as i64);
            let a = (acc as i64) << 32;
            let mut v = if o1 == 6 {
                a.wrapping_sub(p)
            } else {
                a.wrapping_add(p)
            };
            if o2 & 1 != 0 {
                v = v.wrapping_add(0x8000_0000);
            }
            (v >> 32) as u32
        }
        (7, 0) => {
            let mut s = acc;
            for i in 0..4 {
                s = s.wrapping_add(((n >> (8 * i)) & 0xff).abs_diff((m >> (8 * i)) & 0xff));
            }
            s
        }
        _ => return undef(c, w),
    };
    c.r[rd as usize] = r;
    Ok(())
}

fn long_mul(c: &mut Cpu32, h1: u32, h2: u32, w: u32) -> R {
    let (o1, o2) = (h1 >> 4 & 7, h2 >> 4 & 15);
    let (rn, lo, hi, rm) = (h1 & 15, h2 >> 12, h2 >> 8 & 15, h2 & 15);
    let (n, m) = (c.r[rn as usize], c.r[rm as usize]);
    let acc = ((c.r[hi as usize] as u64) << 32 | c.r[lo as usize] as u64) as i64;
    let v: i64 = match (o1, o2) {
        (0, 0) => n as i32 as i64 * m as i32 as i64,
        (1, 15) => {
            c.r[hi as usize] = if m == 0 {
                0
            } else {
                (n as i32).wrapping_div(m as i32) as u32
            };
            return Ok(());
        }
        (2, 0) => (n as u64 * m as u64) as i64,
        (3, 15) => {
            c.r[hi as usize] = n.checked_div(m).unwrap_or(0);
            return Ok(());
        }
        (4, 0) => acc.wrapping_add(n as i32 as i64 * m as i32 as i64),
        (4, 8..=11) => acc.wrapping_add(Cpu32::half(n, o2 & 2 != 0) * Cpu32::half(m, o2 & 1 != 0)),
        (4 | 5, 12 | 13) => {
            let (p1, p2) = c.dual_mul(n, m, o2 & 1 != 0, o1 == 5);
            acc.wrapping_add(p1 + p2)
        }
        (6, 0) => acc.wrapping_add((n as u64 * m as u64) as i64),
        (6, 6) => (n as u64 * m as u64)
            .wrapping_add(c.r[lo as usize] as u64)
            .wrapping_add(c.r[hi as usize] as u64) as i64,
        _ => return undef(c, w),
    };
    c.r[lo as usize] = v as u32;
    c.r[hi as usize] = (v >> 32) as u32;
    Ok(())
}

fn coproc(c: &mut Cpu32, h1: u32, w: u32) -> R {
    if h1 >> 8 & 0xef == 0xef {
        // Advanced SIMD data processing: 111U 1111 becomes A32 1111 001U.
        let u = h1 >> 12 & 1;
        return super::neon::exec(c, 0xf200_0000 | u << 24 | (w & 0x00ff_ffff));
    }
    if h1 >> 12 == 0xe {
        if w & 0x0fff_0fff == 0x0e1d_0f70 {
            let rt = w >> 12 & 15;
            let tp = c.tp;
            c.wr_load(rt, tp);
            return Ok(());
        }
        return super::vfp::exec(c, 0xe000_0000 | (w & 0x0fff_ffff));
    }
    undef(c, w)
}

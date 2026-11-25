//! Floating-point and Advanced SIMD instructions.
//!
//! Rounding follows the host default (nearest, ties to even). FPCR modes, exception flags, NaN
//! payload rules and half-precision arithmetic are not modelled. Crypto extensions are absent and
//! reported absent through `getauxval`.

use crate::cpu::{Cpu, Trap};

type R = Result<(), Trap>;

#[inline(always)]
fn bits(w: u32, lo: u32, n: u32) -> u32 {
    (w >> lo) & ((1 << n) - 1)
}
/// Mask of a lane of `8 << sz` bits.
#[inline(always)]
fn mask(sz: u32) -> u64 {
    u64::MAX >> (64 - (8 << sz))
}
/// Reads lane `i`.
#[inline(always)]
pub fn get(v: u128, i: u32, sz: u32) -> u64 {
    (v >> (i * (8 << sz))) as u64 & mask(sz)
}
/// Writes lane `i`.
#[inline(always)]
pub fn put(v: &mut u128, i: u32, sz: u32, x: u64) {
    let s = i * (8 << sz);
    *v = *v & !((mask(sz) as u128) << s) | ((x & mask(sz)) as u128) << s;
}
/// Replicates a lane.
pub fn dup(x: u64, sz: u32, q: bool) -> u128 {
    let mut v = 0;
    for i in 0..(8 << q as u32) >> sz {
        put(&mut v, i, sz, x);
    }
    v
}
#[inline(always)]
fn sg(v: u128, i: u32, sz: u32) -> i64 {
    sext(get(v, i, sz), sz)
}
#[inline(always)]
fn sext(x: u64, sz: u32) -> i64 {
    let s = 64 - (8 << sz);
    (x << s) as i64 >> s
}
/// Lane as a wide integer, signed or not.
#[inline(always)]
fn wide(v: u128, i: u32, sz: u32, u: bool) -> i128 {
    if u {
        get(v, i, sz) as i128
    } else {
        sg(v, i, sz) as i128
    }
}
fn ext(x: u64, sz: u32, u: bool) -> i128 {
    if u {
        (x & mask(sz)) as i128
    } else {
        sext(x, sz) as i128
    }
}
fn sat(x: i128, sz: u32, u: bool) -> u64 {
    let n = 8u32 << sz;
    let (lo, hi) = if u {
        (0, (1i128 << n) - 1)
    } else {
        (-(1i128 << (n - 1)), (1i128 << (n - 1)) - 1)
    };
    x.clamp(lo, hi) as u64
}
/// Shift by a signed amount with optional rounding; large shifts are well defined.
fn shl(x: i128, s: i32, round: bool) -> i128 {
    if s >= 0 {
        if s >= 64 {
            // Enough to saturate or vanish; the sign is kept for saturation.
            return x.signum() << 100;
        }
        x << s
    } else {
        let s = (-s) as u32;
        if s > 100 {
            return if round || x >= 0 { 0 } else { -1 };
        }
        (x + if round { 1i128 << (s - 1) } else { 0 }) >> s
    }
}

fn f(x: u64, dbl: bool) -> f64 {
    if dbl {
        f64::from_bits(x)
    } else {
        f32::from_bits(x as u32) as f64
    }
}
/// Applies an operation in the element's own precision.
fn fop2(a: u64, b: u64, dbl: bool, d: fn(f64, f64) -> f64, s: fn(f32, f32) -> f32) -> u64 {
    if dbl {
        d(f64::from_bits(a), f64::from_bits(b)).to_bits()
    } else {
        s(f32::from_bits(a as u32), f32::from_bits(b as u32)).to_bits() as u64
    }
}
fn fneg(a: u64, dbl: bool) -> u64 {
    a ^ if dbl { 1 << 63 } else { 1 << 31 }
}
/// # Safety
/// The processor must have FMA.
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "fma")]
unsafe fn fma_hw(a: u64, b: u64, c: u64, dbl: bool) -> u64 {
    if dbl {
        f64::from_bits(a)
            .mul_add(f64::from_bits(b), f64::from_bits(c))
            .to_bits()
    } else {
        f32::from_bits(a as u32)
            .mul_add(f32::from_bits(b as u32), f32::from_bits(c as u32))
            .to_bits() as u64
    }
}
/// # Safety
/// The processor must have FMA.
#[cfg(target_arch = "x86_64")]
#[target_feature(enable = "fma")]
unsafe fn fma4(a: [f32; 4], b: [f32; 4], c: [f32; 4]) -> [f32; 4] {
    std::array::from_fn(|i| a[i].mul_add(b[i], c[i]))
}
fn f4(v: u128) -> [f32; 4] {
    std::array::from_fn(|i| f32::from_bits((v >> (32 * i)) as u32))
}
fn u4(v: [f32; 4]) -> u128 {
    i4(v.map(f32::to_bits))
}
fn w4(v: u128) -> [u32; 4] {
    std::array::from_fn(|i| (v >> (32 * i)) as u32)
}
fn i4(v: [u32; 4]) -> u128 {
    v[0] as u128 | (v[1] as u128) << 32 | (v[2] as u128) << 64 | (v[3] as u128) << 96
}
fn h8(v: u128) -> [u16; 8] {
    std::array::from_fn(|i| (v >> (16 * i)) as u16)
}
fn i8x(v: [u16; 8]) -> u128 {
    let b: [u8; 16] = std::array::from_fn(|i| v[i / 2].to_le_bytes()[i % 2]);
    u128::from_le_bytes(b)
}
/// The most common vector arithmetic, without the general lane code. False if `w` is another.
#[inline(always)]
fn fast(c: &mut Cpu, w: u32) -> bool {
    if w & 0x8e20_0400 == 0x0e20_0400 && w & 0x1000_0000 == 0 {
        let (n, m) = (c.v[bits(w, 5, 5) as usize], c.v[bits(w, 16, 5) as usize]);
        let d = (w & 31) as usize;
        let r = match w & 0xbfe0_fc00 {
            0x0e20_d400 => u4(zip(f4(n), f4(m), |x, y| x + y)),
            0x0ea0_d400 => u4(zip(f4(n), f4(m), |x, y| x - y)),
            0x2e20_dc00 => u4(zip(f4(n), f4(m), |x, y| x * y)),
            0x0e20_cc00 | 0x0ea0_cc00 => {
                #[cfg(target_arch = "x86_64")]
                if std::arch::is_x86_feature_detected!("fma") {
                    let x = if w & 0x0080_0000 != 0 {
                        f4(n).map(|v| -v)
                    } else {
                        f4(n)
                    };
                    // SAFETY: the processor has FMA.
                    let r = u4(unsafe { fma4(x, f4(m), f4(c.v[d])) });
                    c.v[d] = if w >> 30 & 1 != 0 {
                        r
                    } else {
                        r & u64::MAX as u128
                    };
                    return true;
                }
                return false;
            }
            0x0ea0_8400 => i4(zip(w4(n), w4(m), u32::wrapping_add)),
            0x2ea0_8400 => i4(zip(w4(n), w4(m), u32::wrapping_sub)),
            0x0ea0_9c00 => i4(zip(w4(n), w4(m), u32::wrapping_mul)),
            0x0e60_8400 => i8x(zip(h8(n), h8(m), u16::wrapping_add)),
            0x2e60_8400 => i8x(zip(h8(n), h8(m), u16::wrapping_sub)),
            0x0e60_9c00 => i8x(zip(h8(n), h8(m), u16::wrapping_mul)),
            0x0e20_1c00 => n & m,
            0x0e60_1c00 => n & !m,
            0x0ea0_1c00 => n | m,
            0x2e20_1c00 => n ^ m,
            0x2e60_1c00 => m ^ ((m ^ n) & c.v[d]),
            _ => return false,
        };
        c.v[d] = if w >> 30 & 1 != 0 {
            r
        } else {
            r & u64::MAX as u128
        };
        return true;
    }
    #[cfg(target_arch = "x86_64")]
    if matches!(w & 0xbfc0_f400, 0x0f80_1000 | 0x0f80_5000 | 0x0f80_9000)
        && std::arch::is_x86_feature_detected!("fma")
    {
        let i = bits(w, 11, 1) << 1 | bits(w, 21, 1);
        let e = f4(c.v[bits(w, 16, 5) as usize])[i as usize];
        let (x, d) = (f4(c.v[bits(w, 5, 5) as usize]), (w & 31) as usize);
        let r = match bits(w, 12, 4) {
            9 => u4(x.map(|v| v * e)),
            k => {
                let x = if k == 5 { x.map(|v| -v) } else { x };
                // SAFETY: the processor has FMA.
                u4(unsafe { fma4(x, [e; 4], f4(c.v[d])) })
            }
        };
        c.v[d] = if w >> 30 & 1 != 0 {
            r
        } else {
            r & u64::MAX as u128
        };
        return true;
    }
    false
}
#[inline(always)]
fn zip<T: Copy, const N: usize>(a: [T; N], b: [T; N], f: impl Fn(T, T) -> T) -> [T; N] {
    std::array::from_fn(|i| f(a[i], b[i]))
}
fn fma(a: u64, b: u64, c: u64, dbl: bool) -> u64 {
    #[cfg(target_arch = "x86_64")]
    if std::arch::is_x86_feature_detected!("fma") {
        // SAFETY: the processor has FMA.
        return unsafe { fma_hw(a, b, c, dbl) };
    }
    if dbl {
        f64::from_bits(a)
            .mul_add(f64::from_bits(b), f64::from_bits(c))
            .to_bits()
    } else {
        f32::from_bits(a as u32)
            .mul_add(f32::from_bits(b as u32), f32::from_bits(c as u32))
            .to_bits() as u64
    }
}
fn from_f64(x: f64, dbl: bool) -> u64 {
    if dbl {
        x.to_bits()
    } else {
        (x as f32).to_bits() as u64
    }
}
/// Minimum or maximum. `num` ignores a quiet NaN operand.
fn minmax(a: u64, b: u64, dbl: bool, max: bool, num: bool) -> u64 {
    let (x, y) = (f(a, dbl), f(b, dbl));
    if x.is_nan() || y.is_nan() {
        return match (num, x.is_nan(), y.is_nan()) {
            (true, true, false) => b,
            (true, false, true) => a,
            (_, true, _) => a,
            _ => b,
        };
    }
    if x == y {
        // Distinguishes -0 from +0.
        let neg = x.is_sign_negative();
        return if neg == max { b } else { a };
    }
    if (x > y) == max {
        a
    } else {
        b
    }
}
/// Rounds: 0 nearest even, 1 up, 2 down, 3 to zero, 4 nearest away.
fn round(x: f64, mode: u32) -> f64 {
    match mode {
        0 => x.round_ties_even(),
        1 => x.ceil(),
        2 => x.floor(),
        3 => x.trunc(),
        _ => x.round(),
    }
}
/// Float to integer with saturation; NaN gives 0.
fn to_int(x: f64, u: bool, sf: bool) -> u64 {
    match (u, sf) {
        (false, true) => x as i64 as u64,
        (true, true) => x as u64,
        (false, false) => x as i32 as u32 as u64,
        (true, false) => x as u32 as u64,
    }
}
fn from_int(x: u64, u: bool, sf: bool, dbl: bool, frac: u32) -> u64 {
    let k = (-(frac as f64)).exp2();
    match (u, sf, dbl) {
        (false, true, true) => (x as i64 as f64 * k).to_bits(),
        (true, true, true) => (x as f64 * k).to_bits(),
        (false, false, true) => (x as i32 as f64 * k).to_bits(),
        (true, false, true) => (x as u32 as f64 * k).to_bits(),
        (false, true, false) => (x as i64 as f32 * k as f32).to_bits() as u64,
        (true, true, false) => (x as f32 * k as f32).to_bits() as u64,
        (false, false, false) => (x as i32 as f32 * k as f32).to_bits() as u64,
        (true, false, false) => (x as u32 as f32 * k as f32).to_bits() as u64,
    }
}
fn half_to_f64(h: u16) -> f64 {
    let (s, e, m) = (h >> 15, (h >> 10 & 31) as i32, (h & 0x3ff) as f64);
    let v = match e {
        0 => m * (-24f64).exp2(),
        31 if m == 0.0 => f64::INFINITY,
        31 => f64::NAN,
        _ => (1024.0 + m) * ((e - 25) as f64).exp2(),
    };
    if s != 0 {
        -v
    } else {
        v
    }
}
fn f64_to_half(x: f64) -> u16 {
    let s = (x.is_sign_negative() as u16) << 15;
    let a = x.abs();
    if a.is_nan() {
        return s | 0x7e00;
    }
    if a >= 65520.0 {
        return s | 0x7c00;
    }
    if a < (-14f64).exp2() {
        return s | (a * 24f64.exp2()).round_ties_even() as u16;
    }
    let e = a.log2().floor() as i32;
    let e = if (e as f64).exp2() > a { e - 1 } else { e };
    let m = (a * ((10 - e) as f64).exp2()).round_ties_even() as u16;
    s | (((e + 15) as u16) << 10).wrapping_add(m - 1024)
}
fn imm8(v: u32) -> f64 {
    let m = 16.0 + (v & 15) as f64;
    let e = (v >> 4 & 7) as i32;
    let e = if e & 4 != 0 { e - 7 } else { e + 1 };
    let x = m / 16.0 * (e as f64).exp2();
    if v & 0x80 != 0 {
        -x
    } else {
        x
    }
}
fn recip_est(x: f64, sqrt: bool) -> f64 {
    // 8-bit estimate, as the architecture's tables give; refined by FRECPS/FRSQRTS steps.
    let y = if sqrt { 1.0 / x.sqrt() } else { 1.0 / x };
    if !y.is_finite() || y == 0.0 {
        return y;
    }
    let e = y.abs().log2().floor();
    let k = (8.0 - e).exp2();
    (y * k).round() / k
}

/// Executes a SIMD or floating-point instruction.
pub fn exec(c: &mut Cpu, w: u32) -> R {
    if fast(c, w) {
        return Ok(());
    }
    match w >> 24 & 0xff {
        0x1e | 0x9e => return scalar_fp(c, w),
        0x1f => {
            let dbl = match bits(w, 22, 2) {
                0 => false,
                1 => true,
                _ => return und(w),
            };
            let g = |n: u32| c.v[n as usize] as u64;
            let (mut a, b, mut k) = (g(bits(w, 5, 5)), g(bits(w, 16, 5)), g(bits(w, 10, 5)));
            let (o1, o0) = (w >> 21 & 1, w >> 15 & 1);
            if o1 != o0 {
                a = fneg(a, dbl);
            }
            if o1 != 0 {
                k = fneg(k, dbl);
            }
            c.v[(w & 31) as usize] = fma(a, b, k, dbl) as u128;
            return Ok(());
        }
        _ => {}
    }
    if w >> 31 != 0 {
        return und(w);
    }
    let scalar = w >> 28 & 1 != 0;
    if w >> 24 & 1 == 0 {
        if w >> 21 & 1 != 0 {
            match bits(w, 10, 2) {
                1 | 3 => three_same(c, w, scalar),
                0 => three_diff(c, w, scalar),
                _ if bits(w, 17, 4) == 0 => misc(c, w, scalar),
                _ if bits(w, 17, 4) == 8 && scalar => pairwise(c, w),
                _ if bits(w, 17, 4) == 8 => across(c, w),
                _ => und(w),
            }
        } else if w >> 10 & 1 != 0 {
            if w >> 15 & 1 != 0 {
                three_extra(c, w, scalar)
            } else if bits(w, 21, 3) == 0 {
                copy(c, w, scalar)
            } else {
                und(w)
            }
        } else if w >> 15 & 1 != 0 || scalar {
            und(w)
        } else if w >> 29 & 1 != 0 {
            // EXT
            let (q, i) = (w >> 30 & 1, bits(w, 11, 4));
            let (n, m) = (c.v[bits(w, 5, 5) as usize], c.v[bits(w, 16, 5) as usize]);
            c.v[(w & 31) as usize] = if q != 0 {
                if i == 0 {
                    n
                } else {
                    n >> (8 * i) | m << (128 - 8 * i)
                }
            } else {
                let both = n as u64 as u128 | (m as u64 as u128) << 64;
                both >> (8 * (i & 7)) & u64::MAX as u128
            };
            Ok(())
        } else if w >> 11 & 1 != 0 {
            permute(c, w)
        } else {
            table(c, w)
        }
    } else if w >> 10 & 1 != 0 {
        if bits(w, 19, 4) == 0 {
            if scalar {
                return und(w);
            }
            mod_imm(c, w)
        } else {
            shift_imm(c, w, scalar)
        }
    } else {
        by_element(c, w, scalar)
    }
}

#[cold]
fn und(w: u32) -> R {
    Err(Trap::Undefined(w, 0))
}

fn scalar_fp(c: &mut Cpu, w: u32) -> R {
    let (d, n, m) = ((w & 31) as usize, bits(w, 5, 5), bits(w, 16, 5));
    let (ty, sf) = (bits(w, 22, 2), w >> 31 != 0);
    let dbl = ty == 1;
    let a = c.v[n as usize] as u64;
    let b = c.v[m as usize] as u64;
    if w >> 21 & 1 == 0 {
        // Fixed point.
        let frac = 64 - bits(w, 10, 6);
        if ty > 1 {
            return und(w);
        }
        match bits(w, 16, 5) {
            2 | 3 => {
                let u = bits(w, 16, 5) == 3;
                c.v[d] = from_int(c.r(n), u, sf, dbl, frac) as u128;
            }
            24 | 25 => {
                let x = f(a, dbl) * (frac as f64).exp2();
                set(c, w & 31, to_int(x, bits(w, 16, 5) == 25, sf));
            }
            _ => return und(w),
        }
        return Ok(());
    }
    match bits(w, 10, 2) {
        1..=3 if ty > 1 => return und(w),
        1 => {
            if c.cond(bits(w, 12, 4)) {
                fcmp(c, f(a, dbl), f(b, dbl));
            } else {
                c.nzcv = [3, 2, 1, 0].map(|k| w >> k & 1 != 0);
            }
        }
        2 => {
            let r = match bits(w, 12, 4) {
                0 => fop2(a, b, dbl, |x, y| x * y, |x, y| x * y),
                1 => fop2(a, b, dbl, |x, y| x / y, |x, y| x / y),
                2 => fop2(a, b, dbl, |x, y| x + y, |x, y| x + y),
                3 => fop2(a, b, dbl, |x, y| x - y, |x, y| x - y),
                4 => minmax(a, b, dbl, true, false),
                5 => minmax(a, b, dbl, false, false),
                6 => minmax(a, b, dbl, true, true),
                7 => minmax(a, b, dbl, false, true),
                8 => fneg(fop2(a, b, dbl, |x, y| x * y, |x, y| x * y), dbl),
                _ => return und(w),
            };
            c.v[d] = fp(r, dbl);
        }
        3 => {
            let r = if c.cond(bits(w, 12, 4)) { a } else { b };
            c.v[d] = fp(r, dbl);
        }
        _ if w >> 12 & 1 != 0 => {
            if ty > 1 {
                return und(w);
            }
            c.v[d] = from_f64(imm8(bits(w, 13, 8)), dbl) as u128;
        }
        _ if w >> 13 & 1 != 0 => {
            if ty > 1 {
                return und(w);
            }
            let y = if w >> 3 & 1 != 0 { 0.0 } else { f(b, dbl) };
            fcmp(c, f(a, dbl), y);
        }
        _ if w >> 14 & 1 != 0 => {
            let op = bits(w, 15, 6);
            if let 4 | 5 | 7 = op {
                let x = match ty {
                    3 => half_to_f64(a as u16),
                    t => f(a, t == 1),
                };
                c.v[d] = match op {
                    4 => (x as f32).to_bits() as u128,
                    5 => x.to_bits() as u128,
                    _ => f64_to_half(x) as u128,
                };
                return Ok(());
            }
            if ty > 1 {
                return und(w);
            }
            let neg = if dbl { 1u64 << 63 } else { 1 << 31 };
            c.v[d] = fp(
                match op {
                    0 => a,
                    1 => a & !neg,
                    2 => a ^ neg,
                    3 if dbl => f64::from_bits(a).sqrt().to_bits(),
                    3 => f32::from_bits(a as u32).sqrt().to_bits() as u64,
                    8 => from_f64(round(f(a, dbl), 0), dbl),
                    9 => from_f64(round(f(a, dbl), 1), dbl),
                    10 => from_f64(round(f(a, dbl), 2), dbl),
                    11 => from_f64(round(f(a, dbl), 3), dbl),
                    12 => from_f64(round(f(a, dbl), 4), dbl),
                    14 | 15 => from_f64(round(f(a, dbl), 0), dbl),
                    _ => return und(w),
                },
                dbl,
            );
        }
        _ => {
            let (rm, op) = (bits(w, 19, 2), bits(w, 16, 3));
            match (rm, op, ty) {
                (0, 2 | 3, 0 | 1) => c.v[d] = from_int(c.r(n), op == 3, sf, dbl, 0) as u128,
                (0, 4 | 5, 0 | 1) => {
                    set(c, w & 31, to_int(round(f(a, dbl), 4), op == 5, sf));
                }
                (_, 0 | 1, 0 | 1) => {
                    set(c, w & 31, to_int(round(f(a, dbl), rm), op == 1, sf));
                }
                (0, 6, _) => {
                    let x = match ty {
                        0 => a as u32 as u64,
                        1 => a,
                        3 => a as u16 as u64,
                        _ => return und(w),
                    };
                    set(c, w & 31, x);
                }
                (0, 7, _) => {
                    let x = c.r(n);
                    c.v[d] = match ty {
                        0 => x as u32 as u128,
                        1 => x as u128,
                        3 => x as u16 as u128,
                        _ => return und(w),
                    };
                }
                (1, 6, 2) => set(c, w & 31, (c.v[n as usize] >> 64) as u64),
                (1, 7, 2) => {
                    let x = c.r(n);
                    c.v[d] = c.v[d] as u64 as u128 | (x as u128) << 64;
                }
                (3, 6, 1) => set(c, w & 31, f(a, true) as i64 as u32 as u64),
                _ => return und(w),
            }
        }
    }
    Ok(())
}
fn set(c: &mut Cpu, n: u32, v: u64) {
    if n != 31 {
        c.x[n as usize] = v;
    }
}
fn fp(r: u64, dbl: bool) -> u128 {
    if dbl {
        r as u128
    } else {
        r as u32 as u128
    }
}
fn fcmp(c: &mut Cpu, a: f64, b: f64) {
    c.nzcv = if a.is_nan() || b.is_nan() {
        [false, false, true, true]
    } else if a == b {
        [false, true, true, false]
    } else if a < b {
        [true, false, false, false]
    } else {
        [false, false, true, false]
    };
}

/// Number of lanes for a vector or scalar operation.
fn lanes(w: u32, sz: u32, scalar: bool) -> u32 {
    if scalar {
        1
    } else {
        (8 << (w >> 30 & 1)) >> sz
    }
}

fn three_same(c: &mut Cpu, w: u32, scalar: bool) -> R {
    let (d, u, size, op) = (
        (w & 31) as usize,
        w >> 29 & 1 != 0,
        bits(w, 22, 2),
        bits(w, 11, 5),
    );
    let (n, m) = (c.v[bits(w, 5, 5) as usize], c.v[bits(w, 16, 5) as usize]);
    let old = c.v[d];
    let q = w >> 30 & 1 != 0;
    if op == 3 {
        let r = match (u, size) {
            (false, 0) => n & m,
            (false, 1) => n & !m,
            (false, 2) => n | m,
            (false, _) => n | !m,
            (true, 0) => n ^ m,
            (true, 1) => old & n | !old & m, // BSL
            (true, 2) => m & n | !m & old,   // BIT
            (true, _) => m & old | !m & n,   // BIF
        };
        c.v[d] = if q { r } else { r as u64 as u128 };
        return Ok(());
    }
    let mut r = 0u128;
    if op >= 24 {
        let (dbl, a) = (size & 1 != 0, size >> 1);
        let sz = 2 + dbl as u32;
        let cnt = lanes(w, sz, scalar);
        let pair = u && matches!((op, a), (24, _) | (26, 0) | (30, _));
        for i in 0..cnt {
            let (x, y) = if pair {
                let k = 2 * i;
                if k < cnt {
                    (get(n, k, sz), get(n, k + 1, sz))
                } else {
                    (get(m, k - cnt, sz), get(m, k - cnt + 1, sz))
                }
            } else {
                (get(n, i, sz), get(m, i, sz))
            };
            let t = |b: bool| if b { mask(sz) } else { 0 };
            let (fx, fy) = (f(x, dbl), f(y, dbl));
            let o = get(old, i, sz);
            let v = match (u, a, op) {
                (_, _, 24) => minmax(x, y, dbl, a == 0, true),
                (false, 0, 25) => fma(x, y, o, dbl),
                (false, 1, 25) => fma(fneg(x, dbl), y, o, dbl),
                (_, 0, 26) => fop2(x, y, dbl, |x, y| x + y, |x, y| x + y),
                (false, 1, 26) => fop2(x, y, dbl, |x, y| x - y, |x, y| x - y),
                (true, 1, 26) => fop2(x, y, dbl, |x, y| (x - y).abs(), |x, y| (x - y).abs()),
                (false, 0, 27) => {
                    if fx == 0.0 && fy.is_infinite() || fx.is_infinite() && fy == 0.0 {
                        from_f64(2f64.copysign(fx.signum() * fy.signum()), dbl)
                    } else {
                        fop2(x, y, dbl, |x, y| x * y, |x, y| x * y)
                    }
                }
                (true, 0, 27) => fop2(x, y, dbl, |x, y| x * y, |x, y| x * y),
                (false, 0, 28) => t(fx == fy),
                (true, 0, 28) => t(fx >= fy),
                (true, 1, 28) => t(fx > fy),
                (true, 0, 29) => t(fx.abs() >= fy.abs()),
                (true, 1, 29) => t(fx.abs() > fy.abs()),
                (_, _, 30) => minmax(x, y, dbl, a == 0, false),
                (true, 0, 31) => fop2(x, y, dbl, |x, y| x / y, |x, y| x / y),
                (false, 0, 31) => fma(fneg(x, dbl), y, from_f64(2.0, dbl), dbl),
                (false, 1, 31) => {
                    let p = fma(fneg(x, dbl), y, from_f64(3.0, dbl), dbl);
                    fop2(p, p, dbl, |x, _| x / 2.0, |x, _| x / 2.0)
                }
                _ => return und(w),
            };
            put(&mut r, i, sz, v);
        }
        c.v[d] = r;
        return Ok(());
    }
    let cnt = lanes(w, size, scalar);
    for i in 0..cnt {
        let (a, b) = (wide(n, i, size, u), wide(m, i, size, u));
        let o = get(old, i, size);
        let pair = |v: u128, k: u32| wide(v, k, size, u);
        let pr = |g: fn(i128, i128) -> i128| {
            let k = 2 * i;
            if k < cnt {
                g(pair(n, k), pair(n, k + 1))
            } else {
                g(pair(m, k - cnt), pair(m, k - cnt + 1))
            }
        };
        let t = |b: bool| if b { u64::MAX } else { 0 };
        let amount = || get(m, i, size) as i8 as i32;
        let v = match op {
            0 => ((a + b) >> 1) as u64,
            1 => sat(a + b, size, u),
            2 => ((a + b + 1) >> 1) as u64,
            4 => ((a - b) >> 1) as u64,
            5 => sat(a - b, size, u),
            6 => t(a > b),
            7 => t(a >= b),
            8 => shl(a, amount(), false) as u64,
            9 => sat(shl(a, amount(), false), size, u),
            10 => shl(a, amount(), true) as u64,
            11 => sat(shl(a, amount(), true), size, u),
            12 => a.max(b) as u64,
            13 => a.min(b) as u64,
            14 => (a - b).unsigned_abs() as u64,
            15 => o.wrapping_add((a - b).unsigned_abs() as u64),
            16 if u => (a - b) as u64,
            16 => (a + b) as u64,
            17 if u => t(a == b),
            17 => t(get(n, i, size) & get(m, i, size) != 0),
            18 if u => o.wrapping_sub((a * b) as u64),
            18 => o.wrapping_add((a * b) as u64),
            19 if u => {
                let mut p = 0;
                for k in 0..8 {
                    if b >> k & 1 != 0 {
                        p ^= (a as u64) << k;
                    }
                }
                p
            }
            19 => (a * b) as u64,
            20 => pr(i128::max) as u64,
            21 => pr(i128::min) as u64,
            22 => {
                let (a, b) = (sg(n, i, size) as i128, sg(m, i, size) as i128);
                let rnd = if u { 1i128 << ((8 << size) - 1) } else { 0 };
                sat((2 * a * b + rnd) >> (8 << size), size, false)
            }
            23 => pr(|x, y| x + y) as u64,
            _ => return und(w),
        };
        put(&mut r, i, size, v);
    }
    c.v[d] = r;
    Ok(())
}

fn three_extra(c: &mut Cpu, w: u32, scalar: bool) -> R {
    let (d, u, size, op) = (
        (w & 31) as usize,
        w >> 29 & 1 != 0,
        bits(w, 22, 2),
        bits(w, 11, 4),
    );
    let (n, m) = (c.v[bits(w, 5, 5) as usize], c.v[bits(w, 16, 5) as usize]);
    let old = c.v[d];
    let mut r = 0;
    match (op, u) {
        (2, _) if !scalar && size == 2 => {
            for i in 0..lanes(w, 2, false) {
                let s: i128 = (0..4)
                    .map(|k| wide(n, 4 * i + k, 0, u) * wide(m, 4 * i + k, 0, u))
                    .sum();
                put(&mut r, i, 2, get(old, i, 2).wrapping_add(s as u64));
            }
        }
        (0 | 1, true) => {
            for i in 0..lanes(w, size, scalar) {
                let p = 2 * sg(n, i, size) as i128 * sg(m, i, size) as i128;
                let acc = (sg(old, i, size) as i128) << (8 << size);
                let x = if op == 0 { acc + p } else { acc - p };
                let x = (x + (1i128 << ((8 << size) - 1))) >> (8 << size);
                put(&mut r, i, size, sat(x, size, false));
            }
        }
        _ => return und(w),
    }
    c.v[d] = r;
    Ok(())
}

fn three_diff(c: &mut Cpu, w: u32, scalar: bool) -> R {
    let (d, u, size, op) = (
        (w & 31) as usize,
        w >> 29 & 1 != 0,
        bits(w, 22, 2),
        bits(w, 12, 4),
    );
    let (mut n, mut m) = (c.v[bits(w, 5, 5) as usize], c.v[bits(w, 16, 5) as usize]);
    let (q, old) = (w >> 30 & 1 != 0 && !scalar, c.v[d]);
    let narrow = matches!(op, 4 | 6);
    if q && !narrow {
        m >>= 64;
        if !matches!(op, 1 | 3) {
            n >>= 64;
        }
    }
    if op == 14 && size == 3 || size == 3 && op != 14 {
        if op != 14 {
            return und(w);
        }
        let (a, b) = (n as u64, m as u64);
        let mut p = 0u128;
        for k in 0..64 {
            if b >> k & 1 != 0 {
                p ^= (a as u128) << k;
            }
        }
        c.v[d] = p;
        return Ok(());
    }
    let cnt = if scalar { 1 } else { 8 >> size };
    let mut r = 0u128;
    for i in 0..cnt {
        let (a, b) = (wide(n, i, size, u), wide(m, i, size, u));
        let w2 = |v: u128| wide(v, i, size + 1, u);
        let o = wide(old, i, size + 1, u);
        let dbl = || sat(2 * a * b, size + 1, false) as i64 as i128;
        let v: i128 = match op {
            0 => a + b,
            1 => w2(n) + b,
            2 => a - b,
            3 => w2(n) - b,
            4 | 6 => {
                let (x, y) = (w2(n), w2(m));
                let s = if op == 4 { x + y } else { x - y };
                let rnd = if u { 1i128 << ((8 << size) - 1) } else { 0 };
                (s + rnd) >> (8 << size)
            }
            5 => o + (a - b).abs(),
            7 => (a - b).abs(),
            8 => o + a * b,
            9 if !u => sat(ext(o as u64, size + 1, false) + dbl(), size + 1, false) as i128,
            10 => o - a * b,
            11 if !u => sat(ext(o as u64, size + 1, false) - dbl(), size + 1, false) as i128,
            12 => a * b,
            13 if !u => dbl(),
            14 if size == 0 => {
                let mut p = 0u64;
                for k in 0..8 {
                    if get(m, i, 0) >> k & 1 != 0 {
                        p ^= get(n, i, 0) << k;
                    }
                }
                p as i128
            }
            _ => return und(w),
        };
        put(&mut r, i, if narrow { size } else { size + 1 }, v as u64);
    }
    c.v[d] = match (narrow, q) {
        (true, true) => old as u64 as u128 | r << 64,
        _ => r,
    };
    Ok(())
}

fn misc(c: &mut Cpu, w: u32, scalar: bool) -> R {
    let (d, u, size, op) = (
        (w & 31) as usize,
        w >> 29 & 1 != 0,
        bits(w, 22, 2),
        bits(w, 12, 5),
    );
    let (n, old, q) = (c.v[bits(w, 5, 5) as usize], c.v[d], w >> 30 & 1 != 0);
    let mut r = 0u128;
    // Narrowing and widening.
    match (op, u) {
        (18, _) | (20, _) if !(op == 18 && !u && scalar) => {
            for i in 0..if scalar { 1 } else { 8 >> size } {
                let v = match (op, u) {
                    (18, false) => get(n, i, size + 1),
                    (18, true) => sat(sg(n, i, size + 1) as i128, size, true),
                    _ => sat(wide(n, i, size + 1, u), size, u),
                };
                put(&mut r, i, size, v);
            }
            c.v[d] = if q && !scalar {
                old as u64 as u128 | r << 64
            } else {
                r
            };
            return Ok(());
        }
        (19, true) => {
            let s = if q { n >> 64 } else { n };
            for i in 0..8 >> size {
                put(&mut r, i, size + 1, get(s, i, size) << (8 << size));
            }
            c.v[d] = r;
            return Ok(());
        }
        (22, false) | (22, true) => {
            for i in 0..if scalar { 1 } else { 4 >> (size & 1) } {
                let v = if size & 1 != 0 {
                    (f64::from_bits(get(n, i, 3)) as f32).to_bits() as u64
                } else {
                    f64_to_half(f(get(n, i, 2), false)) as u64
                };
                put(&mut r, i, 1 + (size & 1), v);
            }
            c.v[d] = if q && !scalar {
                old as u64 as u128 | r << 64
            } else {
                r
            };
            return Ok(());
        }
        (23, false) => {
            let s = if q { n >> 64 } else { n };
            for i in 0..4 >> (size & 1) {
                if size & 1 != 0 {
                    put(&mut r, i, 3, f(get(s, i, 2), false).to_bits());
                } else {
                    let x = half_to_f64(get(s, i, 1) as u16) as f32;
                    put(&mut r, i, 2, x.to_bits() as u64);
                }
            }
            c.v[d] = r;
            return Ok(());
        }
        _ => {}
    }
    let fpop = matches!(op, 12..=15 | 24..=31);
    if fpop {
        let (dbl, a) = (size & 1 != 0, size >> 1);
        let sz = 2 + dbl as u32;
        for i in 0..lanes(w, sz, scalar) {
            let x = get(n, i, sz);
            let y = f(x, dbl);
            let t = |b: bool| if b { mask(sz) } else { 0 };
            let ri = |m: u32| from_f64(round(y, m), dbl);
            let ti = |m: u32, u: bool| to_int(round(y, m), u, dbl);
            let sign = if dbl { 1u64 << 63 } else { 1 << 31 };
            let v = match (u, a, op) {
                (false, 1, 12) => t(y > 0.0),
                (false, 1, 13) => t(y == 0.0),
                (false, 1, 14) => t(y < 0.0),
                (false, 1, 15) => x & !sign,
                (true, 1, 12) => t(y >= 0.0),
                (true, 1, 13) => t(y <= 0.0),
                (true, 1, 15) => x ^ sign,
                (false, 0, 24) => ri(0),
                (false, 0, 25) => ri(2),
                (false, 1, 24) => ri(1),
                (false, 1, 25) => ri(3),
                (true, 0, 24) => ri(4),
                (true, _, 25) => ri(0),
                (_, 0, 26) => ti(0, u),
                (_, 0, 27) => ti(2, u),
                (_, 0, 28) => ti(4, u),
                (_, 1, 26) => ti(1, u),
                (_, 1, 27) => ti(3, u),
                (_, 0, 29) => from_int(x, u, dbl, dbl, 0),
                (false, 1, 29) => from_f64(recip_est(y, false), dbl),
                (true, 1, 29) => from_f64(recip_est(y, true), dbl),
                (true, 1, 31) if dbl => y.sqrt().to_bits(),
                (true, 1, 31) => (y as f32).sqrt().to_bits() as u64,
                _ => return und(w),
            };
            put(&mut r, i, sz, v);
        }
        c.v[d] = r;
        return Ok(());
    }
    match (op, u) {
        (0, false) | (0, true) | (1, false) => {
            // REV64, REV32, REV16: reverse `8 << size`-bit elements inside a container.
            let cont = match (op, u) {
                (0, false) => 3,
                (0, true) => 2,
                _ => 1,
            };
            let per = 1 << (cont - size.min(cont));
            for i in 0..lanes(w, size, false) {
                put(&mut r, i ^ (per - 1), size, get(n, i, size));
            }
        }
        (2, _) | (6, _) => {
            for i in 0..lanes(w, size + 1, false) {
                let s = wide(n, 2 * i, size, u) + wide(n, 2 * i + 1, size, u);
                let o = if op == 6 { get(old, i, size + 1) } else { 0 };
                put(&mut r, i, size + 1, o.wrapping_add(s as u64));
            }
        }
        (5, true) => {
            for i in 0..lanes(w, 0, false) {
                let x = get(n, i, 0) as u8;
                let v = if size == 0 { !x } else { x.reverse_bits() };
                put(&mut r, i, 0, v as u64);
            }
        }
        (5, false) => {
            for i in 0..lanes(w, 0, false) {
                put(&mut r, i, 0, get(n, i, 0).count_ones() as u64);
            }
        }
        _ => {
            for i in 0..lanes(w, size, scalar) {
                let x = get(n, i, size);
                let s = sg(n, i, size);
                let t = |b: bool| if b { u64::MAX } else { 0 };
                let width = 8u32 << size;
                let v = match (op, u) {
                    (3, _) => {
                        let o = wide(old, i, size, u);
                        sat(o + wide(n, i, size, !u), size, u)
                    }
                    (4, true) => x.leading_zeros() as u64 - (64 - width) as u64,
                    (4, false) => {
                        let y = ((s ^ (s >> 1)) as u64 & mask(size)).leading_zeros();
                        (y - (64 - width) - 1) as u64
                    }
                    (7, false) => sat((s as i128).abs(), size, false),
                    (7, true) => sat(-(s as i128), size, false),
                    (8, false) => t(s > 0),
                    (8, true) => t(s >= 0),
                    (9, false) => t(s == 0),
                    (9, true) => t(s <= 0),
                    (10, false) => t(s < 0),
                    (11, false) => s.unsigned_abs(),
                    (11, true) => (s as u64).wrapping_neg(),
                    _ => return und(w),
                };
                put(&mut r, i, size, v);
            }
        }
    }
    c.v[d] = r;
    Ok(())
}

fn pairwise(c: &mut Cpu, w: u32) -> R {
    let (d, u, size, op) = (
        (w & 31) as usize,
        w >> 29 & 1 != 0,
        bits(w, 22, 2),
        bits(w, 12, 5),
    );
    let n = c.v[bits(w, 5, 5) as usize];
    if !u {
        if op != 27 || size != 3 {
            return und(w);
        }
        c.v[d] = (n as u64).wrapping_add((n >> 64) as u64) as u128;
        return Ok(());
    }
    let dbl = size & 1 != 0;
    let sz = 2 + dbl as u32;
    let (x, y) = (get(n, 0, sz), get(n, 1, sz));
    let max = size >> 1 == 0;
    c.v[d] = match op {
        12 => minmax(x, y, dbl, max, true),
        13 => fop2(x, y, dbl, |x, y| x + y, |x, y| x + y),
        15 => minmax(x, y, dbl, max, false),
        _ => return und(w),
    } as u128;
    Ok(())
}

fn across(c: &mut Cpu, w: u32) -> R {
    let (d, u, size, op) = (
        (w & 31) as usize,
        w >> 29 & 1 != 0,
        bits(w, 22, 2),
        bits(w, 12, 5),
    );
    let n = c.v[bits(w, 5, 5) as usize];
    if matches!(op, 12 | 15) {
        if !u {
            return und(w);
        }
        let g = |i| get(n, i, 2);
        let mm = |a, b| minmax(a, b, false, size >> 1 == 0, op == 12);
        c.v[d] = mm(mm(g(0), g(1)), mm(g(2), g(3))) as u128;
        return Ok(());
    }
    let it = (0..lanes(w, size, false)).map(|i| wide(n, i, size, u));
    let (v, out) = match (op, u) {
        (3, _) => (it.sum(), size + 1),
        (10, _) => (it.max().unwrap_or(0), size),
        (26, _) => (it.min().unwrap_or(0), size),
        (27, false) => (it.sum(), size),
        _ => return und(w),
    };
    c.v[d] = (v as u64 & mask(out)) as u128;
    Ok(())
}

fn copy(c: &mut Cpu, w: u32, scalar: bool) -> R {
    let (d, q, i5, i4) = (
        (w & 31) as usize,
        w >> 30 & 1 != 0,
        bits(w, 16, 5),
        bits(w, 11, 4),
    );
    let rn = bits(w, 5, 5);
    if i5 & 15 == 0 {
        return und(w);
    }
    let sz = i5.trailing_zeros();
    let idx = i5 >> (sz + 1);
    let n = c.v[rn as usize];
    if w >> 29 & 1 != 0 {
        // INS (element)
        let v = get(n, i4 >> sz, sz);
        put(&mut c.v[d], idx, sz, v);
        return Ok(());
    }
    match i4 {
        0 if scalar => c.v[d] = get(n, idx, sz) as u128,
        0 => c.v[d] = dup(get(n, idx, sz), sz, q),
        1 => c.v[d] = dup(c.r(rn), sz, q),
        3 => {
            let x = c.r(rn);
            put(&mut c.v[d], idx, sz, x);
        }
        5 => {
            let x = sg(n, idx, sz) as u64;
            set(c, w & 31, if q { x } else { x as u32 as u64 });
        }
        7 => set(c, w & 31, get(n, idx, sz)),
        _ => return und(w),
    }
    Ok(())
}

fn permute(c: &mut Cpu, w: u32) -> R {
    let (sz, op) = (bits(w, 22, 2), bits(w, 12, 3));
    let (n, m) = (c.v[bits(w, 5, 5) as usize], c.v[bits(w, 16, 5) as usize]);
    let cnt = lanes(w, sz, false);
    let part = (op >> 2) & 1;
    let mut r = 0;
    for i in 0..cnt {
        let v = match op & 3 {
            1 => {
                let k = 2 * i + part;
                if k < cnt {
                    get(n, k, sz)
                } else {
                    get(m, k - cnt, sz)
                }
            }
            2 => get(if i & 1 == 0 { n } else { m }, (i & !1) + part, sz),
            3 => get(if i & 1 == 0 { n } else { m }, i / 2 + part * cnt / 2, sz),
            _ => return und(w),
        };
        put(&mut r, i, sz, v);
    }
    c.v[(w & 31) as usize] = r;
    Ok(())
}

fn table(c: &mut Cpu, w: u32) -> R {
    if bits(w, 22, 2) != 0 {
        return und(w);
    }
    let (d, n, len) = ((w & 31) as usize, bits(w, 5, 5), bits(w, 13, 2) + 1);
    let m = c.v[bits(w, 16, 5) as usize];
    let tbx = w >> 12 & 1 != 0;
    let mut r = 0;
    for i in 0..lanes(w, 0, false) {
        let k = get(m, i, 0) as u32;
        let v = if k < 16 * len {
            get(c.v[((n + k / 16) % 32) as usize], k % 16, 0)
        } else if tbx {
            get(c.v[d], i, 0)
        } else {
            0
        };
        put(&mut r, i, 0, v);
    }
    c.v[d] = r;
    Ok(())
}

fn mod_imm(c: &mut Cpu, w: u32) -> R {
    let (d, q, op, cm) = (
        (w & 31) as usize,
        w >> 30 & 1 != 0,
        w >> 29 & 1,
        bits(w, 12, 4),
    );
    if w >> 11 & 1 != 0 {
        return und(w);
    }
    let i = (bits(w, 16, 3) << 5 | bits(w, 5, 5)) as u64;
    let x = match cm {
        0..=7 => dup(i << (8 * (cm >> 1)), 2, true) as u64,
        8..=11 => dup(i << (8 * (cm >> 1 & 1)), 1, true) as u64,
        12 => dup(i << 8 | 0xff, 2, true) as u64,
        13 => dup(i << 16 | 0xffff, 2, true) as u64,
        14 if op == 0 => dup(i, 0, true) as u64,
        14 => (0..8).fold(0, |a, b| {
            a | if i >> b & 1 != 0 { 0xff << (8 * b) } else { 0 }
        }),
        _ if op == 0 => dup((imm8(i as u32) as f32).to_bits() as u64, 2, true) as u64,
        _ => imm8(i as u32).to_bits(),
    };
    let v = x as u128 | if q { (x as u128) << 64 } else { 0 };
    let full = if q { u128::MAX } else { u64::MAX as u128 };
    let old = c.v[d] & full;
    let bitop = cm < 12 && cm & 1 != 0;
    c.v[d] = match (bitop, op) {
        (true, 0) => old | v,
        (true, _) => old & !v,
        (_, 1) if cm < 14 => !v & full,
        _ => v,
    };
    Ok(())
}

fn shift_imm(c: &mut Cpu, w: u32, scalar: bool) -> R {
    let (d, u, op) = ((w & 31) as usize, w >> 29 & 1 != 0, bits(w, 11, 5));
    let hb = bits(w, 16, 7);
    let sz = 31 - (hb >> 3).leading_zeros();
    let es = 8u32 << sz;
    let (right, left) = (2 * es - hb, hb - es);
    let (n, old, q) = (c.v[bits(w, 5, 5) as usize], c.v[d], w >> 30 & 1 != 0);
    let mut r = 0u128;
    match op {
        16..=19 => {
            // Narrowing right shifts.
            let rnd = op & 1 != 0;
            for i in 0..if scalar { 1 } else { 8 >> sz } {
                let sh = |u: bool| shl(wide(n, i, sz + 1, u), -(right as i32), rnd);
                let v = match (op, u) {
                    (16 | 17, false) => sh(true) as u64,
                    (16 | 17, true) => sat(sh(false), sz, true),
                    _ => sat(sh(u), sz, u),
                };
                put(&mut r, i, sz, v);
            }
            c.v[d] = if q && !scalar {
                old as u64 as u128 | r << 64
            } else {
                r
            };
            return Ok(());
        }
        20 => {
            let s = if q { n >> 64 } else { n };
            for i in 0..8 >> sz {
                put(&mut r, i, sz + 1, (wide(s, i, sz, u) << left) as u64);
            }
            c.v[d] = r;
            return Ok(());
        }
        28 | 31 => {
            if sz < 2 {
                return und(w);
            }
            let dbl = sz == 3;
            for i in 0..lanes(w, sz, scalar) {
                let x = get(n, i, sz);
                let v = if op == 28 {
                    from_int(x, u, dbl, dbl, right)
                } else {
                    to_int(f(x, dbl) * (right as f64).exp2(), u, dbl)
                };
                put(&mut r, i, sz, v);
            }
            c.v[d] = r;
            return Ok(());
        }
        _ => {}
    }
    for i in 0..lanes(w, sz, scalar) {
        let a = wide(n, i, sz, u);
        let (x, o) = (get(n, i, sz), get(old, i, sz));
        let v = match (op, u) {
            (0, _) => shl(a, -(right as i32), false) as u64,
            (2, _) => o.wrapping_add(shl(a, -(right as i32), false) as u64),
            (4, _) => shl(a, -(right as i32), true) as u64,
            (6, _) => o.wrapping_add(shl(a, -(right as i32), true) as u64),
            (8, true) => {
                let m = if right >= 64 { 0 } else { mask(sz) >> right };
                let y = if right >= 64 { 0 } else { x >> right };
                o & !m | y
            }
            (10, false) => x << left,
            (10, true) => o & !(mask(sz) << left) | x << left,
            (12, true) => sat((sg(n, i, sz) as i128) << left, sz, true),
            (14, _) => sat(a << left, sz, u),
            _ => return und(w),
        };
        put(&mut r, i, sz, v);
    }
    c.v[d] = r;
    Ok(())
}

fn by_element(c: &mut Cpu, w: u32, scalar: bool) -> R {
    let (d, u, size, op) = (
        (w & 31) as usize,
        w >> 29 & 1 != 0,
        bits(w, 22, 2),
        bits(w, 12, 4),
    );
    let (l, m, h) = (w >> 21 & 1, w >> 20 & 1, w >> 11 & 1);
    let (n, old, q) = (c.v[bits(w, 5, 5) as usize], c.v[d], w >> 30 & 1 != 0);
    let mut r = 0u128;
    if matches!(op, 1 | 5 | 9) && size >= 2 {
        let dbl = size == 3;
        let idx = if dbl { h } else { h << 1 | l };
        let e = get(c.v[bits(w, 16, 5) as usize], idx, size);
        for i in 0..lanes(w, size, scalar) {
            let x = get(n, i, size);
            let v = match op {
                1 => fma(x, e, get(old, i, size), dbl),
                5 => fma(fneg(x, dbl), e, get(old, i, size), dbl),
                _ => fop2(x, e, dbl, |a, b| a * b, |a, b| a * b),
            };
            put(&mut r, i, size, v);
        }
        c.v[d] = r;
        return Ok(());
    }
    if op == 14 && size == 2 && !scalar {
        let e = get(c.v[bits(w, 16, 5) as usize], h << 1 | l, 2) as u128;
        for i in 0..lanes(w, 2, false) {
            let s: i128 = (0..4)
                .map(|k| wide(n, 4 * i + k, 0, u) * wide(e, k, 0, u))
                .sum();
            put(&mut r, i, 2, get(old, i, 2).wrapping_add(s as u64));
        }
        c.v[d] = r;
        return Ok(());
    }
    let (rm, idx) = match size {
        1 => (bits(w, 16, 4), h << 2 | l << 1 | m),
        2 => (bits(w, 16, 5), h << 1 | l),
        _ => return und(w),
    };
    let e = c.v[rm as usize];
    if matches!(op, 2 | 3 | 6 | 7 | 10 | 11) {
        let s = if q && !scalar { n >> 64 } else { n };
        for i in 0..if scalar { 1 } else { 8 >> size } {
            let p = wide(s, i, size, u) * wide(e, idx, size, u);
            let o = wide(old, i, size + 1, u);
            let dp = sat(2 * p, size + 1, false) as i64;
            let dp = sext(dp as u64, size + 1) as i128;
            let v = match op {
                2 => o + p,
                6 => o - p,
                10 => p,
                3 if !u => sat(o + dp, size + 1, false) as i128,
                7 if !u => sat(o - dp, size + 1, false) as i128,
                11 if !u => dp,
                _ => return und(w),
            };
            put(&mut r, i, size + 1, v as u64);
        }
    } else {
        for i in 0..lanes(w, size, scalar) {
            let p = sg(n, i, size) as i128 * sg(e, idx, size) as i128;
            let o = get(old, i, size);
            let rnd = 1i128 << ((8 << size) - 1);
            let v = match (op, u) {
                (8, false) => p as u64,
                (0, true) => o.wrapping_add(p as u64),
                (4, true) => o.wrapping_sub(p as u64),
                (12, false) => sat((2 * p) >> (8 << size), size, false),
                (13, false) => sat((2 * p + rnd) >> (8 << size), size, false),
                _ => return und(w),
            };
            put(&mut r, i, size, v);
        }
    }
    c.v[d] = r;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn half_round_trip() {
        for h in 0..=0xffffu16 {
            let x = half_to_f64(h);
            if !x.is_nan() {
                assert_eq!(f64_to_half(x), h, "{h:#x}");
            }
        }
    }
    #[test]
    fn immediates() {
        assert_eq!(imm8(0x70), 1.0);
        assert_eq!(imm8(0x00), 2.0);
        assert_eq!(imm8(0xf8), -1.5);
    }
}

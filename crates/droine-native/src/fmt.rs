//! Variable arguments (AAPCS64 and AAPCS32), printf and scanf.

use crate::cpu::Cpu;
use crate::rt::{cbytes, read, write};

/// A `va_list`: stack, gr_top, vr_top, gr_offs, vr_offs.
pub struct Va {
    stack: u64,
    gr_top: u64,
    vr_top: u64,
    gr: i32,
    vr: i32,
    /// Register save area for `...` functions.
    _save: Option<Box<([u64; 8], [u128; 8])>>,
    /// Arguments of 32-bit code instead.
    w32: Option<W32>,
}

/// AAPCS32 arguments: words in r0-r3 (`regs` of them saved) followed by memory at `mem`, read
/// from byte offset `off`. 64-bit values are 8-byte aligned.
struct W32 {
    save: [u32; 4],
    regs: u64,
    mem: u64,
    off: u64,
}
impl W32 {
    fn word(&mut self) -> u32 {
        let o = self.off;
        self.off += 4;
        if o < self.regs {
            self.save[(o / 4) as usize]
        } else {
            read(self.mem + o - self.regs)
        }
    }
    fn dword(&mut self) -> u64 {
        let pos = if self.regs > 0 {
            self.off
        } else {
            self.mem + self.off
        };
        self.off += ((pos + 7) & !7) - pos;
        let lo = self.word() as u64;
        lo | (self.word() as u64) << 32
    }
}

impl Va {
    /// Arguments of a `...` function with `fixed` named integer arguments.
    pub fn regs(c: &Cpu, fixed: usize) -> Va {
        let mut s = Box::new(([0; 8], [0; 8]));
        s.0.copy_from_slice(&c.x[..8]);
        s.1.copy_from_slice(&c.v[..8]);
        Va {
            stack: c.sp,
            gr_top: s.0.as_ptr() as u64 + 64,
            vr_top: s.1.as_ptr() as u64 + 128,
            gr: fixed as i32 * 8 - 64,
            vr: -128,
            _save: Some(s),
            w32: None,
        }
    }
    /// Arguments of a 32-bit `...` function: `fixed` bytes of named arguments come first in
    /// r0-r3, then the stack at `sp`.
    pub fn regs32(r: [u32; 4], sp: u64, fixed: u64) -> Va {
        Va {
            stack: 0,
            gr_top: 0,
            vr_top: 0,
            gr: 0,
            vr: 0,
            _save: None,
            w32: Some(W32 {
                save: r,
                regs: 16,
                mem: sp,
                off: fixed,
            }),
        }
    }
    /// A 32-bit `va_list`, which points at the next argument.
    pub fn list32(p: u64) -> Va {
        Va {
            stack: 0,
            gr_top: 0,
            vr_top: 0,
            gr: 0,
            vr: 0,
            _save: None,
            w32: Some(W32 {
                save: [0; 4],
                regs: 0,
                mem: p,
                off: 0,
            }),
        }
    }
    /// Size of `long`, `size_t` and pointers.
    pub fn long(&self) -> usize {
        if self.w32.is_some() {
            4
        } else {
            8
        }
    }
    /// Next integer of `size` bytes (64-bit code passes all of them in 8).
    pub fn sized(&mut self, size: usize) -> u64 {
        match &mut self.w32 {
            Some(w) if size == 8 => w.dword(),
            Some(w) => w.word() as u64,
            None => self.int(),
        }
    }
    /// Where a 32-bit `va_list` stands after the arguments read so far.
    pub fn next32(&self) -> u64 {
        self.w32.as_ref().map_or(0, |w| w.mem + w.off - w.regs)
    }
    /// An existing `va_list`.
    pub fn list(p: u64) -> Va {
        Va {
            stack: read(p),
            gr_top: read(p + 8),
            vr_top: read(p + 16),
            gr: read(p + 24),
            vr: read(p + 28),
            _save: None,
            w32: None,
        }
    }
    fn stacked(&mut self) -> u64 {
        let a = self.stack;
        self.stack += 8;
        a
    }
    /// Next integer or pointer.
    pub fn int(&mut self) -> u64 {
        if let Some(w) = &mut self.w32 {
            return w.word() as u64;
        }
        if self.gr < 0 {
            let a = self.gr_top.wrapping_add(self.gr as i64 as u64);
            self.gr += 8;
            read(a)
        } else {
            read(self.stacked())
        }
    }
    /// Next double.
    pub fn f64(&mut self) -> f64 {
        if let Some(w) = &mut self.w32 {
            return f64::from_bits(w.dword());
        }
        if self.vr < 0 {
            let a = self.vr_top.wrapping_add(self.vr as i64 as u64);
            self.vr += 16;
            read(a)
        } else {
            read(self.stacked())
        }
    }
    /// Next long double, converted from binary128.
    fn quad(&mut self) -> f64 {
        if self.w32.is_some() {
            return self.f64();
        }
        let b: u128 = if self.vr < 0 {
            let a = self.vr_top.wrapping_add(self.vr as i64 as u64);
            self.vr += 16;
            read(a)
        } else {
            self.stack = (self.stack + 15) & !15;
            let a = self.stack;
            self.stack += 16;
            read(a)
        };
        quad_to_f64(b)
    }
}

/// binary128 to binary64, truncating.
pub fn quad_to_f64(b: u128) -> f64 {
    let e = (b >> 112 & 0x7fff) as i32;
    let m = (b >> 60) as u64 & ((1 << 52) - 1);
    let s = ((b >> 127) as u64) << 63;
    f64::from_bits(match e {
        0x7fff => s | 0x7ff << 52 | m,
        _ if e - 16383 > 1023 => s | 0x7ff << 52,
        _ if e - 16383 < -1022 => s,
        _ => s | ((e - 16383 + 1023) as u64) << 52 | m,
    })
}
/// binary64 to binary128.
pub fn f64_to_quad(x: f64) -> u128 {
    let b = x.to_bits();
    let (s, e, m) = (b >> 63, (b >> 52 & 0x7ff) as i32, b & ((1 << 52) - 1));
    let e = match e {
        0 => return (s as u128) << 127,
        0x7ff => 0x7fff,
        e => e - 1023 + 16383,
    };
    (s as u128) << 127 | (e as u128) << 112 | (m as u128) << 60
}

/// C-style `%e`.
fn exp(x: f64, prec: usize) -> String {
    let s = format!("{x:.prec$e}");
    let (m, e) = s.split_once('e').unwrap_or((&s, "0"));
    let n: i32 = e.parse().unwrap_or(0);
    let sign = if n < 0 { '-' } else { '+' };
    format!("{m}e{sign}{:02}", n.abs())
}
fn general(x: f64, prec: usize, alt: bool) -> String {
    let p = prec.max(1);
    let e: i32 = format!("{:.*e}", p - 1, x)
        .split_once('e')
        .and_then(|s| s.1.parse().ok())
        .unwrap_or(0);
    let fixed = x == 0.0 || (e >= -4 && e < p as i32);
    let s = if fixed {
        format!(
            "{x:.*}",
            (p as i32 - 1 - if x == 0.0 { 0 } else { e }).max(0) as usize
        )
    } else {
        exp(x, p - 1)
    };
    if alt || !s.contains('.') {
        return s;
    }
    match s.split_once('e') {
        Some((m, e)) => {
            let m = m.trim_end_matches('0').trim_end_matches('.');
            format!("{m}e{e}")
        }
        None => s.trim_end_matches('0').trim_end_matches('.').to_owned(),
    }
}
fn hex_float(x: f64) -> String {
    let b = x.to_bits();
    let (e, m) = ((b >> 52 & 0x7ff) as i32, b & ((1 << 52) - 1));
    let frac = format!("{m:013x}");
    let frac = frac.trim_end_matches('0');
    let dot = if frac.is_empty() { "" } else { "." };
    let (lead, e) = match e {
        0 if m == 0 => (0, 0),
        0 => (0, -1022),
        e => (1, e - 1023),
    };
    format!("0x{lead}{dot}{frac}p{e:+}")
}

/// Formats like `printf`.
pub fn printf(f: &[u8], va: &mut Va) -> Vec<u8> {
    let mut out: Vec<u8> = vec![];
    let mut i = 0;
    while i < f.len() {
        if f[i] != b'%' {
            out.push(f[i]);
            i += 1;
            continue;
        }
        i += 1;
        let (mut left, mut zero, mut plus, mut space, mut alt) =
            (false, false, false, false, false);
        while let Some(c) = f.get(i) {
            match c {
                b'-' => left = true,
                b'0' => zero = true,
                b'+' => plus = true,
                b' ' => space = true,
                b'#' => alt = true,
                b'\'' => {}
                _ => break,
            }
            i += 1;
        }
        let num = |i: &mut usize, va: &mut Va| -> Option<i64> {
            if f.get(*i) == Some(&b'*') {
                *i += 1;
                return Some(va.int() as i32 as i64);
            }
            let s = *i;
            while f.get(*i).is_some_and(u8::is_ascii_digit) {
                *i += 1;
            }
            std::str::from_utf8(&f[s..*i]).ok()?.parse().ok()
        };
        let mut width = num(&mut i, va).unwrap_or(0);
        if width < 0 {
            left = true;
            width = -width;
        }
        let width = width.min(1 << 20) as usize;
        let mut prec = None;
        if f.get(i) == Some(&b'.') {
            i += 1;
            let p = num(&mut i, va).unwrap_or(0);
            prec = (p >= 0).then_some(p.min(1 << 20) as usize);
        }
        // Size in bytes of an integer argument.
        let (mut size, mut long_double, mut ls) = (4, false, 0);
        while let Some(c) = f.get(i) {
            match c {
                b'h' => size = if size == 2 { 1 } else { 2 },
                b'l' => {
                    ls += 1;
                    size = if ls >= 2 { 8 } else { va.long() };
                }
                b'z' | b't' => size = va.long(),
                b'j' | b'q' => size = 8,
                b'L' => long_double = true,
                _ => break,
            }
            i += 1;
        }
        let Some(&conv) = f.get(i) else { break };
        i += 1;
        let sign_of = |neg: bool| {
            if neg {
                "-"
            } else if plus {
                "+"
            } else if space {
                " "
            } else {
                ""
            }
        };
        let (prefix, body, numeric): (String, Vec<u8>, bool) = match conv {
            b'%' => {
                out.push(b'%');
                continue;
            }
            b'c' => {
                let c = va.int();
                let b = if size == 8 {
                    char::from_u32(c as u32).unwrap_or('?').to_string().into()
                } else {
                    vec![c as u8]
                };
                (String::new(), b, false)
            }
            b's' | b'S' => {
                let p = va.int();
                let mut s = if p == 0 {
                    b"(null)".to_vec()
                } else if size == 8 || conv == b'S' {
                    wide(p).into_bytes()
                } else if let Some(n) = prec {
                    // The string need not be terminated within the precision.
                    let mut v = vec![];
                    while v.len() < n {
                        match read::<u8>(p + v.len() as u64) {
                            0 => break,
                            c => v.push(c),
                        }
                    }
                    v
                } else {
                    cbytes(p)
                };
                if let Some(n) = prec {
                    s.truncate(n);
                }
                (String::new(), s, false)
            }
            b'd' | b'i' => {
                let v = va.sized(size);
                let v = match size {
                    1 => v as i8 as i64,
                    2 => v as i16 as i64,
                    4 => v as i32 as i64,
                    _ => v as i64,
                };
                let d = digits(v.unsigned_abs().to_string(), prec, v == 0);
                (sign_of(v < 0).into(), d, prec.is_none())
            }
            b'u' | b'x' | b'X' | b'o' => {
                let v = va.sized(size);
                let v = match size {
                    1 => v as u8 as u64,
                    2 => v as u16 as u64,
                    4 => v as u32 as u64,
                    _ => v,
                };
                let (s, p) = match conv {
                    b'u' => (v.to_string(), ""),
                    b'x' => (format!("{v:x}"), if alt && v != 0 { "0x" } else { "" }),
                    b'X' => (format!("{v:X}"), if alt && v != 0 { "0X" } else { "" }),
                    _ => (format!("{v:o}"), if alt && v != 0 { "0" } else { "" }),
                };
                (p.into(), digits(s, prec, v == 0), prec.is_none())
            }
            b'p' => ("0x".into(), format!("{:x}", va.int()).into(), false),
            b'n' => {
                let p = va.int();
                write(p, &(out.len() as i32).to_le_bytes());
                continue;
            }
            b'f' | b'F' | b'e' | b'E' | b'g' | b'G' | b'a' | b'A' => {
                let x = if long_double { va.quad() } else { va.f64() };
                let neg = x.is_sign_negative() && !x.is_nan();
                let a = x.abs();
                let mut s = if a.is_nan() {
                    "nan".into()
                } else if a.is_infinite() {
                    "inf".into()
                } else {
                    let p = prec.unwrap_or(6);
                    match conv.to_ascii_lowercase() {
                        b'f' => format!("{a:.p$}"),
                        b'e' => exp(a, p),
                        b'g' => general(a, p, alt),
                        _ => hex_float(a),
                    }
                };
                if conv.is_ascii_uppercase() {
                    s = s.to_uppercase();
                }
                (sign_of(neg).into(), s.into_bytes(), a.is_finite())
            }
            c => {
                out.extend([b'%', c]);
                continue;
            }
        };
        let pad = width.saturating_sub(prefix.len() + body.len());
        if !left && !(zero && numeric) {
            out.resize(out.len() + pad, b' ');
        }
        out.extend(prefix.as_bytes());
        if !left && zero && numeric {
            out.resize(out.len() + pad, b'0');
        }
        out.extend(body);
        if left {
            out.resize(out.len() + pad, b' ');
        }
    }
    out
}
fn digits(s: String, prec: Option<usize>, is_zero: bool) -> Vec<u8> {
    match prec {
        Some(0) if is_zero => vec![],
        Some(p) => format!("{s:0>p$}").into_bytes(),
        None => s.into_bytes(),
    }
}
/// Reads a 32-bit wide string.
pub fn wide(mut p: u64) -> String {
    let mut s = String::new();
    loop {
        match read::<u32>(p) {
            0 => return s,
            c => s.push(char::from_u32(c).unwrap_or('\u{fffd}')),
        }
        p += 4;
    }
}

/// Parses like `sscanf`; returns the number of conversions, or -1 at early end of input.
pub fn scanf(s: &[u8], f: &[u8], va: &mut Va) -> i32 {
    let (mut p, mut i, mut n) = (0, 0, 0);
    let ws = |p: &mut usize| {
        while s.get(*p).is_some_and(|c| c.is_ascii_whitespace()) {
            *p += 1;
        }
    };
    while i < f.len() {
        if f[i].is_ascii_whitespace() {
            ws(&mut p);
            i += 1;
            continue;
        }
        if f[i] != b'%' {
            if s.get(p) != Some(&f[i]) {
                return if p >= s.len() && n == 0 { -1 } else { n };
            }
            p += 1;
            i += 1;
            continue;
        }
        i += 1;
        let skip = f.get(i) == Some(&b'*');
        i += skip as usize;
        let st = i;
        while f.get(i).is_some_and(u8::is_ascii_digit) {
            i += 1;
        }
        let width: usize = std::str::from_utf8(&f[st..i])
            .ok()
            .and_then(|w| w.parse().ok())
            .unwrap_or(usize::MAX);
        let (mut size, mut wide_float, mut ls) = (4, false, 0);
        while let Some(c) = f.get(i) {
            match c {
                b'h' => size = if size == 2 { 1 } else { 2 },
                b'l' => {
                    wide_float = true;
                    ls += 1;
                    size = if ls >= 2 { 8 } else { va.long() };
                }
                b'L' => wide_float = true,
                b'z' | b't' => size = va.long(),
                b'j' | b'q' => size = 8,
                _ => break,
            }
            i += 1;
        }
        let Some(&conv) = f.get(i) else { return n };
        i += 1;
        if !matches!(conv, b'c' | b'[' | b'n' | b'%') {
            ws(&mut p);
        }
        if conv == b'n' {
            if !skip {
                write(va.int(), &(p as i32).to_le_bytes());
            }
            continue;
        }
        if conv == b'%' {
            if s.get(p) != Some(&b'%') {
                return n;
            }
            p += 1;
            continue;
        }
        let rest = s.get(p..).unwrap_or(&[]);
        if rest.is_empty() {
            return if n == 0 { -1 } else { n };
        }
        let rest = &rest[..rest.len().min(width)];
        let used = match conv {
            b'd' | b'i' | b'u' | b'x' | b'X' | b'o' | b'p' => {
                let base = match conv {
                    b'd' | b'u' => 10,
                    b'o' => 8,
                    b'i' => 0,
                    _ => 16,
                };
                let (v, used) = parse_int(rest, base);
                if used > 0 && !skip {
                    let sz = if conv == b'p' { va.long() } else { size };
                    write(va.int(), &(v as i64).to_le_bytes()[..sz]);
                }
                used
            }
            b'f' | b'g' | b'e' | b'a' | b'E' | b'G' => {
                let (v, used) = parse_float(rest);
                if used > 0 && !skip {
                    let a = va.int();
                    if wide_float {
                        write(a, &v.to_le_bytes());
                    } else {
                        write(a, &(v as f32).to_le_bytes());
                    }
                }
                used
            }
            b's' | b'c' | b'[' => {
                let used = match conv {
                    b's' => rest
                        .iter()
                        .position(u8::is_ascii_whitespace)
                        .unwrap_or(rest.len()),
                    b'c' => rest.len().min(if width == usize::MAX { 1 } else { width }),
                    _ => {
                        let neg = f.get(i) == Some(&b'^');
                        i += neg as usize;
                        let st = i;
                        i += 1;
                        while i < f.len() && f[i] != b']' {
                            i += 1;
                        }
                        let set = f.get(st..i).unwrap_or(&[]);
                        i += 1;
                        let has = |c: u8| {
                            let mut k = 0;
                            while k < set.len() {
                                if k + 2 < set.len() && set[k + 1] == b'-' {
                                    if (set[k]..=set[k + 2]).contains(&c) {
                                        return true;
                                    }
                                    k += 3;
                                } else {
                                    if set[k] == c {
                                        return true;
                                    }
                                    k += 1;
                                }
                            }
                            false
                        };
                        rest.iter()
                            .position(|c| has(*c) == neg)
                            .unwrap_or(rest.len())
                    }
                };
                if used > 0 && !skip {
                    let a = va.int();
                    write(a, &rest[..used]);
                    if conv != b'c' {
                        write(a + used as u64, &[0]);
                    }
                }
                used
            }
            _ => return n,
        };
        if used == 0 {
            return n;
        }
        p += used;
        n += !skip as i32;
    }
    n
}

/// `strtol` core: value (wrapped to i128) and characters used.
pub fn parse_int(s: &[u8], mut base: u32) -> (i128, usize) {
    let mut i = 0;
    while s.get(i).is_some_and(u8::is_ascii_whitespace) {
        i += 1;
    }
    let neg = s.get(i) == Some(&b'-');
    if neg || s.get(i) == Some(&b'+') {
        i += 1;
    }
    let hex = s.get(i) == Some(&b'0')
        && s.get(i + 1).is_some_and(|c| c | 32 == b'x')
        && s.get(i + 2).is_some_and(u8::is_ascii_hexdigit);
    if hex && (base == 0 || base == 16) {
        base = 16;
        i += 2;
    } else if base == 0 {
        base = if s.get(i) == Some(&b'0') { 8 } else { 10 };
    }
    let st = i;
    let mut v = 0i128;
    while let Some(d) = s.get(i).and_then(|c| (*c as char).to_digit(base.min(36))) {
        v = v.saturating_mul(base as i128).saturating_add(d as i128);
        i += 1;
    }
    if i == st {
        return (0, 0);
    }
    (if neg { -v } else { v }, i)
}

/// `strtod` core: value and characters used. Hexadecimal floats are not parsed.
pub fn parse_float(s: &[u8]) -> (f64, usize) {
    let mut i = 0;
    while s.get(i).is_some_and(u8::is_ascii_whitespace) {
        i += 1;
    }
    let st = i;
    if matches!(s.get(i), Some(b'+' | b'-')) {
        i += 1;
    }
    let low = |n: usize| -> Vec<u8> {
        let e = s.len().min(i + n);
        s[i..e].to_ascii_lowercase()
    };
    for (w, v) in [
        ("infinity", f64::INFINITY),
        ("inf", f64::INFINITY),
        ("nan", f64::NAN),
    ] {
        if low(w.len()) == w.as_bytes() {
            let v = if s[st] == b'-' { -v } else { v };
            return (v, i + w.len());
        }
    }
    let dig = |i: &mut usize| {
        let a = *i;
        while s.get(*i).is_some_and(u8::is_ascii_digit) {
            *i += 1;
        }
        *i - a
    };
    let mut n = dig(&mut i);
    if s.get(i) == Some(&b'.') {
        i += 1;
        n += dig(&mut i);
    }
    if n == 0 {
        return (0.0, 0);
    }
    if s.get(i).is_some_and(|c| c | 32 == b'e') {
        let mut k = i + 1;
        if matches!(s.get(k), Some(b'+' | b'-')) {
            k += 1;
        }
        if dig(&mut k) > 0 {
            i = k;
        }
    }
    let v = std::str::from_utf8(&s[st..i])
        .ok()
        .and_then(|t| t.trim_start_matches('+').parse().ok())
        .unwrap_or(0.0);
    (v, i)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn fmt(f: &str, ints: &[u64], fl: &[f64]) -> String {
        let mut c = Cpu::default();
        c.x[..ints.len()].copy_from_slice(ints);
        for (k, v) in fl.iter().enumerate() {
            c.v[k] = v.to_bits() as u128;
        }
        String::from_utf8(printf(f.as_bytes(), &mut Va::regs(&c, 0))).unwrap()
    }

    #[test]
    fn formats() {
        assert_eq!(fmt("%5d|%-4x|%#o", &[42, 255, 8], &[]), "   42|ff  |010");
        assert_eq!(
            fmt("%05.1f %e %g %g", &[], &[-2.25, 12345.0, 1e-5, 100.0]),
            "-02.2 1.234500e+04 1e-05 100"
        );
        assert_eq!(fmt("%.3d %+i %c%%", &[7, 1, 65], &[]), "007 +1 A%");
        assert_eq!(fmt("%hhd %lld", &[255, u64::MAX], &[]), "-1 -1");
    }
    #[test]
    fn parses() {
        assert_eq!(parse_int(b"  -0x1Fz", 0), (-31, 7));
        assert_eq!(parse_float(b"1.5e3x"), (1500.0, 5));
        assert_eq!(quad_to_f64(f64_to_quad(-3.75)), -3.75);
    }
}

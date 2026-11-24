//! Dalvik instruction decoder and disassembler.
//! Spec: <https://source.android.com/docs/core/runtime/instruction-formats>.

use crate::dex::{Code, Dex, DexError};
use std::fmt::Write;

/// "opcode name format" for every defined opcode, as consecutive runs.
const OPS: &str = "
00 nop 10x;move 12x;move/from16 22x;move/16 32x;move-wide 12x;move-wide/from16 22x;move-wide/16 32x
07 move-object 12x;move-object/from16 22x;move-object/16 32x;move-result 11x;move-result-wide 11x
0c move-result-object 11x;move-exception 11x;return-void 10x;return 11x;return-wide 11x;return-object 11x
12 const/4 11n;const/16 21s;const 31i;const/high16 21h;const-wide/16 21s;const-wide/32 31i
18 const-wide 51l;const-wide/high16 21h;const-string 21c;const-string/jumbo 31c;const-class 21c
1d monitor-enter 11x;monitor-exit 11x;check-cast 21c;instance-of 22c;array-length 12x;new-instance 21c
23 new-array 22c;filled-new-array 35c;filled-new-array/range 3rc;fill-array-data 31t;throw 11x
28 goto 10t;goto/16 20t;goto/32 30t;packed-switch 31t;sparse-switch 31t
2d cmpl-float 23x;cmpg-float 23x;cmpl-double 23x;cmpg-double 23x;cmp-long 23x
32 if-eq 22t;if-ne 22t;if-lt 22t;if-ge 22t;if-gt 22t;if-le 22t
38 if-eqz 21t;if-nez 21t;if-ltz 21t;if-gez 21t;if-gtz 21t;if-lez 21t
44 aget 23x;aget-wide 23x;aget-object 23x;aget-boolean 23x;aget-byte 23x;aget-char 23x;aget-short 23x
4b aput 23x;aput-wide 23x;aput-object 23x;aput-boolean 23x;aput-byte 23x;aput-char 23x;aput-short 23x
52 iget 22c;iget-wide 22c;iget-object 22c;iget-boolean 22c;iget-byte 22c;iget-char 22c;iget-short 22c
59 iput 22c;iput-wide 22c;iput-object 22c;iput-boolean 22c;iput-byte 22c;iput-char 22c;iput-short 22c
60 sget 21c;sget-wide 21c;sget-object 21c;sget-boolean 21c;sget-byte 21c;sget-char 21c;sget-short 21c
67 sput 21c;sput-wide 21c;sput-object 21c;sput-boolean 21c;sput-byte 21c;sput-char 21c;sput-short 21c
6e invoke-virtual 35c;invoke-super 35c;invoke-direct 35c;invoke-static 35c;invoke-interface 35c
74 invoke-virtual/range 3rc;invoke-super/range 3rc;invoke-direct/range 3rc;invoke-static/range 3rc;invoke-interface/range 3rc
7b neg-int 12x;not-int 12x;neg-long 12x;not-long 12x;neg-float 12x;neg-double 12x
81 int-to-long 12x;int-to-float 12x;int-to-double 12x;long-to-int 12x;long-to-float 12x;long-to-double 12x
87 float-to-int 12x;float-to-long 12x;float-to-double 12x;double-to-int 12x;double-to-long 12x;double-to-float 12x
8d int-to-byte 12x;int-to-char 12x;int-to-short 12x
90 add-int 23x;sub-int 23x;mul-int 23x;div-int 23x;rem-int 23x;and-int 23x;or-int 23x;xor-int 23x;shl-int 23x;shr-int 23x;ushr-int 23x
9b add-long 23x;sub-long 23x;mul-long 23x;div-long 23x;rem-long 23x;and-long 23x;or-long 23x;xor-long 23x;shl-long 23x;shr-long 23x;ushr-long 23x
a6 add-float 23x;sub-float 23x;mul-float 23x;div-float 23x;rem-float 23x
ab add-double 23x;sub-double 23x;mul-double 23x;div-double 23x;rem-double 23x
b0 add-int/2addr 12x;sub-int/2addr 12x;mul-int/2addr 12x;div-int/2addr 12x;rem-int/2addr 12x;and-int/2addr 12x;or-int/2addr 12x;xor-int/2addr 12x;shl-int/2addr 12x;shr-int/2addr 12x;ushr-int/2addr 12x
bb add-long/2addr 12x;sub-long/2addr 12x;mul-long/2addr 12x;div-long/2addr 12x;rem-long/2addr 12x;and-long/2addr 12x;or-long/2addr 12x;xor-long/2addr 12x;shl-long/2addr 12x;shr-long/2addr 12x;ushr-long/2addr 12x
c6 add-float/2addr 12x;sub-float/2addr 12x;mul-float/2addr 12x;div-float/2addr 12x;rem-float/2addr 12x
cb add-double/2addr 12x;sub-double/2addr 12x;mul-double/2addr 12x;div-double/2addr 12x;rem-double/2addr 12x
d0 add-int/lit16 22s;rsub-int 22s;mul-int/lit16 22s;div-int/lit16 22s;rem-int/lit16 22s;and-int/lit16 22s;or-int/lit16 22s;xor-int/lit16 22s
d8 add-int/lit8 22b;rsub-int/lit8 22b;mul-int/lit8 22b;div-int/lit8 22b;rem-int/lit8 22b;and-int/lit8 22b;or-int/lit8 22b;xor-int/lit8 22b;shl-int/lit8 22b;shr-int/lit8 22b;ushr-int/lit8 22b
fa invoke-polymorphic 45cc;invoke-polymorphic/range 4rcc;invoke-custom 35c;invoke-custom/range 3rc;const-method-handle 21c;const-method-type 21c";

type Table = [Option<(&'static str, &'static str)>; 256];

fn table() -> &'static Table {
    static T: std::sync::OnceLock<Table> = std::sync::OnceLock::new();
    T.get_or_init(|| {
        let mut t = [None; 256];
        for l in OPS.trim().lines() {
            let (start, rest) = l.split_once(' ').unwrap_or((l, ""));
            let s = usize::from_str_radix(start, 16).unwrap_or(0);
            for (i, o) in rest.split(';').enumerate() {
                t[s + i] = o.split_once(' ');
            }
        }
        t
    })
}

/// Mnemonic of an opcode.
pub fn name(op: u8) -> Option<&'static str> {
    table()[op as usize].map(|x| x.0)
}

/// Out-of-line instruction data.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Payload {
    /// Switch: (key, absolute target).
    Switch(Vec<(i32, u32)>),
    /// Array data: element width and bytes.
    Array(u16, Vec<u8>),
}

/// A decoded instruction. Unused operands are zero.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Insn {
    /// Opcode.
    pub op: u8,
    /// Code unit address.
    pub pc: u32,
    /// Length in code units.
    pub len: u32,
    /// Register A.
    pub a: u32,
    /// Register B.
    pub b: u32,
    /// Register C.
    pub c: u32,
    /// Literal.
    pub lit: i64,
    /// Constant pool index.
    pub idx: u32,
    /// Second index (invoke-polymorphic proto).
    pub idx2: u32,
    /// Absolute branch target.
    pub target: u32,
    /// Invoke/filled-new-array registers.
    pub regs: Vec<u32>,
    /// Switch or array data.
    pub payload: Option<Payload>,
}

/// Decodes one instruction, including the payload it refers to.
pub fn decode(code: &[u16], pc: u32) -> Result<Insn, DexError> {
    let at = pc as usize;
    let u = |i: usize| code.get(at + i).copied().ok_or(DexError::Truncated(at));
    let w = u(0)?;
    let (op, hi) = (w as u8, (w >> 8) as u32);
    let (_, fmt) = table()[op as usize].ok_or(DexError::Malformed("opcode", at))?;
    let mut i = Insn {
        op,
        pc,
        len: (fmt.as_bytes()[0] - b'0') as u32,
        a: hi,
        b: 0,
        c: 0,
        lit: 0,
        idx: 0,
        idx2: 0,
        target: 0,
        regs: vec![],
        payload: None,
    };
    let rel = |d: i32| {
        let t = pc as i64 + d as i64;
        if t < 0 || t as usize >= code.len() {
            Err(DexError::Malformed("branch target", at))
        } else {
            Ok(t as u32)
        }
    };
    let w32 = |k: usize| Ok::<_, DexError>(u(k)? as u32 | (u(k + 1)? as u32) << 16);
    match fmt {
        "10x" | "11x" => {}
        "12x" => (i.a, i.b) = (hi & 15, hi >> 4),
        "11n" => (i.a, i.lit) = (hi & 15, ((w as i16) >> 12) as i64),
        "10t" => i.target = rel(hi as u8 as i8 as i32)?,
        "20t" => i.target = rel(u(1)? as i16 as i32)?,
        "30t" => i.target = rel(w32(1)? as i32)?,
        "22x" => i.b = u(1)? as u32,
        "32x" => (i.a, i.b) = (u(1)? as u32, u(2)? as u32),
        "21t" => i.target = rel(u(1)? as i16 as i32)?,
        "21s" => i.lit = u(1)? as i16 as i64,
        "21h" => {
            let v = u(1)? as i16 as i64;
            i.lit = if op == 0x19 { v << 48 } else { v << 16 };
        }
        "21c" => i.idx = u(1)? as u32,
        "23x" => (i.b, i.c) = (u(1)? as u32 & 255, u(1)? as u32 >> 8),
        "22b" => (i.b, i.lit) = (u(1)? as u32 & 255, (u(1)? >> 8) as u8 as i8 as i64),
        "22t" => {
            (i.a, i.b) = (hi & 15, hi >> 4);
            i.target = rel(u(1)? as i16 as i32)?;
        }
        "22s" => (i.a, i.b, i.lit) = (hi & 15, hi >> 4, u(1)? as i16 as i64),
        "22c" => (i.a, i.b, i.idx) = (hi & 15, hi >> 4, u(1)? as u32),
        "31i" => i.lit = w32(1)? as i32 as i64,
        "31c" => i.idx = w32(1)?,
        "51l" => i.lit = (w32(1)? as u64 | (w32(3)? as u64) << 32) as i64,
        "31t" => {
            i.target = rel(w32(1)? as i32)?;
            i.payload = Some(payload(code, i.target as usize, &rel, op)?);
        }
        "35c" | "45cc" => {
            i.idx = u(1)? as u32;
            let (n, v) = (hi >> 4, u(2)? as u32);
            if n > 5 {
                return Err(DexError::Malformed("argument count", at));
            }
            let all = [v & 15, v >> 4 & 15, v >> 8 & 15, v >> 12, hi & 15];
            i.regs = all[..n as usize].to_vec();
            if fmt == "45cc" {
                i.idx2 = u(3)? as u32;
            }
        }
        _ => {
            i.idx = u(1)? as u32;
            let s = u(2)? as u32;
            i.regs = (s..s + hi).collect();
            if fmt == "4rcc" {
                i.idx2 = u(3)? as u32;
            }
        }
    }
    u(i.len as usize - 1)?;
    Ok(i)
}

fn payload(
    code: &[u16],
    at: usize,
    rel: &dyn Fn(i32) -> Result<u32, DexError>,
    op: u8,
) -> Result<Payload, DexError> {
    let u = |i: usize| code.get(at + i).copied().ok_or(DexError::Truncated(at));
    let w = |i: usize| Ok::<_, DexError>((u(i)? as u32 | (u(i + 1)? as u32) << 16) as i32);
    let n = u(1)? as usize;
    match (u(0)?, op) {
        (0x0100, 0x2b) => {
            let first = w(2)?;
            let v = (0..n)
                .map(|k| Ok((first.wrapping_add(k as i32), rel(w(4 + k * 2)?)?)))
                .collect::<Result<_, DexError>>()?;
            Ok(Payload::Switch(v))
        }
        (0x0200, 0x2c) => {
            let v = (0..n)
                .map(|k| Ok((w(2 + k * 2)?, rel(w(2 + n * 2 + k * 2)?)?)))
                .collect::<Result<_, DexError>>()?;
            Ok(Payload::Switch(v))
        }
        (0x0300, 0x26) => {
            let bytes = n
                .checked_mul(w(2)? as u32 as usize)
                .ok_or(DexError::Truncated(at))?;
            if bytes / 2 > code.len() {
                return Err(DexError::Truncated(at));
            }
            let mut v = Vec::with_capacity(bytes + 1);
            for k in 0..bytes.div_ceil(2) {
                v.extend(u(4 + k)?.to_le_bytes());
            }
            v.truncate(bytes);
            Ok(Payload::Array(n as u16, v))
        }
        _ => Err(DexError::Malformed("payload", at)),
    }
}

/// Disassembles a body, one line per instruction; payloads are shown inline.
pub fn disasm(dex: &Dex, code: &Code) -> String {
    let (mut out, mut pc) = (String::new(), 0usize);
    let n = code.insns.len();
    while pc < n {
        // Payload pseudo-instructions: skip over their data.
        let g = |i: usize| code.insns.get(pc + i).copied().unwrap_or(0) as usize;
        let skip = match code.insns[pc] {
            0x0100 => g(1) * 2 + 4,
            0x0200 => g(1) * 4 + 2,
            0x0300 => (g(1) * (g(2) | g(3) << 16)).div_ceil(2) + 4,
            _ => 0,
        };
        if skip > 0 {
            let _ = writeln!(out, "{pc:04x}: .payload {skip} units");
            pc += skip;
            continue;
        }
        match decode(&code.insns, pc as u32) {
            Ok(i) => {
                let _ = writeln!(out, "{pc:04x}: {}", text(dex, &i));
                pc += i.len as usize;
            }
            Err(e) => {
                let _ = writeln!(out, "{pc:04x}: .invalid {e}");
                pc += 1;
            }
        }
    }
    out
}

fn text(d: &Dex, i: &Insn) -> String {
    let (nm, f) = table()[i.op as usize].unwrap_or(("?", "10x"));
    let s = |r: Result<&str, DexError>| r.unwrap_or("?").to_owned();
    let pool = match i.op {
        0x1a | 0x1b => format!("{:?}", s(d.string(i.idx))),
        0x1c | 0x1f | 0x20 | 0x22..=0x25 => s(d.ty(i.idx)),
        0x52..=0x6d => d
            .field(i.idx)
            .map_or("?".into(), |f| format!("{}->{}:{}", f.class, f.name, f.ty)),
        0x6e..=0x78 | 0xfa | 0xfb => d.method(i.idx).map_or("?".into(), |m| {
            format!("{}->{}{}", m.class, m.name, m.proto.descriptor())
        }),
        0xfc | 0xfd => format!("call_site@{}", i.idx),
        0xfe => format!("method_handle@{}", i.idx),
        0xff => d.proto(i.idx).map_or("?".into(), |p| p.descriptor()),
        _ => String::new(),
    };
    let regs = || {
        let v: Vec<_> = i.regs.iter().map(|r| format!("v{r}")).collect();
        format!("{{{}}}", v.join(", "))
    };
    let args = match f {
        "10x" => String::new(),
        "11x" => format!("v{}", i.a),
        "12x" | "22x" | "32x" => format!("v{}, v{}", i.a, i.b),
        "11n" | "21s" | "21h" | "31i" | "51l" => format!("v{}, #{}", i.a, i.lit),
        "10t" | "20t" | "30t" => format!("{:04x}", i.target),
        "21t" | "31t" => format!("v{}, {:04x}", i.a, i.target),
        "22t" => format!("v{}, v{}, {:04x}", i.a, i.b, i.target),
        "21c" | "31c" => format!("v{}, {pool}", i.a),
        "22c" => format!("v{}, v{}, {pool}", i.a, i.b),
        "23x" => format!("v{}, v{}, v{}", i.a, i.b, i.c),
        "22b" | "22s" => format!("v{}, v{}, #{}", i.a, i.b, i.lit),
        _ => format!("{}, {pool}", regs()),
    };
    format!("{nm} {args}").trim_end().to_owned()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn opcode_table_is_complete() {
        // Unused opcodes according to the spec.
        for op in 0..=255u8 {
            let unused = matches!(op, 0x3e..=0x43 | 0x73 | 0x79 | 0x7a | 0xe3..=0xf9);
            assert_eq!(name(op).is_none(), unused, "{op:#x}");
        }
        assert_eq!(name(0xe2), Some("ushr-int/lit8"));
        assert_eq!(name(0xcf), Some("rem-double/2addr"));
        assert_eq!(name(0x2c), Some("sparse-switch"));
    }
    #[test]
    fn decodes() {
        assert_eq!(decode(&[0xf012], 0).map(|i| (i.a, i.lit)), Ok((0, -1)));
        let i = decode(&[0x206e, 0x0001, 0x0021], 0).unwrap();
        assert_eq!((i.idx, i.regs), (1, vec![1, 2]));
        assert!(decode(&[0x28, 0x0000], 0).is_ok());
        assert!(decode(&[0x7f28], 0).is_err());
    }
}

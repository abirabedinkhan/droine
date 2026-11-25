//! Serialises methods that do not fit the JVM's 64 KiB limit for `dev.droine.rt.Interp`.
//!
//! The format is a Java `DataInput` stream: registers, whether static, then the instructions with
//! their operands resolved to names, then the exception table. Addresses are instruction numbers.

use crate::dex::{Code, Dex, DexError};
use crate::insn::{decode, Insn, Payload};
use std::collections::BTreeMap;

struct Out(Vec<u8>);
impl Out {
    fn u1(&mut self, v: u8) {
        self.0.push(v);
    }
    fn i4(&mut self, v: i32) {
        self.0.extend(v.to_be_bytes());
    }
    fn n(&mut self, v: usize) {
        self.i4(v as i32);
    }
    fn str(&mut self, s: &str) {
        self.n(s.len());
        self.0.extend(s.as_bytes());
    }
}

/// True if a method synchronises on objects, which the interpreter cannot.
pub fn has_monitors(code: &Code) -> bool {
    let mut pc = 0;
    while (pc as usize) < code.insns.len() {
        match decode(&code.insns, pc) {
            Ok(i) if matches!(i.op, 0x1d | 0x1e) => return true,
            Ok(i) => pc += i.len,
            // Payloads follow the instructions.
            Err(_) => return false,
        }
    }
    false
}

/// Resource that holds a method's instructions.
pub fn resource(class: &str, name: &str, desc: &str) -> String {
    let mut h = 0xcbf2_9ce4_8422_2325u64;
    for b in format!("{class}.{name}{desc}").bytes() {
        h = (h ^ b as u64).wrapping_mul(0x100_0000_01b3);
    }
    format!("droine-interp/{h:016x}")
}

/// Instructions and tables of a method.
pub fn serialize(d: &Dex, code: &Code, is_static: bool) -> Result<Vec<u8>, DexError> {
    let mut seen: BTreeMap<u32, Insn> = BTreeMap::new();
    let mut work = vec![0u32];
    for t in &code.tries {
        work.extend(t.catches.iter().map(|c| c.1));
        work.extend(t.catch_all);
    }
    while let Some(pc) = work.pop() {
        if seen.contains_key(&pc) {
            continue;
        }
        let i = decode(&code.insns, pc)?;
        match &i.payload {
            Some(Payload::Switch(s)) => work.extend(s.iter().map(|x| x.1)),
            _ if matches!(i.op, 0x28..=0x2a | 0x32..=0x3d) => work.push(i.target),
            _ => {}
        }
        if !matches!(i.op, 0x0e..=0x11 | 0x27..=0x2a) {
            work.push(pc + i.len);
        }
        seen.insert(pc, i);
    }
    let at: BTreeMap<u32, usize> = seen.keys().enumerate().map(|(n, pc)| (*pc, n)).collect();
    let num = |pc: u32| at.get(&pc).copied().ok_or(DexError::Malformed("branch", 0));
    let mut o = Out(vec![]);
    o.n(code.registers as usize);
    o.u1(is_static as u8);
    o.n(seen.len());
    for i in seen.values() {
        if i.op >= 0xfa {
            return Err(DexError::Malformed("method handles", i.pc as usize));
        }
        o.u1(i.op);
        for v in [i.a, i.b, i.c] {
            o.n(v as usize);
        }
        o.0.extend(i.lit.to_be_bytes());
        match i.op {
            0x28..=0x2a | 0x32..=0x3d => o.n(num(i.target)?),
            0x1a | 0x1b => o.str(d.string(i.idx)?),
            0x1c | 0x1f | 0x20 | 0x22..=0x25 => o.str(d.ty(i.idx)?),
            0x52..=0x6d => {
                let f = d.field(i.idx)?;
                o.str(&f.class);
                o.str(&f.name);
                o.str(&f.ty);
            }
            0x6e..=0x72 | 0x74..=0x78 => {
                let m = d.method(i.idx)?;
                o.str(&m.class);
                o.str(&m.name);
                o.str(&m.proto.descriptor());
            }
            _ => {}
        }
        if matches!(i.op, 0x24 | 0x25 | 0x6e..=0x72 | 0x74..=0x78) {
            o.n(i.regs.len());
            for r in &i.regs {
                o.n(*r as usize);
            }
        }
        match (&i.payload, i.op) {
            (Some(Payload::Switch(s)), _) => {
                o.n(s.len());
                for (k, t) in s {
                    o.i4(*k);
                    o.n(num(*t)?);
                }
            }
            (Some(Payload::Array(w, b)), _) => {
                o.n(*w as usize);
                o.n(b.len());
                o.0.extend(b);
            }
            (None, 0x26 | 0x2b | 0x2c) => {
                return Err(DexError::Malformed("payload", i.pc as usize))
            }
            _ => {}
        }
    }
    // Ranges cover whole instructions.
    let first = |pc: u32| at.range(pc..).next().map_or(seen.len(), |x| *x.1);
    o.n(code.tries.len());
    for t in &code.tries {
        o.n(first(t.start));
        o.n(first(t.end));
        o.n(t.catches.len() + t.catch_all.is_some() as usize);
        for (ty, h) in &t.catches {
            o.str(d.ty(*ty)?);
            o.n(num(*h)?);
        }
        if let Some(h) = t.catch_all {
            o.str("");
            o.n(num(h)?);
        }
    }
    Ok(o.0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn names_are_stable() {
        assert_eq!(resource("a/B", "c", "(I)V"), resource("a/B", "c", "(I)V"));
        assert_ne!(resource("a/B", "c", "(I)V"), resource("a/B", "c", "(J)V"));
    }

    #[test]
    fn writes_a_return() {
        let code = Code {
            registers: 1,
            insns: vec![0x000e],
            ..Code::default()
        };
        let b = serialize(&Dex::default(), &code, true).unwrap();
        assert_eq!(&b[..9], &[0, 0, 0, 1, 1, 0, 0, 0, 1]);
        assert_eq!(b[9], 0x0e);
    }
}

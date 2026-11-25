//! DEX container parser (versions 035 to 041, standard layout).
//! Spec: <https://source.android.com/docs/core/runtime/dex-format>.

use sha1::{Digest, Sha1};

/// DEX parse and verification errors.
#[derive(Debug, thiserror::Error, PartialEq, Eq)]
pub enum DexError {
    /// Not a supported DEX file.
    #[error("bad magic or unsupported DEX version")]
    Magic,
    /// Adler-32 or SHA-1 mismatch.
    #[error("{0} mismatch")]
    Checksum(&'static str),
    /// Read out of bounds.
    #[error("truncated DEX at {0:#x}")]
    Truncated(usize),
    /// Index out of range.
    #[error("{0} index {1} out of range")]
    Index(&'static str, usize),
    /// Malformed structure.
    #[error("malformed {0} at {1:#x}")]
    Malformed(&'static str, usize),
}

type R<T> = Result<T, DexError>;

/// Sentinel for "no index".
pub const NO_INDEX: u32 = u32::MAX;

/// Bounds-checked reader.
#[derive(Clone)]
pub(crate) struct Rd<'a> {
    b: &'a [u8],
    pub at: usize,
}

impl<'a> Rd<'a> {
    pub fn new(b: &'a [u8], at: usize) -> Self {
        Self { b, at }
    }
    pub fn take(&mut self, n: usize) -> R<&'a [u8]> {
        let s = self
            .at
            .checked_add(n)
            .and_then(|e| self.b.get(self.at..e))
            .ok_or(DexError::Truncated(self.at))?;
        self.at += n;
        Ok(s)
    }
    pub fn u8(&mut self) -> R<u8> {
        Ok(self.take(1)?[0])
    }
    pub fn u16(&mut self) -> R<u16> {
        let s = self.take(2)?;
        Ok(u16::from_le_bytes([s[0], s[1]]))
    }
    pub fn u32(&mut self) -> R<u32> {
        let s = self.take(4)?;
        Ok(u32::from_le_bytes([s[0], s[1], s[2], s[3]]))
    }
    pub fn uleb(&mut self) -> R<u32> {
        let mut v = 0u32;
        for i in 0..5 {
            let b = self.u8()?;
            v |= ((b & 0x7f) as u32) << (7 * i);
            if b & 0x80 == 0 {
                return Ok(v);
            }
        }
        Err(DexError::Malformed("uleb128", self.at))
    }
    pub fn sleb(&mut self) -> R<i32> {
        let mut v = 0i64;
        for i in 0..5 {
            let b = self.u8()?;
            v |= ((b & 0x7f) as i64) << (7 * i);
            if b & 0x80 == 0 {
                if b & 0x40 != 0 {
                    v |= -1 << (7 * (i + 1));
                }
                return Ok(v as i32);
            }
        }
        Err(DexError::Malformed("sleb128", self.at))
    }
}

/// Method prototype.
#[derive(Debug, Clone, PartialEq, Eq, Hash)]
pub struct Proto {
    /// Return type descriptor.
    pub ret: String,
    /// Parameter descriptors.
    pub params: Vec<String>,
}

impl Proto {
    /// JVM method descriptor.
    pub fn descriptor(&self) -> String {
        format!("({}){}", self.params.concat(), self.ret)
    }
}

/// Field reference.
#[derive(Debug, Clone)]
pub struct FieldRef {
    /// Declaring class descriptor.
    pub class: String,
    /// Type descriptor.
    pub ty: String,
    /// Name.
    pub name: String,
}

/// Method reference.
#[derive(Debug, Clone)]
pub struct MethodRef {
    /// Declaring class descriptor.
    pub class: String,
    /// Prototype.
    pub proto: Proto,
    /// Name.
    pub name: String,
}

/// Method handle reference.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct HandleRef {
    /// DEX method handle kind.
    pub kind: u16,
    /// Field or method index.
    pub index: u32,
}

/// `encoded_value`.
#[derive(Debug, Clone, PartialEq)]
#[allow(missing_docs)]
pub enum Enc {
    Byte(i8),
    Short(i16),
    Char(u16),
    Int(i32),
    Long(i64),
    Float(f32),
    Double(f64),
    MethodType(u32),
    MethodHandle(u32),
    String(u32),
    Type(u32),
    Field(u32),
    Method(u32),
    Enum(u32),
    Array(Vec<Enc>),
    Annotation(Annotation),
    Null,
    Bool(bool),
}

/// Encoded annotation.
#[derive(Debug, Clone, PartialEq)]
pub struct Annotation {
    /// 0 build, 1 runtime, 2 system.
    pub visibility: u8,
    /// Type index.
    pub ty: u32,
    /// (name string index, value).
    pub elems: Vec<(u32, Enc)>,
}

/// A try range and its handlers.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Try {
    /// First code unit.
    pub start: u32,
    /// One past the last code unit.
    pub end: u32,
    /// (type index, handler address).
    pub catches: Vec<(u32, u32)>,
    /// Catch-all address.
    pub catch_all: Option<u32>,
}

/// Method body.
#[derive(Debug, Clone, Default)]
pub struct Code {
    /// Register count.
    pub registers: u16,
    /// Incoming argument registers.
    pub ins: u16,
    /// Code units.
    pub insns: Vec<u16>,
    /// Exception tables.
    pub tries: Vec<Try>,
    /// (code unit, line).
    pub lines: Vec<(u32, u32)>,
}

/// Field definition.
#[derive(Debug, Clone)]
pub struct Field {
    /// Field index.
    pub idx: u32,
    /// Access flags.
    pub access: u32,
    /// Annotations.
    pub annotations: Vec<Annotation>,
    /// Initial static value.
    pub value: Option<Enc>,
}

/// Method definition.
#[derive(Debug, Clone)]
pub struct Method {
    /// Method index.
    pub idx: u32,
    /// Access flags.
    pub access: u32,
    /// Body.
    pub code: Option<Code>,
    /// Annotations.
    pub annotations: Vec<Annotation>,
    /// Annotations of the parameters; empty if there are none.
    pub parameters: Vec<Vec<Annotation>>,
}

/// Class definition.
#[derive(Debug, Clone)]
pub struct Class {
    /// Descriptor.
    pub name: String,
    /// Access flags.
    pub access: u32,
    /// Superclass descriptor.
    pub superclass: Option<String>,
    /// Interface descriptors.
    pub interfaces: Vec<String>,
    /// Source file name.
    pub source: Option<String>,
    /// Class annotations.
    pub annotations: Vec<Annotation>,
    /// Fields, static first.
    pub fields: Vec<Field>,
    /// Methods, direct first.
    pub methods: Vec<Method>,
}

/// A parsed DEX file.
#[derive(Debug, Default)]
pub struct Dex {
    /// Format version, e.g. 39.
    pub version: u32,
    /// String table.
    pub strings: Vec<String>,
    /// Type descriptors.
    pub types: Vec<String>,
    /// Prototypes.
    pub protos: Vec<Proto>,
    /// Field references.
    pub fields: Vec<FieldRef>,
    /// Method references.
    pub methods: Vec<MethodRef>,
    /// Call sites: handle, name, proto, extra args, as encoded values.
    pub call_sites: Vec<Vec<Enc>>,
    /// Method handles.
    pub handles: Vec<HandleRef>,
    /// Class definitions.
    pub classes: Vec<Class>,
}

/// Decodes MUTF-8, replacing unpaired surrogates.
fn mutf8(b: &[u8]) -> String {
    let (mut u, mut i) = (Vec::with_capacity(b.len()), 0);
    let g = |i: usize| b.get(i).copied().unwrap_or(0) as u16 & 0x3f;
    while i < b.len() {
        let c = b[i] as u16;
        if c < 0x80 {
            u.push(c);
            i += 1;
        } else if c & 0xe0 == 0xc0 {
            u.push((c & 0x1f) << 6 | g(i + 1));
            i += 2;
        } else {
            u.push((c & 0xf) << 12 | g(i + 1) << 6 | g(i + 2));
            i += 3;
        }
    }
    String::from_utf16_lossy(&u)
}

fn adler32(b: &[u8]) -> u32 {
    let (mut a, mut s) = (1u32, 0u32);
    for c in b.chunks(5552) {
        for x in c {
            a += *x as u32;
            s += a;
        }
        a %= 65521;
        s %= 65521;
    }
    s << 16 | a
}

struct Parser<'a> {
    b: &'a [u8],
    d: Dex,
}

impl Dex {
    /// Parses and verifies checksums.
    pub fn parse(b: &[u8]) -> R<Dex> {
        let version = match b.get(..8) {
            Some([b'd', b'e', b'x', b'\n', b'0', t, o, 0]) if t.is_ascii_digit() => {
                (t - b'0') as u32 * 10 + (*o).wrapping_sub(b'0') as u32
            }
            _ => return Err(DexError::Magic),
        };
        // 041 is a container format; a single-dex container has the same layout.
        if !(35..=41).contains(&version) {
            return Err(DexError::Magic);
        }
        let h = |o: usize| Rd::new(b, o).u32();
        let size = h(32)? as usize;
        let b = b.get(..size).ok_or(DexError::Truncated(size))?;
        if size < 112 {
            return Err(DexError::Truncated(size));
        }
        if adler32(&b[12..]) != h(8)? {
            return Err(DexError::Checksum("adler32"));
        }
        if Sha1::digest(&b[32..])[..] != b[12..32] {
            return Err(DexError::Checksum("SHA-1"));
        }
        Self::parse_unchecked(b, version)
    }

    /// Parses without checksum verification (used by fuzzing).
    pub fn parse_unchecked(b: &[u8], version: u32) -> R<Dex> {
        let mut p = Parser {
            b,
            d: Dex {
                version,
                ..Dex::default()
            },
        };
        p.run()?;
        Ok(p.d)
    }

    /// String by index.
    pub fn string(&self, i: u32) -> R<&str> {
        self.strings
            .get(i as usize)
            .map(String::as_str)
            .ok_or(DexError::Index("string", i as usize))
    }
    /// Type descriptor by index.
    pub fn ty(&self, i: u32) -> R<&str> {
        self.types
            .get(i as usize)
            .map(String::as_str)
            .ok_or(DexError::Index("type", i as usize))
    }
    /// Field by index.
    pub fn field(&self, i: u32) -> R<&FieldRef> {
        self.fields
            .get(i as usize)
            .ok_or(DexError::Index("field", i as usize))
    }
    /// Method by index.
    pub fn method(&self, i: u32) -> R<&MethodRef> {
        self.methods
            .get(i as usize)
            .ok_or(DexError::Index("method", i as usize))
    }
    /// Prototype by index.
    pub fn proto(&self, i: u32) -> R<&Proto> {
        self.protos
            .get(i as usize)
            .ok_or(DexError::Index("proto", i as usize))
    }
}

impl Parser<'_> {
    fn rd(&self, at: usize) -> Rd<'_> {
        Rd::new(self.b, at)
    }

    /// Reads a (count, offset) header pair, rejecting counts that cannot fit.
    fn table(&self, at: usize, item: usize) -> R<(usize, usize)> {
        let mut r = self.rd(at);
        let (n, off) = (r.u32()? as usize, r.u32()? as usize);
        if n > 0 && off.saturating_add(n.saturating_mul(item)) > self.b.len() {
            return Err(DexError::Truncated(off));
        }
        Ok((n, off))
    }

    fn run(&mut self) -> R<()> {
        let (n, off) = self.table(56, 4)?;
        for i in 0..n {
            let at = self.rd(off + i * 4).u32()? as usize;
            let mut r = self.rd(at);
            r.uleb()?;
            let tail = self.b.get(r.at..).ok_or(DexError::Truncated(at))?;
            let len = tail
                .iter()
                .position(|c| *c == 0)
                .ok_or(DexError::Truncated(at))?;
            let s = mutf8(&tail[..len]);
            self.d.strings.push(s);
        }
        let (n, off) = self.table(64, 4)?;
        for i in 0..n {
            let s = self.d.string(self.rd(off + i * 4).u32()?)?.to_owned();
            self.d.types.push(s);
        }
        let (n, off) = self.table(72, 12)?;
        for i in 0..n {
            let mut r = self.rd(off + i * 12 + 4);
            let ret = self.d.ty(r.u32()?)?.to_owned();
            let params = self.types_at(r.u32()? as usize)?;
            self.d.protos.push(Proto { ret, params });
        }
        let (n, off) = self.table(80, 8)?;
        for i in 0..n {
            let mut r = self.rd(off + i * 8);
            let (c, t, s) = (r.u16()?, r.u16()?, r.u32()?);
            let f = FieldRef {
                class: self.d.ty(c as u32)?.to_owned(),
                ty: self.d.ty(t as u32)?.to_owned(),
                name: self.d.string(s)?.to_owned(),
            };
            self.d.fields.push(f);
        }
        let (n, off) = self.table(88, 8)?;
        for i in 0..n {
            let mut r = self.rd(off + i * 8);
            let (c, p, s) = (r.u16()?, r.u16()?, r.u32()?);
            let m = MethodRef {
                class: self.d.ty(c as u32)?.to_owned(),
                proto: self.d.proto(p as u32)?.clone(),
                name: self.d.string(s)?.to_owned(),
            };
            self.d.methods.push(m);
        }
        self.map_list()?;
        let (n, off) = self.table(96, 32)?;
        for i in 0..n {
            let c = self.class(off + i * 32)?;
            self.d.classes.push(c);
        }
        Ok(())
    }

    /// Call sites and method handles are only reachable through the map list.
    fn map_list(&mut self) -> R<()> {
        let at = self.rd(52).u32()? as usize;
        if at == 0 {
            return Ok(());
        }
        let (mut sites, mut handles) = (vec![], vec![]);
        let mut r = self.rd(at);
        let n = r.u32()?;
        for _ in 0..n {
            let kind = r.u16()?;
            r.u16()?;
            let (count, off) = (r.u32()? as usize, r.u32()? as usize);
            if count > self.b.len() / 4 {
                return Err(DexError::Truncated(off));
            }
            for i in 0..count {
                match kind {
                    7 => {
                        let o = self.rd(off + i * 4).u32()? as usize;
                        let v = self.enc_array(&mut self.rd(o), 0)?;
                        sites.push(v);
                    }
                    8 => {
                        let mut h = self.rd(off + i * 8);
                        let kind = h.u16()?;
                        h.u16()?;
                        let index = h.u16()? as u32;
                        handles.push(HandleRef { kind, index });
                    }
                    _ => break,
                }
            }
        }
        self.d.call_sites = sites;
        self.d.handles = handles;
        Ok(())
    }

    fn types_at(&self, at: usize) -> R<Vec<String>> {
        if at == 0 {
            return Ok(vec![]);
        }
        let mut r = self.rd(at);
        let n = r.u32()?;
        (0..n)
            .map(|_| Ok(self.d.ty(r.u16()? as u32)?.to_owned()))
            .collect()
    }

    fn enc_array(&self, r: &mut Rd, depth: u8) -> R<Vec<Enc>> {
        let n = r.uleb()?;
        (0..n).map(|_| self.enc(r, depth + 1)).collect()
    }

    fn enc_annotation(&self, r: &mut Rd, visibility: u8, depth: u8) -> R<Annotation> {
        let ty = r.uleb()?;
        let n = r.uleb()?;
        let elems = (0..n)
            .map(|_| Ok((r.uleb()?, self.enc(r, depth + 1)?)))
            .collect::<R<_>>()?;
        Ok(Annotation {
            visibility,
            ty,
            elems,
        })
    }

    fn enc(&self, r: &mut Rd, depth: u8) -> R<Enc> {
        if depth > 60 {
            return Err(DexError::Malformed("nested encoded_value", r.at));
        }
        let at = r.at;
        let h = r.u8()?;
        let (arg, kind) = ((h >> 5) as usize, h & 0x1f);
        match kind {
            0x1c => return Ok(Enc::Array(self.enc_array(r, depth)?)),
            0x1d => return Ok(Enc::Annotation(self.enc_annotation(r, 1, depth)?)),
            0x1e => return Ok(Enc::Null),
            0x1f => return Ok(Enc::Bool(arg != 0)),
            _ => {}
        }
        let s = r.take(arg + 1)?;
        let mut z = [0u8; 8];
        z[..s.len()].copy_from_slice(s);
        let u = u64::from_le_bytes(z);
        let sh = 64 - 8 * s.len() as u32;
        let i = ((u << sh) as i64) >> sh;
        // Floating constants are right-zero-extended: the bytes given are the high bytes.
        let hi = u << sh;
        Ok(match kind {
            0x00 => Enc::Byte(i as i8),
            0x02 => Enc::Short(i as i16),
            0x03 => Enc::Char(u as u16),
            0x04 => Enc::Int(i as i32),
            0x06 => Enc::Long(i),
            0x10 => Enc::Float(f32::from_bits((hi >> 32) as u32)),
            0x11 => Enc::Double(f64::from_bits(hi)),
            0x15 => Enc::MethodType(u as u32),
            0x16 => Enc::MethodHandle(u as u32),
            0x17 => Enc::String(u as u32),
            0x18 => Enc::Type(u as u32),
            0x19 => Enc::Field(u as u32),
            0x1a => Enc::Method(u as u32),
            0x1b => Enc::Enum(u as u32),
            _ => return Err(DexError::Malformed("encoded_value", at)),
        })
    }

    fn annotation_set(&self, at: usize) -> R<Vec<Annotation>> {
        if at == 0 {
            return Ok(vec![]);
        }
        let mut r = self.rd(at);
        let n = r.u32()?;
        (0..n)
            .map(|_| {
                let mut a = self.rd(r.u32()? as usize);
                let v = a.u8()?;
                self.enc_annotation(&mut a, v, 0)
            })
            .collect()
    }

    fn class(&self, at: usize) -> R<Class> {
        let mut r = self.rd(at);
        let mut h = [0u32; 8];
        for x in &mut h {
            *x = r.u32()?;
        }
        let [cls, access, sup, ifs, src, ann, data, stat] = h;
        let opt = |i: u32| i != NO_INDEX;
        let mut c = Class {
            name: self.d.ty(cls)?.to_owned(),
            access,
            superclass: opt(sup)
                .then(|| self.d.ty(sup).map(str::to_owned))
                .transpose()?,
            interfaces: self.types_at(ifs as usize)?,
            source: opt(src)
                .then(|| self.d.string(src).map(str::to_owned))
                .transpose()?,
            annotations: vec![],
            fields: vec![],
            methods: vec![],
        };
        if data != 0 {
            let mut r = self.rd(data as usize);
            let n = [r.uleb()?, r.uleb()?, r.uleb()?, r.uleb()?];
            for count in &n[..2] {
                let mut idx = 0u32;
                for _ in 0..*count {
                    idx = idx.wrapping_add(r.uleb()?);
                    self.d.field(idx)?;
                    c.fields.push(Field {
                        idx,
                        access: r.uleb()?,
                        annotations: vec![],
                        value: None,
                    });
                }
            }
            for count in &n[2..] {
                let mut idx = 0u32;
                for _ in 0..*count {
                    idx = idx.wrapping_add(r.uleb()?);
                    self.d.method(idx)?;
                    let access = r.uleb()?;
                    let off = r.uleb()? as usize;
                    c.methods.push(Method {
                        idx,
                        access,
                        code: (off != 0).then(|| self.code(off)).transpose()?,
                        annotations: vec![],
                        parameters: vec![],
                    });
                }
            }
            if stat != 0 {
                let v = self.enc_array(&mut self.rd(stat as usize), 0)?;
                for (f, v) in c.fields.iter_mut().zip(v) {
                    f.value = Some(v);
                }
            }
        }
        if ann != 0 {
            let mut r = self.rd(ann as usize);
            let cls = r.u32()? as usize;
            let (nf, nm, np) = (r.u32()?, r.u32()?, r.u32()?);
            c.annotations = self.annotation_set(cls)?;
            for _ in 0..nf {
                let (i, off) = (r.u32()?, r.u32()? as usize);
                if let Some(f) = c.fields.iter_mut().find(|f| f.idx == i) {
                    f.annotations = self.annotation_set(off)?;
                }
            }
            for _ in 0..nm {
                let (i, off) = (r.u32()?, r.u32()? as usize);
                if let Some(m) = c.methods.iter_mut().find(|m| m.idx == i) {
                    m.annotations = self.annotation_set(off)?;
                }
            }
            for _ in 0..np {
                let (i, off) = (r.u32()?, r.u32()? as usize);
                if let Some(m) = c.methods.iter_mut().find(|m| m.idx == i) {
                    let mut l = self.rd(off);
                    // Methods have at most 255 parameters.
                    let n = l.u32()?.min(255);
                    m.parameters = (0..n)
                        .map(|_| self.annotation_set(l.u32()? as usize))
                        .collect::<R<_>>()?;
                }
            }
        }
        Ok(c)
    }

    fn code(&self, at: usize) -> R<Code> {
        let mut r = self.rd(at);
        let (registers, ins, _outs, tries) = (r.u16()?, r.u16()?, r.u16()?, r.u16()?);
        let (debug, n) = (r.u32()? as usize, r.u32()? as usize);
        if ins > registers {
            return Err(DexError::Malformed("code item", at));
        }
        let insns: Vec<u16> = r
            .take(n.checked_mul(2).ok_or(DexError::Truncated(at))?)?
            .chunks(2)
            .map(|c| u16::from_le_bytes([c[0], c[1]]))
            .collect();
        let mut c = Code {
            registers,
            ins,
            insns,
            ..Code::default()
        };
        if tries > 0 {
            if n % 2 == 1 {
                r.u16()?;
            }
            let base = r.at + tries as usize * 8;
            for _ in 0..tries {
                let (start, count, off) = (r.u32()?, r.u16()? as u32, r.u16()? as usize);
                let mut h = self.rd(base + off);
                let size = h.sleb()?;
                let mut catches = vec![];
                for _ in 0..size.unsigned_abs() {
                    catches.push((h.uleb()?, h.uleb()?));
                }
                let catch_all = (size <= 0).then(|| h.uleb()).transpose()?;
                c.tries.push(Try {
                    start,
                    end: start.saturating_add(count),
                    catches,
                    catch_all,
                });
            }
        }
        if debug != 0 {
            // Debug info is advisory: a malformed stream only loses line numbers.
            c.lines = self.lines(debug).unwrap_or_default();
        }
        Ok(c)
    }

    fn lines(&self, at: usize) -> R<Vec<(u32, u32)>> {
        let mut r = self.rd(at);
        let mut line = r.uleb()? as i32;
        for _ in 0..r.uleb()? {
            r.uleb()?;
        }
        let (mut pc, mut out) = (0u32, vec![]);
        loop {
            match r.u8()? {
                0 => return Ok(out),
                1 => pc = pc.wrapping_add(r.uleb()?),
                2 => line = line.wrapping_add(r.sleb()?),
                op @ (3 | 4) => {
                    for _ in 0..if op == 3 { 3 } else { 4 } {
                        r.uleb()?;
                    }
                }
                5 | 6 | 9 => {
                    r.uleb()?;
                }
                7 | 8 => {}
                op => {
                    let a = (op - 10) as i32;
                    line = line.wrapping_add(-4 + a % 15);
                    pc = pc.wrapping_add((a / 15) as u32);
                    out.push((pc, line as u32));
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    #[test]
    fn leb() {
        assert_eq!(Rd::new(&[0x80, 0x7f], 0).uleb(), Ok(16256));
        assert_eq!(Rd::new(&[0x7f], 0).sleb(), Ok(-1));
        assert_eq!(Rd::new(&[0x80, 0x7f], 0).sleb(), Ok(-128));
    }
    #[test]
    fn adler() {
        assert_eq!(adler32(b"Wikipedia"), 0x11E6_0398);
    }
    proptest! {
        #[test]
        fn never_panics(v in proptest::collection::vec(0u8..40, 112..600)) {
            let _ = Dex::parse_unchecked(&v, 35);
        }
    }
}

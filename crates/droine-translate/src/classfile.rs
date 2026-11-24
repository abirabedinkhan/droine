//! Minimal JVM class file writer. Spec: JVMS 21 chapter 4.

use std::collections::HashMap;

/// The class file limits were exceeded.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) struct PoolFull;

type R = Result<u16, PoolFull>;

#[derive(Hash, PartialEq, Eq, Clone)]
enum Key {
    Raw(Vec<u8>),
}

/// Interning constant pool.
#[derive(Default)]
pub(crate) struct Pool {
    map: HashMap<Key, u16>,
    bytes: Vec<u8>,
    next: u16,
}

/// Encodes a string as JVM modified UTF-8.
pub(crate) fn mutf8(s: &str) -> Vec<u8> {
    let mut v = Vec::with_capacity(s.len());
    for c in s.encode_utf16() {
        match c {
            1..=0x7f => v.push(c as u8),
            0 | 0x80..=0x7ff => v.extend([0xc0 | (c >> 6) as u8, 0x80 | (c & 0x3f) as u8]),
            _ => v.extend([
                0xe0 | (c >> 12) as u8,
                0x80 | (c >> 6 & 0x3f) as u8,
                0x80 | (c & 0x3f) as u8,
            ]),
        }
    }
    v
}

impl Pool {
    fn add(&mut self, b: Vec<u8>, slots: u16) -> R {
        let k = Key::Raw(b);
        if let Some(i) = self.map.get(&k) {
            return Ok(*i);
        }
        let i = self.next.max(1);
        if i > 65_500 {
            return Err(PoolFull);
        }
        let Key::Raw(b) = &k;
        self.bytes.extend_from_slice(b);
        self.map.insert(k, i);
        self.next = i + slots;
        Ok(i)
    }
    fn pair(&mut self, tag: u8, a: u16, b: u16) -> R {
        let (a, b) = (a.to_be_bytes(), b.to_be_bytes());
        self.add(vec![tag, a[0], a[1], b[0], b[1]], 1)
    }
    fn one(&mut self, tag: u8, a: u16) -> R {
        let a = a.to_be_bytes();
        self.add(vec![tag, a[0], a[1]], 1)
    }
    pub fn utf8(&mut self, s: &str) -> R {
        let m = mutf8(s);
        let len = u16::try_from(m.len()).map_err(|_| PoolFull)?;
        let mut b = vec![1];
        b.extend(len.to_be_bytes());
        b.extend(m);
        self.add(b, 1)
    }
    pub fn int(&mut self, v: i32) -> R {
        let mut b = vec![3];
        b.extend(v.to_be_bytes());
        self.add(b, 1)
    }
    pub fn float(&mut self, bits: u32) -> R {
        let mut b = vec![4];
        b.extend(bits.to_be_bytes());
        self.add(b, 1)
    }
    pub fn long(&mut self, v: i64) -> R {
        let mut b = vec![5];
        b.extend(v.to_be_bytes());
        self.add(b, 2)
    }
    pub fn double(&mut self, bits: u64) -> R {
        let mut b = vec![6];
        b.extend(bits.to_be_bytes());
        self.add(b, 2)
    }
    /// Class constant from an internal name or array descriptor.
    pub fn class(&mut self, name: &str) -> R {
        let n = self.utf8(name)?;
        self.one(7, n)
    }
    pub fn string(&mut self, s: &str) -> R {
        let n = self.utf8(s)?;
        self.one(8, n)
    }
    pub fn name_type(&mut self, n: &str, t: &str) -> R {
        let (n, t) = (self.utf8(n)?, self.utf8(t)?);
        self.pair(12, n, t)
    }
    /// Tag 9 field, 10 method, 11 interface method.
    pub fn member(&mut self, tag: u8, class: &str, name: &str, desc: &str) -> R {
        let (c, n) = (self.class(class)?, self.name_type(name, desc)?);
        self.pair(tag, c, n)
    }
    pub fn method_type(&mut self, d: &str) -> R {
        let n = self.utf8(d)?;
        self.one(16, n)
    }
    pub fn method_handle(&mut self, kind: u8, member: u16) -> R {
        let m = member.to_be_bytes();
        self.add(vec![15, kind, m[0], m[1]], 1)
    }
    pub fn invoke_dynamic(&mut self, bsm: u16, name: &str, desc: &str) -> R {
        let n = self.name_type(name, desc)?;
        self.pair(18, bsm, n)
    }
}

/// Byte buffer with big-endian writers.
#[derive(Default, Clone)]
pub(crate) struct Buf(pub Vec<u8>);

impl Buf {
    pub fn u1(&mut self, v: u8) -> &mut Self {
        self.0.push(v);
        self
    }
    pub fn u2(&mut self, v: u16) -> &mut Self {
        self.0.extend(v.to_be_bytes());
        self
    }
    pub fn u4(&mut self, v: u32) -> &mut Self {
        self.0.extend(v.to_be_bytes());
        self
    }
    pub fn raw(&mut self, b: &[u8]) -> &mut Self {
        self.0.extend_from_slice(b);
        self
    }
}

/// A list of attributes with its count.
#[derive(Default)]
pub(crate) struct Attrs(u16, Buf);

impl Attrs {
    pub fn add(&mut self, p: &mut Pool, name: &str, body: &[u8]) -> Result<(), PoolFull> {
        let n = p.utf8(name)?;
        self.0 += 1;
        self.1.u2(n).u4(body.len() as u32).raw(body);
        Ok(())
    }
    pub fn write(&self, out: &mut Buf) {
        out.u2(self.0).raw(&self.1 .0);
    }
}

/// A class under construction.
#[derive(Default)]
pub(crate) struct ClassWriter {
    pub pool: Pool,
    pub access: u16,
    pub this: u16,
    pub sup: u16,
    pub interfaces: Vec<u16>,
    pub fields: Vec<Buf>,
    pub methods: Vec<Buf>,
    pub attrs: Attrs,
    /// Bootstrap method table entries.
    pub bootstraps: Vec<Vec<u8>>,
}

impl ClassWriter {
    /// Interns a bootstrap method entry.
    pub fn bootstrap(&mut self, e: Vec<u8>) -> u16 {
        if let Some(i) = self.bootstraps.iter().position(|x| *x == e) {
            return i as u16;
        }
        self.bootstraps.push(e);
        self.bootstraps.len() as u16 - 1
    }
    /// Serialises the class with class file version `major`.
    pub fn finish(mut self, major: u16) -> Result<Vec<u8>, PoolFull> {
        if !self.bootstraps.is_empty() {
            let mut b = Buf::default();
            b.u2(self.bootstraps.len() as u16);
            for e in &self.bootstraps {
                b.raw(e);
            }
            self.attrs.add(&mut self.pool, "BootstrapMethods", &b.0)?;
        }
        let mut o = Buf::default();
        o.u4(0xCAFE_BABE).u2(0).u2(major);
        o.u2(self.pool.next.max(1)).raw(&self.pool.bytes);
        o.u2(self.access).u2(self.this).u2(self.sup);
        o.u2(self.interfaces.len() as u16);
        for i in &self.interfaces {
            o.u2(*i);
        }
        for list in [&self.fields, &self.methods] {
            o.u2(list.len() as u16);
            for f in list {
                o.raw(&f.0);
            }
        }
        self.attrs.write(&mut o);
        Ok(o.0)
    }
}

//! Bounds-checked little-endian access and the shared string pool format.

use crate::ApkError;

pub(crate) const CHUNK_POOL: u16 = 0x0001;

pub(crate) fn slice(b: &[u8], at: usize, len: usize) -> Result<&[u8], ApkError> {
    at.checked_add(len)
        .and_then(|e| b.get(at..e))
        .ok_or(ApkError::Truncated(at))
}
pub(crate) fn u8(b: &[u8], at: usize) -> Result<u8, ApkError> {
    b.get(at).copied().ok_or(ApkError::Truncated(at))
}
pub(crate) fn u16(b: &[u8], at: usize) -> Result<u16, ApkError> {
    let s = slice(b, at, 2)?;
    Ok(u16::from_le_bytes([s[0], s[1]]))
}
pub(crate) fn u32(b: &[u8], at: usize) -> Result<u32, ApkError> {
    let s = slice(b, at, 4)?;
    Ok(u32::from_le_bytes([s[0], s[1], s[2], s[3]]))
}

/// One resource chunk: `data` spans the whole chunk, header included.
pub(crate) struct Chunk<'a> {
    pub kind: u16,
    pub header: usize,
    pub data: &'a [u8],
}

/// Splits `b[at..]` into chunks.
pub(crate) fn chunks(b: &[u8], mut at: usize) -> Result<Vec<Chunk<'_>>, ApkError> {
    let mut out = vec![];
    while at + 8 <= b.len() {
        let (kind, header, size) = (u16(b, at)?, u16(b, at + 2)? as usize, u32(b, at + 4)?);
        let size = size as usize;
        if header < 8 || size < header {
            return Err(ApkError::BadChunk(at));
        }
        out.push(Chunk {
            kind,
            header,
            data: slice(b, at, size)?,
        });
        at += size;
    }
    Ok(out)
}

/// `ResStringPool`, decoded eagerly. Style spans are ignored.
#[derive(Debug, Default)]
pub(crate) struct StringPool(Vec<String>);

impl StringPool {
    pub fn parse(c: &Chunk) -> Result<Self, ApkError> {
        let b = c.data;
        let (count, flags, start) = (u32(b, 8)? as usize, u32(b, 16)?, u32(b, 20)? as usize);
        if count > b.len() / 4 {
            return Err(ApkError::BadChunk(8));
        }
        let mut v = Vec::with_capacity(count);
        for i in 0..count {
            let off = start
                .checked_add(u32(b, c.header + i * 4)? as usize)
                .ok_or(ApkError::BadChunk(0))?;
            v.push(if flags & 0x100 != 0 {
                utf8(b, off)?
            } else {
                utf16(b, off)?
            });
        }
        Ok(Self(v))
    }
    pub fn get(&self, i: u32) -> Option<&str> {
        self.0.get(i as usize).map(String::as_str)
    }
    pub fn str(&self, i: u32) -> Result<String, ApkError> {
        self.get(i).map(str::to_owned).ok_or(ApkError::BadIndex(i))
    }
}

fn utf8(b: &[u8], mut at: usize) -> Result<String, ApkError> {
    // UTF-16 length, then UTF-8 length; each 1 or 2 bytes.
    if u8(b, at)? & 0x80 != 0 {
        at += 1;
    }
    at += 1;
    let mut n = u8(b, at)? as usize;
    at += 1;
    if n & 0x80 != 0 {
        n = (n & 0x7f) << 8 | u8(b, at)? as usize;
        at += 1;
    }
    Ok(String::from_utf8_lossy(slice(b, at, n)?).into_owned())
}

fn utf16(b: &[u8], mut at: usize) -> Result<String, ApkError> {
    let mut n = u16(b, at)? as usize;
    at += 2;
    if n & 0x8000 != 0 {
        n = (n & 0x7fff) << 16 | u16(b, at)? as usize;
        at += 2;
    }
    let s: Vec<u16> = slice(b, at, n.checked_mul(2).ok_or(ApkError::Truncated(at))?)?
        .chunks(2)
        .map(|c| u16::from_le_bytes([c[0], c[1]]))
        .collect();
    Ok(String::from_utf16_lossy(&s))
}

/// `Res_value`: a typed 32-bit value.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Value {
    /// `Res_value::dataType`, see the `TYPE_*` constants.
    pub kind: u8,
    /// Raw data word.
    pub data: u32,
    /// Resolved text when `kind` is [`Value::STRING`].
    pub text: Option<String>,
}

impl Value {
    /// `TYPE_REFERENCE`.
    pub const REFERENCE: u8 = 1;
    /// `TYPE_ATTRIBUTE`.
    pub const ATTRIBUTE: u8 = 2;
    /// `TYPE_STRING`.
    pub const STRING: u8 = 3;

    pub(crate) fn parse(b: &[u8], at: usize, pool: &StringPool) -> Result<Self, ApkError> {
        let (kind, data) = (u8(b, at + 3)?, u32(b, at + 4)?);
        let text = if kind == Self::STRING {
            Some(pool.str(data)?)
        } else {
            None
        };
        Ok(Self { kind, data, text })
    }
}

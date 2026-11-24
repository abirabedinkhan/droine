//! Binary XML (AXML) decoder. Spec: AOSP `ResourceTypes.h` (`ResXMLTree_*`).

use crate::raw::{chunks, u16, u32, StringPool, Value, CHUNK_POOL};
use crate::ApkError;

/// One XML attribute.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Attr {
    /// Namespace URI, or empty.
    pub ns: String,
    /// Local name.
    pub name: String,
    /// Attribute resource id, or 0.
    pub res_id: u32,
    /// Typed value.
    pub value: Value,
}

/// A decoded XML event.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Event {
    /// `<name ...>`
    Start(String, Vec<Attr>),
    /// `</name>`
    End(String),
    /// Character data.
    Text(String),
}

/// Decodes a whole document.
pub fn parse(b: &[u8]) -> Result<Vec<Event>, ApkError> {
    if u16(b, 0)? != 0x0003 {
        return Err(ApkError::BadChunk(0));
    }
    let (mut pool, mut map, mut out) = (StringPool::default(), vec![], vec![]);
    for c in chunks(b, u16(b, 2)? as usize)? {
        let d = c.data;
        match c.kind {
            CHUNK_POOL => pool = StringPool::parse(&c)?,
            0x0180 => {
                map = (c.header..d.len() / 4 * 4)
                    .step_by(4)
                    .map(|i| u32(d, i))
                    .collect::<Result<_, _>>()?
            }
            0x0102 => {
                let h = c.header;
                let name = pool.str(u32(d, h + 4)?)?;
                let (start, size, n) = (
                    u16(d, h + 8)? as usize,
                    u16(d, h + 10)? as usize,
                    u16(d, h + 12)?,
                );
                let mut attrs = vec![];
                for i in 0..n as usize {
                    let a = h + start + i * size;
                    let idx = u32(d, a + 4)?;
                    let mut value = Value::parse(d, a + 12, &pool)?;
                    if value.text.is_none() {
                        value.text = pool.get(u32(d, a + 8)?).map(str::to_owned);
                    }
                    attrs.push(Attr {
                        ns: pool.get(u32(d, a)?).unwrap_or("").to_owned(),
                        name: pool.str(idx)?,
                        res_id: map.get(idx as usize).copied().unwrap_or(0),
                        value,
                    });
                }
                out.push(Event::Start(name, attrs));
            }
            0x0103 => out.push(Event::End(pool.str(u32(d, c.header + 4)?)?)),
            0x0104 => out.push(Event::Text(pool.str(u32(d, c.header)?)?)),
            _ => {} // namespaces carry no information we need
        }
    }
    Ok(out)
}

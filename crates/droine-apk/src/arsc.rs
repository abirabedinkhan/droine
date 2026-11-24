//! `resources.arsc` decoder and configuration matching.
//! Spec: AOSP `ResourceTypes.h` (`ResTable_*`).

use crate::raw::{chunks, slice, u16, u32, u8, StringPool, Value, CHUNK_POOL};
use crate::ApkError;
use std::collections::BTreeMap;

/// The subset of `ResTable_config` that Droine matches on.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Config {
    /// ISO 639-1 language, empty for any.
    pub lang: String,
    /// ISO 3166 region, empty for any.
    pub region: String,
    /// 0 any, 1 portrait, 2 landscape.
    pub orientation: u8,
    /// Density in dpi; 0 default, 0xfffe any, 0xffff none.
    pub density: u16,
    /// Minimum SDK level.
    pub sdk: u16,
    /// `screenLayout` byte.
    pub screen_layout: u8,
    /// `uiMode` byte.
    pub ui_mode: u8,
    /// Smallest width in dp.
    pub sw_dp: u16,
    /// Width in dp.
    pub w_dp: u16,
    /// Height in dp.
    pub h_dp: u16,
    /// Mobile country code.
    pub mcc: u16,
}

impl Config {
    fn parse(b: &[u8]) -> Result<Self, ApkError> {
        // Configs grew over time; missing trailing fields read as zero.
        let mut p = [0u8; 64];
        let n = (u32(b, 0)? as usize).min(64).min(b.len());
        p[..n].copy_from_slice(&b[..n]);
        let s = |a: usize| {
            p[a..a + 2]
                .iter()
                .filter(|c| c.is_ascii_alphanumeric())
                .map(|c| *c as char)
                .collect::<String>()
        };
        Ok(Self {
            mcc: u16(&p, 4)?,
            // The packed 3-letter form has the high bit set; it never matches a 2-letter host.
            lang: if p[8] & 0x80 != 0 { "???".into() } else { s(8) },
            region: s(10),
            orientation: p[12],
            density: u16(&p, 14)?,
            sdk: u16(&p, 24)?,
            screen_layout: p[28],
            ui_mode: p[29],
            sw_dp: u16(&p, 30)?,
            w_dp: u16(&p, 32)?,
            h_dp: u16(&p, 34)?,
        })
    }

    /// Returns a preference key if this config suits `dev`; larger is better.
    fn rank(&self, dev: &Config) -> Option<[i64; 9]> {
        let fits = |q: u16, d: u16| q == 0 || q <= d;
        let night = self.ui_mode & 0x30;
        if self.mcc != 0
            || (!self.lang.is_empty() && self.lang != dev.lang)
            || (!self.region.is_empty() && self.region != dev.region)
            || (self.orientation != 0 && self.orientation != dev.orientation)
            || !fits(self.sdk, dev.sdk)
            || !fits(self.sw_dp, dev.sw_dp)
            || !fits(self.w_dp, dev.w_dp)
            || !fits(self.h_dp, dev.h_dp)
            || (night != 0 && night != dev.ui_mode & 0x30)
            || (self.ui_mode & 0xf) > 1
            || (self.screen_layout & 0xc0) == 0x80
            || (self.screen_layout & 0xf) > (dev.screen_layout & 0xf)
        {
            return None;
        }
        // anydpi beats all; then >= device density, closest first; then closest below.
        let density = match self.density {
            0xfffe => 1 << 20,
            0 | 0xffff => -(1 << 10),
            d if d >= dev.density => (1 << 16) - d as i64,
            d => d as i64,
        };
        Some([
            !self.lang.is_empty() as i64,
            !self.region.is_empty() as i64,
            self.sw_dp as i64,
            self.w_dp as i64 + self.h_dp as i64,
            (self.screen_layout & 0xf) as i64,
            self.orientation as i64,
            night as i64,
            density,
            self.sdk as i64,
        ])
    }
}

/// A resource: a plain value or a bag (style, array, plurals).
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Entry {
    /// Single value.
    Simple(Value),
    /// Parent resource id and (key, value) pairs.
    Bag(u32, Vec<(u32, Value)>),
}

#[derive(Debug, Default)]
struct Res {
    name: String,
    kind: String,
    variants: Vec<(Config, Entry)>,
}

/// A decoded resource table.
#[derive(Debug, Default)]
pub struct Table {
    res: BTreeMap<u32, Res>,
    /// (package id, package name)
    packages: Vec<(u32, String)>,
}

impl Table {
    /// Decodes `resources.arsc`.
    pub fn parse(b: &[u8]) -> Result<Self, ApkError> {
        if u16(b, 0)? != 0x0002 {
            return Err(ApkError::BadChunk(0));
        }
        let (mut t, mut pool) = (Table::default(), StringPool::default());
        for c in chunks(b, u16(b, 2)? as usize)? {
            match c.kind {
                CHUNK_POOL => pool = StringPool::parse(&c)?,
                0x0200 => t.package(c.data, c.header, &pool)?,
                _ => {}
            }
        }
        Ok(t)
    }

    fn package(&mut self, b: &[u8], header: usize, pool: &StringPool) -> Result<(), ApkError> {
        let pkg = u32(b, 8)? & 0xff;
        let name: Vec<u16> = slice(b, 12, 256)?
            .chunks(2)
            .map(|c| u16::from_le_bytes([c[0], c[1]]))
            .take_while(|c| *c != 0)
            .collect();
        self.packages.push((pkg, String::from_utf16_lossy(&name)));
        let mut pools = vec![];
        for c in chunks(b, header)? {
            match c.kind {
                CHUNK_POOL => pools.push(StringPool::parse(&c)?),
                0x0201 if pools.len() >= 2 => {
                    self.types(c.data, c.header, pkg, &pools[0], &pools[1], pool)?
                }
                _ => {}
            }
        }
        Ok(())
    }

    fn types(
        &mut self,
        b: &[u8],
        header: usize,
        pkg: u32,
        tnames: &StringPool,
        keys: &StringPool,
        pool: &StringPool,
    ) -> Result<(), ApkError> {
        let (id, flags) = (u8(b, 8)? as u32, u8(b, 9)?);
        let (count, start) = (u32(b, 12)? as usize, u32(b, 16)? as usize);
        let cfg = Config::parse(b.get(20..).ok_or(ApkError::Truncated(20))?)?;
        let kind = tnames.str(id.wrapping_sub(1))?;
        if count > b.len() {
            return Err(ApkError::BadChunk(12));
        }
        for i in 0..count {
            let (idx, off) = if flags & 1 != 0 {
                let p = header + i * 4;
                (u16(b, p)? as u32, u16(b, p + 2)? as usize * 4)
            } else if flags & 2 != 0 {
                match u16(b, header + i * 2)? {
                    0xffff => continue,
                    o => (i as u32, o as usize * 4),
                }
            } else {
                match u32(b, header + i * 4)? {
                    u32::MAX => continue,
                    o => (i as u32, o as usize),
                }
            };
            let at = start.checked_add(off).ok_or(ApkError::BadChunk(start))?;
            let eflags = u16(b, at + 2)?;
            let (key, entry) = if eflags & 8 != 0 {
                let (kind, data) = ((eflags >> 8) as u8, u32(b, at + 4)?);
                let text = (kind == Value::STRING)
                    .then(|| pool.str(data))
                    .transpose()?;
                (
                    u16(b, at)? as u32,
                    Entry::Simple(Value { kind, data, text }),
                )
            } else if eflags & 1 != 0 {
                let n = u32(b, at + 12)? as usize;
                if n > b.len() / 12 {
                    return Err(ApkError::BadChunk(at));
                }
                let m = at + u16(b, at)? as usize;
                let items = (0..n)
                    .map(|k| {
                        let p = m + k * 12;
                        Ok((u32(b, p)?, Value::parse(b, p + 4, pool)?))
                    })
                    .collect::<Result<_, ApkError>>()?;
                (u32(b, at + 4)?, Entry::Bag(u32(b, at + 8)?, items))
            } else {
                let v = Value::parse(b, at + u16(b, at)? as usize, pool)?;
                (u32(b, at + 4)?, Entry::Simple(v))
            };
            let r = self
                .res
                .entry(pkg << 24 | id << 16 | (idx & 0xffff))
                .or_default();
            if r.kind.is_empty() {
                r.kind.clone_from(&kind);
                r.name = keys.str(key)?;
            }
            r.variants.push((cfg.clone(), entry));
        }
        Ok(())
    }

    /// Best entry of `id` for the device configuration.
    pub fn get(&self, id: u32, dev: &Config) -> Option<(&Config, &Entry)> {
        self.res
            .get(&id)?
            .variants
            .iter()
            .filter_map(|(c, e)| Some((c.rank(dev)?, c, e)))
            .max_by_key(|x| x.0)
            .map(|x| (x.1, x.2))
    }

    /// Follows references until a concrete entry is found.
    pub fn resolve(&self, mut id: u32, dev: &Config) -> Option<&Entry> {
        for _ in 0..20 {
            match self.get(id, dev)?.1 {
                Entry::Simple(v) if v.kind == Value::REFERENCE => id = v.data,
                e => return Some(e),
            }
        }
        None
    }

    /// Resolves to a string.
    pub fn string(&self, id: u32, dev: &Config) -> Option<String> {
        match self.resolve(id, dev)? {
            Entry::Simple(v) => v.text.clone(),
            Entry::Bag(..) => None,
        }
    }

    /// (package, type, name) of `id`.
    pub fn name(&self, id: u32) -> Option<(&str, &str, &str)> {
        let r = self.res.get(&id)?;
        let p = self.packages.iter().find(|p| p.0 == id >> 24)?;
        Some((&p.1, &r.kind, &r.name))
    }

    /// Finds a resource by type and name.
    pub fn find(&self, kind: &str, name: &str) -> Option<u32> {
        self.res
            .iter()
            .find(|(_, r)| r.kind == kind && r.name == name)
            .map(|x| *x.0)
    }

    /// Number of resources.
    pub fn len(&self) -> usize {
        self.res.len()
    }

    /// True if the table is empty.
    pub fn is_empty(&self) -> bool {
        self.res.is_empty()
    }

    /// The configuration Droine presents to apps.
    pub fn host_config(lang: &str, density: u16, w_dp: u16, h_dp: u16) -> Config {
        Config {
            lang: lang.into(),
            region: String::new(),
            orientation: if w_dp > h_dp { 2 } else { 1 },
            density,
            sdk: 34,
            screen_layout: 2,
            ui_mode: 0x11,
            sw_dp: w_dp.min(h_dp),
            w_dp,
            h_dp,
            mcc: 0,
        }
    }
}

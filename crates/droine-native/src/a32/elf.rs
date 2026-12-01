//! 32-bit ARM shared object loader. Segments are copied below 4 GiB; relocations are REL or
//! RELA, plain, packed (APS2) or relative-only (RELR).

use super::{libc, mem};
use crate::elf::{in_dir, is_system, LoadError, Module};
use crate::rt;
use std::collections::HashMap;
use std::path::Path;
use std::sync::Arc;

type R<T> = Result<T, LoadError>;

fn g(b: &[u8], a: usize, n: usize) -> Option<u32> {
    let s = b.get(a..a.checked_add(n)?)?;
    let mut v = [0; 4];
    v[..n].copy_from_slice(s);
    Some(u32::from_le_bytes(v))
}

/// True for a 32-bit little-endian ARM ELF file.
pub fn is_arm32(b: &[u8]) -> bool {
    b.len() >= 52 && b.starts_with(b"\x7fELF") && b[4] == 1 && b[5] == 1 && g(b, 18, 2) == Some(40)
}

/// Names imported and exported by a shared object, read without loading it.
pub fn symbols(b: &[u8]) -> Result<(Vec<String>, Vec<String>), &'static str> {
    if !is_arm32(b) {
        return Err("not a 32-bit ARM object");
    }
    let bad = "malformed section table";
    let (off, size, n) = (
        g(b, 32, 4).ok_or(bad)? as usize,
        g(b, 46, 2).ok_or(bad)? as usize,
        g(b, 48, 2).ok_or(bad)? as usize,
    );
    let sec = |i: usize, f: usize| -> Option<usize> {
        Some(g(b, off.checked_add(i.checked_mul(size)?)?.checked_add(f)?, 4)? as usize)
    };
    let (mut imp, mut exp) = (vec![], vec![]);
    for i in 0..n {
        if sec(i, 4) != Some(11) {
            continue;
        }
        let (so, sz, link) = (
            sec(i, 16).ok_or(bad)?,
            sec(i, 20).ok_or(bad)?,
            sec(i, 24).ok_or(bad)?,
        );
        let str_off = sec(link, 16).ok_or(bad)?;
        for k in 1..sz / 16 {
            let s = so.checked_add(k * 16).ok_or(bad)?;
            let name = str_off
                .checked_add(g(b, s, 4).ok_or(bad)? as usize)
                .ok_or(bad)?;
            let t = b.get(name..).ok_or(bad)?;
            let end = t.iter().position(|c| *c == 0).ok_or(bad)?;
            let name = String::from_utf8_lossy(&t[..end]).into_owned();
            let (info, shndx) = (g(b, s + 12, 1).ok_or(bad)?, g(b, s + 14, 2).ok_or(bad)?);
            if shndx != 0 {
                exp.push(name);
            } else if info >> 4 == 1 {
                imp.push(name);
            }
        }
    }
    Ok((imp, exp))
}

/// Bounds-checked view of a mapped module.
struct Image {
    base: u32,
    size: u32,
}
impl Image {
    fn ok(&self, a: u32, n: u32) -> Option<u64> {
        (a.checked_add(n)? <= self.size).then(|| (self.base + a) as u64)
    }
    fn r8(&self, a: u32) -> Option<u8> {
        self.ok(a, 1).map(rt::read)
    }
    fn r16(&self, a: u32) -> Option<u16> {
        self.ok(a, 2).map(rt::read)
    }
    fn r32(&self, a: u32) -> Option<u32> {
        self.ok(a, 4).map(rt::read)
    }
    fn w32(&self, a: u32, v: u32) -> Option<()> {
        self.ok(a, 4).map(|p| rt::write(p, &v.to_le_bytes()))
    }
    fn str(&self, a: u32) -> Option<String> {
        let mut v = vec![];
        for i in 0..4096 {
            match self.r8(a.checked_add(i)?)? {
                0 => return Some(String::from_utf8_lossy(&v).into_owned()),
                c => v.push(c),
            }
        }
        None
    }
    fn symbol_count(&self, hash: Option<u32>, gnu: Option<u32>) -> Option<u32> {
        if let Some(h) = hash {
            return self.r32(h + 4);
        }
        let h = gnu?;
        let (nb, first, bloom) = (self.r32(h)?, self.r32(h + 4)?, self.r32(h + 8)?);
        let buckets = h + 16 + bloom * 4;
        let chains = buckets + nb * 4;
        let mut last = 0;
        for i in 0..nb {
            last = last.max(self.r32(buckets + i * 4)?);
        }
        if last < first {
            return Some(first);
        }
        while self.r32(chains + (last - first) * 4)? & 1 == 0 {
            last += 1;
        }
        Some(last + 1)
    }
}

/// Android packed relocations ("APS2"): offset, info, addend.
fn packed(img: &Image, tab: u32, size: u32) -> Option<Vec<(u32, u32, u32)>> {
    if img.r32(tab)? != u32::from_le_bytes(*b"APS2") {
        return None;
    }
    let mut p = tab + 4;
    let mut leb = || -> Option<i64> {
        let (mut v, mut s) = (0i64, 0);
        loop {
            if p >= tab + size || s > 63 {
                return None;
            }
            let b = img.r8(p)?;
            p += 1;
            v |= ((b & 0x7f) as i64) << s;
            s += 7;
            if b & 0x80 == 0 {
                if s < 64 && b & 0x40 != 0 {
                    v |= -1 << s;
                }
                return Some(v);
            }
        }
    };
    let (mut left, mut off) = (leb()?, leb()?);
    let (mut out, mut add) = (vec![], 0i64);
    while left > 0 {
        let (n, flags) = (leb()?, leb()?);
        if n <= 0 {
            return None;
        }
        let delta = if flags & 2 != 0 { Some(leb()?) } else { None };
        let info = if flags & 1 != 0 { Some(leb()?) } else { None };
        if flags & 12 == 12 {
            add = add.wrapping_add(leb()?);
        } else if flags & 8 == 0 {
            add = 0;
        }
        for _ in 0..n {
            off = off.wrapping_add(match delta {
                Some(d) => d,
                None => leb()?,
            });
            let i = match info {
                Some(i) => i,
                None => leb()?,
            };
            if flags & 12 == 8 {
                add = add.wrapping_add(leb()?);
            }
            out.push((off as u32, i as u32, add as u32));
        }
        left -= n;
    }
    Some(out)
}

/// Loads a library and its dependencies and runs their initialisers.
pub fn load(path: &Path) -> R<Arc<Module>> {
    let name = path
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_default();
    if let Some(m) = crate::elf::modules().into_iter().find(|m| m.name == name) {
        return Ok(m);
    }
    let b = std::fs::read(path).map_err(|e| LoadError::Io(name.clone(), e))?;
    let bad = |s| LoadError::Format(name.clone(), s);
    if !is_arm32(&b) {
        return Err(bad("not a 32-bit ARM object"));
    }
    if g(&b, 16, 2) != Some(3) {
        return Err(bad("not a shared object"));
    }
    let t = "truncated";
    let (pho, phs, phn) = (
        g(&b, 28, 4).ok_or_else(|| bad(t))? as usize,
        g(&b, 42, 2).ok_or_else(|| bad(t))? as usize,
        g(&b, 44, 2).ok_or_else(|| bad(t))? as usize,
    );
    // (type, offset, vaddr, filesz, memsz)
    let mut ph = vec![];
    for i in 0..phn {
        let p = pho + i * phs;
        let f = |o: usize| g(&b, p + o, 4).ok_or_else(|| bad(t));
        ph.push((f(0)?, f(4)?, f(8)?, f(16)?, f(20)?));
    }
    let end = ph
        .iter()
        .filter(|p| p.0 == 1)
        .map(|p| p.2 as u64 + p.4 as u64)
        .max()
        .unwrap_or(0);
    if end == 0 || end > 1 << 30 {
        return Err(bad("implausible size"));
    }
    let size = ((end + 0xffff) & !0xffff) as u32;
    let base = mem::map(size, 0x1_0000);
    if base == 0 {
        return Err(bad("no memory below 4 GiB for it"));
    }
    for p in ph.iter().filter(|p| p.0 == 1) {
        let src = b
            .get(p.1 as usize..(p.1 as usize).saturating_add(p.3 as usize))
            .ok_or_else(|| bad(t))?;
        if p.3 > p.4 {
            return Err(bad("segment larger in file than in memory"));
        }
        rt::write((base + p.2) as u64, src);
    }
    let img = Image { base, size };
    let mut dynv: HashMap<u32, u32> = HashMap::new();
    let mut needed = vec![];
    if let Some(d) = ph.iter().find(|p| p.0 == 2) {
        for i in 0..d.4 / 8 {
            let (tag, val) = (
                img.r32(d.2 + i * 8).ok_or_else(|| bad(t))?,
                img.r32(d.2 + i * 8 + 4).ok_or_else(|| bad(t))?,
            );
            match tag {
                0 => break,
                1 => needed.push(val),
                _ => {
                    dynv.insert(tag, val);
                }
            }
        }
    }
    let d = |k: u32| dynv.get(&k).copied();
    let (symtab, strtab) = (d(6).unwrap_or(0), d(5).unwrap_or(0));
    let sym_name = |i: u32| img.str(strtab + img.r32(symtab + i * 16)?);
    let count = img.symbol_count(d(4), d(0x6fff_fef5)).unwrap_or(0);
    let mut syms = HashMap::new();
    for i in 1..count {
        let s = symtab + i * 16;
        let (Some(val), Some(info), Some(shndx)) =
            (img.r32(s + 4), img.r8(s + 12), img.r16(s + 14))
        else {
            break;
        };
        if shndx != 0 && info >> 4 != 0 && info & 15 != 6 {
            if let Some(n) = sym_name(i) {
                let abs = shndx == 0xfff1;
                syms.insert(n, if abs { val } else { base.wrapping_add(val) } as u64);
            }
        }
    }
    let needed: Vec<String> = needed
        .into_iter()
        .map(|n| img.str(strtab + n).ok_or_else(|| bad(t)))
        .collect::<R<_>>()?;
    let m = Arc::new(Module {
        name: name.clone(),
        base: base as u64,
        size: size as u64,
        phdr: ((base as u64) + pho as u64, phn as u16),
        syms,
        tls: None,
        needed: needed.clone(),
        arm32: true,
    });
    crate::elf::register(m.clone());
    for n in needed {
        let file = in_dir(&n);
        if file.exists() {
            load(&file)?;
        } else if !is_system(&n) {
            return Err(LoadError::Dependency(name.clone(), n));
        }
    }
    let scope = crate::elf::scope(&m);
    let resolve = |i: u32| -> Option<u32> {
        let s = symtab + i * 16;
        let (val, info, shndx) = (img.r32(s + 4)?, img.r8(s + 12)?, img.r16(s + 14)?);
        if shndx != 0 {
            return Some(if shndx == 0xfff1 {
                val
            } else {
                base.wrapping_add(val)
            });
        }
        if i == 0 {
            return Some(0);
        }
        let n = sym_name(i)?;
        Some(
            match scope
                .iter()
                .find_map(|m| m.syms.get(&n).copied())
                .map(|a| a as u32)
                .or_else(|| libc::symbol(&n))
                .or_else(|| crate::elf::find(&n).map(|a| a as u32))
            {
                Some(a) => a,
                None if info >> 4 == 2 => 0,
                None => libc::missing_symbol(&n),
            },
        )
    };
    // Relocations: `add` is None for REL, whose addend is the word in place.
    let reloc = |off: u32, info: u32, add: Option<u32>| -> R<()> {
        let sym = info >> 8;
        let a = match add {
            Some(a) => a,
            None => img.r32(off).ok_or_else(|| bad("relocation out of range"))?,
        };
        let s = || resolve(sym).ok_or_else(|| bad("bad symbol"));
        let put = |v: u32| {
            img.w32(off, v)
                .ok_or_else(|| bad("relocation out of range"))
        };
        match info & 0xff {
            0 => Ok(()),
            2 => put(s()?.wrapping_add(a)),
            3 => put(s()?.wrapping_add(a).wrapping_sub(base.wrapping_add(off))),
            21 | 22 => put(s()?.wrapping_add(if add.is_some() { a } else { 0 })),
            23 => put(base.wrapping_add(a)),
            17..=19 => Err(bad(
                "ELF TLS (TLS_DTPMOD32, TLS_DTPOFF32, TLS_TPOFF32) is not supported",
            )),
            _ => Err(bad("unknown relocation type")),
        }
    };
    if let Some(tab) = d(36).or_else(|| d(0x6fff_e000)) {
        let sz = d(35).or_else(|| d(0x6fff_e001)).unwrap_or(0);
        let mut at = 0u32;
        let fix = |a: u32| -> Option<()> { img.w32(a, img.r32(a)?.wrapping_add(base)) };
        for i in 0..sz / 4 {
            let e = img.r32(tab + i * 4).ok_or_else(|| bad("bad RELR table"))?;
            if e & 1 == 0 {
                fix(e).ok_or_else(|| bad("bad RELR table"))?;
                at = e + 4;
            } else {
                for k in 0..31 {
                    if e >> (k + 1) & 1 != 0 {
                        fix(at + k * 4).ok_or_else(|| bad("bad RELR table"))?;
                    }
                }
                at += 31 * 4;
            }
        }
    }
    for (tab, sz, rela) in [
        (0x6000_000f, 0x6000_0010, false),
        (0x6000_0011, 0x6000_0012, true),
    ] {
        if let (Some(tab), Some(sz)) = (d(tab), d(sz)) {
            for (o, i, a) in packed(&img, tab, sz).ok_or_else(|| bad("bad packed relocations"))? {
                reloc(o, i, rela.then_some(a))?;
            }
        }
    }
    let table = |tab: Option<u32>, size: Option<u32>, rela: bool| -> R<()> {
        let Some(tab) = tab else { return Ok(()) };
        let step = if rela { 12 } else { 8 };
        for i in 0..size.unwrap_or(0) / step {
            let at = tab + i * step;
            let (o, inf) = (
                img.r32(at).ok_or_else(|| bad(t))?,
                img.r32(at + 4).ok_or_else(|| bad(t))?,
            );
            let a = if rela {
                Some(img.r32(at + 8).ok_or_else(|| bad(t))?)
            } else {
                None
            };
            reloc(o, inf, a)?;
        }
        Ok(())
    };
    table(d(17), d(18), false)?;
    table(d(7), d(8), true)?;
    table(d(23), d(2), d(20) == Some(7))?;
    let mut inits = vec![];
    inits.extend(d(12).map(|v| base.wrapping_add(v)));
    if let Some(a) = d(25) {
        for i in 0..d(27).unwrap_or(0) / 4 {
            inits.extend(img.r32(a + i * 4));
        }
    }
    for f in inits {
        if f != 0 && f != u32::MAX {
            super::cpu()
                .call(f, &[])
                .map_err(|e| LoadError::Init(name.clone(), e))?;
        }
    }
    Ok(m)
}

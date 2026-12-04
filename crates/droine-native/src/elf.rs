//! AArch64 shared object loader.
//!
//! Segments are copied into ordinary zeroed memory. Nothing in them is executed by the host CPU,
//! so no executable mapping is created.

use crate::cpu::Trap;
use crate::{libc, rt};
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex, OnceLock};

/// Loader errors.
#[derive(Debug, thiserror::Error)]
pub enum LoadError {
    /// Malformed or foreign file.
    #[error("{0}: {1}")]
    Format(String, &'static str),
    /// File access failed.
    #[error("{0}: {1}")]
    Io(String, std::io::Error),
    /// A dependency is neither shipped nor provided.
    #[error("{0} needs {1}, which is not available")]
    Dependency(String, String),
    /// Initialisers failed.
    #[error("{0}: initialiser failed: {1}")]
    Init(String, Trap),
}
type R<T> = Result<T, LoadError>;

/// A loaded module.
pub struct Module {
    /// File name.
    pub name: String,
    /// Load address.
    pub base: u64,
    /// Mapped size.
    pub size: u64,
    /// Address and number of program headers.
    pub phdr: (u64, u16),
    /// Exported symbols.
    pub syms: HashMap<String, u64>,
    /// TLS template: address, file size, memory size.
    pub tls: Option<(u64, u64, u64)>,
    /// Names of the libraries it depends on.
    pub needed: Vec<String>,
    /// A 32-bit ARM library, run by [`crate::a32`].
    pub arm32: bool,
}

#[derive(Default)]
struct Registry {
    list: Vec<Arc<Module>>,
    /// Searched for dependencies, the one used last first.
    dirs: Vec<PathBuf>,
}
fn reg() -> &'static Mutex<Registry> {
    static R: OnceLock<Mutex<Registry>> = OnceLock::new();
    R.get_or_init(Default::default)
}
fn lock() -> std::sync::MutexGuard<'static, Registry> {
    reg().lock().unwrap_or_else(|e| e.into_inner())
}

/// Adds a directory searched for dependencies, before the earlier ones.
pub fn set_library_dir(d: &Path) {
    let mut l = lock();
    l.dirs.retain(|x| x != d);
    l.dirs.insert(0, d.into());
}
/// All loaded modules in load order.
pub fn modules() -> Vec<Arc<Module>> {
    lock().list.clone()
}
/// Finds an exported symbol in any loaded module.
pub fn find(name: &str) -> Option<u64> {
    lock().list.iter().find_map(|m| m.syms.get(name).copied())
}
/// Adds a module to the list of loaded ones.
pub(crate) fn register(m: Arc<Module>) {
    lock().list.push(m);
}
/// A module and what it depends on, nearest first.
pub(crate) fn scope(m: &Arc<Module>) -> Vec<Arc<Module>> {
    let l = lock();
    let mut v = vec![m.clone()];
    let mut i = 0;
    while i < v.len() {
        for n in v[i].needed.clone() {
            if let Some(d) = l.list.iter().find(|m| m.name == n) {
                if !v.iter().any(|x| Arc::ptr_eq(x, d)) {
                    v.push(d.clone());
                }
            }
        }
        i += 1;
    }
    v
}
/// Module containing an address.
pub fn module_at(a: u64) -> Option<Arc<Module>> {
    lock()
        .list
        .iter()
        .find(|m| (m.base..m.base + m.size).contains(&a))
        .cloned()
}

/// The instruction word a module's file holds at a runtime code address, for recovering the
/// original when a crash reporter has patched the code in memory. `None` if the address is not in
/// a loaded module or its file cannot be read there. Code sits in the first segment, where the
/// file offset equals the virtual address, so the module base maps it back.
pub fn original_code(addr: u64) -> Option<u32> {
    use std::io::{Read, Seek, SeekFrom};
    let m = module_at(addr)?;
    let off = addr.checked_sub(m.base)?;
    let mut f = std::fs::File::open(in_dir(&m.name)).ok()?;
    f.seek(SeekFrom::Start(off)).ok()?;
    let mut b = [0u8; 4];
    f.read_exact(&mut b).ok()?;
    Some(u32::from_le_bytes(b))
}

/// Path of a file in the library directory.
pub fn in_dir(n: &str) -> PathBuf {
    let l = lock();
    let found = l.dirs.iter().map(|d| d.join(n)).find(|p| p.exists());
    found.unwrap_or_else(|| PathBuf::from(n))
}

/// System libraries replaced by host functions.
pub fn is_system(n: &str) -> bool {
    matches!(
        n,
        "libc.so"
            | "libm.so"
            | "libdl.so"
            | "liblog.so"
            | "libandroid.so"
            | "ld-android.so"
            | "libstdc++.so"
            | "libz.so"
            | "libjnigraphics.so"
            | "libOpenSLES.so"
            | "libEGL.so"
            | "libGLESv1_CM.so"
            | "libGLESv2.so"
            | "libGLESv3.so"
            | "libvulkan.so"
            | "libaaudio.so"
            | "libmediandk.so"
            | "libcamera2ndk.so"
            | "libnativewindow.so"
    )
}

fn g(b: &[u8], a: usize, n: usize) -> Option<u64> {
    let s = b.get(a..a.checked_add(n)?)?;
    let mut v = [0; 8];
    v[..n].copy_from_slice(s);
    Some(u64::from_le_bytes(v))
}

/// Checks the header of an AArch64 shared object.
fn check(b: &[u8]) -> Result<(), &'static str> {
    if b.len() < 64 || !b.starts_with(b"\x7fELF") {
        return Err("not an ELF file");
    }
    if b[4] != 2 || b[5] != 1 {
        return Err("not a 64-bit little-endian object");
    }
    match (g(b, 16, 2), g(b, 18, 2)) {
        (Some(3), Some(183)) => Ok(()),
        (Some(3), _) => Err("not an AArch64 object"),
        _ => Err("not a shared object"),
    }
}

/// Names imported and exported by a shared object, read without loading it.
pub fn symbols(b: &[u8]) -> Result<(Vec<String>, Vec<String>), &'static str> {
    check(b)?;
    let bad = "malformed section table";
    let (off, size, n) = (
        g(b, 40, 8).ok_or(bad)? as usize,
        g(b, 58, 2).ok_or(bad)? as usize,
        g(b, 60, 2).ok_or(bad)? as usize,
    );
    let sec = |i: usize, f: usize, w: usize| -> Option<usize> {
        let at = off.checked_add(i.checked_mul(size)?)?.checked_add(f)?;
        Some(g(b, at, w)? as usize)
    };
    let (mut imp, mut exp) = (vec![], vec![]);
    for i in 0..n {
        if sec(i, 4, 4) != Some(11) {
            continue;
        }
        let (so, sz, link) = (
            sec(i, 24, 8).ok_or(bad)?,
            sec(i, 32, 8).ok_or(bad)?,
            sec(i, 40, 4).ok_or(bad)?,
        );
        let str_off = sec(link, 24, 8).ok_or(bad)?;
        for k in 1..sz / 24 {
            let s = so.checked_add(k * 24).ok_or(bad)?;
            let name = str_off
                .checked_add(g(b, s, 4).ok_or(bad)? as usize)
                .ok_or(bad)?;
            let t = b.get(name..).ok_or(bad)?;
            let end = t.iter().position(|c| *c == 0).ok_or(bad)?;
            let name = String::from_utf8_lossy(&t[..end]).into_owned();
            let (info, shndx) = (g(b, s + 4, 1).ok_or(bad)?, g(b, s + 6, 2).ok_or(bad)?);
            if shndx != 0 {
                exp.push(name);
            } else if info >> 4 == 1 {
                imp.push(name); // weak imports are optional
            }
        }
    }
    Ok((imp, exp))
}

/// Symbols that neither the given libraries nor Droine provide.
pub fn missing(libs: &[Vec<u8>]) -> Vec<String> {
    let (mut imp, mut exp) = (vec![], std::collections::HashSet::new());
    let mut arm32 = false;
    for l in libs {
        let r = if crate::a32::elf::is_arm32(l) {
            arm32 = true;
            crate::a32::elf::symbols(l)
        } else {
            symbols(l)
        };
        if let Ok((i, e)) = r {
            imp.extend(i);
            exp.extend(e);
        }
    }
    let provides = |s: &str| {
        if arm32 {
            crate::a32::libc::provides(s)
        } else {
            libc::provides(s)
        }
    };
    imp.retain(|s| !exp.contains(s) && !provides(s));
    imp.sort();
    imp.dedup();
    imp
}

/// Loads a library and its dependencies and runs their initialisers.
pub fn load(path: &Path) -> R<Arc<Module>> {
    let name = path
        .file_name()
        .map(|n| n.to_string_lossy().into_owned())
        .unwrap_or_default();
    if let Some(m) = lock().list.iter().find(|m| m.name == name) {
        return Ok(m.clone());
    }
    let b = std::fs::read(path).map_err(|e| LoadError::Io(name.clone(), e))?;
    let bad = |s| LoadError::Format(name.clone(), s);
    let arm32 = crate::a32::elf::is_arm32(&b);
    let loaded = lock().list.iter().map(|m| m.arm32).next();
    match (arm32, loaded) {
        (true, Some(false)) => {
            return Err(bad("is 32-bit, but this process runs 64-bit libraries"))
        }
        (false, Some(true)) => {
            return Err(bad("is 64-bit, but this process runs 32-bit libraries"))
        }
        (true, _) => {
            if !crate::a32::active() && !crate::a32::activate() {
                return Err(bad("32-bit libraries cannot run: no memory below 4 GiB"));
            }
            return crate::a32::elf::load(path);
        }
        _ => {}
    }
    check(&b).map_err(bad)?;
    let t = "truncated";
    let (pho, phs, phn) = (
        g(&b, 32, 8).ok_or_else(|| bad(t))? as usize,
        g(&b, 54, 2).ok_or_else(|| bad(t))? as usize,
        g(&b, 56, 2).ok_or_else(|| bad(t))? as usize,
    );
    // (type, offset, vaddr, filesz, memsz)
    let mut ph = vec![];
    for i in 0..phn {
        let p = pho + i * phs;
        let f = |o: usize, n: usize| g(&b, p + o, n).ok_or_else(|| bad(t));
        ph.push((f(0, 4)? as u32, f(8, 8)?, f(16, 8)?, f(32, 8)?, f(40, 8)?));
    }
    let end = ph
        .iter()
        .filter(|p| p.0 == 1)
        .map(|p| p.2.saturating_add(p.4))
        .max()
        .unwrap_or(0);
    if end == 0 || end > 2 << 30 {
        return Err(bad("implausible size"));
    }
    let size = (end + 0xffff) & !0xffff;
    let base = rt::map(size as usize, 0x1_0000);
    for p in ph.iter().filter(|p| p.0 == 1) {
        let src = b
            .get(p.1 as usize..(p.1.saturating_add(p.3)) as usize)
            .ok_or_else(|| bad(t))?;
        if p.3 > p.4 {
            return Err(bad("segment larger in file than in memory"));
        }
        rt::write(base + p.2, src);
    }
    let img = Image { base, size };
    let mut dynv: HashMap<u64, u64> = HashMap::new();
    let mut needed = vec![];
    if let Some(d) = ph.iter().find(|p| p.0 == 2) {
        for i in 0..d.4 / 16 {
            let (tag, val) = (
                img.r64(d.2 + i * 16).ok_or_else(|| bad(t))?,
                img.r64(d.2 + i * 16 + 8).ok_or_else(|| bad(t))?,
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
    let d = |k: u64| dynv.get(&k).copied();
    let (symtab, strtab) = (d(6).unwrap_or(0), d(5).unwrap_or(0));
    let sym_name = |i: u64| {
        let o = img.r32(symtab + i * 24)?;
        img.str(strtab + o as u64)
    };
    let count = img.symbol_count(d(4), d(0x6fff_fef5)).unwrap_or(0);
    let mut syms = HashMap::new();
    for i in 1..count {
        let s = symtab + i * 24;
        let (Some(info), Some(shndx), Some(val)) = (img.r8(s + 4), img.r16(s + 6), img.r64(s + 8))
        else {
            break;
        };
        if shndx != 0 && info >> 4 != 0 && info & 15 != 6 {
            if let Some(n) = sym_name(i) {
                let abs = shndx == 0xfff1;
                syms.insert(n, if abs { val } else { base + val });
            }
        }
    }
    let tls = ph.iter().find(|p| p.0 == 7).map(|p| (base + p.2, p.3, p.4));
    let needed: Vec<String> = needed
        .into_iter()
        .map(|n| img.str(strtab + n).ok_or_else(|| bad(t)))
        .collect::<R<_>>()?;
    let m = Arc::new(Module {
        name: name.clone(),
        base,
        size,
        phdr: (base + pho as u64, phn as u16),
        syms,
        tls,
        needed: needed.clone(),
        arm32: false,
    });
    // TLS descriptors identify modules by position, counted from 1.
    let module = {
        let mut l = lock();
        l.list.push(m.clone());
        l.list.len() as u64
    };
    for n in needed {
        let file = in_dir(&n);
        if file.exists() {
            load(&file)?;
        } else if !is_system(&n) {
            return Err(LoadError::Dependency(name.clone(), n));
        }
    }
    // Unrelated libraries do not provide symbols: an app may hold several C++ runtimes.
    let scope = scope(&m);
    let resolve = |i: u64| -> Option<u64> {
        let s = symtab + i * 24;
        let (info, shndx, val) = (img.r8(s + 4)?, img.r16(s + 6)?, img.r64(s + 8)?);
        if shndx != 0 {
            return Some(if shndx == 0xfff1 { val } else { base + val });
        }
        if i == 0 {
            return Some(0);
        }
        let n = sym_name(i)?;
        Some(
            match scope
                .iter()
                .find_map(|m| m.syms.get(&n).copied())
                .or_else(|| libc::symbol(&n))
                .or_else(|| find(&n))
                .or_else(|| crate::gl::forwardable(&n).then(|| libc::forward_symbol(&n)))
            {
                Some(a) => a,
                None if info >> 4 == 2 => 0,
                None => libc::missing_symbol(&n),
            },
        )
    };
    let reloc = |off: u64, info: u64, add: u64| -> R<()> {
        let sym = info >> 32;
        let s = || resolve(sym).ok_or_else(|| bad("bad symbol"));
        let put = |v: u64| {
            img.w64(off, v)
                .ok_or_else(|| bad("relocation out of range"))
        };
        match info as u32 {
            0 => Ok(()),
            257 | 1025 | 1026 => put(s()?.wrapping_add(add)),
            1027 => put(base.wrapping_add(add)),
            1031 => {
                // TLSDESC: resolver and its argument.
                let value = if sym != 0 {
                    img.r64(symtab + sym * 24 + 8).unwrap_or(0)
                } else {
                    0
                };
                let arg = Box::leak(Box::new([module, value.wrapping_add(add)]));
                put(libc::raw_symbol("__droine_tlsdesc").unwrap_or(0))?;
                img.w64(off + 8, arg.as_ptr() as u64)
                    .ok_or_else(|| bad("relocation out of range"))
            }
            1028 => put(module),
            1029 => {
                let v = img.r64(symtab + sym * 24 + 8).unwrap_or(0);
                put(if sym != 0 { v } else { 0 }.wrapping_add(add))
            }
            1032 => {
                let mut c = rt::cpu();
                let v = c
                    .call(base.wrapping_add(add), &[0])
                    .map_err(|e| LoadError::Init(name.clone(), e))?;
                put(v)
            }
            1030 => Err(bad("static TLS (TPREL64) is not supported")),
            _ => Err(bad("unknown relocation type")),
        }
    };
    let rela = |tab: Option<u64>, size: Option<u64>| -> R<()> {
        let Some(tab) = tab else { return Ok(()) };
        for i in 0..size.unwrap_or(0) / 24 {
            let at = tab + i * 24;
            let (o, i, a) = (img.r64(at), img.r64(at + 8), img.r64(at + 16));
            let (Some(o), Some(i), Some(a)) = (o, i, a) else {
                return Err(bad(t));
            };
            reloc(o, i, a)?;
        }
        Ok(())
    };
    for (tab, sz) in [(36, 35), (0x6fff_e000, 0x6fff_e001)] {
        if let Some(tab) = d(tab) {
            relr(&img, tab, d(sz).unwrap_or(0)).ok_or_else(|| bad("bad RELR table"))?;
        }
    }
    if let (Some(tab), Some(sz)) = (d(0x6000_0011), d(0x6000_0012)) {
        for (o, i, a) in packed(&img, tab, sz).ok_or_else(|| bad("bad packed relocations"))? {
            reloc(o, i, a)?;
        }
    }
    rela(d(7), d(8))?;
    rela(d(23), d(2))?;
    // Initialisers.
    let mut inits = vec![];
    inits.extend(d(12).map(|v| base + v));
    if let Some(a) = d(25) {
        for i in 0..d(27).unwrap_or(0) / 8 {
            inits.extend(img.r64(a + i * 8));
        }
    }
    for f in inits {
        if f != 0 && f != u64::MAX {
            let mut c = rt::cpu();
            c.call(f, &[0, 0, 0])
                .map_err(|e| LoadError::Init(name.clone(), e))?;
        }
    }
    Ok(m)
}

fn relr(img: &Image, tab: u64, size: u64) -> Option<()> {
    let mut at = 0u64;
    let fix = |a: u64| img.w64(a, img.r64(a)?.wrapping_add(img.base));
    for i in 0..size / 8 {
        let e = img.r64(tab + i * 8)?;
        if e & 1 == 0 {
            fix(e)?;
            at = e + 8;
        } else {
            for k in 0..63 {
                if e >> (k + 1) & 1 != 0 {
                    fix(at + k * 8)?;
                }
            }
            at += 63 * 8;
        }
    }
    Some(())
}

/// Android packed relocations ("APS2").
fn packed(img: &Image, tab: u64, size: u64) -> Option<Vec<(u64, u64, u64)>> {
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
            out.push((off as u64, i as u64, add as u64));
        }
        left -= n;
    }
    Some(out)
}

/// Bounds-checked view of a mapped module.
struct Image {
    base: u64,
    size: u64,
}
impl Image {
    fn ok(&self, a: u64, n: u64) -> Option<u64> {
        (a.checked_add(n)? <= self.size).then(|| self.base + a)
    }
    fn r8(&self, a: u64) -> Option<u8> {
        self.ok(a, 1).map(rt::read)
    }
    fn r16(&self, a: u64) -> Option<u16> {
        self.ok(a, 2).map(rt::read)
    }
    fn r32(&self, a: u64) -> Option<u32> {
        self.ok(a, 4).map(rt::read)
    }
    fn r64(&self, a: u64) -> Option<u64> {
        self.ok(a, 8).map(rt::read)
    }
    fn w64(&self, a: u64, v: u64) -> Option<()> {
        self.ok(a, 8).map(|p| rt::write(p, &v.to_le_bytes()))
    }
    fn str(&self, a: u64) -> Option<String> {
        let mut v = vec![];
        for i in 0..4096 {
            match self.r8(a + i)? {
                0 => return Some(String::from_utf8_lossy(&v).into_owned()),
                c => v.push(c),
            }
        }
        None
    }
    fn symbol_count(&self, hash: Option<u64>, gnu: Option<u64>) -> Option<u64> {
        if let Some(h) = hash {
            return Some(self.r32(h + 4)? as u64);
        }
        let h = gnu?;
        let (nb, first, bloom) = (
            self.r32(h)? as u64,
            self.r32(h + 4)? as u64,
            self.r32(h + 8)? as u64,
        );
        let buckets = h + 16 + bloom * 8;
        let chains = buckets + nb * 4;
        let mut last = 0u64;
        for i in 0..nb {
            last = last.max(self.r32(buckets + i * 4)? as u64);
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

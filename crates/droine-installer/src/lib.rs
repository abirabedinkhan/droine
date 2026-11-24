//! L6: payload container, installer assembly and installation logic.
//!
//! Layout of a produced installer:
//! `stub.exe | zstd(payload) | length:u64 | sha256 | "DROINEP1"`, where the payload is
//! `header length:u32 | JSON header | file bytes...`.
#![forbid(unsafe_code)]
#![warn(missing_docs)]

use droine_common::AppMeta;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::fs;
use std::io::{Read, Write};
use std::path::{Component, Path, PathBuf};

const MAGIC: &[u8; 8] = b"DROINEP1";
const FOOTER: usize = 48;
/// Refuse payloads that claim to expand beyond this.
const MAX_PAYLOAD: u64 = 4 << 30;

/// Installer errors.
#[derive(Debug, thiserror::Error)]
#[allow(missing_docs)]
pub enum InstallError {
    #[error("this file contains no Droine payload")]
    NoPayload,
    #[error("the installer is damaged (checksum mismatch)")]
    Damaged,
    #[error("invalid package or path in payload: {0}")]
    Unsafe(String),
    #[error("runtime {0} is not installed and this is a --runtime shared installer; install any bundled Droine app first")]
    NoRuntime(String),
    #[error("{0}: {1} (is the app running?)")]
    File(PathBuf, std::io::Error),
    #[error("{0}")]
    Io(#[from] std::io::Error),
    #[error("payload header: {0}")]
    Json(#[from] serde_json::Error),
}
type R<T> = Result<T, InstallError>;

/// Payload header.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Header {
    /// App metadata.
    pub meta: AppMeta,
    /// (relative path, size). Paths start with `app/` or `runtime/`.
    pub files: Vec<(String, u64)>,
}

/// Collects payload files.
#[derive(Debug, Default)]
pub struct Builder {
    files: Vec<(String, Vec<u8>)>,
}

impl Builder {
    /// Adds one file.
    pub fn add(&mut self, path: impl Into<String>, data: Vec<u8>) {
        self.files.push((path.into(), data));
    }
    /// Adds a directory tree under `prefix`.
    pub fn add_dir(&mut self, prefix: &str, dir: &Path) -> std::io::Result<()> {
        let mut list: Vec<_> = fs::read_dir(dir)?.collect::<Result<_, _>>()?;
        list.sort_by_key(|e| e.file_name());
        for e in list {
            let p = format!("{prefix}/{}", e.file_name().to_string_lossy());
            if e.path().is_dir() {
                self.add_dir(&p, &e.path())?;
            } else {
                self.add(p, fs::read(e.path())?);
            }
        }
        Ok(())
    }
    /// Appends the compressed payload to a copy of `stub`.
    pub fn finish(self, meta: &AppMeta, stub: &[u8], level: i32) -> R<Vec<u8>> {
        let header = serde_json::to_vec(&Header {
            meta: meta.clone(),
            files: self
                .files
                .iter()
                .map(|f| (f.0.clone(), f.1.len() as u64))
                .collect(),
        })?;
        let mut z = zstd::Encoder::new(vec![], level)?;
        z.write_all(&(header.len() as u32).to_le_bytes())?;
        z.write_all(&header)?;
        for (_, d) in &self.files {
            z.write_all(d)?;
        }
        let z = z.finish()?;
        let mut out = stub.to_vec();
        out.extend_from_slice(&z);
        out.extend((z.len() as u64).to_le_bytes());
        out.extend(Sha256::digest(&z));
        out.extend(MAGIC);
        Ok(out)
    }
}

/// Offset of an Authenticode certificate table, if the executable is signed.
fn certificate_offset(b: &[u8]) -> Option<usize> {
    let u32at =
        |p: usize| Some(u32::from_le_bytes(b.get(p..p.checked_add(4)?)?.try_into().ok()?) as usize);
    let pe = u32at(0x3c)?;
    if b.get(pe..pe.checked_add(4)?)? != b"PE\0\0" {
        return None;
    }
    let opt = pe + 24;
    let dirs = opt
        + if b.get(opt..opt + 2)? == [0x0b, 0x02] {
            112
        } else {
            96
        };
    match u32at(dirs + 4 * 8)? {
        0 => None,
        o => Some(o),
    }
}

/// Locates the payload and verifies its hash. Returns the compressed bytes.
pub fn payload(exe: &[u8]) -> R<&[u8]> {
    let end = certificate_offset(exe).unwrap_or(exe.len()).min(exe.len());
    // Signing pads the file to 8 bytes before the certificate.
    let end = (0..8)
        .filter_map(|p| end.checked_sub(p))
        .find(|e| exe[..*e].ends_with(MAGIC))
        .ok_or(InstallError::NoPayload)?;
    let f = end.checked_sub(FOOTER).ok_or(InstallError::NoPayload)?;
    let len = u64::from_le_bytes(
        exe[f..f + 8]
            .try_into()
            .map_err(|_| InstallError::Damaged)?,
    );
    let start = usize::try_from(len)
        .ok()
        .and_then(|l| f.checked_sub(l))
        .ok_or(InstallError::Damaged)?;
    let z = &exe[start..f];
    if Sha256::digest(z)[..] != exe[f + 8..f + 40] {
        return Err(InstallError::Damaged);
    }
    Ok(z)
}

/// Reads only the header.
pub fn header(z: &[u8]) -> R<Header> {
    read_header(&mut zstd::Decoder::new(z)?)
}
fn read_header(r: &mut impl Read) -> R<Header> {
    let mut n = [0; 4];
    r.read_exact(&mut n)?;
    let n = u32::from_le_bytes(n);
    if n > 64 << 20 {
        return Err(InstallError::Damaged);
    }
    let mut h = vec![0; n as usize];
    r.read_exact(&mut h)?;
    let h: Header = serde_json::from_slice(&h)?;
    if !AppMeta::valid_package(&h.meta.package) || !valid_version(&h.meta.runtime_version) {
        return Err(InstallError::Unsafe(h.meta.package));
    }
    if h.files.iter().try_fold(0u64, |a, f| a.checked_add(f.1)) > Some(MAX_PAYLOAD) {
        return Err(InstallError::Damaged);
    }
    Ok(h)
}
fn valid_version(v: &str) -> bool {
    !v.is_empty()
        && !v.starts_with('.')
        && v.chars()
            .all(|c| c.is_ascii_alphanumeric() || c == '.' || c == '-')
}

/// Joins a payload path below `base`, rejecting anything that could escape it.
fn safe_join(base: &Path, rel: &str) -> R<PathBuf> {
    let p = Path::new(rel);
    let ok = !rel.is_empty()
        && !rel.contains(['\\', ':', '\0'])
        && p.components().all(|c| matches!(c, Component::Normal(_)));
    if ok {
        Ok(base.join(p))
    } else {
        Err(InstallError::Unsafe(rel.into()))
    }
}

/// Install locations under one root (`%LOCALAPPDATA%\Droine`).
#[derive(Debug, Clone)]
pub struct Layout {
    /// Root directory.
    pub root: PathBuf,
}

impl Layout {
    /// Default per-user root; `DROINE_ROOT` overrides it for tests.
    pub fn user() -> R<Self> {
        let root = match std::env::var_os("DROINE_ROOT") {
            Some(r) => PathBuf::from(r),
            None => PathBuf::from(
                std::env::var_os("LOCALAPPDATA")
                    .ok_or_else(|| std::io::Error::other("LOCALAPPDATA is not set"))?,
            )
            .join("Droine"),
        };
        Ok(Self { root })
    }
    /// App directory.
    pub fn app(&self, package: &str) -> PathBuf {
        self.root.join("apps").join(package)
    }
    /// Data directory.
    pub fn data(&self, package: &str) -> PathBuf {
        self.root.join("data").join(package)
    }
    /// Runtime directory.
    pub fn runtime(&self, version: &str) -> PathBuf {
        self.root.join("runtime").join(version)
    }
}

fn remove(p: &Path) -> R<()> {
    match fs::remove_dir_all(p) {
        Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(InstallError::File(p.into(), e)),
        _ => Ok(()),
    }
}

/// Extracts the payload. Both trees are staged and renamed, so a failed install leaves the
/// previous version in place. `progress` receives 0.0 to 1.0.
pub fn install(z: &[u8], l: &Layout, mut progress: impl FnMut(f32)) -> R<Header> {
    let mut r = zstd::Decoder::new(z)?;
    let h = read_header(&mut r)?;
    let (app, rt) = (l.app(&h.meta.package), l.runtime(&h.meta.runtime_version));
    let has_rt = rt.join("droine-host.exe").exists();
    let bundled = h.files.iter().any(|f| f.0.starts_with("runtime/"));
    if !has_rt && !bundled {
        return Err(InstallError::NoRuntime(h.meta.runtime_version));
    }
    let stage = l.root.join(format!("stage-{}", std::process::id()));
    remove(&stage)?;
    let total: u64 = h.files.iter().map(|f| f.1).sum();
    let mut done = 0u64;
    let result = (|| {
        for (path, size) in &h.files {
            let skip = path.starts_with("runtime/") && has_rt;
            let mut part = (&mut r).take(*size);
            let n = if skip {
                std::io::copy(&mut part, &mut std::io::sink())?
            } else {
                let to = safe_join(&stage, path)?;
                if let Some(d) = to.parent() {
                    fs::create_dir_all(d)?;
                }
                std::io::copy(&mut part, &mut fs::File::create(&to)?)?
            };
            if n != *size {
                return Err(InstallError::Damaged);
            }
            done += n;
            progress(done as f32 / total.max(1) as f32);
        }
        if bundled && !has_rt {
            remove(&rt)?;
            fs::create_dir_all(l.root.join("runtime"))?;
            fs::rename(stage.join("runtime"), &rt)
                .map_err(|e| InstallError::File(rt.clone(), e))?;
        }
        fs::create_dir_all(l.root.join("apps"))?;
        let old = app.with_extension("old");
        remove(&old)?;
        if app.exists() {
            fs::rename(&app, &old).map_err(|e| InstallError::File(app.clone(), e))?;
        }
        if let Err(e) = fs::rename(stage.join("app"), &app) {
            let _ = fs::rename(&old, &app);
            return Err(InstallError::File(app.clone(), e));
        }
        remove(&old)
    })();
    let _ = remove(&stage);
    result.map(|_| h)
}

/// Removes an app; its data only when `purge` is set. Runtimes nobody uses are dropped too.
pub fn uninstall(package: &str, l: &Layout, purge: bool) -> R<()> {
    if !AppMeta::valid_package(package) {
        return Err(InstallError::Unsafe(package.into()));
    }
    remove(&l.app(package))?;
    if purge {
        remove(&l.data(package))?;
    }
    let used: Vec<String> = fs::read_dir(l.root.join("apps"))
        .into_iter()
        .flatten()
        .flatten()
        .filter_map(|e| {
            let b = fs::read(e.path().join("app.json")).ok()?;
            Some(serde_json::from_slice::<AppMeta>(&b).ok()?.runtime_version)
        })
        .collect();
    for e in fs::read_dir(l.root.join("runtime"))
        .into_iter()
        .flatten()
        .flatten()
    {
        if !used
            .iter()
            .any(|u| e.file_name().to_string_lossy() == u.as_str())
        {
            remove(&e.path())?;
        }
    }
    Ok(())
}

/// Wraps a PNG in an ICO container.
pub fn png_to_ico(png: &[u8]) -> Option<Vec<u8>> {
    if !png.starts_with(b"\x89PNG\r\n\x1a\n") {
        return None;
    }
    let dim = |p: usize| Some(u32::from_be_bytes(png.get(p..p + 4)?.try_into().ok()?));
    let (w, h) = (dim(16)?, dim(20)?);
    if w > 256 || h > 256 {
        return None;
    }
    let mut o = vec![0, 0, 1, 0, 1, 0, w as u8, h as u8, 0, 0, 1, 0, 32, 0];
    o.extend((png.len() as u32).to_le_bytes());
    o.extend(22u32.to_le_bytes());
    o.extend_from_slice(png);
    Some(o)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn meta(rt: &str) -> AppMeta {
        AppMeta {
            package: "a.b".into(),
            runtime_version: rt.into(),
            ..AppMeta::default()
        }
    }
    fn build(files: &[(&str, &str)], m: &AppMeta) -> Vec<u8> {
        let mut b = Builder::default();
        for (p, d) in files {
            b.add(*p, d.as_bytes().to_vec());
        }
        b.add("app/app.json", serde_json::to_vec(m).unwrap());
        b.finish(m, b"MZstub", 3).unwrap()
    }

    #[test]
    fn install_upgrade_uninstall() {
        let t = tempfile::tempdir().unwrap();
        let l = Layout {
            root: t.path().into(),
        };
        let m = meta("1");
        let exe = build(
            &[
                ("app/x", "1"),
                ("app/old", "o"),
                ("runtime/droine-host.exe", "h"),
            ],
            &m,
        );
        let mut last = 0.0;
        install(payload(&exe).unwrap(), &l, |p| last = p).unwrap();
        assert_eq!(last, 1.0);
        // A shared installer reuses the runtime, and stale files disappear on upgrade.
        let exe = build(&[("app/x", "2")], &m);
        install(payload(&exe).unwrap(), &l, |_| {}).unwrap();
        assert_eq!(fs::read_to_string(l.app("a.b").join("x")).unwrap(), "2");
        assert!(!l.app("a.b").join("old").exists());
        fs::create_dir_all(l.data("a.b")).unwrap();
        uninstall("a.b", &l, false).unwrap();
        assert!(l.data("a.b").exists() && !l.app("a.b").exists() && !l.runtime("1").exists());
        uninstall("a.b", &l, true).unwrap();
        assert!(!l.data("a.b").exists());
    }

    #[test]
    fn shared_needs_runtime() {
        let t = tempfile::tempdir().unwrap();
        let l = Layout {
            root: t.path().into(),
        };
        let exe = build(&[], &meta("9"));
        let e = install(payload(&exe).unwrap(), &l, |_| {}).unwrap_err();
        assert!(matches!(e, InstallError::NoRuntime(_)));
    }

    #[test]
    fn rejects_damage_and_escape() {
        let t = tempfile::tempdir().unwrap();
        let l = Layout {
            root: t.path().join("r"),
        };
        let mut exe = build(&[("runtime/droine-host.exe", "h")], &meta("1"));
        exe[8] ^= 1;
        assert!(matches!(payload(&exe), Err(InstallError::Damaged)));
        assert!(matches!(payload(b"MZ"), Err(InstallError::NoPayload)));
        for bad in ["../evil", "/abs", "a\\..\\b", "c:x", "app/../../x"] {
            let exe = build(&[("runtime/droine-host.exe", "h"), (bad, "x")], &meta("1"));
            let e = install(payload(&exe).unwrap(), &l, |_| {}).unwrap_err();
            assert!(matches!(e, InstallError::Unsafe(_)), "{bad}");
        }
        assert!(!t.path().join("evil").exists());
        let exe = build(&[("runtime/x", "")], &meta(".."));
        assert!(install(payload(&exe).unwrap(), &l, |_| {}).is_err());
    }
}

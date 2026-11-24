//! L0: reads APK containers, binary XML and resource tables.
//!
//! All input is untrusted: every access is bounds checked and errors are returned.
#![forbid(unsafe_code)]
#![warn(missing_docs)]

pub mod arsc;
pub mod axml;
mod raw;

pub use raw::Value;

use axml::{Attr, Event};
use std::io::{Cursor, Read};

/// Errors from APK parsing.
#[derive(Debug, thiserror::Error)]
pub enum ApkError {
    /// Read past the end of a chunk.
    #[error("truncated data at offset {0:#x}")]
    Truncated(usize),
    /// Malformed chunk.
    #[error("bad resource chunk at offset {0:#x}")]
    BadChunk(usize),
    /// String index out of range.
    #[error("string index {0} out of range")]
    BadIndex(u32),
    /// ZIP container error.
    #[error("zip: {0}")]
    Zip(#[from] zip::result::ZipError),
    /// I/O error.
    #[error("io: {0}")]
    Io(#[from] std::io::Error),
    /// An entry name tries to escape the archive.
    #[error("unsafe path in archive: {0}")]
    UnsafePath(String),
    /// Archive expands beyond the safety limits.
    #[error("archive rejected as a possible zip bomb: {0}")]
    ZipBomb(String),
    /// Something required is missing.
    #[error("missing {0}")]
    Missing(&'static str),
}

const MAX_ENTRY: u64 = 1 << 30;
const MAX_TOTAL: u64 = 4 << 30;
const MAX_ENTRIES: usize = 200_000;

/// Signature schemes detected. Presence only: Droine does not verify signatures.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct Signatures {
    /// JAR signing.
    pub v1: bool,
    /// APK Signature Scheme v2.
    pub v2: bool,
    /// APK Signature Scheme v3.
    pub v3: bool,
}

/// An app component.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Component {
    /// `activity`, `service`, `receiver` or `provider`.
    pub kind: String,
    /// Fully qualified class name.
    pub name: String,
    /// Intent-filter actions.
    pub actions: Vec<String>,
    /// Intent-filter categories.
    pub categories: Vec<String>,
    /// Theme resource id.
    pub theme: u32,
}

/// Decoded `AndroidManifest.xml`.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
#[allow(missing_docs)]
pub struct Manifest {
    pub package: String,
    pub version_code: u32,
    pub version_name: String,
    pub min_sdk: u32,
    pub target_sdk: u32,
    pub permissions: Vec<String>,
    pub application: Option<String>,
    pub label: Option<Value>,
    pub icon: u32,
    pub theme: u32,
    pub components: Vec<Component>,
}

impl Manifest {
    /// Decodes a binary manifest.
    pub fn parse(b: &[u8]) -> Result<Self, ApkError> {
        let mut m = Manifest::default();
        let mut cur: Option<Component> = None;
        for ev in axml::parse(b)? {
            let (tag, at) = match ev {
                Event::Start(t, a) => (t, a),
                Event::End(t) => {
                    if is_component(&t) {
                        m.components.extend(cur.take());
                    }
                    continue;
                }
                Event::Text(_) => continue,
            };
            let get = |n: &str| at.iter().find(|a| a.name == n);
            let text = |n: &str| get(n).and_then(|a| a.value.text.clone());
            let num = |n: &str| get(n).map_or(0, |a: &Attr| a.value.data);
            match tag.as_str() {
                "manifest" => {
                    m.package = text("package").ok_or(ApkError::Missing("package name"))?;
                    m.version_code = num("versionCode");
                    m.version_name = text("versionName").unwrap_or_default();
                }
                "uses-sdk" => {
                    m.min_sdk = num("minSdkVersion");
                    m.target_sdk = num("targetSdkVersion").max(m.min_sdk);
                }
                "uses-permission" => m.permissions.extend(text("name")),
                "application" => {
                    m.application = text("name").map(|n| qualify(&m.package, &n));
                    m.label = get("label").map(|a| a.value.clone());
                    m.icon = num("icon");
                    m.theme = num("theme");
                }
                t if is_component(t) => {
                    let n = text("name").unwrap_or_default();
                    let target = text("targetActivity").unwrap_or(n);
                    cur = Some(Component {
                        kind: t.trim_end_matches("-alias").into(),
                        name: qualify(&m.package, &target),
                        theme: num("theme"),
                        ..Default::default()
                    });
                }
                "action" => {
                    if let Some(c) = &mut cur {
                        c.actions.extend(text("name"));
                    }
                }
                "category" => {
                    if let Some(c) = &mut cur {
                        c.categories.extend(text("name"));
                    }
                }
                _ => {}
            }
        }
        if m.package.is_empty() {
            return Err(ApkError::Missing("manifest element"));
        }
        Ok(m)
    }

    /// The MAIN/LAUNCHER activity.
    pub fn launcher(&self) -> Option<&Component> {
        self.components.iter().find(|c| {
            c.kind == "activity"
                && c.actions.iter().any(|a| a == "android.intent.action.MAIN")
                && c.categories
                    .iter()
                    .any(|a| a == "android.intent.category.LAUNCHER")
        })
    }
}

fn is_component(t: &str) -> bool {
    matches!(
        t,
        "activity" | "activity-alias" | "service" | "receiver" | "provider"
    )
}

fn qualify(pkg: &str, name: &str) -> String {
    if name.starts_with('.') {
        format!("{pkg}{name}")
    } else if name.contains('.') || name.is_empty() {
        name.into()
    } else {
        format!("{pkg}.{name}")
    }
}

/// An opened APK.
pub struct Apk {
    zip: zip::ZipArchive<Cursor<Vec<u8>>>,
    /// Entry names in archive order.
    pub names: Vec<String>,
    /// Signature schemes present.
    pub signatures: Signatures,
    /// Decoded manifest.
    pub manifest: Manifest,
    /// Decoded resources (empty when the APK has none).
    pub table: arsc::Table,
}

impl Apk {
    /// Opens and validates an APK held in memory.
    pub fn open(bytes: Vec<u8>) -> Result<Self, ApkError> {
        let block = signing_block(&bytes).unwrap_or_default();
        let mut zip = zip::ZipArchive::new(Cursor::new(bytes))?;
        if zip.len() > MAX_ENTRIES {
            return Err(ApkError::ZipBomb(format!("{} entries", zip.len())));
        }
        let (mut names, mut total) = (vec![], 0u64);
        for i in 0..zip.len() {
            let f = zip.by_index_raw(i)?;
            let n = f.name().to_owned();
            if n.contains('\\')
                || n.contains(':')
                || n.contains('\0')
                || n.starts_with('/')
                || n.split('/').any(|s| s == "..")
            {
                return Err(ApkError::UnsafePath(n));
            }
            total = total.saturating_add(f.size());
            let ratio = f.size() / f.compressed_size().max(1);
            if f.size() > MAX_ENTRY || total > MAX_TOTAL || (f.size() > 64 << 20 && ratio > 500) {
                return Err(ApkError::ZipBomb(n));
            }
            names.push(n);
        }
        let v1 = names.iter().any(|n| {
            n.starts_with("META-INF/") && [".RSA", ".DSA", ".EC"].iter().any(|e| n.ends_with(e))
        });
        let mut a = Apk {
            zip,
            names,
            signatures: Signatures {
                v1,
                v2: block.contains(&0x7109_871a),
                v3: block.contains(&0xf053_68c0),
            },
            manifest: Manifest::default(),
            table: arsc::Table::default(),
        };
        a.manifest = Manifest::parse(&a.read("AndroidManifest.xml")?)?;
        if a.names.iter().any(|n| n == "resources.arsc") {
            a.table = arsc::Table::parse(&a.read("resources.arsc")?)?;
        }
        Ok(a)
    }

    /// Reads one entry, enforcing the size limit on actual output.
    pub fn read(&mut self, name: &str) -> Result<Vec<u8>, ApkError> {
        let f = self.zip.by_name(name)?;
        let mut v = vec![];
        f.take(MAX_ENTRY + 1).read_to_end(&mut v)?;
        if v.len() as u64 > MAX_ENTRY {
            return Err(ApkError::ZipBomb(name.into()));
        }
        Ok(v)
    }

    /// `classes.dex`, `classes2.dex`, ... in load order.
    pub fn dex_names(&self) -> Vec<String> {
        let mut v: Vec<(u32, String)> = self
            .names
            .iter()
            .filter_map(|n| {
                let mid = n.strip_prefix("classes")?.strip_suffix(".dex")?;
                let k = if mid.is_empty() { 1 } else { mid.parse().ok()? };
                Some((k, n.clone()))
            })
            .collect();
        v.sort();
        v.into_iter().map(|x| x.1).collect()
    }

    /// Distinct ABIs under `lib/`.
    pub fn abis(&self) -> Vec<String> {
        let mut v: Vec<String> = self
            .names
            .iter()
            .filter_map(|n| {
                let (abi, f) = n.strip_prefix("lib/")?.split_once('/')?;
                f.ends_with(".so").then(|| abi.to_owned())
            })
            .collect();
        v.sort();
        v.dedup();
        v
    }

    /// User-visible label.
    pub fn label(&self) -> String {
        let cfg = arsc::Table::host_config("en", 160, 411, 731);
        self.manifest
            .label
            .as_ref()
            .and_then(|v| match v.kind {
                Value::REFERENCE => self.table.string(v.data, &cfg),
                _ => v.text.clone(),
            })
            .unwrap_or_else(|| self.manifest.package.clone())
    }

    /// Best bitmap launcher icon (PNG bytes), following adaptive icons to their foreground.
    pub fn icon_png(&mut self) -> Option<Vec<u8>> {
        let mut cfg = arsc::Table::host_config("en", 640, 411, 731);
        let mut id = self.manifest.icon;
        for sdk in [34, 25] {
            cfg.sdk = sdk;
            for _ in 0..4 {
                let path = self.table.string(id, &cfg)?;
                if path.ends_with(".png") {
                    return self.read(&path).ok();
                }
                if !path.ends_with(".xml") {
                    break;
                }
                let next = axml::parse(&self.read(&path).ok()?)
                    .ok()?
                    .into_iter()
                    .skip_while(|e| !matches!(e, Event::Start(t, _) if t == "foreground"))
                    .find_map(|e| match e {
                        Event::Start(_, a) => a
                            .iter()
                            .find(|a| a.name == "drawable" || a.name == "src")
                            .map(|a| a.value.data),
                        _ => None,
                    });
                match next {
                    Some(n) => id = n,
                    None => break,
                }
            }
            id = self.manifest.icon;
        }
        None
    }
}

/// Ids found in the APK Signing Block that precedes the central directory.
fn signing_block(b: &[u8]) -> Option<Vec<u32>> {
    let lo = b.len().saturating_sub(65_557);
    let eocd = (lo..b.len().saturating_sub(21))
        .rev()
        .find(|&i| b[i..].starts_with(b"PK\x05\x06"))?;
    let cd = raw::u32(b, eocd + 16).ok()? as usize;
    if b.get(cd.checked_sub(16)?..cd)? != b"APK Sig Block 42" {
        return None;
    }
    let u64at = |p: usize| Some(u64::from_le_bytes(b.get(p..p + 8)?.try_into().ok()?) as usize);
    let size = u64at(cd.checked_sub(24)?)?;
    let mut p = cd.checked_sub(size)?;
    let mut ids = vec![];
    while p + 12 <= cd - 24 {
        ids.push(raw::u32(b, p + 8).ok()?);
        p = p.checked_add(8)?.checked_add(u64at(p)?)?;
    }
    Some(ids)
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    proptest! {
        #[test]
        fn axml_never_panics(v in proptest::collection::vec(any::<u8>(), 0..400)) {
            let mut b = vec![3, 0, 8, 0, 0, 0, 0, 0];
            b.extend(v);
            let _ = axml::parse(&b);
        }
        #[test]
        fn arsc_never_panics(v in proptest::collection::vec(any::<u8>(), 0..400)) {
            let mut b = vec![2, 0, 12, 0, 0, 0, 0, 0, 1, 0, 0, 0];
            b.extend(v);
            let _ = arsc::Table::parse(&b);
        }
        #[test]
        fn apk_never_panics(v in proptest::collection::vec(any::<u8>(), 0..400)) {
            let _ = Apk::open(v);
        }
    }

    #[test]
    fn class_names() {
        assert_eq!(qualify("a.b", ".C"), "a.b.C");
        assert_eq!(qualify("a.b", "C"), "a.b.C");
        assert_eq!(qualify("a.b", "x.C"), "x.C");
    }

    #[test]
    fn rejects_traversal() {
        use std::io::Write;
        let mut z = zip::ZipWriter::new(Cursor::new(vec![]));
        z.start_file("../evil", zip::write::SimpleFileOptions::default())
            .unwrap();
        z.write_all(b"x").unwrap();
        let b = z.finish().unwrap().into_inner();
        assert!(matches!(Apk::open(b), Err(ApkError::UnsafePath(_))));
    }
}

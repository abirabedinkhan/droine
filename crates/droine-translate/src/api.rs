//! Static scan for calls into framework APIs that L3 does not provide.

use crate::dex::{Dex, Rd};
use crate::method::internal;
use crate::Hierarchy;
use droine_common::Unsupported;
use std::collections::{BTreeMap, HashMap, HashSet};
use std::io::Read;

#[derive(Debug, Default)]
struct Class {
    interface: bool,
    /// The superclass; None for Object.
    sup: Option<String>,
    supers: Vec<String>,
    members: HashSet<String>,
}

/// Index of the classes and members in the framework jar.
#[derive(Debug, Default)]
pub struct ApiIndex(HashMap<String, Class>);

impl ApiIndex {
    /// Reads a jar of class files. Unreadable classes are skipped (and so reported missing).
    pub fn from_jar(jar: &[u8]) -> std::io::Result<Self> {
        let mut z = zip::ZipArchive::new(std::io::Cursor::new(jar))?;
        let mut out = Self::default();
        for i in 0..z.len() {
            let mut f = z.by_index(i)?;
            if !f.name().ends_with(".class") {
                continue;
            }
            let mut b = vec![];
            f.read_to_end(&mut b)?;
            if let Some((n, c)) = read_class(&b) {
                out.0.insert(n, c);
            }
        }
        Ok(out)
    }

    /// Superclass of each class that has one.
    pub(crate) fn superclasses(&self) -> HashMap<String, String> {
        let i = self
            .0
            .iter()
            .filter_map(|(n, c)| Some((n.clone(), c.sup.clone()?)));
        i.collect()
    }

    pub(crate) fn interfaces(&self) -> HashSet<String> {
        let i = self.0.iter().filter(|(_, c)| c.interface);
        i.map(|(n, _)| n.clone()).collect()
    }

    /// `None` if the class is unknown; otherwise whether the member exists.
    fn has(&self, class: &str, member: &str) -> Option<bool> {
        let c = self.0.get(class)?;
        if c.members.contains(member) {
            return Some(true);
        }
        // Supertypes outside the index belong to the JDK and are assumed complete, except
        // Object, whose members are few and well known.
        let found = c.supers.iter().any(|s| match s.as_str() {
            "java/lang/Object" => OBJECT.contains(&member),
            s => self.has(s, member).unwrap_or(true),
        });
        Some(found)
    }

    /// Finds references from `dexes` that neither the app, the framework nor the JDK define.
    pub fn scan(&self, dexes: &[Dex]) -> Vec<Unsupported> {
        let h = Hierarchy::new(dexes, self);
        let mut out: BTreeMap<String, &str> = BTreeMap::new();
        let mut check = |class: &str, member: String| {
            let c = internal(class);
            if c.starts_with('[')
                || h.contains(c)
                || c.starts_with("java/")
                || c.starts_with("javax/")
            {
                return;
            }
            let dotted = c.replace('/', ".");
            match self.has(c, &member) {
                None => out.insert(dotted, "class is not implemented"),
                Some(false) => {
                    out.insert(format!("{dotted}.{member}"), "member is not implemented")
                }
                Some(true) => None,
            };
        };
        for d in dexes {
            for m in &d.methods {
                check(&m.class, format!("{}{}", m.name, m.proto.descriptor()));
            }
            for f in &d.fields {
                check(&f.class, format!("{}:{}", f.name, f.ty));
            }
        }
        out.into_iter()
            .map(|(a, r)| Unsupported::new(a, r))
            .collect()
    }
}

const OBJECT: &[&str] = &[
    "<init>()V",
    "clone()Ljava/lang/Object;",
    "equals(Ljava/lang/Object;)Z",
    "finalize()V",
    "getClass()Ljava/lang/Class;",
    "hashCode()I",
    "notify()V",
    "notifyAll()V",
    "toString()Ljava/lang/String;",
    "wait()V",
    "wait(J)V",
    "wait(JI)V",
];

/// Reads names from a class file (JVMS 4.1); bytes are big-endian.
fn read_class(b: &[u8]) -> Option<(String, Class)> {
    let mut r = Rd::new(b, 8);
    let u2 = |r: &mut Rd| r.u16().ok().map(|v| v.swap_bytes());
    let n = u2(&mut r)?;
    let (mut utf, mut cls) = (HashMap::new(), HashMap::new());
    let mut i = 1;
    while i < n {
        match r.u8().ok()? {
            1 => {
                let len = u2(&mut r)? as usize;
                let s = String::from_utf8_lossy(r.take(len).ok()?).into_owned();
                utf.insert(i, s);
            }
            t @ (7 | 8 | 16 | 19 | 20) => {
                let k = u2(&mut r)?;
                if t == 7 {
                    cls.insert(i, k);
                }
            }
            15 => {
                r.take(3).ok()?;
            }
            t => {
                r.take(if t == 5 || t == 6 { 8 } else { 4 }).ok()?;
                i += (t == 5 || t == 6) as u16;
            }
        }
        i += 1;
    }
    let name = |k: u16| utf.get(cls.get(&k)?).cloned();
    let access = u2(&mut r)?;
    let this = name(u2(&mut r)?)?;
    let mut c = Class {
        interface: access & 0x200 != 0,
        ..Class::default()
    };
    c.sup = name(u2(&mut r)?);
    c.supers.extend(c.sup.clone());
    for _ in 0..u2(&mut r)? {
        c.supers.extend(name(u2(&mut r)?));
    }
    for sep in [":", ""] {
        for _ in 0..u2(&mut r)? {
            r.u16().ok()?;
            let (n, d) = (u2(&mut r)?, u2(&mut r)?);
            c.members
                .insert(format!("{}{sep}{}", utf.get(&n)?, utf.get(&d)?));
            for _ in 0..u2(&mut r)? {
                r.u16().ok()?;
                let len = r.u32().ok()?.swap_bytes() as usize;
                r.take(len).ok()?;
            }
        }
    }
    Some((this, c))
}

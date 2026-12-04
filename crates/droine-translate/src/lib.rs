//! L1: DEX parsing, disassembly and translation to JVM class files.
#![forbid(unsafe_code)]
#![warn(missing_docs)]

pub mod api;
mod classfile;
pub mod dex;
pub mod insn;
mod interp;
mod method;

use classfile::{Attrs, Buf, ClassWriter, PoolFull};
use dex::{Annotation, Class, Dex, Enc};
use droine_common::Unsupported;
use method::{internal, to_descriptor, Skip};
use rayon::prelude::*;
use std::cell::RefCell;
use std::collections::{BTreeSet, HashMap, HashSet};

/// Class file version emitted (Java 8).
pub const CLASS_VERSION: u16 = 52;

/// JDK interfaces that app code commonly calls static, private or super methods on.
const JDK_INTERFACES: &[&str] = &[
    "java/util/List",
    "java/util/Set",
    "java/util/Map",
    "java/util/Map$Entry",
    "java/util/Collection",
    "java/util/Comparator",
    "java/util/Iterator",
    "java/util/stream/Stream",
    "java/util/stream/IntStream",
    "java/util/stream/LongStream",
    "java/util/stream/DoubleStream",
    "java/util/stream/Collector",
    "java/util/function/Function",
    "java/util/function/BiFunction",
    "java/util/function/Predicate",
    "java/util/function/BiPredicate",
    "java/util/function/UnaryOperator",
    "java/util/function/BinaryOperator",
    "java/util/function/Consumer",
    "java/util/function/Supplier",
    "java/lang/Iterable",
    "java/lang/CharSequence",
    "java/lang/Comparable",
    "java/lang/Runnable",
    "java/nio/file/Path",
    "java/time/chrono/ChronoLocalDate",
    "java/util/concurrent/Callable",
    "java/util/concurrent/Future",
];

#[derive(Debug, Default)]
struct Info {
    sup: Option<String>,
    is_interface: bool,
    inner: Option<(u16, Option<String>)>,
}

/// Class hierarchy of everything defined in the app's DEX files.
#[derive(Debug, Default)]
pub struct Hierarchy(
    HashMap<String, Info>,
    HashSet<String>,
    /// Superclasses of framework classes.
    HashMap<String, String>,
);

impl Hierarchy {
    /// Builds the hierarchy; the first definition of a class wins.
    pub fn new(dexes: &[Dex], api: &api::ApiIndex) -> Self {
        let mut h = HashMap::new();
        for d in dexes {
            for c in &d.classes {
                h.entry(internal(&c.name).to_owned())
                    .or_insert_with(|| Info {
                        sup: c.superclass.as_deref().map(|s| internal(s).to_owned()),
                        is_interface: c.access & 0x200 != 0,
                        inner: inner_class(d, c),
                    });
            }
        }
        Self(h, api.interfaces(), api.superclasses())
    }
    /// True if the app defines `c` (internal name).
    pub fn contains(&self, c: &str) -> bool {
        self.0.contains_key(c)
    }
    pub(crate) fn superclass(&self, c: &str) -> Option<&str> {
        self.0.get(c)?.sup.as_deref()
    }
    /// Number of known superclasses.
    pub(crate) fn depth(&self, c: &str) -> usize {
        let mut n = 0;
        let mut c = c;
        while let (Some(s), true) = (self.superclass(c), n < 250) {
            c = s;
            n += 1;
        }
        n
    }
    pub(crate) fn is_interface(&self, c: &str) -> bool {
        match self.0.get(c) {
            Some(i) => i.is_interface,
            None => JDK_INTERFACES.contains(&c) || self.1.contains(c),
        }
    }
    /// True if the first superclass outside the app is a JDK class other than Object.
    pub(crate) fn jdk_base(&self, c: &str) -> bool {
        let mut cur = c;
        for _ in 0..500 {
            match self.superclass(cur) {
                Some(s) => cur = s,
                None => break,
            }
        }
        cur.starts_with("java/") && cur != "java/lang/Object"
    }
    pub(crate) fn is_subclass(&self, c: &str, of: &str) -> bool {
        self.subclass(c, of).unwrap_or(false)
    }
    /// Whether `c` extends `of`, following the app's and the framework's classes; None when the
    /// chain leaves them for a JDK class other than Object, whose superclasses are not known here.
    pub(crate) fn subclass(&self, c: &str, of: &str) -> Option<bool> {
        let mut cur = c;
        // The hop limit guards against cyclic input.
        for _ in 0..500 {
            if cur == of {
                return Some(true);
            }
            match self
                .superclass(cur)
                .or_else(|| self.2.get(cur).map(String::as_str))
            {
                Some(s) => cur = s,
                // A JDK class never extends an app or framework class.
                None if cur != "java/lang/Object"
                    && (cur.starts_with("java/") || cur.starts_with("javax/"))
                    && (of.starts_with("java/") || of.starts_with("javax/")) =>
                {
                    return None
                }
                None => return Some(false),
            }
        }
        Some(false)
    }
}

fn system<'a>(d: &Dex, a: &'a [Annotation], name: &str) -> Option<&'a Annotation> {
    a.iter().find(|a| {
        d.ty(a.ty)
            .is_ok_and(|t| t.strip_prefix("Ldalvik/annotation/") == Some(name))
    })
}
fn elem<'a>(d: &Dex, a: &'a Annotation, name: &str) -> Option<&'a Enc> {
    a.elems
        .iter()
        .find(|e| d.string(e.0) == Ok(name))
        .map(|e| &e.1)
}
fn inner_class(d: &Dex, c: &Class) -> Option<(u16, Option<String>)> {
    let a = system(d, &c.annotations, "InnerClass;")?;
    let flags = match elem(d, a, "accessFlags")? {
        Enc::Int(v) => *v as u16,
        _ => 0,
    };
    let name = match elem(d, a, "name")? {
        Enc::String(s) => d.string(*s).ok().map(str::to_owned),
        _ => None,
    };
    Some((flags, name))
}

/// A translated class.
#[derive(Debug)]
pub struct OutClass {
    /// Internal name.
    pub name: String,
    /// Class file bytes.
    pub bytes: Vec<u8>,
}

/// Result of translating a set of DEX files.
#[derive(Debug, Default)]
pub struct Translation {
    /// Classes in definition order.
    pub classes: Vec<OutClass>,
    /// Methods replaced by a throwing stub, and classes dropped.
    pub problems: Vec<Unsupported>,
    /// Number of method bodies translated.
    pub methods: usize,
}

/// Translates every class of the given DEX files in parallel. `api` describes the framework.
///
/// Uses a quarter of the hardware threads (`DROINE_THREADS` overrides this), because minutes of full
/// load are hard on machines with weak cooling or power supplies.
pub fn translate(dexes: &[Dex], api: &api::ApiIndex) -> Translation {
    let hardware = std::thread::available_parallelism().map_or(1, |n| n.get());
    let wanted = std::env::var("DROINE_THREADS").ok();
    let n = thread_count(wanted.as_deref(), hardware);
    match rayon::ThreadPoolBuilder::new().num_threads(n).build() {
        Ok(pool) => pool.install(|| translate_here(dexes, api)),
        Err(_) => translate_here(dexes, api),
    }
}

fn thread_count(wanted: Option<&str>, hardware: usize) -> usize {
    wanted
        .and_then(|s| s.parse().ok())
        .filter(|n| *n > 0)
        .unwrap_or(hardware / 4)
        .clamp(1, hardware.max(1))
}

fn translate_here(dexes: &[Dex], api: &api::ApiIndex) -> Translation {
    let h = Hierarchy::new(dexes, api);
    let mut seen = HashSet::new();
    let work: Vec<(&Dex, &Class)> = dexes
        .iter()
        .flat_map(|d| d.classes.iter().map(move |c| (d, c)))
        .filter(|(_, c)| seen.insert(&c.name))
        .collect();
    let run = |d: &Dex, c: &Class, skips: &[Skip]| {
        let mut problems = vec![];
        let mut n = 0;
        let name = internal(&c.name).to_owned();
        let found = RefCell::default();
        let mut big = vec![];
        let r = class(d, c, &h, &mut problems, &mut n, skips, &found, &mut big);
        (name, r, problems, n, found.into_inner(), big)
    };
    let mut parts: Vec<_> = work.par_iter().map(|(d, c)| run(d, c, &[])).collect();
    // Close the set of synthesised constructors over the superclass chain, then redo the classes
    // that gain one. Their own requests are unchanged, so one more pass is enough.
    let mut need: HashMap<String, Vec<Skip>> = HashMap::new();
    let mut todo: Vec<Skip> = parts.iter().flat_map(|p| p.4.iter().cloned()).collect();
    while let Some(s) = todo.pop() {
        let list = need.entry(s.class.clone()).or_default();
        if list.contains(&s) {
            continue;
        }
        list.push(s.clone());
        match h.superclass(&s.class) {
            Some(sup) if sup != s.target => todo.push(Skip {
                class: sup.to_owned(),
                ..s
            }),
            _ => {}
        }
    }
    work.par_iter()
        .zip(parts.par_iter_mut())
        .for_each(|((d, c), p)| {
            if let Some(s) = need.get(internal(&c.name)) {
                *p = run(d, c, s);
            }
        });
    let mut t = Translation::default();
    for (name, r, problems, n, _, big) in parts {
        // Data of interpreted methods travels like a class.
        t.classes.extend(
            big.into_iter()
                .map(|(name, bytes)| OutClass { name, bytes }),
        );
        t.problems.extend(problems);
        t.methods += n;
        match r {
            Ok(bytes) => t.classes.push(OutClass { name, bytes }),
            Err(_) => t.problems.push(Unsupported::new(
                name,
                "class exceeds the JVM constant pool or is malformed",
            )),
        }
    }
    t
}

#[allow(clippy::too_many_arguments)]
fn class(
    d: &Dex,
    c: &Class,
    h: &Hierarchy,
    problems: &mut Vec<Unsupported>,
    count: &mut usize,
    skips: &[Skip],
    found: &RefCell<BTreeSet<Skip>>,
    big: &mut Vec<(String, Vec<u8>)>,
) -> Result<Vec<u8>, PoolFull> {
    let name = internal(&c.name);
    let mut cw = ClassWriter::default();
    let iface = c.access & 0x200 != 0;
    cw.access = (c.access & 0x7611) as u16 | if iface { 0x400 } else { 0x20 };
    // Shrinkers leave nested classes that are public by name only. The JVM's proxies believe the
    // name and then fail to access the class.
    if inner_class(d, c).is_some_and(|(f, _)| f & 5 != 0) {
        cw.access |= 1;
    }
    cw.this = cw.pool.class(name)?;
    let sup = c.superclass.as_deref().map_or("java/lang/Object", internal);
    cw.sup = cw.pool.class(sup)?;
    for i in &c.interfaces {
        let k = cw.pool.class(internal(i))?;
        cw.interfaces.push(k);
    }
    let bad = |_| PoolFull;
    let long_init = c.methods.iter().any(|m| {
        m.code.as_ref().is_some_and(|k| {
            k.insns.len() > 8_000 || std::env::var_os("DROINE_INTERPRET").is_some()
        }) && d.method(m.idx).is_ok_and(|r| r.name == "<clinit>")
    });
    // Static values the class file cannot hold as constants (class literals, enum constants):
    // a new <clinit> assigns them and then runs the original one, renamed. Static fields of such
    // classes are not final, since only <clinit> may assign final ones.
    let prelude: Vec<(String, String, Enc)> = c
        .fields
        .iter()
        .filter(|f| f.access & 8 != 0 && c.access & 0x200 == 0)
        .filter_map(|f| {
            let v = f.value.as_ref()?;
            if !matches!(v, Enc::Type(_) | Enc::Enum(_)) {
                return None;
            }
            let r = d.field(f.idx).ok()?;
            Some((r.name.clone(), r.ty.clone(), v.clone()))
        })
        .collect();
    for f in &c.fields {
        let r = d.field(f.idx).map_err(bad)?;
        let (n, t) = (cw.pool.utf8(&r.name)?, cw.pool.utf8(&r.ty)?);
        let mut a = Attrs::default();
        if let Some(v) = &f.value {
            let k = match v {
                Enc::Byte(v) => Some(cw.pool.int(*v as i32)?),
                Enc::Short(v) => Some(cw.pool.int(*v as i32)?),
                Enc::Char(v) => Some(cw.pool.int(*v as i32)?),
                Enc::Int(v) => Some(cw.pool.int(*v)?),
                Enc::Bool(v) => Some(cw.pool.int(*v as i32)?),
                Enc::Long(v) => Some(cw.pool.long(*v)?),
                Enc::Float(v) => Some(cw.pool.float(v.to_bits())?),
                Enc::Double(v) => Some(cw.pool.double(v.to_bits())?),
                Enc::String(s) => Some(cw.pool.string(d.string(*s).map_err(bad)?)?),
                _ => None,
            };
            if let Some(k) = k {
                a.add(&mut cw.pool, "ConstantValue", &k.to_be_bytes())?;
            }
        }
        common(d, &mut cw, &mut a, &f.annotations)?;
        let mut b = Buf::default();
        // The interpreter assigns final fields of classes whose initialiser it runs.
        let drop = if (long_init || !prelude.is_empty()) && f.access & 8 != 0 {
            0x10
        } else {
            0
        };
        b.u2(widen(f.access & 0x50df & !drop)).u2(n).u2(t);
        a.write(&mut b);
        cw.fields.push(b);
    }
    let watched =
        std::env::var("DROINE_TRACE").is_ok_and(|l| l.split_whitespace().any(|x| x == name));
    for m in &c.methods {
        let r = d.method(m.idx).map_err(bad)?;
        let desc = r.proto.descriptor();
        let wrap = watched
            && m.code.is_some()
            && m.access & 8 != 0
            && r.proto.params.iter().any(|p| p == "Ljava/lang/String;")
            && r.name != "<clinit>";
        let moved = !prelude.is_empty() && r.name == "<clinit>";
        let own = if moved {
            "droine$clinit".to_owned()
        } else if wrap {
            let inner = format!("{}$traced", r.name);
            let body = traced_body(&mut cw, name, &inner, &r.proto)?;
            let (n, t) = (cw.pool.utf8(&r.name)?, cw.pool.utf8(&desc)?);
            let mut a = Attrs::default();
            a.add(&mut cw.pool, "Code", &body)?;
            let mut b = Buf::default();
            b.u2(widen(m.access & 0x1ddf & !0x120)).u2(n).u2(t);
            a.write(&mut b);
            cw.methods.push(b);
            inner
        } else {
            r.name.clone()
        };
        let (n, t) = (cw.pool.utf8(&own)?, cw.pool.utf8(&desc)?);
        let mut a = Attrs::default();
        if let Some(code) = &m.code {
            let ctx = method::Method {
                dex: d,
                h,
                class: name,
                proto: &r.proto,
                is_static: m.access & 8 != 0,
                is_ctor: r.name == "<init>",
                code,
                skips: found,
            };
            // For tests of the interpreter.
            let forced = std::env::var_os("DROINE_INTERPRET").is_some()
                && code.insns.len() > 1
                && !interp::has_monitors(code)
                && interp::serialize(d, code, false).is_ok();
            let done = if forced && r.name != "<init>" {
                Err(method::MethodError::Limit("forced"))
            } else {
                ctx.translate(&mut cw)
            };
            let body = match done {
                Ok(b) => {
                    *count += 1;
                    b
                }
                Err(e)
                    if matches!(e, method::MethodError::Limit(_))
                        && r.name != "<init>"
                        && interp::serialize(d, code, m.access & 8 != 0).is_ok() =>
                {
                    *count += 1;
                    let data = interp::serialize(d, code, m.access & 8 != 0).map_err(bad)?;
                    big.push((interp::resource(name, &r.name, &desc), data));
                    let to = "dev/droine/rt/Interp";
                    native_body(&mut cw, to, name, &r.name, &r.proto, m.access & 8 != 0)?
                }
                Err(e) => {
                    let api = format!("{name}.{}{desc}", r.name);
                    problems.push(Unsupported {
                        api: api.clone(),
                        reason: e.to_string(),
                        tracking_doc: "docs/L1-TRANSLATE.md".into(),
                    });
                    stub(&mut cw, &api, &e.to_string(), &r.proto, m.access & 8 != 0)?
                }
            };
            a.add(&mut cw.pool, "Code", &body)?;
        }
        let native = m.access & 0x100 != 0 && m.code.is_none();
        if native {
            let body = {
                let to = "dev/droine/rt/NativeBridge";
                native_body(&mut cw, to, name, &r.name, &r.proto, m.access & 8 != 0)?
            };
            a.add(&mut cw.pool, "Code", &body)?;
        }
        common(d, &mut cw, &mut a, &m.annotations)?;
        if m.parameters.iter().flatten().any(|x| x.visibility == 1) {
            // Reflection expects an entry for every parameter.
            let n = r.proto.params.len().min(255);
            let mut b = Buf::default();
            b.u1(n as u8);
            for i in 0..n {
                let l = m.parameters.get(i).map_or(&[][..], |x| x);
                let l: Vec<_> = l.iter().filter(|x| x.visibility == 1).collect();
                b.u2(l.len() as u16);
                for x in l {
                    annotation(d, &mut cw, &mut b, x)?;
                }
            }
            a.add(&mut cw.pool, "RuntimeVisibleParameterAnnotations", &b.0)?;
        }
        if let Some(Enc::Array(v)) =
            system(d, &m.annotations, "Throws;").and_then(|x| elem(d, x, "value"))
        {
            let mut b = Buf::default();
            b.u2(v.len() as u16);
            for e in v {
                if let Enc::Type(t) = e {
                    b.u2(cw.pool.class(internal(d.ty(*t).map_err(bad)?))?);
                }
            }
            a.add(&mut cw.pool, "Exceptions", &b.0)?;
        }
        if let Some(Enc::Annotation(dv)) =
            system(d, &c.annotations, "AnnotationDefault;").and_then(|x| elem(d, x, "value"))
        {
            if let Some(v) = elem(d, dv, &r.name) {
                let mut b = Buf::default();
                element(d, &mut cw, &mut b, v)?;
                a.add(&mut cw.pool, "AnnotationDefault", &b.0)?;
            }
        }
        let mut b = Buf::default();
        // Only native methods rely on the flag for locking; other code uses explicit monitors.
        let drop = if native { 0x100 } else { 0x20 };
        let access = if moved {
            0x100a
        } else {
            widen(m.access & 0x1dff & !drop)
        };
        b.u2(access).u2(n).u2(t);
        a.write(&mut b);
        cw.methods.push(b);
    }
    if !prelude.is_empty() {
        let had = c
            .methods
            .iter()
            .any(|m| d.method(m.idx).is_ok_and(|r| r.name == "<clinit>"));
        let mut k = Buf::default();
        for (field, ty, v) in &prelude {
            match v {
                Enc::Type(t) => {
                    let cls = cw.pool.class(internal(d.ty(*t).map_err(bad)?))?;
                    k.u1(0x13).u2(cls);
                }
                Enc::Enum(e) => {
                    let r = d.field(*e).map_err(bad)?;
                    let f = cw.pool.member(9, internal(&r.class), &r.name, &r.ty)?;
                    k.u1(0xb2).u2(f);
                }
                _ => continue,
            }
            k.u1(0xb3).u2(cw.pool.member(9, name, field, ty)?);
        }
        if had {
            k.u1(0xb8)
                .u2(cw.pool.member(10, name, "droine$clinit", "()V")?);
        }
        k.u1(0xb1);
        let mut body = Buf::default();
        body.u2(1).u2(0).u4(k.0.len() as u32).raw(&k.0).u2(0).u2(0);
        let (n, t) = (cw.pool.utf8("<clinit>")?, cw.pool.utf8("()V")?);
        let mut a = Attrs::default();
        a.add(&mut cw.pool, "Code", &body.0)?;
        let mut b = Buf::default();
        b.u2(8).u2(n).u2(t);
        a.write(&mut b);
        cw.methods.push(b);
    }
    for s in skips {
        let body = skip_body(&mut cw, s, sup)?;
        let (n, t) = (cw.pool.utf8("<init>")?, cw.pool.utf8(&s.marked())?);
        let mut a = Attrs::default();
        a.add(&mut cw.pool, "Code", &body)?;
        let mut b = Buf::default();
        b.u2(0x1001).u2(n).u2(t); // public synthetic
        a.write(&mut b);
        cw.methods.push(b);
    }
    let mut attrs = Attrs::default();
    if let Some(s) = &c.source {
        let k = cw.pool.utf8(s)?;
        attrs.add(&mut cw.pool, "SourceFile", &k.to_be_bytes())?;
    }
    common(d, &mut cw, &mut attrs, &c.annotations)?;
    nesting(d, c, h, &mut cw, &mut attrs)?;
    let nested = nest(d, c, &mut cw, &mut attrs)?;
    cw.attrs = attrs;
    cw.finish(if nested { 55 } else { CLASS_VERSION })
}

/// Protected becomes public: ART does not apply the JVM's receiver check to protected members.
fn widen(access: u32) -> u16 {
    (if access & 4 != 0 {
        access & !4 | 1
    } else {
        access
    }) as u16
}

/// `InnerClasses` and `EnclosingMethod`.
fn nesting(
    d: &Dex,
    c: &Class,
    h: &Hierarchy,
    cw: &mut ClassWriter,
    attrs: &mut Attrs,
) -> Result<(), PoolFull> {
    let bad = |_| PoolFull;
    let name = internal(&c.name);
    let outer = match system(d, &c.annotations, "EnclosingClass;").and_then(|a| elem(d, a, "value"))
    {
        Some(Enc::Type(t)) => Some(internal(d.ty(*t).map_err(bad)?)),
        _ => None,
    };
    let mut rows: Vec<(String, Option<String>, Option<String>, u16)> = vec![];
    if let Some((f, n)) = inner_class(d, c) {
        // Local and anonymous classes have no outer_class_info.
        let o = n.as_ref().and(outer).map(str::to_owned);
        rows.push((name.into(), o, n, f));
    }
    if let Some(Enc::Array(v)) =
        system(d, &c.annotations, "MemberClasses;").and_then(|a| elem(d, a, "value"))
    {
        for e in v {
            if let Enc::Type(t) = e {
                let m = internal(d.ty(*t).map_err(bad)?);
                if let Some((f, n)) = h.0.get(m).and_then(|i| i.inner.clone()) {
                    rows.push((m.into(), Some(name.into()), n, f));
                }
            }
        }
    }
    if !rows.is_empty() {
        let mut b = Buf::default();
        b.u2(rows.len() as u16);
        for (i, o, n, f) in rows {
            b.u2(cw.pool.class(&i)?);
            b.u2(o.map_or(Ok(0), |o| cw.pool.class(&o))?);
            b.u2(n.map_or(Ok(0), |n| cw.pool.utf8(&n))?);
            b.u2(f);
        }
        attrs.add(&mut cw.pool, "InnerClasses", &b.0)?;
    }
    let em = system(d, &c.annotations, "EnclosingMethod;").and_then(|a| elem(d, a, "value"));
    if let Some(Enc::Method(m)) = em {
        let m = d.method(*m).map_err(bad)?;
        let mut b = Buf::default();
        b.u2(cw.pool.class(internal(&m.class))?);
        b.u2(cw.pool.name_type(&m.name, &m.proto.descriptor())?);
        attrs.add(&mut cw.pool, "EnclosingMethod", &b.0)?;
    }
    Ok(())
}

/// `NestHost`/`NestMembers`, which need class file version 55.
fn nest(d: &Dex, c: &Class, cw: &mut ClassWriter, attrs: &mut Attrs) -> Result<bool, PoolFull> {
    let mut found = false;
    for (ann, key, attr) in [
        ("NestHost;", "host", "NestHost"),
        ("NestMembers;", "classes", "NestMembers"),
    ] {
        let Some(v) = system(d, &c.annotations, ann).and_then(|a| elem(d, a, key)) else {
            continue;
        };
        found = true;
        let mut b = Buf::default();
        let list = match v {
            Enc::Array(v) => {
                b.u2(v.len() as u16);
                &v[..]
            }
            one => std::slice::from_ref(one),
        };
        for e in list {
            if let Enc::Type(t) = e {
                let n = internal(d.ty(*t).map_err(|_| PoolFull)?);
                b.u2(cw.pool.class(n)?);
            }
        }
        attrs.add(&mut cw.pool, attr, &b.0)?;
    }
    Ok(found)
}

/// Signature and runtime-visible annotations.
fn common(
    d: &Dex,
    cw: &mut ClassWriter,
    out: &mut Attrs,
    ann: &[Annotation],
) -> Result<(), PoolFull> {
    if let Some(Enc::Array(v)) = system(d, ann, "Signature;").and_then(|a| elem(d, a, "value")) {
        let s: String = v
            .iter()
            .filter_map(|e| match e {
                Enc::String(i) => d.string(*i).ok(),
                _ => None,
            })
            .collect();
        let k = cw.pool.utf8(&s)?;
        out.add(&mut cw.pool, "Signature", &k.to_be_bytes())?;
    }
    let rt: Vec<_> = ann.iter().filter(|a| a.visibility == 1).collect();
    if !rt.is_empty() {
        let mut b = Buf::default();
        b.u2(rt.len() as u16);
        for a in rt {
            annotation(d, cw, &mut b, a)?;
        }
        out.add(&mut cw.pool, "RuntimeVisibleAnnotations", &b.0)?;
    }
    Ok(())
}

fn annotation(d: &Dex, cw: &mut ClassWriter, b: &mut Buf, a: &Annotation) -> Result<(), PoolFull> {
    b.u2(cw.pool.utf8(d.ty(a.ty).map_err(|_| PoolFull)?)?);
    b.u2(a.elems.len() as u16);
    for (n, v) in &a.elems {
        b.u2(cw.pool.utf8(d.string(*n).map_err(|_| PoolFull)?)?);
        element(d, cw, b, v)?;
    }
    Ok(())
}

fn element(d: &Dex, cw: &mut ClassWriter, b: &mut Buf, v: &Enc) -> Result<(), PoolFull> {
    let bad = |_| PoolFull;
    let p = &mut cw.pool;
    match v {
        Enc::Byte(v) => b.u1(b'B').u2(p.int(*v as i32)?),
        Enc::Short(v) => b.u1(b'S').u2(p.int(*v as i32)?),
        Enc::Char(v) => b.u1(b'C').u2(p.int(*v as i32)?),
        Enc::Int(v) => b.u1(b'I').u2(p.int(*v)?),
        Enc::Bool(v) => b.u1(b'Z').u2(p.int(*v as i32)?),
        Enc::Long(v) => b.u1(b'J').u2(p.long(*v)?),
        Enc::Float(v) => b.u1(b'F').u2(p.float(v.to_bits())?),
        Enc::Double(v) => b.u1(b'D').u2(p.double(v.to_bits())?),
        Enc::String(s) => b.u1(b's').u2(p.utf8(d.string(*s).map_err(bad)?)?),
        Enc::Type(t) => b.u1(b'c').u2(p.utf8(d.ty(*t).map_err(bad)?)?),
        Enc::Enum(f) => {
            let f = d.field(*f).map_err(bad)?;
            b.u1(b'e').u2(p.utf8(&f.ty)?).u2(p.utf8(&f.name)?)
        }
        Enc::Annotation(a) => {
            b.u1(b'@');
            return annotation(d, cw, b, a);
        }
        Enc::Array(v) => {
            b.u1(b'[').u2(v.len() as u16);
            for e in v {
                element(d, cw, b, e)?;
            }
            b
        }
        _ => return Err(PoolFull),
    };
    Ok(())
}

/// Body of a synthesised constructor: passes everything on to the superclass.
fn skip_body(cw: &mut ClassWriter, s: &Skip, sup: &str) -> Result<Vec<u8>, PoolFull> {
    let mut c = Buf::default();
    c.u1(42);
    let (mut l, mut i) = (1u16, 1);
    let d = s.desc.as_bytes();
    while d[i] != b')' {
        let (op, w) = match d[i] {
            b'J' => (22, 2),
            b'F' => (23, 1),
            b'D' => (24, 2),
            b'L' | b'[' => (25, 1),
            _ => (21, 1),
        };
        while d[i] == b'[' {
            i += 1;
        }
        if d[i] == b'L' {
            while d[i] != b';' {
                i += 1;
            }
        }
        i += 1;
        c.u1(0xc4).u1(op).u2(l);
        l += w;
    }
    let direct = sup == s.target;
    if !direct {
        c.u1(1);
    }
    let desc = if direct { s.desc.clone() } else { s.marked() };
    c.u1(0xb7).u2(cw.pool.member(10, sup, "<init>", &desc)?);
    c.u1(0xb1);
    let mut b = Buf::default();
    b.u2(l + 1).u2(l + 1).u4(c.0.len() as u32).raw(&c.0);
    b.u2(0).u2(0);
    Ok(b.0)
}

/// Body of a watched static method: logs its strings, then runs the original.
fn traced_body(
    cw: &mut ClassWriter,
    class: &str,
    inner: &str,
    proto: &dex::Proto,
) -> Result<Vec<u8>, PoolFull> {
    let mut c = Buf::default();
    let log = cw
        .pool
        .member(10, "dev/droine/rt/Trace", "log", "(Ljava/lang/String;)V")?;
    let each = |c: &mut Buf, strings: bool| {
        let mut l = 0u16;
        for p in &proto.params {
            let (op, w) = match p.as_bytes()[0] {
                b'J' => (22, 2),
                b'F' => (23, 1),
                b'D' => (24, 2),
                b'L' | b'[' => (25, 1),
                _ => (21, 1),
            };
            if !strings || p == "Ljava/lang/String;" {
                c.u1(0xc4).u1(op).u2(l);
                if strings {
                    c.u1(0xb8).u2(log);
                }
            }
            l += w;
        }
        l
    };
    each(&mut c, true);
    let n = each(&mut c, false);
    let m = cw.pool.member(10, class, inner, &proto.descriptor())?;
    c.u1(0xb8).u2(m);
    c.u1(match proto.ret.as_bytes()[0] {
        b'V' => 0xb1,
        b'J' => 0xad,
        b'F' => 0xae,
        b'D' => 0xaf,
        b'L' | b'[' => 0xb0,
        _ => 0xac,
    });
    let mut b = Buf::default();
    b.u2(n.max(2)).u2(n).u4(c.0.len() as u32).raw(&c.0);
    b.u2(0).u2(0);
    Ok(b.0)
}

/// Body of a native or interpreted method: passes its arguments to `callJ` or `callL` of `bridge`.
fn native_body(
    cw: &mut ClassWriter,
    bridge: &str,
    class: &str,
    name: &str,
    proto: &dex::Proto,
    is_static: bool,
) -> Result<Vec<u8>, PoolFull> {
    let desc = proto.descriptor();
    let is_ref = |d: &str| d.starts_with(['L', '[']);
    let mut c = Buf::default();
    for s in [class, name, &desc] {
        let k = cw.pool.string(s)?;
        c.u1(0x13).u2(k);
    }
    if is_static {
        c.u1(0x13).u2(cw.pool.class(class)?);
    } else {
        c.u1(42); // aload_0
    }
    let refs = proto.params.iter().filter(|p| is_ref(p)).count();
    let load = |c: &mut Buf, op: u8, l: u16| {
        c.u1(0xc4).u1(op).u2(l); // wide
    };
    let mut locals = 0;
    for want_ref in [false, true] {
        let n = if want_ref {
            refs
        } else {
            proto.params.len() - refs
        };
        c.u1(17).u2(n as u16);
        if want_ref {
            c.u1(0xbd).u2(cw.pool.class("java/lang/Object")?);
        } else {
            c.u1(0xbc).u1(11);
        }
        let mut l = !is_static as u16;
        let mut i = 0;
        for p in &proto.params {
            let wide = matches!(p.as_str(), "J" | "D");
            if is_ref(p) == want_ref {
                c.u1(89).u1(17).u2(i);
                i += 1;
                match p.as_str() {
                    _ if want_ref => {
                        load(&mut c, 25, l);
                        c.u1(0x53);
                    }
                    "J" => load(&mut c, 22, l),
                    "D" => {
                        load(&mut c, 24, l);
                        let m = ("java/lang/Double", "doubleToRawLongBits", "(D)J");
                        c.u1(0xb8).u2(cw.pool.member(10, m.0, m.1, m.2)?);
                    }
                    "F" => {
                        load(&mut c, 23, l);
                        let m = ("java/lang/Float", "floatToRawIntBits", "(F)I");
                        c.u1(0xb8).u2(cw.pool.member(10, m.0, m.1, m.2)?).u1(0x85);
                    }
                    _ => {
                        load(&mut c, 21, l);
                        c.u1(0x85);
                    }
                }
                if !want_ref {
                    c.u1(0x50);
                }
            }
            l += 1 + wide as u16;
        }
        locals = l;
    }
    let s = "Ljava/lang/String;";
    let args = format!("({s}{s}{s}Ljava/lang/Object;[J[Ljava/lang/Object;)");
    if is_ref(&proto.ret) {
        let d = format!("{args}Ljava/lang/Object;");
        c.u1(0xb8).u2(cw.pool.member(10, bridge, "callL", &d)?);
        c.u1(0xc0).u2(cw.pool.class(internal(&proto.ret))?).u1(0xb0);
    } else {
        let d = format!("{args}J");
        c.u1(0xb8).u2(cw.pool.member(10, bridge, "callJ", &d)?);
        match proto.ret.as_str() {
            "V" => c.u1(88).u1(0xb1),
            "J" => c.u1(0xad),
            "D" => {
                let m = ("java/lang/Double", "longBitsToDouble", "(J)D");
                c.u1(0xb8).u2(cw.pool.member(10, m.0, m.1, m.2)?).u1(0xaf)
            }
            "F" => {
                let m = ("java/lang/Float", "intBitsToFloat", "(I)F");
                c.u1(0x88);
                c.u1(0xb8).u2(cw.pool.member(10, m.0, m.1, m.2)?).u1(0xae)
            }
            _ => c.u1(0x88).u1(0xac),
        };
    }
    let mut b = Buf::default();
    b.u2(12).u2(locals).u4(c.0.len() as u32).raw(&c.0);
    b.u2(0).u2(0);
    Ok(b.0)
}

/// Body that throws `dev.droine.rt.UnsupportedError`.
fn stub(
    cw: &mut ClassWriter,
    api: &str,
    why: &str,
    proto: &dex::Proto,
    is_static: bool,
) -> Result<Vec<u8>, PoolFull> {
    let msg = cw.pool.string(&format!("{api}: {why}"))?;
    let m = cw.pool.member(
        10,
        "dev/droine/rt/UnsupportedError",
        "untranslated",
        &format!("(Ljava/lang/String;){}", to_descriptor("java/lang/Error")),
    )?;
    let locals: u16 = proto
        .params
        .iter()
        .map(|p| if p == "J" || p == "D" { 2 } else { 1 })
        .sum::<u16>()
        + !is_static as u16;
    let mut b = Buf::default();
    b.u2(1).u2(locals).u4(7);
    b.u1(0x13).u2(msg).u1(0xb8).u2(m).u1(0xbf);
    b.u2(0).u2(0);
    Ok(b.0)
}

/// Packs classes into the jar layout the host puts on the class path.
pub fn pack(classes: &[OutClass]) -> std::io::Result<Vec<u8>> {
    use std::io::Write;
    let mut z = zip::ZipWriter::new(std::io::Cursor::new(vec![]));
    let o = zip::write::SimpleFileOptions::default()
        .compression_method(zip::CompressionMethod::Deflated)
        .last_modified_time(zip::DateTime::default());
    for c in classes {
        z.start_file(format!("{}.class", c.name), o)?;
        z.write_all(&c.bytes)?;
    }
    Ok(z.finish()?.into_inner())
}

#[cfg(test)]
mod thread_tests {
    use super::thread_count;

    #[test]
    fn stays_within_the_hardware() {
        assert_eq!(thread_count(None, 12), 3);
        assert_eq!(thread_count(None, 1), 1);
        assert_eq!(thread_count(Some("2"), 12), 2);
        assert_eq!(thread_count(Some("99"), 12), 12);
        assert_eq!(thread_count(Some("0"), 12), 3);
        assert_eq!(thread_count(Some("x"), 12), 3);
    }
}

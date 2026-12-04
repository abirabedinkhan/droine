//! Method body translation: Dalvik registers to JVM stack code.
//!
//! Every Dalvik register owns up to five JVM locals, one per value category, so untyped
//! constants can be materialised in each category that is actually used. A forward data-flow
//! pass infers types, a backward pass finds live (register, category) pairs, and emission
//! writes code, exception tables and `StackMapTable` frames from the two results.

use crate::classfile::{Attrs, Buf, ClassWriter, PoolFull};
use crate::dex::{Code, Dex, DexError, Enc, Proto};
use crate::insn::{decode, Insn, Payload};
use crate::Hierarchy;
use std::collections::{BTreeMap, BTreeSet, HashMap};
use std::rc::Rc;

const I: u8 = 1;
const F: u8 = 2;
const J: u8 = 4;
const D: u8 = 8;
const A: u8 = 16;
const CATS: [u8; 5] = [I, F, J, D, A];
const OBJECT: &str = "java/lang/Object";
const THROWABLE: &str = "java/lang/Throwable";

/// Why a body could not be translated.
#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error)]
pub(crate) enum MethodError {
    #[error("{0}")]
    Dex(String),
    #[error("type conflict: {1} at {0:#x}")]
    Type(u32, String),
    #[error("method exceeds JVM limits ({0})")]
    Limit(&'static str),
}
impl From<DexError> for MethodError {
    fn from(e: DexError) -> Self {
        Self::Dex(e.to_string())
    }
}
impl From<PoolFull> for MethodError {
    fn from(_: PoolFull) -> Self {
        Self::Limit("constant pool")
    }
}
type R<T> = Result<T, MethodError>;

/// Internal name (`a/B`) or array descriptor for a reference descriptor.
pub(crate) fn internal(d: &str) -> &str {
    d.strip_prefix('L')
        .and_then(|s| s.strip_suffix(';'))
        .unwrap_or(d)
}
fn cat(d: &str) -> u8 {
    match d.as_bytes().first() {
        Some(b'F') => F,
        Some(b'J') => J,
        Some(b'D') => D,
        Some(b'L' | b'[') => A,
        Some(b'V') => 0,
        _ => I,
    }
}
fn slots(c: u8) -> i32 {
    match c {
        0 => 0,
        J | D => 2,
        _ => 1,
    }
}
fn ix(c: u8) -> usize {
    c.trailing_zeros() as usize
}

/// Reference type held by a register.
#[derive(Debug, Clone, PartialEq, Eq)]
enum Ty {
    Null,
    Ref(Rc<str>),
    /// Result of `new-instance` at this pc, not yet constructed.
    Uninit(u32, Rc<str>),
    UninitThis,
}

/// Register state: categories that hold a valid value, plus the type when `A` is set.
#[derive(Debug, Clone, PartialEq, Eq)]
struct Reg {
    cats: u8,
    ty: Ty,
}
impl Reg {
    const NONE: Reg = Reg {
        cats: 0,
        ty: Ty::Null,
    };
    fn prim(c: u8) -> Self {
        Reg {
            cats: c,
            ty: Ty::Null,
        }
    }
    fn obj(n: &str) -> Self {
        Reg {
            cats: A,
            ty: Ty::Ref(n.into()),
        }
    }
    fn of(desc: &str) -> Self {
        match cat(desc) {
            A => Self::obj(internal(desc)),
            c => Self::prim(c),
        }
    }
    fn constant(v: i64, wide: bool) -> Self {
        Self::prim(match (wide, v) {
            (true, _) => J | D,
            (_, 0) => I | F | A,
            _ => I | F,
        })
    }
}
type State = Vec<Reg>;

fn lub(h: &Hierarchy, a: &str, b: &str) -> String {
    if a == b {
        return a.into();
    }
    if a.starts_with('[') && b.starts_with('[') {
        let r = |s: &str| matches!(s.as_bytes()[1], b'L' | b'[');
        return if r(a) && r(b) {
            "[Ljava/lang/Object;".into()
        } else {
            OBJECT.into()
        };
    }
    let mut x = Some(a);
    while let Some(c) = x {
        if c != OBJECT && !h.is_interface(c) && h.is_subclass(b, c) {
            return c.into();
        }
        x = h.superclass(c);
    }
    OBJECT.into()
}

fn merge_reg(h: &Hierarchy, a: &Reg, b: &Reg) -> Reg {
    let mut cats = a.cats & b.cats;
    let mut ty = Ty::Null;
    if cats & A != 0 {
        ty = match (&a.ty, &b.ty) {
            (x, y) if x == y => x.clone(),
            (Ty::Null, t @ Ty::Ref(_)) | (t @ Ty::Ref(_), Ty::Null) => t.clone(),
            (Ty::Ref(x), Ty::Ref(y)) => Ty::Ref(lub(h, x, y).into()),
            _ => {
                cats &= !A;
                Ty::Null
            }
        };
    }
    Reg { cats, ty }
}

/// Merges `from` into `to`; true if `to` changed.
fn merge(h: &Hierarchy, to: &mut Option<State>, from: &State) -> bool {
    let Some(t) = to else {
        *to = Some(from.clone());
        return true;
    };
    let mut changed = false;
    for (x, y) in t.iter_mut().zip(from) {
        let m = merge_reg(h, x, y);
        if m != *x {
            *x = m;
            changed = true;
        }
    }
    changed
}

/// Set of (register, category) pairs.
#[derive(Clone, PartialEq, Eq)]
struct Live(Vec<u64>);
impl Live {
    fn new(regs: usize) -> Self {
        Live(vec![0; (regs * 5).div_ceil(64)])
    }
    fn set(&mut self, r: usize, cats: u8) {
        for c in CATS {
            if cats & c != 0 {
                let b = r * 5 + ix(c);
                self.0[b / 64] |= 1 << (b % 64);
            }
        }
    }
    fn get(&self, r: usize) -> u8 {
        CATS.iter()
            .filter(|c| {
                let b = r * 5 + ix(**c);
                self.0[b / 64] >> (b % 64) & 1 != 0
            })
            .sum()
    }
    fn kill(&mut self, r: usize) {
        for k in 0..5 {
            let b = r * 5 + k;
            self.0[b / 64] &= !(1 << (b % 64));
        }
    }
    fn or(&mut self, o: &Live) -> bool {
        let mut ch = false;
        for (a, b) in self.0.iter_mut().zip(&o.0) {
            ch |= *b & !*a != 0;
            *a |= b;
        }
        ch
    }
}

/// Register effects of an instruction, recorded by a dry run.
#[derive(Default, Clone)]
struct Effects {
    uses: Vec<(usize, u8)>,
    defs: Vec<usize>,
    mv: Option<(usize, usize, u8)>,
}

fn can_throw(op: u8) -> bool {
    matches!(op, 0x1a..=0x27 | 0x44..=0x78 | 0x93 | 0x94 | 0x9e | 0x9f | 0xb3 | 0xb4
        | 0xbe | 0xbf | 0xd3 | 0xd4 | 0xdb | 0xdc | 0xfa..=0xff)
}
fn is_move(op: u8) -> bool {
    (0x01..=0x09).contains(&op)
}
fn is_const(op: u8) -> bool {
    (0x12..=0x19).contains(&op)
}
/// True if control never reaches the next instruction.
fn ends(op: u8) -> bool {
    matches!(op, 0x0e..=0x11 | 0x27..=0x2a)
}

#[derive(Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord, Debug)]
enum Label {
    Pc(u32),
    Pad(u32, u32),
}

/// JVM pc range and its (type, handler) list.
type Run = (usize, usize, Vec<(u32, u32)>);

struct Fixup {
    op: usize,
    at: usize,
    wide: bool,
    to: Label,
}

/// Translation context for one method.
pub(crate) struct Method<'a> {
    pub dex: &'a Dex,
    pub h: &'a Hierarchy,
    /// Internal name of the declaring class.
    pub class: &'a str,
    pub proto: &'a Proto,
    pub is_static: bool,
    pub is_ctor: bool,
    pub code: &'a Code,
    /// Collects constructors that must be synthesised.
    pub skips: &'a std::cell::RefCell<std::collections::BTreeSet<Skip>>,
}

/// A constructor of `class` that runs `target`'s constructor, skipping those in between. R8 emits
/// such calls after removing trivial constructors; the JVM needs the full chain.
#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord)]
pub(crate) struct Skip {
    pub class: String,
    pub target: String,
    pub desc: String,
    /// Depth of `target` below the root class, which tells targets of one class apart.
    pub depth: usize,
}
/// Marker parameter that keeps synthesised constructors distinct.
const MARK: &str = "Ldev/droine/rt/Skip;";
impl Skip {
    /// Descriptor of the synthesised constructor.
    pub fn marked(&self) -> String {
        let dims = "[".repeat(self.depth.min(250));
        self.desc.replacen(')', &format!("{dims}{MARK})"), 1)
    }
}

struct Gen<'a, 'b> {
    m: &'b Method<'a>,
    cw: &'b mut ClassWriter,
    insns: Vec<Insn>,
    index: HashMap<u32, usize>,
    leaders: BTreeSet<u32>,
    exc: BTreeMap<u32, String>,
    nregs: usize,
    // Per-instruction emission state.
    st: State,
    dry: bool,
    fx: Effects,
    live: Live,
    locals: HashMap<(usize, u8), u16>,
    max_locals: u16,
    out: Vec<u8>,
    depth: i32,
    max_depth: i32,
    fixups: Vec<Fixup>,
    long: bool,
    pc: u32,
    init_end: usize,
    /// Instruction already emitted with the one before it.
    done: Option<usize>,
}

impl Method<'_> {
    /// Produces the body of a `Code` attribute.
    pub fn translate(&self, cw: &mut ClassWriter) -> R<Vec<u8>> {
        match self.run(cw, false) {
            Err(MethodError::Limit("branch")) => self.run(cw, true),
            r => r,
        }
    }

    fn run(&self, cw: &mut ClassWriter, long: bool) -> R<Vec<u8>> {
        let nregs = self.code.registers as usize + 1; // last one mirrors `this` in constructors
        let mut g = Gen {
            m: self,
            cw,
            insns: vec![],
            index: HashMap::new(),
            leaders: BTreeSet::from([0]),
            exc: BTreeMap::new(),
            nregs,
            st: vec![],
            dry: true,
            fx: Effects::default(),
            live: Live::new(nregs),
            locals: HashMap::new(),
            max_locals: 0,
            out: vec![],
            depth: 0,
            max_depth: 0,
            fixups: vec![],
            long,
            pc: 0,
            init_end: 0,
            done: None,
        };
        g.discover()?;
        let entry = g.entry()?;
        let blocks = g.infer(entry)?;
        let (live_out, live_in) = g.liveness(&blocks)?;
        g.dry = false;
        g.emit(&blocks, &live_out, &live_in)
    }
}

impl Gen<'_, '_> {
    fn err<T>(&self, s: impl Into<String>) -> R<T> {
        Err(MethodError::Type(self.pc, s.into()))
    }

    /// Handlers of the try block covering `pc`: (type or None, address).
    fn handlers(&self, pc: u32) -> R<Vec<(u32, u32)>> {
        for t in &self.m.code.tries {
            if (t.start..t.end).contains(&pc) {
                let mut v = t.catches.clone();
                v.extend(t.catch_all.map(|a| (u32::MAX, a)));
                return Ok(v);
            }
        }
        Ok(vec![])
    }

    fn successors(i: &Insn) -> Vec<u32> {
        let mut v = match (&i.payload, i.op) {
            (Some(Payload::Switch(s)), _) => s.iter().map(|x| x.1).collect(),
            (_, 0x28..=0x2a | 0x32..=0x3d) => vec![i.target],
            _ => vec![],
        };
        if !ends(i.op) {
            v.push(i.pc + i.len);
        }
        v
    }

    /// Decodes reachable code and finds block leaders.
    fn discover(&mut self) -> R<()> {
        let mut seen: BTreeMap<u32, Insn> = BTreeMap::new();
        let mut work = vec![0u32];
        while let Some(pc) = work.pop() {
            if seen.contains_key(&pc) {
                continue;
            }
            let i = decode(&self.m.code.insns, pc)?;
            let s = Self::successors(&i);
            if matches!(i.op, 0x28..=0x2c | 0x32..=0x3d) {
                self.leaders.extend(&s);
            }
            if i.op == 0x0d {
                self.leaders.insert(pc + i.len);
            }
            work.extend(s);
            if can_throw(i.op) {
                for (t, at) in self.handlers(pc)? {
                    let ty = match t {
                        u32::MAX => THROWABLE.to_owned(),
                        t => internal(self.m.dex.ty(t)?).to_owned(),
                    };
                    self.exc
                        .entry(at)
                        .and_modify(|e| {
                            if *e != ty {
                                *e = THROWABLE.into();
                            }
                        })
                        .or_insert(ty);
                    self.leaders.insert(at);
                    work.push(at);
                }
            }
            seen.insert(pc, i);
        }
        self.insns = seen.into_values().collect();
        self.index = self
            .insns
            .iter()
            .enumerate()
            .map(|(k, i)| (i.pc, k))
            .collect();
        for w in self.insns.windows(2) {
            if w[0].pc + w[0].len > w[1].pc {
                return Err(MethodError::Dex("overlapping instructions".into()));
            }
            if w[0].pc + w[0].len != w[1].pc {
                self.leaders.insert(w[1].pc);
            }
        }
        Ok(())
    }

    /// Entry state; assigns JVM parameter slots.
    fn entry(&mut self) -> R<State> {
        let mut s = vec![Reg::NONE; self.nregs];
        let mut r = (self.m.code.registers - self.m.code.ins) as usize;
        let mut slot = 0u16;
        let bad = || MethodError::Dex("argument registers do not match prototype".into());
        if !self.m.is_static {
            if self.m.is_ctor {
                let u = Reg {
                    cats: A,
                    ty: Ty::UninitThis,
                };
                *s.get_mut(r).ok_or_else(bad)? = u.clone();
                s[self.nregs - 1] = u;
                self.locals.insert((self.nregs - 1, A), 0);
            } else {
                *s.get_mut(r).ok_or_else(bad)? = Reg::obj(self.m.class);
                self.locals.insert((r, A), 0);
            }
            slot = 1;
            r += 1;
        }
        for p in &self.m.proto.params {
            let c = cat(p);
            if r + slots(c) as usize > self.nregs - 1 {
                return Err(bad());
            }
            s[r] = Reg::of(p);
            self.locals.insert((r, c), slot);
            slot += slots(c) as u16;
            r += slots(c) as usize;
        }
        self.max_locals = slot;
        Ok(s)
    }

    fn block_range(&self, leader: u32) -> Option<std::ops::Range<usize>> {
        let s = *self.index.get(&leader)?;
        let e = self
            .leaders
            .range(leader + 1..)
            .find_map(|l| self.index.get(l).copied())
            .unwrap_or(self.insns.len());
        Some(s..e)
    }

    /// Forward type inference to a fixpoint; returns the state at each leader.
    fn infer(&mut self, entry: State) -> R<BTreeMap<u32, State>> {
        let mut states: HashMap<u32, Option<State>> = HashMap::new();
        states.insert(0, Some(entry));
        let mut work = BTreeSet::from([0u32]);
        let mut fuel = 200_000usize;
        while let Some(l) = work.pop_first() {
            fuel = fuel.checked_sub(1).ok_or(MethodError::Limit("inference"))?;
            self.st = states[&l].clone().unwrap_or_default();
            let range = self
                .block_range(l)
                .ok_or(MethodError::Dex("branch into an instruction".into()))?;
            let last = range.end - 1;
            for k in range {
                let i = self.insns[k].clone();
                if can_throw(i.op) {
                    for (_, at) in self.handlers(i.pc)? {
                        if merge(self.m.h, states.entry(at).or_default(), &self.st) {
                            work.insert(at);
                        }
                    }
                }
                self.step(k, &i)?;
                if k == last {
                    for t in Self::successors(&i) {
                        if merge(self.m.h, states.entry(t).or_default(), &self.st) {
                            work.insert(t);
                        }
                    }
                }
            }
        }
        Ok(states
            .into_iter()
            .filter_map(|(k, v)| Some((k, v?)))
            .collect())
    }

    /// Backward liveness; returns live-out per instruction and live-in per leader.
    fn liveness(&mut self, blocks: &BTreeMap<u32, State>) -> R<(Vec<Live>, HashMap<u32, Live>)> {
        let mut fx = vec![Effects::default(); self.insns.len()];
        for (l, s) in blocks {
            self.st = s.clone();
            for k in self.block_range(*l).unwrap_or(0..0) {
                let i = self.insns[k].clone();
                self.step(k, &i)?;
                fx[k] = self.fx.clone();
            }
        }
        let empty = Live::new(self.nregs);
        let mut inn: HashMap<u32, Live> = blocks.keys().map(|k| (*k, empty.clone())).collect();
        let mut out = vec![empty.clone(); self.insns.len()];
        loop {
            let mut changed = false;
            for l in blocks.keys().rev() {
                let range = self.block_range(*l).unwrap_or(0..0);
                let mut cur = empty.clone();
                for t in Self::successors(&self.insns[range.end - 1]) {
                    if let Some(x) = inn.get(&t) {
                        cur.or(x);
                    }
                }
                for k in range.rev() {
                    out[k] = cur.clone();
                    let f = &fx[k];
                    let moved = f.mv.map(|(d, s, v)| (s, cur.get(d) & v));
                    for d in &f.defs {
                        cur.kill(*d);
                    }
                    for (r, c) in f.uses.iter().copied().chain(moved) {
                        cur.set(r, c);
                    }
                    let i = &self.insns[k];
                    if can_throw(i.op) {
                        for (_, at) in self.handlers(i.pc)? {
                            if let Some(x) = inn.get(&at) {
                                cur.or(x);
                            }
                        }
                    }
                }
                if let Some(x) = inn.get_mut(l) {
                    changed |= x.or(&cur);
                }
            }
            if !changed {
                return Ok((out, inn));
            }
        }
    }

    // ---- state and emission primitives ----

    fn set(&mut self, r: usize, v: Reg) -> R<()> {
        let wide = v.cats & (J | D) != 0;
        if r + wide as usize >= self.nregs - 1 + (r == self.nregs - 1) as usize {
            return self.err("register out of range");
        }
        if r > 0 && self.st[r - 1].cats & (J | D) != 0 {
            self.st[r - 1] = Reg::NONE;
        }
        if wide {
            self.st[r + 1] = Reg::NONE;
        }
        self.st[r] = v;
        if self.dry {
            self.fx.defs.push(r);
        }
        Ok(())
    }

    fn reg(&self, r: usize) -> R<&Reg> {
        match self.st.get(r) {
            Some(x) if r < self.nregs - 1 => Ok(x),
            _ => self.err("register out of range"),
        }
    }

    fn op(&mut self, b: u8, delta: i32) {
        if !self.dry {
            self.out.push(b);
            self.adj(delta);
        }
    }
    fn adj(&mut self, delta: i32) {
        if !self.dry {
            self.depth += delta;
            self.max_depth = self.max_depth.max(self.depth);
        }
    }
    fn u2(&mut self, v: u16) {
        if !self.dry {
            self.out.extend(v.to_be_bytes());
        }
    }
    fn op_class(&mut self, b: u8, name: &str, delta: i32) -> R<()> {
        if !self.dry {
            let c = self.cw.pool.class(name)?;
            self.op(b, delta);
            self.u2(c);
        }
        Ok(())
    }

    fn local(&mut self, r: usize, c: u8) -> R<u16> {
        if let Some(x) = self.locals.get(&(r, c)) {
            return Ok(*x);
        }
        let x = self.max_locals;
        self.max_locals = x
            .checked_add(slots(c) as u16)
            .ok_or(MethodError::Limit("locals"))?;
        self.locals.insert((r, c), x);
        Ok(x)
    }

    /// Emits xload/xstore. `base` is 21 (load) or 54 (store).
    fn var(&mut self, base: u8, r: usize, c: u8) -> R<()> {
        if self.dry {
            return Ok(());
        }
        let l = self.local(r, c)?;
        // Type order in the JVM is int, long, float, double, reference.
        let t = [0u8, 2, 1, 3, 4][ix(c)];
        let d = if base == 21 { slots(c) } else { -slots(c) };
        if l < 4 {
            let short = if base == 21 { 26 } else { 59 };
            self.op(short + t * 4 + l as u8, d);
        } else if l < 256 {
            self.op(base + t, d);
            self.out.push(l as u8);
        } else {
            self.op(0xc4, 0);
            self.op(base + t, d);
            self.u2(l);
        }
        Ok(())
    }

    fn load(&mut self, r: u32, c: u8) -> R<()> {
        let r = r as usize;
        let reg = self.reg(r)?.clone();
        if reg.cats & c == 0 {
            return self.err(format!("v{r} holds {:#x}, need {c:#x}", reg.cats));
        }
        if c == A {
            match reg.ty {
                Ty::Null => {
                    self.op(1, 1);
                    return Ok(());
                }
                Ty::Uninit(..) => return self.err(format!("v{r} is uninitialised")),
                Ty::UninitThis => {
                    if self.dry {
                        self.fx.uses.push((self.nregs - 1, A));
                    }
                    return self.var(21, self.nregs - 1, A);
                }
                Ty::Ref(_) => {}
            }
        }
        if self.dry {
            self.fx.uses.push((r, c));
        }
        self.var(21, r, c)
    }

    /// Loads a reference, inserting a cast if the verifier could not prove `want`.
    fn load_ref(&mut self, r: u32, want: &str) -> R<()> {
        self.load_ref_as(r, want, false)
    }

    /// `lenient`: an object whose class extends a JDK class is taken to be a `want`, as ART's
    /// verifier proved; casting it would break the JVM's check on protected fields, which
    /// needs the object typed as the accessing class.
    fn load_ref_as(&mut self, r: u32, want: &str, lenient: bool) -> R<()> {
        self.load(r, A)?;
        if let Ty::Ref(t) = &self.st[r as usize].ty {
            let t = t.clone();
            let arrays = want == "[Ljava/lang/Object;"
                && t.starts_with('[')
                && matches!(t.as_bytes()[1], b'L' | b'[');
            if want != OBJECT
                && *t != *want
                && !arrays
                && !self.m.h.is_interface(want)
                && !self.m.h.subclass(&t, want).unwrap_or(lenient)
            {
                self.op_class(0xc0, want, 0)?;
            }
        }
        Ok(())
    }

    fn load_desc(&mut self, r: u32, d: &str) -> R<()> {
        match cat(d) {
            A => self.load_ref(r, internal(d)),
            c => self.load(r, c),
        }
    }

    /// Pops the stack top into a register.
    fn store(&mut self, r: u32, v: Reg) -> R<()> {
        let c = v.cats;
        self.set(r as usize, v)?;
        if self.dry {
            return Ok(());
        }
        if self.live.get(r as usize) & c != 0 {
            self.var(54, r as usize, c)
        } else {
            let n = slots(c);
            self.op(if n == 2 { 88 } else { 87 }, -n);
            Ok(())
        }
    }

    fn push_const(&mut self, c: u8, v: i64) -> R<()> {
        if self.dry {
            return Ok(());
        }
        let wide = |s: &mut Self, i: u16| {
            s.op(0x14, 2);
            s.u2(i);
        };
        match c {
            I => self.push_int(v as i32)?,
            F => match v as u32 {
                0 => self.op(11, 1),
                b => {
                    let k = self.cw.pool.float(b)?;
                    self.ldc(k);
                }
            },
            J => match v {
                0 | 1 => self.op(9 + v as u8, 2),
                _ => {
                    let k = self.cw.pool.long(v)?;
                    wide(self, k);
                }
            },
            D => match v {
                0 => self.op(14, 2),
                _ => {
                    let k = self.cw.pool.double(v as u64)?;
                    wide(self, k);
                }
            },
            _ => self.op(1, 1),
        }
        Ok(())
    }
    fn push_int(&mut self, v: i32) -> R<()> {
        if self.dry {
            return Ok(());
        }
        match v {
            -1..=5 => self.op((3 + v) as u8, 1),
            -128..=127 => {
                self.op(16, 1);
                self.out.push(v as u8);
            }
            -32768..=32767 => {
                self.op(17, 1);
                self.u2(v as u16);
            }
            _ => {
                let k = self.cw.pool.int(v)?;
                self.ldc(k);
            }
        }
        Ok(())
    }
    fn ldc(&mut self, k: u16) {
        if k < 256 {
            self.op(0x12, 1);
            self.out.push(k as u8);
        } else {
            self.op(0x13, 1);
            self.u2(k);
        }
    }
    /// Stores a constant into every live category of `r`.
    fn const_to(&mut self, r: u32, v: i64, reg: Reg) -> R<()> {
        let cats = reg.cats;
        self.set(r as usize, reg)?;
        if !self.dry {
            for c in CATS {
                // Null references are rematerialised at each load, but merges need the local.
                if cats & c & self.live.get(r as usize) != 0 {
                    self.push_const(c, v)?;
                    self.var(54, r as usize, c)?;
                }
            }
        }
        Ok(())
    }

    fn branch(&mut self, op: u8, delta: i32, to: Label) {
        if self.dry {
            return;
        }
        if self.long && op != 0xa7 {
            // if_xx L  =>  if_not_xx +8; goto_w L
            let inv = match op {
                0xc6 => 0xc7,
                0xc7 => 0xc6,
                o => ((o - 1) ^ 1) + 1,
            };
            self.op(inv, delta);
            self.u2(8);
            self.jump_at(0xc8, true, to);
        } else {
            self.adj(delta);
            self.jump_at(if self.long { 0xc8 } else { op }, self.long, to);
        }
    }
    fn jump_at(&mut self, op: u8, wide: bool, to: Label) {
        let o = self.out.len();
        self.out.push(op);
        self.fixups.push(Fixup {
            op: o,
            at: o + 1,
            wide,
            to,
        });
        self.out.extend(&[0u8; 4][..if wide { 4 } else { 2 }]);
    }

    fn member(&mut self, op: u8, tag: u8, cls: &str, name: &str, desc: &str, delta: i32) -> R<()> {
        if !self.dry {
            let k = self.cw.pool.member(tag, cls, name, desc)?;
            self.op(op, delta);
            self.u2(k);
        }
        Ok(())
    }

    /// Translates (or dry-runs) one instruction against `self.st`.
    fn step(&mut self, k: usize, i: &Insn) -> R<()> {
        self.pc = i.pc;
        self.fx = Effects::default();
        let (a, b, c) = (i.a, i.b, i.c);
        let dex = self.m.dex;
        match i.op {
            0x00 => {}
            op if is_move(op) => {
                let v = self.reg(b as usize)?.clone();
                let want = match op {
                    1..=3 => I | F,
                    4..=6 => J | D,
                    _ => A,
                };
                let v = Reg {
                    cats: v.cats & want,
                    ty: if want == A { v.ty } else { Ty::Null },
                };
                if v.cats == 0 {
                    return self.err(format!("move from undefined v{b}"));
                }
                let uninit = matches!(v.ty, Ty::Uninit(..) | Ty::UninitThis);
                if self.dry && !uninit {
                    self.fx.mv = Some((a as usize, b as usize, v.cats));
                }
                if !self.dry && !uninit {
                    for c in CATS {
                        if v.cats & c & self.live.get(a as usize) != 0 {
                            if v.ty == Ty::Null && c == A {
                                self.op(1, 1);
                            } else {
                                self.var(21, b as usize, c)?;
                            }
                            self.var(54, a as usize, c)?;
                        }
                    }
                }
                self.set(a as usize, v)?;
            }
            0x0a..=0x0c => {
                let d = match k.checked_sub(1) {
                    Some(p) if self.insns[p].pc + self.insns[p].len == i.pc => {
                        self.result(&self.insns[p].clone())?
                    }
                    _ => return self.err("move-result without invoke"),
                };
                if d == "V" {
                    return self.err("move-result of void");
                }
                self.store(a, Reg::of(&d))?;
            }
            0x0d => {
                // Emitted by the handler pads; here it only defines the register.
                let t = self.exc.get(&i.pc).cloned().unwrap_or(THROWABLE.into());
                self.set(a as usize, Reg::obj(&t))?;
            }
            0x0e => self.op(0xb1, 0),
            0x0f..=0x11 => {
                let d = self.m.proto.ret.clone();
                self.load_desc(a, &d)?;
                let t = [0u8, 2, 1, 3, 4][ix(cat(&d).max(1))];
                self.op(0xac + t, -slots(cat(&d)));
            }
            op if is_const(op) => {
                let v = Reg::constant(i.lit, op >= 0x16);
                self.const_to(a, i.lit, v)?;
            }
            0x1a | 0x1b => {
                let s = dex.string(i.idx)?;
                self.push_string(s)?;
                if self.returned(k) {
                    // Tables of strings would otherwise exceed the method size limit.
                    self.op(0xb0, -1);
                    self.done = Some(k + 1);
                    return Ok(());
                }
                self.store(a, Reg::obj("java/lang/String"))?;
            }
            0x1c => {
                let d = dex.ty(i.idx)?.to_owned();
                self.push_class(&d)?;
                self.store(a, Reg::obj("java/lang/Class"))?;
            }
            0x1d | 0x1e => {
                self.load(a, A)?;
                self.op(0xc2 + (i.op - 0x1d), -1);
            }
            0x1f => {
                let t = internal(dex.ty(i.idx)?);
                self.load(a, A)?;
                self.op_class(0xc0, t, 0)?;
                self.store(a, Reg::obj(t))?;
            }
            0x20 => {
                self.load(b, A)?;
                self.op_class(0xc1, internal(dex.ty(i.idx)?), 0)?;
                self.store(a, Reg::prim(I))?;
            }
            0x21 => {
                let arr = !matches!(&self.reg(b as usize)?.ty, Ty::Ref(t) if !t.starts_with('['));
                self.load(b, A)?;
                if arr {
                    if self.st[b as usize].ty == Ty::Null {
                        self.op_class(0xc0, "[I", 0)?;
                    }
                    self.op(0xbe, 0);
                } else {
                    self.member(
                        0xb8,
                        10,
                        "java/lang/reflect/Array",
                        "getLength",
                        "(Ljava/lang/Object;)I",
                        0,
                    )?;
                }
                self.store(a, Reg::prim(I))?;
            }
            0x22 => {
                // The allocation is emitted at the <init> call.
                let t = internal(dex.ty(i.idx)?);
                let v = Reg {
                    cats: A,
                    ty: Ty::Uninit(i.pc, t.into()),
                };
                self.set(a as usize, v)?;
            }
            0x23 => {
                let d = dex.ty(i.idx)?.to_owned();
                self.load(b, I)?;
                self.new_array(&d)?;
                self.store(a, Reg::obj(&d))?;
            }
            0x24 | 0x25 => {
                let d = dex.ty(i.idx)?.to_owned();
                let e = d.get(1..).unwrap_or("I").to_owned();
                self.push_int(i.regs.len() as i32)?;
                self.new_array(&d)?;
                for (n, r) in i.regs.iter().enumerate() {
                    self.op(89, 1);
                    self.push_int(n as i32)?;
                    self.load(*r, cat(&e))?;
                    self.array_op(0x4f, &e, -2 - slots(cat(&e)));
                }
                if !self.next_is_result(k) {
                    self.op(87, -1);
                }
            }
            0x26 => self.fill(i)?,
            0x27 => {
                self.load_ref(a, THROWABLE)?;
                self.op(0xbf, -1);
            }
            0x28..=0x2a => self.branch(0xa7, 0, Label::Pc(i.target)),
            0x2b | 0x2c => self.switch(i)?,
            0x2d..=0x31 => {
                let (t, jop) =
                    [(F, 0x95), (F, 0x96), (D, 0x97), (D, 0x98), (J, 0x94)][(i.op - 0x2d) as usize];
                self.load(b, t)?;
                self.load(c, t)?;
                self.op(jop, 1 - 2 * slots(t));
                self.store(a, Reg::prim(I))?;
            }
            0x32..=0x37 => {
                let ints = self.reg(a as usize)?.cats & self.reg(b as usize)?.cats & I != 0;
                let t = if ints { I } else { A };
                self.load(a, t)?;
                self.load(b, t)?;
                let k = i.op - 0x32;
                if !ints && k > 1 {
                    return self.err("ordered comparison of references");
                }
                self.branch(if ints { 0x9f } else { 0xa5 } + k, -2, Label::Pc(i.target));
            }
            0x38..=0x3d => {
                let ints = self.reg(a as usize)?.cats & I != 0;
                let k = i.op - 0x38;
                if !ints && k > 1 {
                    return self.err("ordered comparison of references");
                }
                self.load(a, if ints { I } else { A })?;
                self.branch(if ints { 0x99 } else { 0xc6 } + k, -1, Label::Pc(i.target));
            }
            0x44..=0x51 => self.array(i)?,
            0x52..=0x6d => self.field(i)?,
            0x6e..=0x78 | 0xfa..=0xfd => self.invoke(k, i)?,
            0x7b..=0x8f => {
                let k = (i.op - 0x7b) as usize;
                const T: [(u8, u8, u8); 21] = [
                    (I, I, 0x74),
                    (I, I, 0),
                    (J, J, 0x75),
                    (J, J, 1),
                    (F, F, 0x76),
                    (D, D, 0x77),
                    (I, J, 0x85),
                    (I, F, 0x86),
                    (I, D, 0x87),
                    (J, I, 0x88),
                    (J, F, 0x89),
                    (J, D, 0x8a),
                    (F, I, 0x8b),
                    (F, J, 0x8c),
                    (F, D, 0x8d),
                    (D, I, 0x8e),
                    (D, J, 0x8f),
                    (D, F, 0x90),
                    (I, I, 0x91),
                    (I, I, 0x92),
                    (I, I, 0x93),
                ];
                let (from, to, o) = T[k];
                self.load(b, from)?;
                match o {
                    0 => {
                        self.op(2, 1);
                        self.op(0x82, -1);
                    }
                    1 => {
                        self.push_const(J, -1)?;
                        self.op(0x83, -2);
                    }
                    o => self.op(o, slots(to) - slots(from)),
                }
                self.store(a, Reg::prim(to))?;
            }
            0x90..=0xcf => {
                let two = i.op >= 0xb0;
                let k = i.op - if two { 0xb0 } else { 0x90 };
                let (x, y) = if two { (a, b) } else { (b, c) };
                let (t, n) = match k {
                    0..=10 => (I, k),
                    11..=21 => (J, k - 11),
                    22..=26 => (F, k - 22),
                    _ => (D, k - 27),
                };
                let shift = t == J && n >= 8;
                self.load(x, t)?;
                self.load(y, if shift { I } else { t })?;
                self.arith(t, n, if shift { 1 } else { slots(t) });
                self.store(a, Reg::prim(t))?;
            }
            0xd0..=0xe2 => {
                let n = if i.op < 0xd8 {
                    i.op - 0xd0
                } else {
                    i.op - 0xd8
                };
                if n == 1 {
                    self.push_int(i.lit as i32)?;
                    self.load(b, I)?;
                } else {
                    self.load(b, I)?;
                    self.push_int(i.lit as i32)?;
                }
                self.arith(I, n, 1);
                self.store(a, Reg::prim(I))?;
            }
            0xfe => {
                if !self.dry {
                    let m = method_handle(self.cw, dex, i.idx, self.m.h)?;
                    self.ldc(m);
                }
                self.store(a, Reg::obj("java/lang/invoke/MethodHandle"))?;
            }
            0xff => {
                if !self.dry {
                    let d = dex.proto(i.idx)?.descriptor();
                    let m = self.cw.pool.method_type(&d)?;
                    self.ldc(m);
                }
                self.store(a, Reg::obj("java/lang/invoke/MethodType"))?;
            }
            o => return self.err(format!("opcode {o:#x}")),
        }
        Ok(())
    }

    fn arith(&mut self, t: u8, n: u8, pop: i32) {
        let ti = [0u8, 2, 1, 3][ix(t)];
        let op = match n {
            0..=4 => 0x60 + n * 4 + ti,
            5..=7 => 0x7e + (n - 5) * 2 + ti,
            _ => 0x78 + (n - 8) * 2 + ti,
        };
        self.op(op, -pop);
    }

    fn push_string(&mut self, s: &str) -> R<()> {
        if self.dry {
            return Ok(());
        }
        if let Ok(k) = self.cw.pool.string(s) {
            self.ldc(k);
            return Ok(());
        }
        // Longer than a JVM constant: concatenate pieces.
        let chars: Vec<char> = s.chars().collect();
        for (n, part) in chars.chunks(10_000).enumerate() {
            let p: String = part.iter().collect();
            let k = self.cw.pool.string(&p)?;
            self.ldc(k);
            if n > 0 {
                let d = "(Ljava/lang/String;)Ljava/lang/String;";
                self.member(0xb6, 10, "java/lang/String", "concat", d, -1)?;
            }
        }
        Ok(())
    }

    fn push_class(&mut self, d: &str) -> R<()> {
        if self.dry {
            return Ok(());
        }
        if d.len() == 1 {
            let n = match d {
                "I" => "Integer",
                "Z" => "Boolean",
                "B" => "Byte",
                "C" => "Character",
                "S" => "Short",
                "J" => "Long",
                "F" => "Float",
                "D" => "Double",
                _ => "Void",
            };
            let c = format!("java/lang/{n}");
            return self.member(0xb2, 9, &c, "TYPE", "Ljava/lang/Class;", 1);
        }
        let k = self.cw.pool.class(internal(d))?;
        self.ldc(k);
        Ok(())
    }

    fn new_array(&mut self, d: &str) -> R<()> {
        let e = d.get(1..).unwrap_or("");
        match cat(e) {
            A => self.op_class(0xbd, internal(e), 0),
            _ => {
                let t = match e {
                    "Z" => 4,
                    "C" => 5,
                    "F" => 6,
                    "D" => 7,
                    "B" => 8,
                    "S" => 9,
                    "I" => 10,
                    "J" => 11,
                    _ => return self.err("array type"),
                };
                self.op(0xbc, 0);
                if !self.dry {
                    self.out.push(t);
                }
                Ok(())
            }
        }
    }

    /// Array load (0x2e) or store (0x4f) for an element descriptor.
    fn array_op(&mut self, base: u8, e: &str, delta: i32) {
        let k = match e.as_bytes()[0] {
            b'J' => 1,
            b'F' => 2,
            b'D' => 3,
            b'L' | b'[' => 4,
            b'B' | b'Z' => 5,
            b'C' => 6,
            b'S' => 7,
            _ => 0,
        };
        self.op(base + k, delta);
    }

    fn array(&mut self, i: &Insn) -> R<()> {
        let put = i.op >= 0x4b;
        let k = (i.op - if put { 0x4b } else { 0x44 }) as usize;
        let null = self.reg(i.b as usize)?.ty == Ty::Null;
        let known = match &self.reg(i.b as usize)?.ty {
            Ty::Ref(t) if t.starts_with('[') => Some(t[1..].to_owned()),
            _ => None,
        };
        // Element type by opcode; int/float and long/double need the array type.
        let dflt = ["I", "J", "Ljava/lang/Object;", "Z", "B", "C", "S"][k];
        let e = match &known {
            Some(e) => e.clone(),
            None if null || k >= 2 => dflt.into(),
            None => return self.err("array type lost at merge"),
        };
        let group = |d: &str| match cat(d) {
            F => I,
            D => J,
            c => c,
        };
        if group(&e) != group(dflt) {
            return self.err(format!("array of {e} accessed as {dflt}"));
        }
        self.load(i.b, A)?;
        if known.is_none() {
            self.op_class(0xc0, &format!("[{e}"), 0)?;
        }
        self.load(i.c, I)?;
        let c = cat(&e);
        if put {
            if null && k < 2 {
                // Always throws; any value category will do.
                let have = self.reg(i.a as usize)?.cats;
                let use_c = CATS.iter().copied().find(|x| have & x != 0).unwrap_or(I);
                self.load(i.a, use_c)?;
                let alt = ["I", "F", "J", "D"][ix(use_c).min(3)];
                if alt != e {
                    self.op(if slots(use_c) == 2 { 88 } else { 87 }, -slots(use_c));
                    self.push_const(c, 0)?;
                }
            } else {
                self.load(i.a, c)?;
            }
            self.array_op(0x4f, &e, -2 - slots(c));
        } else {
            self.array_op(0x2e, &e, slots(c) - 2);
            if null {
                let n = slots(c);
                self.op(if n == 2 { 88 } else { 87 }, -n);
                let v = match k {
                    0 => Reg::prim(I | F),
                    1 => Reg::prim(J | D),
                    2 => Reg::prim(A),
                    _ => Reg::prim(I),
                };
                self.const_to(i.a, 0, v)?;
            } else {
                self.store(i.a, Reg::of(&e))?;
            }
        }
        Ok(())
    }

    fn field(&mut self, i: &Insn) -> R<()> {
        let f = self.m.dex.field(i.idx)?;
        let (cls, c) = (internal(&f.class), cat(&f.ty));
        let n = slots(c);
        match i.op {
            0x52..=0x58 => {
                self.load_ref_as(i.b, cls, true)?;
                self.member(0xb4, 9, cls, &f.name, &f.ty, n - 1)?;
                self.store(i.a, Reg::of(&f.ty))
            }
            0x59..=0x5f => {
                self.load_ref_as(i.b, cls, true)?;
                self.load_desc(i.a, &f.ty)?;
                self.member(0xb5, 9, cls, &f.name, &f.ty, -1 - n)
            }
            0x60..=0x66 => {
                self.member(0xb2, 9, cls, &f.name, &f.ty, n)?;
                self.store(i.a, Reg::of(&f.ty))
            }
            _ => {
                self.load_desc(i.a, &f.ty)?;
                self.member(0xb3, 9, cls, &f.name, &f.ty, -n)
            }
        }
    }

    /// Descriptor of the value left for a following move-result.
    fn result(&self, i: &Insn) -> R<String> {
        let d = self.m.dex;
        Ok(match i.op {
            0x24 | 0x25 => d.ty(i.idx)?.to_owned(),
            0xfa | 0xfb => d.proto(i.idx2)?.ret.clone(),
            0xfc | 0xfd => call_site(d, i.idx)?.2.ret.clone(),
            0x6e..=0x78 => d.method(i.idx)?.proto.ret.clone(),
            _ => return self.err("move-result without invoke"),
        })
    }
    /// True if the next instruction of the block returns the string that this one loads.
    fn returned(&self, k: usize) -> bool {
        let i = &self.insns[k];
        let ret = self.m.proto.ret.as_str();
        !self.dry
            && matches!(ret, "Ljava/lang/String;" | "Ljava/lang/Object;")
            && self.insns.get(k + 1).is_some_and(|n| {
                n.op == 0x11
                    && n.a == i.a
                    && n.pc == i.pc + i.len
                    && !self.leaders.contains(&n.pc)
                    && !self.exc.contains_key(&n.pc)
            })
    }
    fn next_is_result(&self, k: usize) -> bool {
        let i = &self.insns[k];
        self.insns
            .get(k + 1)
            .is_some_and(|n| n.pc == i.pc + i.len && (0x0a..=0x0c).contains(&n.op))
    }

    fn args(&mut self, regs: &[u32], params: &[String]) -> R<i32> {
        let (mut p, mut n) = (0, 0);
        for d in params {
            let Some(r) = regs.get(p) else {
                return self.err("too few invoke registers");
            };
            self.load_desc(*r, d)?;
            p += slots(cat(d)) as usize;
            n += slots(cat(d));
        }
        Ok(n)
    }

    fn invoke(&mut self, k: usize, i: &Insn) -> R<()> {
        let dex = self.m.dex;
        let ret = if matches!(i.op, 0xfc | 0xfd) {
            let (_, name, proto) = call_site(dex, i.idx)?;
            let (name, proto) = (name.to_owned(), proto.clone());
            let n = self.args(&i.regs, &proto.params)?;
            if !self.dry {
                let bsm = bootstrap(self.cw, dex, i.idx, self.m.h)?;
                let kx = self
                    .cw
                    .pool
                    .invoke_dynamic(bsm, &name, &proto.descriptor())?;
                self.op(0xba, slots(cat(&proto.ret)) - n);
                self.out.extend(kx.to_be_bytes());
                self.out.extend([0, 0]);
            }
            proto.ret
        } else {
            let m = dex.method(i.idx)?;
            let proto = match i.op {
                0xfa | 0xfb => dex.proto(i.idx2)?,
                _ => &m.proto,
            };
            let kind = match i.op {
                0xfa | 0xfb => 0,
                o => (o - if o >= 0x74 { 0x74 } else { 0x6e }) as usize,
            };
            let cls = internal(&m.class);
            if m.name == "<init>" {
                return self.init(i, cls, proto);
            }
            let is_if = kind == 4 || self.m.h.is_interface(cls);
            let mut n = 0;
            let mut regs = &i.regs[..];
            if kind != 3 {
                let Some((r, rest)) = i.regs.split_first() else {
                    return self.err("invoke without receiver");
                };
                // Protected JDK methods need a receiver of the current class, which is the only
                // class R8 could have called them on.
                let guarded = matches!(
                    m.name.as_str(),
                    "removeRange" | "setChanged" | "clearChanged" | "findClass" | "setException"
                ) && cls.starts_with("java/")
                    && self.m.h.jdk_base(self.m.class);
                let want = if kind == 1 || guarded {
                    self.m.class
                } else {
                    cls
                };
                self.load_ref(*r, want)?;
                regs = rest;
                n = 1;
            }
            n += self.args(regs, &proto.params)?;
            // invoke-virtual on an interface class can occur in optimised code.
            // Library loading goes to L4 instead of the JVM.
            if cls == "java/io/File"
                && matches!(
                    m.name.as_str(),
                    "renameTo"
                        | "setWritable"
                        | "setReadable"
                        | "setExecutable"
                        | "canWrite"
                        | "setReadOnly"
                )
            {
                // POSIX rename replaces the target, and permissions of one's own files can change.
                let d = proto.descriptor().replacen('(', "(Ljava/io/File;", 1);
                self.member(0xb8, 10, "dev/droine/rt/FileCompat", &m.name, &d, 1 - n)?;
                if !self.next_is_result(k) {
                    self.op(87, -1);
                }
                return Ok(());
            }
            let redirect = matches!(cls, "java/lang/System" | "java/lang/Runtime")
                && matches!(m.name.as_str(), "loadLibrary" | "load" | "mapLibraryName")
                && proto.params.len() == 1;
            if redirect {
                let bridge = "dev/droine/rt/NativeBridge";
                let d = if kind == 3 {
                    proto.descriptor()
                } else {
                    "(Ljava/lang/Runtime;Ljava/lang/String;)V".into()
                };
                if m.name == "mapLibraryName" {
                    self.member(0xb8, 10, bridge, &m.name, &d, 1 - n)?;
                    if !self.next_is_result(k) {
                        self.op(87, -1);
                    }
                    return Ok(());
                }
                return self.member(0xb8, 10, bridge, &m.name, &d, -n);
            }
            let op = match kind {
                3 => 0xb8,
                1 => 0xb7,
                2 if cls == self.m.class => 0xb7,
                _ if is_if => 0xb9,
                _ => 0xb6,
            };
            if kind == 1 && is_if && !self.dry {
                // The JVM wants the interface of a super call to be a direct one.
                let k = self.cw.pool.class(cls)?;
                if !self.cw.interfaces.contains(&k) {
                    self.cw.interfaces.push(k);
                }
            }
            let delta = slots(cat(&proto.ret)) - n;
            let tag = if is_if { 11 } else { 10 };
            self.member(op, tag, cls, &m.name, &proto.descriptor(), delta)?;
            if op == 0xb9 && !self.dry {
                self.out.extend([n as u8, 0]);
            }
            proto.ret.clone()
        };
        if !self.next_is_result(k) {
            match slots(cat(&ret)) {
                0 => {}
                2 => self.op(88, -2),
                _ => self.op(87, -1),
            }
        }
        Ok(())
    }

    fn init(&mut self, i: &Insn, cls: &str, proto: &Proto) -> R<()> {
        let Some((r, rest)) = i.regs.split_first() else {
            return self.err("<init> without receiver");
        };
        let old = self.reg(*r as usize)?.ty.clone();
        // Files of apps go through Droine's classes, which know Linux devices and system files
        // and where Android's shared storage (/sdcard) is on Windows.
        let (by, forms): (_, &[&str]) = match cls {
            "java/io/FileInputStream" => (
                Some("dev/droine/rt/AndroidFileInputStream"),
                &["(Ljava/lang/String;)V", "(Ljava/io/File;)V"],
            ),
            "java/io/RandomAccessFile" => (
                Some("dev/droine/rt/AndroidRandomAccessFile"),
                &[
                    "(Ljava/lang/String;Ljava/lang/String;)V",
                    "(Ljava/io/File;Ljava/lang/String;)V",
                ],
            ),
            "java/io/FileReader" => (
                Some("dev/droine/rt/AndroidFileReader"),
                &["(Ljava/lang/String;)V", "(Ljava/io/File;)V"],
            ),
            "java/io/FileOutputStream" => (
                Some("dev/droine/rt/AndroidFileOutputStream"),
                &[
                    "(Ljava/lang/String;)V",
                    "(Ljava/lang/String;Z)V",
                    "(Ljava/io/File;)V",
                    "(Ljava/io/File;Z)V",
                ],
            ),
            "java/io/File" => (
                Some("dev/droine/rt/AndroidFile"),
                &[
                    "(Ljava/lang/String;)V",
                    "(Ljava/lang/String;Ljava/lang/String;)V",
                    "(Ljava/io/File;Ljava/lang/String;)V",
                ],
            ),
            // An app may open its own APK (the installed-looking sourceDir) as a zip or jar; these
            // host-JVM classes would open the raw Android path, so map it like the File classes.
            "java/util/zip/ZipFile" => (
                Some("dev/droine/rt/AndroidZipFile"),
                &[
                    "(Ljava/lang/String;)V",
                    "(Ljava/io/File;)V",
                    "(Ljava/io/File;I)V",
                ],
            ),
            "java/util/jar/JarFile" => (
                Some("dev/droine/rt/AndroidJarFile"),
                &[
                    "(Ljava/lang/String;)V",
                    "(Ljava/lang/String;Z)V",
                    "(Ljava/io/File;)V",
                    "(Ljava/io/File;Z)V",
                ],
            ),
            _ => (None, &[]),
        };
        let swap = by.is_some()
            && forms.contains(&proto.descriptor().as_str())
            && matches!(&old, Ty::Uninit(_, t) if **t == *cls);
        let cls = match by {
            Some(b) if swap => b,
            _ => cls,
        };
        let new = match &old {
            Ty::UninitThis => {
                self.load(*r, A)?;
                self.m.class.to_owned()
            }
            Ty::Uninit(..) if swap => {
                self.op_class(0xbb, cls, 1)?;
                self.op(89, 1);
                cls.to_owned()
            }
            Ty::Uninit(_, t) if **t == *cls => {
                self.op_class(0xbb, cls, 1)?;
                self.op(89, 1);
                cls.to_owned()
            }
            Ty::Uninit(_, t) if self.m.h.is_subclass(t, cls) => {
                let t = t.to_string();
                self.op_class(0xbb, &t, 1)?;
                self.op(89, 1);
                t
            }
            Ty::Uninit(_, t) => {
                return self.err(format!("{cls}.<init> called on new {t}"));
            }
            _ => return self.err("<init> on an initialised object"),
        };
        let n = self.args(rest, &proto.params)?;
        let desc = proto.descriptor();
        // Class whose constructor the JVM requires here.
        let required = match &old {
            Ty::UninitThis if cls == self.m.class => cls,
            Ty::UninitThis => self.m.h.superclass(self.m.class).unwrap_or(cls),
            _ => new.as_str(),
        };
        if required == cls {
            self.member(0xb7, 10, cls, "<init>", &desc, -1 - n)?;
        } else if self.m.h.is_subclass(required, cls) {
            let s = Skip {
                class: required.to_owned(),
                target: cls.to_owned(),
                desc,
                depth: self.m.h.depth(cls),
            };
            self.op(1, 1);
            self.member(0xb7, 10, required, "<init>", &s.marked(), -2 - n)?;
            self.m.skips.borrow_mut().insert(s);
        } else {
            return self.err(format!("{cls}.<init> called for {required}"));
        }
        self.init_end = self.out.len();
        let this = old == Ty::UninitThis;
        for x in 0..self.nregs {
            if self.st[x].cats & A != 0 && self.st[x].ty == old {
                self.set(x, Reg::obj(&new))?;
                if !self.dry && x != self.nregs - 1 && self.live.get(x) & A != 0 {
                    if this {
                        self.var(21, self.nregs - 1, A)?;
                    } else {
                        self.op(89, 1);
                    }
                    self.var(54, x, A)?;
                }
            }
        }
        if this && self.dry {
            // Never killed: the mirror keeps its JVM local for the whole method.
            self.fx.defs.retain(|d| *d != self.nregs - 1);
        }
        if !this {
            self.op(87, -1);
        }
        Ok(())
    }

    fn fill(&mut self, i: &Insn) -> R<()> {
        let Some(Payload::Array(width, data)) = &i.payload else {
            return self.err("array payload");
        };
        let d = match &self.reg(i.a as usize)?.ty {
            Ty::Ref(t) if t.starts_with('[') => t.to_string(),
            Ty::Null => "[I".into(),
            _ => return self.err("fill-array-data on unknown array"),
        };
        if d.len() != 2 {
            return self.err("fill-array-data on reference array");
        }
        // Raw bytes travel as Latin-1 strings to the runtime helper. 0x00 and >= 0x80 take two
        // bytes in modified UTF-8, so 30000 chars always fit.
        for (n, ch) in data
            .chunks(30_000 / *width.max(&1) as usize * *width as usize)
            .enumerate()
        {
            let chunk_elems = 30_000 / *width.max(&1) as usize;
            self.load(i.a, A)?;
            if self.st[i.a as usize].ty == Ty::Null {
                self.op_class(0xc0, "[I", 0)?;
            }
            if !self.dry {
                let s: String = ch.iter().map(|b| *b as char).collect();
                let kx = self.cw.pool.string(&s)?;
                self.ldc(kx);
            }
            self.push_int((n * chunk_elems) as i32)?;
            self.push_int(*width as i32)?;
            let sig = "(Ljava/lang/Object;Ljava/lang/String;II)V";
            self.member(0xb8, 10, "dev/droine/rt/ArrayData", "fill", sig, -4)?;
        }
        Ok(())
    }

    fn switch(&mut self, i: &Insn) -> R<()> {
        self.load(i.a, I)?;
        if self.dry {
            return Ok(());
        }
        let Some(Payload::Switch(s)) = &i.payload else {
            return self.err("switch payload");
        };
        let mut s = s.clone();
        s.sort();
        self.adj(-1);
        let o = self.out.len();
        self.out.push(0xab);
        while !self.out.len().is_multiple_of(4) {
            self.out.push(0);
        }
        let word = |g: &mut Self, to| {
            let at = g.out.len();
            g.fixups.push(Fixup {
                op: o,
                at,
                wide: true,
                to,
            });
            g.out.extend([0; 4]);
        };
        word(self, Label::Pc(i.pc + i.len));
        self.out.extend((s.len() as u32).to_be_bytes());
        for (key, t) in s {
            self.out.extend(key.to_be_bytes());
            word(self, Label::Pc(t));
        }
        Ok(())
    }

    // ---- assembly ----

    /// Verification types of the locals for a frame.
    fn frame(&mut self, st: &State, live: &Live, stack: Option<&str>) -> R<Buf> {
        let mut v: BTreeMap<u16, (u8, Option<Rc<str>>, u16)> = BTreeMap::new();
        for (r, reg) in st.iter().enumerate() {
            let mirror = r == self.nregs - 1;
            let l = if mirror { A } else { live.get(r) };
            for c in CATS {
                if l & reg.cats & c == 0 {
                    continue;
                }
                let t = match (c, &reg.ty) {
                    (I, _) => (1, None, 1),
                    (F, _) => (2, None, 1),
                    (D, _) => (3, None, 2),
                    (J, _) => (4, None, 2),
                    (_, Ty::Null) => (5, None, 1),
                    (_, Ty::Ref(n)) => (7, Some(n.clone()), 1),
                    (_, Ty::UninitThis) if mirror => (6, None, 1),
                    _ => continue,
                };
                v.insert(self.local(r, c)?, t);
            }
        }
        let mut b = Buf::default();
        let (mut next, mut count, mut body) = (0u16, 0u16, Buf::default());
        for (slot, (tag, n, width)) in v {
            while next < slot {
                body.u1(0);
                next += 1;
                count += 1;
            }
            body.u1(tag);
            if let Some(n) = n {
                body.u2(self.cw.pool.class(&n)?);
            }
            next = slot + width;
            count += 1;
        }
        b.u2(count).raw(&body.0);
        match stack {
            Some(t) => {
                b.u2(1).u1(7).u2(self.cw.pool.class(t)?);
            }
            None => {
                b.u2(0);
            }
        }
        Ok(b)
    }

    fn emit(
        &mut self,
        blocks: &BTreeMap<u32, State>,
        live_out: &[Live],
        live_in: &HashMap<u32, Live>,
    ) -> R<Vec<u8>> {
        let mut targets: BTreeSet<u32> = BTreeSet::new();
        for i in &self.insns {
            if matches!(i.op, 0x2b | 0x2c) {
                targets.extend(Self::successors(i));
            } else if matches!(i.op, 0x28..=0x2a | 0x32..=0x3d) {
                targets.insert(i.target);
                if self.long {
                    // Inverted branches jump over a goto_w to the next instruction.
                    targets.extend(Self::successors(i));
                }
            }
        }
        for at in self.exc.keys() {
            match self.index.get(at).map(|k| &self.insns[*k]) {
                Some(i) if i.op == 0x0d => targets.insert(i.pc + i.len),
                _ => targets.insert(*at),
            };
        }
        let mut labels: HashMap<Label, usize> = HashMap::new();
        let mut frames: BTreeMap<usize, Buf> = BTreeMap::new();
        let mut table: Vec<(usize, usize, u32)> = vec![]; // start, end, pc
        let mut pads: BTreeSet<(u32, u32)> = BTreeSet::new();
        let mut lines: Vec<(usize, u32)> = vec![];
        let line_at: HashMap<u32, u32> = self.m.code.lines.iter().copied().collect();
        if targets.contains(&0) {
            self.op(0, 0); // keep the implicit entry frame separate from the loop head
        }
        let leaders: Vec<u32> = blocks.keys().copied().collect();
        for (n, l) in leaders.iter().enumerate() {
            self.st = blocks[l].clone();
            let range = self.block_range(*l).unwrap_or(0..0);
            if self.insns[range.start].op == 0x0d {
                continue; // emitted by pads
            }
            labels.insert(Label::Pc(*l), self.out.len());
            if targets.contains(l) {
                let st = self.st.clone();
                let f = self.frame(&st, &live_in[l], None)?;
                frames.insert(self.out.len(), f);
            }
            self.depth = 0;
            let mut last = None;
            for k in range {
                let i = self.insns[k].clone();
                if self.done == Some(k) {
                    last = Some(i);
                    continue;
                }
                if let Some(line) = line_at.get(&i.pc) {
                    lines.push((self.out.len(), *line));
                }
                self.live = live_out[k].clone();
                let start = self.out.len();
                self.init_end = 0;
                self.step(k, &i)?;
                let end = match self.init_end {
                    0 => self.out.len(),
                    e => e,
                };
                if can_throw(i.op) && end > start && !self.handlers(i.pc)?.is_empty() {
                    table.push((start, end, i.pc));
                }
                last = Some(i);
            }
            // Blocks are emitted in pc order, so fall-through only needs help if the next
            // emitted block is not the successor.
            if let Some(i) = last {
                let next = i.pc + i.len;
                if !ends(i.op) && !matches!(i.op, 0x2b | 0x2c) && leaders.get(n + 1) != Some(&next)
                {
                    self.branch(0xa7, 0, Label::Pc(next));
                }
            }
        }
        // Coalesce ranges with the same handlers, then emit one pad per (handler, type).
        let mut entries: Vec<(usize, usize, u32, u32)> = vec![];
        let mut runs: Vec<Run> = vec![];
        for (s, e, pc) in table {
            let h = self.handlers(pc)?;
            match runs.last_mut() {
                Some(r) if r.1 == s && r.2 == h => r.1 = e,
                _ => runs.push((s, e, h)),
            }
        }
        for (s, e, hs) in runs {
            for (t, at) in hs {
                pads.insert((at, t));
                entries.push((s, e, at, t));
            }
        }
        for (at, t) in pads {
            let Some(st) = blocks.get(&at).cloned() else {
                return Err(MethodError::Dex("handler not reachable".into()));
            };
            labels.insert(Label::Pad(at, t), self.out.len());
            let name = match t {
                u32::MAX => THROWABLE.to_owned(),
                t => internal(self.m.dex.ty(t)?).to_owned(),
            };
            let f = self.frame(&st, &live_in[&at], Some(&name))?;
            frames.insert(self.out.len(), f);
            self.depth = 1;
            self.max_depth = self.max_depth.max(1);
            let k = self.index[&at];
            let i = self.insns[k].clone();
            let mut to = at;
            if i.op == 0x0d {
                to = at + i.len;
                if live_out[k].get(i.a as usize) & A != 0 {
                    self.var(54, i.a as usize, A)?;
                } else {
                    self.op(87, -1);
                }
            } else {
                self.op(87, -1);
            }
            self.branch(0xa7, 0, Label::Pc(to));
        }
        if self.out.len() > 65_535 {
            return Err(MethodError::Limit("64 KiB code size"));
        }
        for f in std::mem::take(&mut self.fixups) {
            let t = *labels
                .get(&f.to)
                .ok_or(MethodError::Dex("unresolved label".into()))?;
            let d = t as i32 - f.op as i32;
            if f.wide {
                self.out[f.at..f.at + 4].copy_from_slice(&d.to_be_bytes());
            } else {
                let d = i16::try_from(d).map_err(|_| MethodError::Limit("branch"))?;
                self.out[f.at..f.at + 2].copy_from_slice(&d.to_be_bytes());
            }
        }
        let mut b = Buf::default();
        b.u2(self.max_depth as u16 + 2).u2(self.max_locals);
        b.u4(self.out.len() as u32).raw(&self.out);
        b.u2(entries.len() as u16);
        for (s, e, at, t) in entries {
            let ty = match t {
                u32::MAX => 0,
                t => self.cw.pool.class(internal(self.m.dex.ty(t)?))?,
            };
            b.u2(s as u16).u2(e as u16);
            b.u2(labels[&Label::Pad(at, t)] as u16).u2(ty);
        }
        let mut attrs = Attrs::default();
        if !lines.is_empty() {
            let mut l = Buf::default();
            l.u2(lines.len() as u16);
            for (pc, n) in &lines {
                l.u2(*pc as u16).u2(*n as u16);
            }
            attrs.add(&mut self.cw.pool, "LineNumberTable", &l.0)?;
        }
        if !frames.is_empty() {
            let mut s = Buf::default();
            s.u2(frames.len() as u16);
            let mut prev: Option<usize> = None;
            for (at, f) in &frames {
                let d = prev.map_or(*at, |p| at - p - 1);
                s.u1(255).u2(d as u16).raw(&f.0);
                prev = Some(*at);
            }
            attrs.add(&mut self.cw.pool, "StackMapTable", &s.0)?;
        }
        attrs.write(&mut b);
        Ok(b.0)
    }
}

fn call_site(d: &Dex, i: u32) -> R<(u32, &str, &Proto)> {
    match d.call_sites.get(i as usize).map(Vec::as_slice) {
        Some([Enc::MethodHandle(h), Enc::String(n), Enc::MethodType(p), ..]) => {
            Ok((*h, d.string(*n)?, d.proto(*p)?))
        }
        _ => Err(MethodError::Dex(format!("bad call site {i}"))),
    }
}

/// Interns a method handle constant.
fn method_handle(cw: &mut ClassWriter, d: &Dex, i: u32, h: &Hierarchy) -> R<u16> {
    let m = *d
        .handles
        .get(i as usize)
        .ok_or(MethodError::Dex("method handle index".into()))?;
    // DEX kind -> JVM reference kind.
    let kind = match m.kind {
        0 => 4,
        1 => 2,
        2 => 3,
        3 => 1,
        4 => 6,
        5 => 5,
        6 => 8,
        7 => 7,
        8 => 9,
        k => return Err(MethodError::Dex(format!("method handle kind {k}"))),
    };
    let member = if kind <= 4 {
        let f = d.field(m.index)?;
        cw.pool.member(9, internal(&f.class), &f.name, &f.ty)?
    } else {
        let r = d.method(m.index)?;
        let c = internal(&r.class);
        let tag = if kind == 9 || h.is_interface(c) {
            11
        } else {
            10
        };
        cw.pool.member(tag, c, &r.name, &r.proto.descriptor())?
    };
    Ok(cw.pool.method_handle(kind, member)?)
}

/// Builds the bootstrap entry for a call site.
fn bootstrap(cw: &mut ClassWriter, d: &Dex, i: u32, h: &Hierarchy) -> R<u16> {
    let (mh, ..) = call_site(d, i)?;
    let extra = d.call_sites[i as usize][3..].to_vec();
    let mut b = Buf::default();
    b.u2(method_handle(cw, d, mh, h)?).u2(extra.len() as u16);
    for e in extra {
        let k = match e {
            Enc::Int(v) => cw.pool.int(v)?,
            Enc::Byte(v) => cw.pool.int(v as i32)?,
            Enc::Short(v) => cw.pool.int(v as i32)?,
            Enc::Char(v) => cw.pool.int(v as i32)?,
            Enc::Bool(v) => cw.pool.int(v as i32)?,
            Enc::Long(v) => cw.pool.long(v)?,
            Enc::Float(v) => cw.pool.float(v.to_bits())?,
            Enc::Double(v) => cw.pool.double(v.to_bits())?,
            Enc::String(s) => cw.pool.string(d.string(s)?)?,
            Enc::Type(t) => cw.pool.class(internal(d.ty(t)?))?,
            Enc::MethodHandle(m) => method_handle(cw, d, m, h)?,
            Enc::MethodType(p) => cw.pool.method_type(&d.proto(p)?.descriptor())?,
            _ => return Err(MethodError::Dex("bootstrap argument".into())),
        };
        b.u2(k);
    }
    Ok(cw.bootstrap(b.0))
}

/// Descriptor of an internal name.
pub(crate) fn to_descriptor(n: &str) -> String {
    if n.starts_with('[') {
        n.into()
    } else {
        format!("L{n};")
    }
}

#[cfg(test)]
mod skip_tests {
    use super::Skip;

    #[test]
    fn targets_have_distinct_constructors() {
        let s = |depth| Skip {
            class: "A".into(),
            target: "B".into(),
            desc: "(I)V".into(),
            depth,
        };
        assert_eq!(s(0).marked(), "(ILdev/droine/rt/Skip;)V");
        assert_eq!(s(2).marked(), "(I[[Ldev/droine/rt/Skip;)V");
    }
}

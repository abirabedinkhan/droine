//! OpenSL ES: PCM buffer queues to the speakers and from the microphone.
//!
//! An object is a block of cells in guest memory, one per interface: a pointer to the interface's
//! function table, then the object's number. An interface handle is the address of its cell.

use crate::cpu::{Cpu, Trap};
use crate::libc::{self, Entry};
use crate::rt::{self, bytes, read, write};
use droine_audio::{Input, Output};
use std::collections::{HashMap, VecDeque};
use std::sync::atomic::{AtomicU64, Ordering::SeqCst};
use std::sync::{Arc, Condvar, Mutex, MutexGuard, OnceLock};

type R = Result<(), Trap>;
const OK: u32 = 0;
const PRECONDITION: u32 = 1;
const PARAMETER: u32 = 2;
const BUFFER: u32 = 7;
const CONTENT: u32 = 9;
const PERMISSION: u32 = 11;
const UNSUPPORTED: u32 = 12;

/// Function tables by interface; `?` entries are unsupported.
const OBJECT: usize = 0;
const ENGINE: usize = 1;
const PLAY: usize = 2;
const RECORD: usize = 3;
const QUEUE: usize = 4;
const VOLUME: usize = 5;
const CONFIG: usize = 6;
const TABLES: [&[&str]; 7] = [
    &[
        "Realize",
        "ok",
        "GetState",
        "GetInterface",
        "ok",
        "ok",
        "Destroy",
        "ok",
        "?",
        "ok",
    ],
    &[
        "?",
        "?",
        "CreateAudioPlayer",
        "CreateAudioRecorder",
        "?",
        "?",
        "?",
        "CreateOutputMix",
        "?",
        "?",
        "?",
        "?",
        "?",
        "?",
        "?",
    ],
    &[
        "SetState",
        "GetState2",
        "GetDuration",
        "GetPosition",
        "ok",
        "ok",
        "zero",
        "ok",
        "ok",
        "?",
        "ok",
        "?",
    ],
    &[
        "SetState",
        "GetState2",
        "ok",
        "GetPosition",
        "ok",
        "ok",
        "zero",
        "ok",
        "ok",
        "?",
        "ok",
        "?",
    ],
    &["Enqueue", "Clear", "QueueState", "RegisterCallback"],
    &[
        "SetLevel", "GetLevel", "MaxLevel", "SetMute", "GetMute", "ok", "zero", "ok", "zero",
    ],
    &["ok", "?", "?", "?"],
];
/// Interface ids as exported variables.
pub const IDS: &[(&str, usize)] = &[
    ("SL_IID_OBJECT", OBJECT),
    ("SL_IID_ENGINE", ENGINE),
    ("SL_IID_PLAY", PLAY),
    ("SL_IID_RECORD", RECORD),
    ("SL_IID_BUFFERQUEUE", QUEUE),
    ("SL_IID_ANDROIDSIMPLEBUFFERQUEUE", QUEUE),
    ("SL_IID_VOLUME", VOLUME),
    ("SL_IID_ANDROIDCONFIGURATION", CONFIG),
    ("SL_IID_PLAYBACKRATE", 90),
    ("SL_IID_EFFECTSEND", 91),
    ("SL_IID_PREFETCHSTATUS", 92),
    ("SL_IID_SEEK", 93),
    ("SL_IID_MUTESOLO", 94),
    ("SL_IID_ENGINECAPABILITIES", 95),
    ("SL_IID_ANDROIDEFFECT", 96),
    ("SL_IID_ANDROIDACOUSTICECHOCANCELLATION", 97),
    ("SL_IID_ANDROIDNOISESUPPRESSION", 98),
    ("SL_IID_ANDROIDAUTOMATICGAINCONTROL", 99),
    ("SL_IID_ENVIRONMENTALREVERB", 100),
    ("SL_IID_PRESETREVERB", 101),
    ("SL_IID_OUTPUTMIX", 102),
    ("SL_IID_METADATAEXTRACTION", 103),
    ("SL_IID_EQUALIZER", 104),
    ("SL_IID_BASSBOOST", 105),
    ("SL_IID_VIRTUALIZER", 106),
];
/// Content of the variable for interface `i`: a pointer to its id.
pub fn id_block(i: usize) -> u64 {
    let p = rt::malloc(16, 16, true);
    write(p, &(i as u64 | 0xd201_ee00_0000).to_le_bytes());
    p
}
fn interface(id: u64) -> usize {
    if id == 0 {
        return usize::MAX;
    }
    (read::<u64>(id) ^ 0xd201_ee00_0000) as usize
}
fn vtable(i: usize) -> u64 {
    static T: OnceLock<Vec<u64>> = OnceLock::new();
    T.get_or_init(|| {
        TABLES
            .iter()
            .map(|t| {
                let p = rt::malloc(t.len() * 8, 16, true);
                for (k, n) in t.iter().enumerate() {
                    let f = match *n {
                        "?" => "__sl_unsupported".to_string(),
                        n => format!("__sl_{n}"),
                    };
                    let f = libc::symbol(&f).unwrap_or(0);
                    write(p + k as u64 * 8, &f.to_le_bytes());
                }
                p
            })
            .collect()
    })[i]
}

#[derive(Clone, Copy)]
struct Format {
    rate: u32,
    channels: u16,
    bits: u16,
    float: bool,
}
impl Format {
    /// Reads an SLDataFormat_PCM.
    fn read(p: u64) -> Option<Format> {
        let u = |i: u64| read::<u32>(p + i * 4);
        if p == 0 || !matches!(u(0), 2 | 4) {
            return None;
        }
        let f = Format {
            rate: u(2) / 1000,
            channels: u(1) as u16,
            bits: u(4).max(u(3)) as u16,
            float: u(0) == 4 && u(7) == 3,
        };
        (matches!(f.channels, 1 | 2) && matches!(f.bits, 8 | 16 | 32) && f.rate >= 4000)
            .then_some(f)
    }
    fn frame(&self) -> usize {
        self.channels as usize * self.bits as usize / 8
    }
    fn decode(&self, b: &[u8]) -> Vec<i16> {
        match (self.bits, self.float) {
            (8, _) => b.iter().map(|x| (*x as i16 - 128) << 8).collect(),
            (32, true) => b
                .chunks_exact(4)
                .map(|x| {
                    (f32::from_le_bytes([x[0], x[1], x[2], x[3]]).clamp(-1.0, 1.0) * 32767.0) as i16
                })
                .collect(),
            (32, _) => b
                .chunks_exact(4)
                .map(|x| i16::from_le_bytes([x[2], x[3]]))
                .collect(),
            _ => b
                .chunks_exact(2)
                .map(|x| i16::from_le_bytes([x[0], x[1]]))
                .collect(),
        }
    }
    fn encode(&self, s: &[i16]) -> Vec<u8> {
        match (self.bits, self.float) {
            (8, _) => s.iter().map(|x| ((x >> 8) + 128) as u8).collect(),
            (32, true) => s
                .iter()
                .flat_map(|x| (*x as f32 / 32768.0).to_le_bytes())
                .collect(),
            (32, _) => s
                .iter()
                .flat_map(|x| ((*x as i32) << 16).to_le_bytes())
                .collect(),
            _ => s.iter().flat_map(|x| x.to_le_bytes()).collect(),
        }
    }
}

#[derive(Clone, Copy, PartialEq)]
enum Kind {
    Engine,
    Mix,
    Player,
    Recorder,
}
#[derive(Default)]
struct State {
    /// 1 stopped, 2 paused, 3 running.
    play: u32,
    queue: VecDeque<(u64, u32)>,
    /// Buffers finished since the queue was cleared.
    index: u32,
    callback: (u64, u64),
    level: i16,
    mute: bool,
    gone: bool,
    realized: bool,
    out: Option<Arc<Output>>,
    input: Option<Arc<Input>>,
    thread: Option<std::thread::JoinHandle<()>>,
}
struct Object {
    cells: u64,
    kind: Kind,
    format: Option<Format>,
    capacity: usize,
    s: Mutex<State>,
    c: Condvar,
}
impl Object {
    fn st(&self) -> MutexGuard<'_, State> {
        self.s.lock().unwrap_or_else(|e| e.into_inner())
    }
    fn has(&self, i: usize) -> bool {
        match self.kind {
            Kind::Engine => matches!(i, OBJECT | ENGINE),
            Kind::Mix => i == OBJECT,
            Kind::Player => matches!(i, OBJECT | PLAY | QUEUE | VOLUME | CONFIG),
            Kind::Recorder => matches!(i, OBJECT | RECORD | QUEUE | CONFIG),
        }
    }
}

fn objects() -> MutexGuard<'static, HashMap<u64, Arc<Object>>> {
    static O: OnceLock<Mutex<HashMap<u64, Arc<Object>>>> = OnceLock::new();
    O.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
fn create(out: u64, kind: Kind, format: Option<Format>, capacity: usize) -> u32 {
    static NEXT: AtomicU64 = AtomicU64::new(1);
    let id = NEXT.fetch_add(1, SeqCst);
    let cells = rt::malloc(TABLES.len() * 16, 16, true);
    for i in 0..TABLES.len() {
        write(cells + i as u64 * 16, &vtable(i).to_le_bytes());
        write(cells + i as u64 * 16 + 8, &id.to_le_bytes());
    }
    let o = Object {
        cells,
        kind,
        format,
        capacity: capacity.clamp(1, 255),
        s: Mutex::new(State {
            play: 1,
            ..State::default()
        }),
        c: Condvar::new(),
    };
    objects().insert(id, Arc::new(o));
    write(out, &cells.to_le_bytes());
    OK
}
/// The object behind an interface handle.
fn object(c: &Cpu) -> Option<Arc<Object>> {
    if c.x[0] == 0 {
        return None;
    }
    let id = read::<u64>(c.x[0] + 8);
    objects().get(&id).cloned()
}
fn with(c: &mut Cpu, f: impl FnOnce(&mut Cpu, &Arc<Object>) -> u32) -> R {
    c.x[0] = match object(c) {
        Some(o) => f(c, &o),
        None => PARAMETER,
    } as u64;
    Ok(())
}
fn put(p: u64, v: u32) -> u32 {
    if p == 0 {
        return PARAMETER;
    }
    write(p, &v.to_le_bytes());
    OK
}

fn realize(o: &Arc<Object>) -> u32 {
    let mut s = o.st();
    if s.realized {
        return PRECONDITION;
    }
    s.realized = true;
    if !matches!(o.kind, Kind::Player | Kind::Recorder) {
        return OK;
    }
    let Some(f) = o.format else { return CONTENT };
    if o.kind == Kind::Recorder && !crate::jni::microphone_allowed() {
        crate::jni::rt_log("recording without the microphone permission was refused");
        return PERMISSION;
    }
    if o.kind == Kind::Player {
        s.out = Some(Output::open(f.rate, f.channels, f.rate / 16));
    }
    let me = o.clone();
    s.thread = std::thread::Builder::new()
        .stack_size(2 << 20)
        .spawn(move || {
            match me.kind {
                Kind::Player => player(&me, f),
                _ => recorder(&me, f),
            }
            rt::thread_exit(&libc::destructor);
            crate::jni::detach();
        })
        .ok();
    OK
}
/// Waits for a buffer while running; `None` at the end.
fn next(o: &Object) -> Option<(u64, u32)> {
    let mut s = o.st();
    loop {
        if s.gone {
            return None;
        }
        if s.play == 3 {
            if let Some(b) = s.queue.front() {
                return Some(*b);
            }
        }
        s = o.c.wait(s).unwrap_or_else(|e| e.into_inner());
    }
}
/// Removes the finished buffer and tells the app.
fn finished(o: &Object, b: (u64, u32)) {
    let cb = {
        let mut s = o.st();
        // The queue may have been cleared meanwhile.
        if s.gone || s.queue.front() != Some(&b) {
            return;
        }
        s.queue.pop_front();
        s.index += 1;
        s.callback
    };
    if cb.0 != 0 {
        let itf = o.cells + QUEUE as u64 * 16;
        if let Err(e) = rt::cpu().call(cb.0, &[itf, cb.1]) {
            crate::jni::rt_log(&format!("audio callback: {}", crate::bridge::describe(&e)));
            o.st().gone = true;
        }
    }
}
fn player(o: &Object, f: Format) {
    let Some(out) = o.st().out.clone() else {
        return;
    };
    while let Some(b) = next(o) {
        let data = f.decode(&bytes(b.0, b.1 as usize));
        let mut at = 0;
        while at < data.len() {
            at += out.write(&data[at..], true);
            let s = o.st();
            if s.gone || s.play == 1 || s.queue.front() != Some(&b) {
                break;
            }
            // Paused in the middle of a buffer.
            if at < data.len() && s.play == 2 {
                drop(o.c.wait(s));
            }
        }
        finished(o, b);
    }
    out.close();
}
fn recorder(o: &Object, f: Format) {
    while let Some(b) = next(o) {
        let input = {
            let mut s = o.st();
            if s.input.is_none() {
                s.input = Input::open(f.rate, f.channels);
            }
            s.input.clone()
        };
        let n = b.1 as usize / f.frame() * f.channels as usize;
        let mut data = vec![0; n];
        match input {
            Some(i) => {
                i.read(&mut data, true);
            }
            // Without a microphone there is silence, at the same pace.
            None => std::thread::sleep(std::time::Duration::from_secs_f64(
                (n as f64 / f.channels as f64 / f.rate as f64).min(1.0),
            )),
        }
        let s = o.st();
        if s.play != 3 || s.gone {
            continue;
        }
        write(b.0, &f.encode(&data));
        drop(s);
        finished(o, b);
    }
    if let Some(i) = o.st().input.take() {
        i.close();
    }
}

fn set_state(o: &Object, n: u32) -> u32 {
    if !(1..=3).contains(&n) {
        return PARAMETER;
    }
    let (out, input) = {
        let mut s = o.st();
        s.play = n;
        let input = if n == 3 { None } else { s.input.take() };
        (s.out.clone(), input)
    };
    if let Some(p) = out {
        match n {
            1 => {
                p.pause();
                p.flush();
            }
            2 => p.pause(),
            _ => p.play(),
        }
    }
    // The microphone is only open while recording.
    if let Some(i) = input {
        i.close();
    }
    o.c.notify_all();
    OK
}
fn apply_volume(s: &State) {
    let v = if s.mute {
        0.0
    } else {
        10f32.powf(s.level.min(0) as f32 / 2000.0)
    };
    if let Some(o) = &s.out {
        o.volume(v, v);
    }
}
fn destroy(o: &Object) {
    let (t, out, input) = {
        let mut s = o.st();
        s.gone = true;
        (s.thread.take(), s.out.clone(), s.input.take())
    };
    if let Some(p) = out {
        p.close();
    }
    if let Some(i) = input {
        i.close();
    }
    o.c.notify_all();
    if let Some(t) = t {
        // A callback may destroy its own player.
        if t.thread().id() != std::thread::current().id() {
            let _ = t.join();
        }
    }
    if matches!(o.kind, Kind::Player | Kind::Recorder) {
        let id = read::<u64>(o.cells + 8);
        objects().remove(&id);
    }
    // The cells stay: a late call must find nothing rather than freed memory.
    for i in 0..TABLES.len() as u64 {
        write(o.cells + i * 16 + 8, &0u64.to_le_bytes());
    }
}

/// Locator and format of a data source or sink.
fn source(p: u64) -> (u64, u64) {
    if p == 0 {
        return (0, 0);
    }
    (read(p), read(p + 8))
}
fn create_stream(c: &Cpu, kind: Kind) -> u32 {
    let (src, snk) = (source(c.x[2]), source(c.x[3]));
    let (loc, fmt) = if kind == Kind::Player { src } else { snk };
    if loc == 0 || c.x[1] == 0 {
        return PARAMETER;
    }
    // Buffer queues only; files and URLs are not decoded here.
    if !matches!(read::<u32>(loc), 6 | 0x8000_07bd) {
        return CONTENT;
    }
    let Some(f) = Format::read(fmt) else {
        return CONTENT;
    };
    create(c.x[1], kind, Some(f), read::<u32>(loc + 4) as usize)
}

#[rustfmt::skip]
/// Hooks of the library and its function tables.
pub const TABLE: &[Entry] = &[
    ("slCreateEngine", |c| { c.x[0] = create(c.x[0], Kind::Engine, None, 1) as u64; Ok(()) }),
    ("__sl_unsupported", |c| { c.x[0] = UNSUPPORTED as u64; Ok(()) }),
    ("__sl_ok", |c| { c.x[0] = 0; Ok(()) }),
    ("__sl_zero", |c| { c.x[0] = put(c.x[1], 0) as u64; Ok(()) }),
    ("__sl_Realize", |c| with(c, |_, o| realize(o))),
    ("__sl_GetState", |c| with(c, |c, o| put(c.x[1], if o.st().realized { 2 } else { 1 }))),
    ("__sl_GetInterface", |c| with(c, |c, o| {
        let i = interface(c.x[1]);
        if !o.has(i) { if c.x[2] != 0 { write(c.x[2], &0u64.to_le_bytes()); } return UNSUPPORTED; }
        write(c.x[2], &(o.cells + i as u64 * 16).to_le_bytes());
        OK
    })),
    ("__sl_Destroy", |c| { if let Some(o) = object(c) { destroy(&o); } Ok(()) }),
    ("__sl_CreateAudioPlayer", |c| { c.x[0] = create_stream(c, Kind::Player) as u64; Ok(()) }),
    ("__sl_CreateAudioRecorder", |c| { c.x[0] = create_stream(c, Kind::Recorder) as u64; Ok(()) }),
    ("__sl_CreateOutputMix", |c| { c.x[0] = create(c.x[1], Kind::Mix, None, 1) as u64; Ok(()) }),
    ("__sl_SetState", |c| with(c, |c, o| set_state(o, c.x[1] as u32))),
    ("__sl_GetState2", |c| with(c, |c, o| { let v = o.st().play; put(c.x[1], v) })),
    ("__sl_GetDuration", |c| with(c, |c, _| put(c.x[1], u32::MAX))),
    ("__sl_GetPosition", |c| with(c, |c, o| {
        let out = o.st().out.clone();
        let ms = match (out, o.format) { (Some(p), Some(f)) => p.position() * 1000 / f.rate as u64, _ => 0 };
        put(c.x[1], ms as u32)
    })),
    ("__sl_Enqueue", |c| with(c, |c, o| {
        let (p, n) = (c.x[1], c.x[2] as u32);
        if p == 0 || n == 0 { return PARAMETER; }
        let mut s = o.st();
        if s.queue.len() >= o.capacity { return BUFFER; }
        s.queue.push_back((p, n));
        drop(s);
        o.c.notify_all();
        OK
    })),
    ("__sl_Clear", |c| with(c, |_, o| {
        let out = { let mut s = o.st(); s.queue.clear(); s.index = 0; s.out.clone() };
        if let Some(p) = out { p.flush(); }
        OK
    })),
    ("__sl_QueueState", |c| with(c, |c, o| { let s = o.st(); put(c.x[1], s.queue.len() as u32) | put(c.x[1] + 4, s.index) })),
    ("__sl_RegisterCallback", |c| with(c, |c, o| {
        let mut s = o.st();
        // Only while stopped, as the specification says.
        if s.play != 1 { return PRECONDITION; }
        s.callback = (c.x[1], c.x[2]);
        OK
    })),
    ("__sl_SetLevel", |c| with(c, |c, o| { let mut s = o.st(); s.level = c.x[1] as i16; apply_volume(&s); OK })),
    ("__sl_GetLevel", |c| with(c, |c, o| { write(c.x[1], &o.st().level.to_le_bytes()); OK })),
    ("__sl_MaxLevel", |c| with(c, |c, _| { write(c.x[1], &0i16.to_le_bytes()); OK })),
    ("__sl_SetMute", |c| with(c, |c, o| { let mut s = o.st(); s.mute = c.x[1] as u32 != 0; apply_volume(&s); OK })),
    ("__sl_GetMute", |c| with(c, |c, o| { let v = o.st().mute as u32; put(c.x[1], v) })),
];

#[cfg(test)]
mod tests {
    use super::*;

    fn call(name: &str, args: &[u64]) -> u32 {
        let mut c = rt::cpu();
        c.x[..args.len()].copy_from_slice(args);
        let f = TABLE
            .iter()
            .find(|e| e.0 == format!("__sl_{name}"))
            .unwrap();
        (f.1)(&mut c).unwrap();
        c.x[0] as u32
    }
    fn itf(o: u64, i: usize) -> u64 {
        let out = rt::malloc(16, 16, true);
        assert_eq!(call("GetInterface", &[o, id_block(i), out]), 0);
        read(out)
    }

    #[test]
    fn plays_a_queue() {
        std::env::set_var("DROINE_HEADLESS", "1");
        let out = rt::malloc(64, 16, true);
        let mut c = rt::cpu();
        c.x[0] = out;
        (TABLE[0].1)(&mut c).unwrap();
        let engine = read::<u64>(out);
        assert_eq!(call("Realize", &[engine]), 0);
        let e = itf(engine, ENGINE);
        let put32 = |v: &[u32]| {
            let p = rt::malloc(v.len() * 4, 16, true);
            v.iter()
                .enumerate()
                .for_each(|(i, x)| write(p + i as u64 * 4, &x.to_le_bytes()));
            p
        };
        let loc = put32(&[0x8000_07bd, 2]);
        let fmt = put32(&[2, 1, 8_000_000, 16, 16, 4, 2]);
        let src = rt::malloc(16, 16, true);
        write(src, &loc.to_le_bytes());
        write(src + 8, &fmt.to_le_bytes());
        assert_eq!(call("CreateAudioPlayer", &[e, out, src, src]), 0);
        let p = read::<u64>(out);
        assert_eq!(call("Realize", &[p]), 0);
        let q = itf(p, QUEUE);
        let buf = rt::malloc(1600, 16, true);
        assert_eq!(call("Enqueue", &[q, buf, 1600]), 0);
        assert_eq!(call("Enqueue", &[q, buf, 1600]), 0);
        assert_eq!(call("Enqueue", &[q, buf, 1600]), BUFFER);
        assert_eq!(call("SetState", &[itf(p, PLAY), 3]), 0);
        let mut n = 2;
        for _ in 0..100 {
            call("QueueState", &[q, out]);
            n = read::<u32>(out);
            if n == 0 {
                break;
            }
            std::thread::sleep(std::time::Duration::from_millis(10));
        }
        assert_eq!((n, read::<u32>(out + 4)), (0, 2));
        assert_eq!(
            call("GetInterface", &[p, id_block(RECORD), out]),
            UNSUPPORTED
        );
        call("Destroy", &[p]);
        assert_eq!(call("Enqueue", &[q, buf, 1600]), PARAMETER);
    }
}

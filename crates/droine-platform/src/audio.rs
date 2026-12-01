//! JNI functions for sound.

use crate::lock;
use droine_audio::{decode, Input, Output};
use jni::objects::{JByteArray, JClass, JLongArray, JShortArray, JString};
use jni::sys::{jboolean, jbyteArray, jfloat, jint, jintArray, jlong, jshortArray};
use jni::JNIEnv;
use std::collections::HashMap;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};

type Table<T> = Mutex<HashMap<jlong, Arc<T>>>;
fn outs() -> &'static Table<Output> {
    static T: OnceLock<Table<Output>> = OnceLock::new();
    T.get_or_init(Default::default)
}
fn ins() -> &'static Table<Input> {
    static T: OnceLock<Table<Input>> = OnceLock::new();
    T.get_or_init(Default::default)
}
fn id() -> jlong {
    static N: AtomicI64 = AtomicI64::new(1);
    N.fetch_add(1, Ordering::SeqCst)
}
fn out(h: jlong) -> Option<Arc<Output>> {
    lock(outs()).get(&h).cloned()
}

pub(crate) extern "system" fn open(
    _: JNIEnv,
    _: JClass,
    rate: jint,
    channels: jint,
    frames: jint,
) -> jlong {
    let h = id();
    let o = Output::open(rate.max(0) as u32, channels as u16, frames.max(0) as u32);
    lock(outs()).insert(h, o);
    h
}
pub(crate) extern "system" fn write(
    env: JNIEnv,
    _: JClass,
    h: jlong,
    data: JShortArray,
    at: jint,
    n: jint,
    block: jboolean,
) -> jint {
    let mut v = vec![0; n.max(0) as usize];
    if env.get_short_array_region(&data, at, &mut v).is_err() {
        return 0;
    }
    out(h).map_or(0, |o| o.write(&v, block != 0) as jint)
}
/// 0 pause, 1 play, 2 flush, 3 close.
pub(crate) extern "system" fn control(_: JNIEnv, _: JClass, h: jlong, what: jint) {
    let Some(o) = out(h) else { return };
    match what {
        0 => o.pause(),
        1 => o.play(),
        2 => o.flush(),
        _ => {
            o.close();
            lock(outs()).remove(&h);
        }
    }
}
/// Frames played, or frames written.
pub(crate) extern "system" fn position(_: JNIEnv, _: JClass, h: jlong, all: jboolean) -> jlong {
    out(h).map_or(0, |o| match all {
        0 => o.position(),
        _ => o.written(),
    }) as jlong
}
pub(crate) extern "system" fn volume(_: JNIEnv, _: JClass, h: jlong, l: jfloat, r: jfloat) {
    if let Some(o) = out(h) {
        o.volume(l, r);
    }
}
/// 0 if there is no microphone.
pub(crate) extern "system" fn mic_open(_: JNIEnv, _: JClass, rate: jint, channels: jint) -> jlong {
    let Some(i) = Input::open(rate.max(0) as u32, channels as u16) else {
        return 0;
    };
    let h = id();
    lock(ins()).insert(h, i);
    h
}
pub(crate) extern "system" fn mic_read(
    env: JNIEnv,
    _: JClass,
    h: jlong,
    data: JShortArray,
    at: jint,
    n: jint,
    block: jboolean,
) -> jint {
    let i = lock(ins()).get(&h).cloned();
    let Some(i) = i else { return 0 };
    let mut v = vec![0; n.max(0) as usize];
    let k = i.read(&mut v, block != 0);
    match env.set_short_array_region(&data, at, &v[..k]) {
        Ok(()) => k as jint,
        Err(_) => 0,
    }
}
pub(crate) extern "system" fn mic_close(_: JNIEnv, _: JClass, h: jlong) {
    let i = lock(ins()).remove(&h);
    if let Some(i) = i {
        i.close();
    }
}
/// Three values of 15 bits, rate (two) and channels, then the samples; null if not decodable.
pub(crate) extern "system" fn decode_sound(
    env: JNIEnv,
    _: JClass,
    data: JByteArray,
) -> jshortArray {
    let make = || {
        let p = decode(&env.convert_byte_array(&data).ok()?)?;
        let mut v = vec![
            (p.rate >> 15) as i16,
            (p.rate & 0x7fff) as i16,
            p.channels as i16,
        ];
        v.extend(p.data);
        let a = env.new_short_array(v.len() as i32).ok()?;
        env.set_short_array_region(&a, 0, &v).ok()?;
        Some(a.into_raw())
    };
    make().unwrap_or(std::ptr::null_mut())
}

use droine_audio::video::{supported, Frame, Video};
fn videos() -> &'static Table<Video> {
    static T: OnceLock<Table<Video>> = OnceLock::new();
    T.get_or_init(Default::default)
}
fn frames() -> &'static Table<Frame> {
    static T: OnceLock<Table<Frame>> = OnceLock::new();
    T.get_or_init(Default::default)
}
fn video(h: jlong) -> Option<Arc<Video>> {
    lock(videos()).get(&h).cloned()
}
fn frame(h: jlong) -> Option<Arc<Frame>> {
    lock(frames()).get(&h).cloned()
}
pub(crate) extern "system" fn video_supported(
    mut env: JNIEnv,
    _: JClass,
    mime: JString,
) -> jboolean {
    let m: String = env.get_string(&mime).map(Into::into).unwrap_or_default();
    supported(&m) as jboolean
}
pub(crate) extern "system" fn video_open(
    mut env: JNIEnv,
    _: JClass,
    mime: JString,
    w: jint,
    h: jint,
) -> jlong {
    let m: String = env.get_string(&mime).map(Into::into).unwrap_or_default();
    let Some(v) = Video::open(&m, w.max(0) as u32, h.max(0) as u32) else {
        return 0;
    };
    let n = id();
    lock(videos()).insert(n, Arc::new(v));
    n
}
pub(crate) extern "system" fn video_send(
    env: JNIEnv,
    _: JClass,
    h: jlong,
    unit: JByteArray,
    time: jlong,
) -> jboolean {
    let Ok(b) = env.convert_byte_array(&unit) else {
        return 1;
    };
    video(h).is_none_or(|v| v.send(&b, time)) as jboolean
}
/// Takes a picture: its handle, width, height and time.
pub(crate) extern "system" fn video_receive(
    env: JNIEnv,
    _: JClass,
    h: jlong,
    out: JLongArray,
) -> jboolean {
    let Some(f) = video(h).and_then(|v| v.receive()) else {
        return 0;
    };
    let n = id();
    let meta = [n, f.width as i64, f.height as i64, f.time];
    lock(frames()).insert(n, Arc::new(f));
    env.set_long_array_region(&out, 0, &meta).is_ok() as jboolean
}
pub(crate) extern "system" fn video_pixels(env: JNIEnv, _: JClass, n: jlong) -> jintArray {
    let make = || {
        let v = frame(n)?.argb();
        let a = env.new_int_array(v.len() as i32).ok()?;
        env.set_int_array_region(&a, 0, &v).ok()?;
        Some(a.into_raw())
    };
    make().unwrap_or(std::ptr::null_mut())
}
pub(crate) extern "system" fn video_bytes(env: JNIEnv, _: JClass, n: jlong) -> jbyteArray {
    frame(n)
        .and_then(|f| env.byte_array_from_slice(&f.data).ok())
        .map_or(std::ptr::null_mut(), |a| a.into_raw())
}
pub(crate) extern "system" fn video_free(_: JNIEnv, _: JClass, n: jlong) {
    lock(frames()).remove(&n);
}
/// 0 flush, 1 drain, 2 close.
pub(crate) extern "system" fn video_control(_: JNIEnv, _: JClass, h: jlong, what: jint) {
    match what {
        0 => {
            if let Some(v) = video(h) {
                v.flush();
            }
        }
        1 => {
            if let Some(v) = video(h) {
                v.drain();
            }
        }
        _ => {
            lock(videos()).remove(&h);
        }
    }
}

use droine_audio::aac::{self, Aac, Kind};
fn aacs() -> &'static Table<Aac> {
    static T: OnceLock<Table<Aac>> = OnceLock::new();
    T.get_or_init(Default::default)
}
fn kind(env: &mut JNIEnv, mime: &JString) -> Option<Kind> {
    let m: String = env.get_string(mime).ok()?.into();
    Kind::of(&m)
}
/// True if Windows decodes audio of this MIME type.
pub(crate) extern "system" fn aac_supported(mut env: JNIEnv, _: JClass, mime: JString) -> jboolean {
    kind(&mut env, &mime).is_some_and(aac::supported) as jboolean
}
/// A decoder for a stream's MIME type, rate, channels and configuration ("csd-0"); 0 if none.
pub(crate) extern "system" fn aac_open(
    mut env: JNIEnv,
    _: JClass,
    mime: JString,
    rate: jint,
    channels: jint,
    config: JByteArray,
) -> jlong {
    let c = if config.is_null() {
        vec![]
    } else {
        env.convert_byte_array(&config).unwrap_or_default()
    };
    let Some(k) = kind(&mut env, &mime) else {
        return 0;
    };
    let Some(a) = Aac::open_kind(k, rate.max(0) as u32, channels.max(0) as u32, &c) else {
        return 0;
    };
    let n = id();
    lock(aacs()).insert(n, Arc::new(a));
    n
}
/// Decodes an access unit into the PCM that is ready (16-bit, interleaved).
pub(crate) extern "system" fn aac_decode(
    env: JNIEnv,
    _: JClass,
    h: jlong,
    unit: JByteArray,
    time: jlong,
) -> jshortArray {
    let a = lock(aacs()).get(&h).cloned();
    let (Some(a), Ok(b)) = (a, env.convert_byte_array(&unit)) else {
        return std::ptr::null_mut();
    };
    let pcm = a.decode(&b, time);
    match env.new_short_array(pcm.len() as i32) {
        Ok(arr) => {
            let _ = env.set_short_array_region(&arr, 0, &pcm);
            arr.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}
/// Rate << 32 | channels of the PCM that comes out.
pub(crate) extern "system" fn aac_shape(_: JNIEnv, _: JClass, h: jlong) -> jlong {
    lock(aacs()).get(&h).map_or(0, |a| {
        let (r, c) = a.shape();
        (r as i64) << 32 | c as i64
    })
}
/// 0 flushes, anything else closes.
pub(crate) extern "system" fn aac_control(_: JNIEnv, _: JClass, h: jlong, what: jint) {
    if what == 0 {
        if let Some(a) = lock(aacs()).get(&h).cloned() {
            a.flush();
        }
    } else {
        lock(aacs()).remove(&h);
    }
}

use droine_audio::camera::{self, Camera};
fn cameras() -> &'static Table<Camera> {
    static T: OnceLock<Table<Camera>> = OnceLock::new();
    T.get_or_init(Default::default)
}
pub(crate) extern "system" fn camera_count(_: JNIEnv, _: JClass) -> jint {
    camera::count() as jint
}
pub(crate) extern "system" fn camera_open(_: JNIEnv, _: JClass, w: jint, h: jint) -> jlong {
    let Some(c) = Camera::open(w.max(2) as u32, h.max(2) as u32) else {
        return 0;
    };
    let n = id();
    lock(cameras()).insert(n, Arc::new(c));
    n
}
/// Waits for a picture of the sensor: its handle, 0 at the end.
pub(crate) extern "system" fn camera_read(
    _: JNIEnv,
    _: JClass,
    c: jlong,
    w: jint,
    h: jint,
) -> jlong {
    let c = lock(cameras()).get(&c).cloned();
    let Some(f) = c.and_then(|c| c.read()) else {
        return 0;
    };
    let n = id();
    let f = camera::sensor(&f, w.max(2) as u32, h.max(2) as u32);
    lock(frames()).insert(n, Arc::new(f));
    n
}
pub(crate) extern "system" fn camera_close(_: JNIEnv, _: JClass, c: jlong) {
    let c = lock(cameras()).remove(&c);
    if let Some(c) = c {
        c.close();
    }
}

/// The position from Windows: latitude, longitude, altitude (NaN if unknown), accuracy and time;
/// null without one. It may take seconds, so Java calls it off the main thread.
pub(crate) extern "system" fn location(env: JNIEnv, _: JClass) -> jni::sys::jdoubleArray {
    let Some(f) = droine_audio::location::current() else {
        return std::ptr::null_mut();
    };
    let v = [
        f.latitude,
        f.longitude,
        f.altitude.unwrap_or(f64::NAN),
        f.accuracy,
        f.time as f64,
    ];
    let Ok(a) = env.new_double_array(v.len() as i32) else {
        return std::ptr::null_mut();
    };
    if env.set_double_array_region(&a, 0, &v).is_err() {
        return std::ptr::null_mut();
    }
    a.into_raw()
}

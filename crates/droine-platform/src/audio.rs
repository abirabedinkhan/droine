//! JNI functions for sound.

use crate::lock;
use droine_audio::{decode, Input, Output};
use jni::objects::{JByteArray, JClass, JShortArray};
use jni::sys::{jboolean, jfloat, jint, jlong, jshortArray};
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
pub(crate) extern "system" fn mic_open(
    _: JNIEnv,
    _: JClass,
    rate: jint,
    channels: jint,
) -> jlong {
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

//! JNI functions behind `dev.droine.host.Native`.

use crate::{host, lock, text, Wake};
use droine_apk::{arsc::Entry, axml, Value};
use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray, JObject, JString};
use jni::sys::{jboolean, jbyteArray, jfloatArray, jint, jintArray, jstring};
use jni::{JNIEnv, NativeMethod};
use std::ffi::c_void;
use std::io::Write;
use tiny_skia::{ColorU8, Pixmap};

/// Binds every native method. Call once the framework class can be found.
pub fn register(env: &mut JNIEnv) -> jni::errors::Result<()> {
    macro_rules! m {
        ($($name:literal $sig:literal $f:path),* $(,)?) => { vec![$(NativeMethod {
            name: $name.into(), sig: $sig.into(), fn_ptr: $f as *mut c_void,
        }),*] };
    }
    let list = m![
        "log" "(ILjava/lang/String;Ljava/lang/String;)V" log,
        "nextEvent" "()[B" next_event,
        "submit" "([B)V" submit,
        "setTitle" "(Ljava/lang/String;)V" set_title,
        "quit" "()V" quit,
        "minimize" "()V" minimize,
        "putImage" "(III[I)V" put_image,
        "rasterize" "([BII[I)V" rasterize,
        "freeImage" "(I)V" free_image,
        "decodeImage" "([B)[I" decode_image,
        "imageSize" "([B)[I" image_size,
        "decodePixels" "([BI[I)[I" decode_pixels,
        "thumbnail" "(Ljava/lang/String;II[I)[I" thumbnail,
        "encodeImage" "(II[III)[B" encode_image,
        "pathOp" "([F[IZ[F[IZI)[F" path_op,
        "advances" "(Ljava/lang/String;FI)[F" advances,
        "resValue" "(I)[B" res_value,
        "resName" "(I)Ljava/lang/String;" res_name,
        "resFind" "(Ljava/lang/String;Ljava/lang/String;)I" res_find,
        "resXml" "(Ljava/lang/String;)[B" res_xml,
        "xmlOf" "([B)[B" xml_of,
        "readEntry" "(Ljava/lang/String;)[B" read_entry,
        "listEntries" "(Ljava/lang/String;)Ljava/lang/String;" list_entries,
        "getClipboard" "()Ljava/lang/String;" get_clipboard,
        "setClipboard" "(Ljava/lang/String;)V" set_clipboard,
        "sqlOpen" "(Ljava/lang/String;I)[B" crate::sql::sql_open,
        "sqlClose" "(J)V" crate::sql::sql_close,
        "sqlRun" "(JLjava/lang/String;[BI)[B" crate::sql::sql_run,
        "glContext" "(J)J" crate::gl::context,
        "glCurrent" "(J)Z" crate::gl::current,
        "glDelete" "(J)V" crate::gl::delete,
        "glFunction" "(Ljava/lang/String;)J" crate::gl::function,
        "glCall" "(J[JI)J" crate::gl::call,
        "glAddress" "(Ljava/nio/ByteBuffer;)J" crate::gl::address,
        "glText" "(J)Ljava/lang/String;" crate::gl::text,
        "glSource" "(ILjava/lang/String;)V" crate::gl::shader_source,
        "glRead" "(II[I)V" crate::gl::read,
        "videoSupported" "(Ljava/lang/String;)Z" crate::audio::video_supported,
        "videoOpen" "(Ljava/lang/String;II)J" crate::audio::video_open,
        "videoSend" "(J[BJ)Z" crate::audio::video_send,
        "videoReceive" "(J[J)Z" crate::audio::video_receive,
        "videoPixels" "(J)[I" crate::audio::video_pixels,
        "videoBytes" "(J)[B" crate::audio::video_bytes,
        "videoFree" "(J)V" crate::audio::video_free,
        "cameraCount" "()I" crate::audio::camera_count,
        "cameraOpen" "(II)J" crate::audio::camera_open,
        "cameraRead" "(JII)J" crate::audio::camera_read,
        "cameraClose" "(J)V" crate::audio::camera_close,
        "location" "()[D" crate::audio::location,
        "night" "()Z" night,
        "setNight" "(Z)V" set_night,
        "webInit" "(Ljava/lang/String;)Z" web_init,
        "webOpen" "(IIIIIZ)V" web_open,
        "webBounds" "(IIIIIZ)V" web_bounds,
        "webUrl" "(ILjava/lang/String;)V" web_url,
        "webHtml" "(ILjava/lang/String;)V" web_html,
        "webEval" "(ILjava/lang/String;I)V" web_eval,
        "webClose" "(I)V" web_close,
        "videoControl" "(JI)V" crate::audio::video_control,
        "aacSupported" "(Ljava/lang/String;)Z" crate::audio::aac_supported,
        "aacOpen" "(Ljava/lang/String;II[B)J" crate::audio::aac_open,
        "aacDecode" "(J[BJ)[S" crate::audio::aac_decode,
        "aacShape" "(J)J" crate::audio::aac_shape,
        "aacControl" "(JI)V" crate::audio::aac_control,
        "audioOpen" "(III)J" crate::audio::open,
        "audioWrite" "(J[SIIZ)I" crate::audio::write,
        "audioControl" "(JI)V" crate::audio::control,
        "audioPosition" "(JZ)J" crate::audio::position,
        "audioVolume" "(JFF)V" crate::audio::volume,
        "micOpen" "(II)J" crate::audio::mic_open,
        "micRead" "(J[SIIZ)I" crate::audio::mic_read,
        "micClose" "(J)V" crate::audio::mic_close,
        "decodeSound" "([B)[S" crate::audio::decode_sound,
        "ask" "(Ljava/lang/String;Ljava/lang/String;)Z" ask,
    ];
    let c = env.find_class("dev/droine/host/Native")?;
    env.register_native_methods(c, &list)
}

/// Number of pixels; 0 for sizes no image can have.
fn pixels(w: jint, h: jint) -> usize {
    let n = w.max(0) as usize * h.max(0) as usize;
    if n > 1 << 29 {
        0
    } else {
        n
    }
}
fn st(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(Into::into).unwrap_or_default()
}
fn bytes(env: &JNIEnv, b: Option<Vec<u8>>) -> jbyteArray {
    b.and_then(|b| env.byte_array_from_slice(&b).ok())
        .map_or(std::ptr::null_mut(), |a| a.into_raw())
}
fn string(env: &JNIEnv, s: Option<String>) -> jstring {
    s.and_then(|s| env.new_string(s).ok())
        .map_or(std::ptr::null_mut(), |a| a.into_raw())
}

/// Writes one logcat-style line to the log file and stderr.
pub fn log_line(prio: i32, tag: &str, msg: &str) {
    let p = ["?", "?", "V", "D", "I", "W", "E", "F"]
        .get(prio as usize)
        .unwrap_or(&"?");
    let line = format!("{p}/{tag}: {msg}\n");
    eprint!("{line}");
    if let Some(f) = &mut *lock(&host().log) {
        let _ = f.write_all(line.as_bytes());
    }
}

extern "system" fn log(mut env: JNIEnv, _: JClass, p: jint, tag: JString, msg: JString) {
    let (t, m) = (st(&mut env, &tag), st(&mut env, &msg));
    log_line(p, &t, &m);
}

extern "system" fn next_event(env: JNIEnv, _: JClass) -> jbyteArray {
    let e = lock(&host().inbox).recv().ok();
    bytes(&env, e)
}

extern "system" fn submit(env: JNIEnv, _: JClass, list: JByteArray) {
    if let Ok(v) = env.convert_byte_array(&list) {
        *lock(&host().frame) = Some(v);
        host().wake(Wake::Frame);
    }
}

extern "system" fn set_title(mut env: JNIEnv, _: JClass, t: JString) {
    let t = st(&mut env, &t);
    host().wake(Wake::Title(t));
}

extern "system" fn night(_: JNIEnv, _: JClass) -> jboolean {
    crate::night() as jboolean
}

/// Web views exist when there is a window; their data goes to `dir`. False in headless runs.
extern "system" fn web_init(mut env: JNIEnv, _: JClass, dir: JString) -> jboolean {
    let d = st(&mut env, &dir);
    let _ = crate::web::DATA.set(d);
    (std::env::var_os("DROINE_HEADLESS").is_none()) as jboolean
}
fn web(c: crate::web::Web) {
    host().wake(Wake::Web(c));
}
#[allow(clippy::too_many_arguments)]
extern "system" fn web_open(
    _: JNIEnv,
    _: JClass,
    id: jint,
    x: jint,
    y: jint,
    w: jint,
    h: jint,
    on: jboolean,
) {
    web(crate::web::Web::Open(id, [x, y, w, h], on != 0));
}
#[allow(clippy::too_many_arguments)]
extern "system" fn web_bounds(
    _: JNIEnv,
    _: JClass,
    id: jint,
    x: jint,
    y: jint,
    w: jint,
    h: jint,
    on: jboolean,
) {
    web(crate::web::Web::Bounds(id, [x, y, w, h], on != 0));
}
extern "system" fn web_url(mut env: JNIEnv, _: JClass, id: jint, u: JString) {
    let u = st(&mut env, &u);
    web(crate::web::Web::Url(id, u));
}
extern "system" fn web_html(mut env: JNIEnv, _: JClass, id: jint, h: JString) {
    let h = st(&mut env, &h);
    web(crate::web::Web::Html(id, h));
}
extern "system" fn web_eval(mut env: JNIEnv, _: JClass, id: jint, js: JString, cb: jint) {
    let js = st(&mut env, &js);
    web(crate::web::Web::Eval(id, js, cb));
}
extern "system" fn web_close(_: JNIEnv, _: JClass, id: jint) {
    web(crate::web::Web::Close(id));
}

extern "system" fn set_night(_: JNIEnv, _: JClass, on: jboolean) {
    crate::set_night(on != 0);
}

extern "system" fn quit(_: JNIEnv, _: JClass) {
    host().wake(Wake::Quit);
}

extern "system" fn minimize(_: JNIEnv, _: JClass) {
    host().wake(Wake::Minimize);
}

extern "system" fn put_image(env: JNIEnv, _: JClass, id: jint, w: jint, h: jint, px: JIntArray) {
    let mut v = vec![0; pixels(w, h)];
    if env.get_int_array_region(&px, 0, &mut v).is_err() {
        return;
    }
    if let Some(mut pm) = Pixmap::new(w as u32, h as u32) {
        for (d, s) in pm.pixels_mut().iter_mut().zip(v) {
            let [a, r, g, b] = (s as u32).to_be_bytes();
            *d = ColorU8::from_rgba(r, g, b, a).premultiply();
        }
        lock(&host().renderer).images.insert(id, pm);
    }
}

/// Draws a list over ARGB pixels, in place.
extern "system" fn rasterize(
    env: JNIEnv,
    _: JClass,
    list: JByteArray,
    w: jint,
    h: jint,
    px: JIntArray,
) {
    let mut v = vec![0; pixels(w, h)];
    let (Ok(list), Ok(()), Some(mut pm)) = (
        env.convert_byte_array(&list),
        env.get_int_array_region(&px, 0, &mut v),
        Pixmap::new(w as u32, h as u32),
    ) else {
        return;
    };
    for (d, s) in pm.pixels_mut().iter_mut().zip(&v) {
        let [a, r, g, b] = (*s as u32).to_be_bytes();
        *d = ColorU8::from_rgba(r, g, b, a).premultiply();
    }
    lock(&host().renderer).render(&list, &mut pm);
    for (d, s) in v.iter_mut().zip(pm.pixels()) {
        let c = s.demultiply();
        *d = i32::from_be_bytes([c.alpha(), c.red(), c.green(), c.blue()]);
    }
    let _ = env.set_int_array_region(&px, 0, &v);
}

extern "system" fn free_image(_: JNIEnv, _: JClass, id: jint) {
    lock(&host().renderer).images.remove(&id);
}

/// Returns `[width, height, argb...]`, or null if the data is not a supported image.
extern "system" fn decode_image(env: JNIEnv, _: JClass, data: JByteArray) -> jintArray {
    let Some((w, h, px)) = env
        .convert_byte_array(&data)
        .ok()
        .and_then(|b| decode(&b, 1))
    else {
        return std::ptr::null_mut();
    };
    let mut v = Vec::with_capacity(px.len() + 2);
    v.extend([w as i32, h as i32]);
    v.extend(px);
    int_array(&env, &v)
}

/// `[width, height]` of an image, read from its header without decoding it; null if the data is
/// not a supported image.
extern "system" fn image_size(env: JNIEnv, _: JClass, data: JByteArray) -> jintArray {
    let size = env.convert_byte_array(&data).ok().and_then(|b| {
        image::ImageReader::new(std::io::Cursor::new(b))
            .with_guessed_format()
            .ok()?
            .into_dimensions()
            .ok()
    });
    match size {
        Some((w, h)) => int_array(&env, &[w as i32, h as i32]),
        None => std::ptr::null_mut(),
    }
}

/// The argb pixels of an image made `sample` times smaller, as `inSampleSize` asks; its size goes
/// to `size[0..2]`. Only the small pixels reach the Java heap. Null if the data is not an image.
extern "system" fn decode_pixels(
    env: JNIEnv,
    _: JClass,
    data: JByteArray,
    sample: jint,
    size: JIntArray,
) -> jintArray {
    let Some((w, h, px)) = env
        .convert_byte_array(&data)
        .ok()
        .and_then(|b| decode(&b, sample.max(1) as u32))
    else {
        return std::ptr::null_mut();
    };
    if env
        .set_int_array_region(&size, 0, &[w as i32, h as i32])
        .is_err()
    {
        return std::ptr::null_mut();
    }
    int_array(&env, &px)
}

/// The pixels of the thumbnail Windows has for a file, about `w` by `h`; its size goes to
/// `size[0..2]`. Null if there is none.
extern "system" fn thumbnail(
    mut env: JNIEnv,
    _: JClass,
    path: JString,
    w: jint,
    h: jint,
    size: JIntArray,
) -> jintArray {
    let Ok(path) = env.get_string(&path).map(String::from) else {
        return std::ptr::null_mut();
    };
    #[cfg(windows)]
    let t = droine_audio::thumbnail::of(&path, w.max(1) as u32, h.max(1) as u32);
    #[cfg(not(windows))]
    let t: Option<(u32, u32, Vec<i32>)> = {
        let _ = (path, w, h);
        None
    };
    let Some((tw, th, px)) = t else {
        return std::ptr::null_mut();
    };
    if env
        .set_int_array_region(&size, 0, &[tw as i32, th as i32])
        .is_err()
    {
        return std::ptr::null_mut();
    }
    int_array(&env, &px)
}

/// Decodes an image, scaled down by `sample`, to its size and argb pixels.
fn decode(b: &[u8], sample: u32) -> Option<(u32, u32, Vec<i32>)> {
    let mut img = image::load_from_memory(b).ok()?;
    if sample > 1 {
        let (w, h) = (
            (img.width() / sample).max(1),
            (img.height() / sample).max(1),
        );
        img = img.resize_exact(w, h, image::imageops::FilterType::Triangle);
    }
    let img = img.to_rgba8();
    let px = img
        .pixels()
        .map(|p| {
            let [r, g, b, a] = p.0;
            i32::from_be_bytes([a, r, g, b])
        })
        .collect();
    Some((img.width(), img.height(), px))
}

fn int_array(env: &JNIEnv, v: &[i32]) -> jintArray {
    match env.new_int_array(v.len() as i32) {
        Ok(a) if env.set_int_array_region(&a, 0, v).is_ok() => a.into_raw(),
        _ => std::ptr::null_mut(),
    }
}

/// Combines two flattened paths. Each is its points and the number of points of every contour; the
/// result is a list of contours, each a count followed by its points.
#[allow(clippy::too_many_arguments)]
extern "system" fn path_op(
    env: JNIEnv,
    _: JClass,
    a: JFloatArray,
    na: JIntArray,
    even_a: jboolean,
    b: JFloatArray,
    nb: JIntArray,
    even_b: jboolean,
    op: jint,
) -> jfloatArray {
    let (Some(a), Some(b)) = (contours(&env, &a, &na), contours(&env, &b, &nb)) else {
        return std::ptr::null_mut();
    };
    let v = combine(a, even_a != 0, b, even_b != 0, op);
    match env.new_float_array(v.len() as i32) {
        Ok(a) if env.set_float_array_region(&a, 0, &v).is_ok() => a.into_raw(),
        _ => std::ptr::null_mut(),
    }
}
fn contours(env: &JNIEnv, p: &JFloatArray, n: &JIntArray) -> Option<Vec<Vec<[f64; 2]>>> {
    let mut v = vec![0f32; env.get_array_length(p).ok()? as usize];
    let mut c = vec![0i32; env.get_array_length(n).ok()? as usize];
    env.get_float_array_region(p, 0, &mut v).ok()?;
    env.get_int_array_region(n, 0, &mut c).ok()?;
    let mut points = v
        .as_chunks::<2>()
        .0
        .iter()
        .map(|p| [p[0] as f64, p[1] as f64]);
    Some(
        c.iter()
            .map(|n| points.by_ref().take((*n).max(0) as usize).collect())
            .collect(),
    )
}
fn combine(
    a: Vec<Vec<[f64; 2]>>,
    even_a: bool,
    b: Vec<Vec<[f64; 2]>>,
    even_b: bool,
    op: i32,
) -> Vec<f32> {
    use i_overlay::core::{fill_rule::FillRule, overlay_rule::OverlayRule as O};
    use i_overlay::float::{simplify::SimplifyShape, single::SingleFloatOverlay};
    let plain = |p: Vec<Vec<[f64; 2]>>, even: bool| {
        let rule = if even {
            FillRule::EvenOdd
        } else {
            FillRule::NonZero
        };
        p.simplify_shape(rule)
    };
    // The order of android.graphics.Path.Op.
    let rule = match op {
        0 => O::Difference,
        1 => O::Intersect,
        2 => O::Union,
        3 => O::Xor,
        _ => O::InverseDifference,
    };
    let r = plain(a, even_a).overlay(&plain(b, even_b), rule, FillRule::NonZero);
    let mut out = vec![];
    for c in r.iter().flatten() {
        out.push(c.len() as f32);
        out.extend(c.iter().flatten().map(|v| *v as f32));
    }
    out
}

/// Writes ARGB pixels as JPEG (0), PNG (1) or lossless WebP (2); null if that fails.
extern "system" fn encode_image(
    env: JNIEnv,
    _: JClass,
    w: jint,
    h: jint,
    px: JIntArray,
    format: jint,
    quality: jint,
) -> jbyteArray {
    let mut v = vec![0; pixels(w, h)];
    if env.get_int_array_region(&px, 0, &mut v).is_err() {
        return std::ptr::null_mut();
    }
    match encode(w as u32, h as u32, &v, format, quality) {
        Some(b) => env
            .byte_array_from_slice(&b)
            .map_or(std::ptr::null_mut(), |a| a.into_raw()),
        None => std::ptr::null_mut(),
    }
}
fn encode(w: u32, h: u32, px: &[i32], format: i32, quality: i32) -> Option<Vec<u8>> {
    use image::codecs::{jpeg::JpegEncoder, png::PngEncoder, webp::WebPEncoder};
    use image::{ExtendedColorType as C, ImageEncoder};
    if px.is_empty() || px.len() != w as usize * h as usize {
        return None;
    }
    let mut out = vec![];
    if format == 0 {
        // JPEG has no transparency: Android shows black behind it.
        let rgb: Vec<u8> = px
            .iter()
            .flat_map(|p| {
                let [a, r, g, b] = p.to_be_bytes();
                [r, g, b].map(|c| (c as u32 * a as u32 / 255) as u8)
            })
            .collect();
        JpegEncoder::new_with_quality(&mut out, quality.clamp(1, 100) as u8)
            .write_image(&rgb, w, h, C::Rgb8)
            .ok()?;
        return Some(out);
    }
    let rgba: Vec<u8> = px
        .iter()
        .flat_map(|p| {
            let [a, r, g, b] = p.to_be_bytes();
            [r, g, b, a]
        })
        .collect();
    if format == 1 {
        PngEncoder::new(&mut out)
            .write_image(&rgba, w, h, C::Rgba8)
            .ok()?;
    } else {
        WebPEncoder::new_lossless(&mut out)
            .write_image(&rgba, w, h, C::Rgba8)
            .ok()?;
    }
    Some(out)
}

extern "system" fn advances(
    mut env: JNIEnv,
    _: JClass,
    s: JString,
    size: f32,
    flags: jint,
) -> jfloatArray {
    let s = st(&mut env, &s);
    let v = lock(text::engine()).advances(&s, size, flags);
    match env.new_float_array(v.len() as i32) {
        Ok(a) if env.set_float_array_region(&a, 0, &v).is_ok() => a.into_raw(),
        _ => std::ptr::null_mut(),
    }
}

fn put_str(o: &mut Vec<u8>, s: Option<&str>) {
    match s {
        Some(s) => {
            o.extend((s.len() as i32).to_le_bytes());
            o.extend(s.as_bytes());
        }
        None => o.extend((-1i32).to_le_bytes()),
    }
}
fn put_value(o: &mut Vec<u8>, v: &Value) {
    o.push(v.kind);
    o.extend(v.data.to_le_bytes());
    put_str(o, v.text.as_deref());
}

/// kind(1 value, 2 bag), density:u16, then the value, or parent, count and (key, value) pairs.
extern "system" fn res_value(env: JNIEnv, _: JClass, id: jint) -> jbyteArray {
    let h = host();
    let apk = lock(&h.apk);
    let cfg = lock(&h.config).clone();
    let b = apk.table.get(id as u32, &cfg).map(|(c, e)| {
        let mut o = vec![];
        match e {
            Entry::Simple(v) => {
                o.push(1);
                o.extend(c.density.to_le_bytes());
                put_value(&mut o, v);
            }
            Entry::Bag(parent, items) => {
                o.push(2);
                o.extend(c.density.to_le_bytes());
                o.extend(parent.to_le_bytes());
                o.extend((items.len() as i32).to_le_bytes());
                for (k, v) in items {
                    o.extend(k.to_le_bytes());
                    put_value(&mut o, v);
                }
            }
        }
        o
    });
    bytes(&env, b)
}

extern "system" fn res_name(env: JNIEnv, _: JClass, id: jint) -> jstring {
    let apk = lock(&host().apk);
    let n = apk.table.name(id as u32);
    string(&env, n.map(|(p, t, n)| format!("{p}:{t}/{n}")))
}

extern "system" fn res_find(mut env: JNIEnv, _: JClass, t: JString, n: JString) -> jint {
    let (t, n) = (st(&mut env, &t), st(&mut env, &n));
    lock(&host().apk).table.find(&t, &n).unwrap_or(0) as jint
}

/// Events: 1 start(name, n, (ns, name, resId, value)*), 2 end(name), 3 text.
extern "system" fn res_xml(mut env: JNIEnv, _: JClass, path: JString) -> jbyteArray {
    let path = st(&mut env, &path);
    let doc = lock(&host().apk).read(&path);
    let b = flatten(doc.and_then(|d| axml::parse(&d)));
    bytes(&env, b)
}

/// Compiled XML given by the app itself (bundled layouts), in the form of `res_xml`.
extern "system" fn xml_of(env: JNIEnv, _: JClass, data: JByteArray) -> jbyteArray {
    let d = env.convert_byte_array(&data).unwrap_or_default();
    bytes(&env, flatten(axml::parse(&d)))
}

fn flatten(ev: Result<Vec<axml::Event>, droine_apk::ApkError>) -> Option<Vec<u8>> {
    match ev {
        Ok(ev) => {
            let mut o = vec![];
            for e in ev {
                match e {
                    axml::Event::Start(n, attrs) => {
                        o.push(1);
                        put_str(&mut o, Some(&n));
                        o.extend((attrs.len() as i32).to_le_bytes());
                        for a in attrs {
                            put_str(&mut o, Some(&a.ns));
                            put_str(&mut o, Some(&a.name));
                            o.extend(a.res_id.to_le_bytes());
                            put_value(&mut o, &a.value);
                        }
                    }
                    axml::Event::End(n) => {
                        o.push(2);
                        put_str(&mut o, Some(&n));
                    }
                    axml::Event::Text(t) => {
                        o.push(3);
                        put_str(&mut o, Some(&t));
                    }
                }
            }
            Some(o)
        }
        Err(e) => {
            tracing::warn!("compiled XML: {e}");
            None
        }
    }
}

/// Reads an APK entry.
pub fn read_apk(path: &str) -> Option<Vec<u8>> {
    lock(&host().apk).read(path).ok()
}

extern "system" fn read_entry(mut env: JNIEnv, _: JClass, path: JString) -> jbyteArray {
    let path = st(&mut env, &path);
    let b = lock(&host().apk).read(&path).ok();
    bytes(&env, b)
}

/// Direct children of a directory, separated by newlines.
extern "system" fn list_entries(mut env: JNIEnv, _: JClass, dir: JString) -> jstring {
    let dir = st(&mut env, &dir);
    let apk = lock(&host().apk);
    let mut v: Vec<&str> = apk
        .names
        .iter()
        .filter_map(|n| n.strip_prefix(&dir)?.split('/').next())
        .collect();
    v.sort_unstable();
    v.dedup();
    string(&env, Some(v.join("\n")))
}

extern "system" fn get_clipboard(env: JNIEnv, _: JClass) -> jstring {
    let t = arboard::Clipboard::new().and_then(|mut c| c.get_text());
    string(&env, t.ok())
}

extern "system" fn set_clipboard(mut env: JNIEnv, _: JClass, s: JString) {
    let s = st(&mut env, &s);
    if let Err(e) = arboard::Clipboard::new().and_then(|mut c| c.set_text(s)) {
        tracing::warn!("clipboard: {e}");
    }
}

/// Shows a Yes/No prompt. Without a desktop the answer is always no.
extern "system" fn ask(
    mut env: JNIEnv,
    _: JObject,
    title: JString,
    msg: JString,
) -> jni::sys::jboolean {
    let (t, m) = (st(&mut env, &title), st(&mut env, &msg));
    crate::prompt(&t, &m) as u8
}

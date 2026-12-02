//! ANativeWindow over an android.view.Surface: native code locks a buffer, fills it and posts
//! it; Droine converts the pixels to ARGB and hands them to the surface's host sink, as
//! Surface.unlockCanvasAndPost does. Software video decoders (ExoPlayer's, Instagram's) show
//! their frames so.

use crate::cpu::{Cpu, Trap};
use crate::libc::Entry;
use crate::rt::{self, write};
use jni::objects::{GlobalRef, JObject};
use jni::sys;
use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};

type R = Result<(), Trap>;

/// Formats of window buffers.
const RGBA_8888: i32 = 1;
const RGBX_8888: i32 = 2;
const RGB_565: i32 = 4;
const YV12: i32 = 0x3231_5659;

struct Win {
    surface: GlobalRef,
    refs: u32,
    /// Geometry set by the app; 0 takes the surface's.
    w: i32,
    h: i32,
    format: i32,
    /// The buffer handed out by lock: address, size, and its width, height, stride, format.
    buf: u64,
    len: usize,
    shape: [i32; 4],
}

fn wins() -> &'static Mutex<HashMap<u64, Win>> {
    static W: OnceLock<Mutex<HashMap<u64, Win>>> = OnceLock::new();
    W.get_or_init(Default::default)
}

fn with<T>(h: u64, f: impl FnOnce(&mut Win) -> T) -> Option<T> {
    wins()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get_mut(&h)
        .map(f)
}

/// Size of the surface's sink (0, 0 when it has none).
fn surface_size(s: &GlobalRef) -> (i32, i32) {
    crate::jni::java(|e| {
        let v = e
            .call_static_method(
                "dev/droine/rt/NativeBridge",
                "surfaceSize",
                "(Landroid/view/Surface;)J",
                &[s.as_obj().into()],
            )?
            .j()?;
        Ok(((v >> 32) as i32, v as i32))
    })
    .unwrap_or((0, 0))
}

fn align16(v: i32) -> i32 {
    (v + 15) & !15
}

/// Bytes of a buffer of the given shape.
fn size(w: i32, h: i32, stride: i32, format: i32) -> usize {
    let (h, stride) = (h.max(0) as usize, stride.max(0) as usize);
    match format {
        YV12 => {
            let c = align16(stride as i32 / 2) as usize;
            stride * h + 2 * c * h.div_ceil(2)
        }
        RGB_565 => stride * h * 2,
        _ => {
            let _ = w;
            stride * h * 4
        }
    }
}

/// ARGB pixels of a buffer, top row first.
fn argb(b: &[u8], [w, h, stride, format]: [i32; 4]) -> Vec<i32> {
    let (w, h, s) = (w.max(0) as usize, h.max(0) as usize, stride.max(0) as usize);
    let mut out = Vec::with_capacity(w * h);
    match format {
        YV12 => {
            let cs = align16(s as i32 / 2) as usize;
            let (v0, u0) = (s * h, s * h + cs * h.div_ceil(2));
            for y in 0..h {
                let (row, c) = (y * s, (y / 2) * cs);
                for x in 0..w {
                    let at = |i: usize| b.get(i).copied().unwrap_or(128) as i32;
                    // BT.601, in fixed point as video.rs does.
                    let l = (at(row + x) - 16) * 298;
                    let (d, e) = (at(u0 + c + x / 2) - 128, at(v0 + c + x / 2) - 128);
                    let k = |v: i32| ((l + v + 128) >> 8).clamp(0, 255);
                    out.push(
                        0xff << 24 | k(409 * e) << 16 | k(-100 * d - 208 * e) << 8 | k(516 * d),
                    );
                }
            }
        }
        RGB_565 => {
            for y in 0..h {
                for x in 0..w {
                    let i = (y * s + x) * 2;
                    let p = u16::from_le_bytes([b[i], b[i + 1]]) as i32;
                    let (r, g, bl) = (p >> 11 & 31, p >> 5 & 63, p & 31);
                    out.push(
                        0xff << 24
                            | (r << 3 | r >> 2) << 16
                            | (g << 2 | g >> 4) << 8
                            | (bl << 3 | bl >> 2),
                    );
                }
            }
        }
        _ => {
            for y in 0..h {
                for x in 0..w {
                    let i = (y * s + x) * 4;
                    let a = if format == RGBX_8888 {
                        255
                    } else {
                        b[i + 3] as i32
                    };
                    out.push(
                        a << 24 | (b[i] as i32) << 16 | (b[i + 1] as i32) << 8 | b[i + 2] as i32,
                    );
                }
            }
        }
    }
    out
}

fn from_surface(c: &mut Cpu) -> R {
    let s = c.x[1];
    c.x[0] = 0;
    if s == 0 {
        return Ok(());
    }
    // SAFETY: `s` is a reference the guest passed; it is not deleted here.
    let o = unsafe { JObject::from_raw(s as sys::jobject) };
    let g = crate::jni::java(|e| e.new_global_ref(&o));
    let _ = o.into_raw();
    if let Some(surface) = g {
        let h = rt::malloc(64, 16, true);
        let w = Win {
            surface,
            refs: 1,
            w: 0,
            h: 0,
            format: RGBA_8888,
            buf: 0,
            len: 0,
            shape: [0; 4],
        };
        wins()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .insert(h, w);
        c.x[0] = h;
    }
    Ok(())
}

fn release(c: &mut Cpu) -> R {
    let h = c.x[0];
    let mut m = wins().lock().unwrap_or_else(|e| e.into_inner());
    let gone = m.get_mut(&h).is_some_and(|w| {
        w.refs = w.refs.saturating_sub(1);
        w.refs == 0
    });
    if gone {
        if let Some(w) = m.remove(&h) {
            rt::free(w.buf);
        }
        rt::free(h);
    }
    Ok(())
}

/// The surface of a native window and its size, for the GL layer to present into.
pub fn window_surface(h: u64) -> Option<(GlobalRef, i32, i32)> {
    let (w, ht) = dims(h)?;
    let s = with(h, |win| win.surface.clone())?;
    Some((s, w, ht))
}
/// Posts ARGB pixels (top row first) to a surface, as `unlock_and_post` does.
pub fn post_argb(surface: &GlobalRef, px: &[i32], w: i32, h: i32) -> bool {
    crate::jni::java(|e| {
        let a = e.new_int_array(px.len() as i32)?;
        e.set_int_array_region(&a, 0, px)?;
        let r = e
            .call_static_method(
                "dev/droine/rt/NativeBridge",
                "surfacePost",
                "(Landroid/view/Surface;[III)Z",
                &[surface.as_obj().into(), (&a).into(), w.into(), h.into()],
            )?
            .z()?;
        e.delete_local_ref(a)?;
        Ok(r)
    })
    .unwrap_or(false)
}
/// Width and height: the set geometry, else the surface's.
pub(crate) fn dims(h: u64) -> Option<(i32, i32)> {
    let (w, ht, s) = with(h, |w| (w.w, w.h, w.surface.clone()))?;
    if w > 0 && ht > 0 {
        return Some((w, ht));
    }
    let (sw, sh) = surface_size(&s);
    Some((sw.max(1), sh.max(1)))
}

fn lock(c: &mut Cpu) -> R {
    let (h, out, dirty) = (c.x[0], c.x[1], c.x[2]);
    let Some((w, ht)) = dims(h) else {
        c.x[0] = (-22i32) as u32 as u64;
        return Ok(());
    };
    let bits = with(h, |win| {
        let stride = if win.format == YV12 { align16(w) } else { w };
        let n = size(w, ht, stride, win.format);
        if win.len != n {
            rt::free(win.buf);
            win.buf = rt::malloc(n.max(16), 16, true);
            win.len = n;
        }
        win.shape = [w, ht, stride, win.format];
        win.buf
    });
    let Some(bits) = bits else {
        c.x[0] = (-22i32) as u32 as u64;
        return Ok(());
    };
    let [_, _, stride, format] = with(h, |w| w.shape).unwrap_or_default();
    if out != 0 {
        // ANativeWindow_Buffer: width, height, stride, format, bits, reserved.
        for (i, v) in [w, ht, stride, format].iter().enumerate() {
            write(out + 4 * i as u64, &v.to_le_bytes());
        }
        write(out + 16, &bits.to_le_bytes());
    }
    if dirty != 0 {
        for (i, v) in [0, 0, w, ht].iter().enumerate() {
            write(dirty + 4 * i as u64, &v.to_le_bytes());
        }
    }
    c.x[0] = 0;
    Ok(())
}

fn unlock_and_post(c: &mut Cpu) -> R {
    let h = c.x[0];
    let Some((buf, len, shape, s)) = with(h, |w| (w.buf, w.len, w.shape, w.surface.clone())) else {
        c.x[0] = (-22i32) as u32 as u64;
        return Ok(());
    };
    if buf == 0 {
        c.x[0] = (-22i32) as u32 as u64;
        return Ok(());
    }
    let px = argb(&rt::bytes(buf, len), shape);
    let ok = crate::jni::java(|e| {
        let a = e.new_int_array(px.len() as i32)?;
        e.set_int_array_region(&a, 0, &px)?;
        let r = e
            .call_static_method(
                "dev/droine/rt/NativeBridge",
                "surfacePost",
                "(Landroid/view/Surface;[III)Z",
                &[
                    s.as_obj().into(),
                    (&a).into(),
                    shape[0].into(),
                    shape[1].into(),
                ],
            )?
            .z()?;
        e.delete_local_ref(a)?;
        Ok(r)
    })
    .unwrap_or(false);
    c.x[0] = if ok { 0 } else { (-19i32) as u32 as u64 };
    Ok(())
}

/// libandroid native window functions.
#[rustfmt::skip]
pub const ENTRIES: &[Entry] = &[
    ("ANativeWindow_fromSurface", from_surface),
    ("ANativeWindow_acquire", |c| { with(c.x[0], |w| w.refs += 1); Ok(()) }),
    ("ANativeWindow_release", release),
    ("ANativeWindow_getWidth", |c| { c.x[0] = dims(c.x[0]).map_or(-22, |d| d.0) as u32 as u64; Ok(()) }),
    ("ANativeWindow_getHeight", |c| { c.x[0] = dims(c.x[0]).map_or(-22, |d| d.1) as u32 as u64; Ok(()) }),
    ("ANativeWindow_getFormat", |c| { c.x[0] = with(c.x[0], |w| w.format).unwrap_or(-22) as u32 as u64; Ok(()) }),
    ("ANativeWindow_setBuffersGeometry", |c| {
        let (w, h, f) = (c.x[1] as i32, c.x[2] as i32, c.x[3] as i32);
        let r = with(c.x[0], |win| { win.w = w; win.h = h; if f != 0 { win.format = f; } });
        c.x[0] = if r.is_some() { 0 } else { (-22i32) as u32 as u64 };
        Ok(())
    }),
    ("ANativeWindow_setBuffersTransform", |c| { c.x[0] = 0; Ok(()) }),
    ("ANativeWindow_setBuffersDataSpace", |c| { c.x[0] = 0; Ok(()) }),
    ("ANativeWindow_setFrameRate", |c| { c.x[0] = 0; Ok(()) }),
    ("ANativeWindow_lock", lock),
    ("ANativeWindow_unlockAndPost", unlock_and_post),
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn yv12_grey_and_rgba() {
        // 2x2 YV12: stride 16, Y 16x2, V and U planes of 16x1 each.
        let mut b = vec![0u8; size(2, 2, 16, YV12)];
        b[..2].fill(126);
        b[16..18].fill(126);
        b[32..].fill(128);
        let px = argb(&b, [2, 2, 16, YV12]);
        assert_eq!(px.len(), 4);
        assert!(
            px.iter()
                .all(|p| (*p as u32) == 0xff7f7f7f || (*p as u32) == 0xff808080),
            "{px:x?}"
        );
        let px = argb(&[1, 2, 3, 4], [1, 1, 1, RGBA_8888]);
        assert_eq!(px, vec![0x04010203]);
    }
}

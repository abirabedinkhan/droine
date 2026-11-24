//! Executes display lists recorded by `android.graphics.Canvas` with tiny-skia.
//!
//! The wire format is little-endian and documented in `docs/L5-PLATFORM.md`.

use crate::text;
use std::collections::HashMap;
use tiny_skia::{
    Color, FillRule, GradientStop, LinearGradient, Mask, Paint, Path, PathBuilder, Pattern, Pixmap,
    PixmapPaint, PixmapRef, Point, Rect, SpreadMode, Stroke, Transform,
};

struct Cur<'a>(&'a [u8]);
impl<'a> Cur<'a> {
    fn bytes(&mut self, n: usize) -> Option<&'a [u8]> {
        let (a, b) = (self.0.get(..n)?, &self.0[n..]);
        self.0 = b;
        Some(a)
    }
    fn u8(&mut self) -> Option<u8> {
        Some(self.bytes(1)?[0])
    }
    fn i32(&mut self) -> Option<i32> {
        Some(i32::from_le_bytes(self.bytes(4)?.try_into().ok()?))
    }
    fn f32(&mut self) -> Option<f32> {
        Some(f32::from_bits(self.i32()? as u32))
    }
    fn f<const N: usize>(&mut self) -> Option<[f32; N]> {
        let mut v = [0.0; N];
        for x in &mut v {
            *x = self.f32()?;
        }
        Some(v)
    }
}

#[derive(Clone)]
struct State {
    ts: Transform,
    clip: [f32; 4],
    path: Option<Mask>,
}

/// Images uploaded by the app, keyed by id.
pub type Images = HashMap<i32, Pixmap>;

/// Renders frames into a pixmap.
#[derive(Default)]
pub struct Renderer {
    /// Uploaded images.
    pub images: Images,
}

enum Style {
    Fill,
    Stroke(f32),
    Both(f32),
}

fn color(c: i32) -> Color {
    let [a, r, g, b] = (c as u32).to_be_bytes();
    Color::from_rgba8(r, g, b, a)
}

fn read_path(c: &mut Cur) -> Option<Option<Path>> {
    let mut b = PathBuilder::new();
    for _ in 0..c.i32()? {
        match c.u8()? {
            0 => {
                let [x, y] = c.f()?;
                b.move_to(x, y);
            }
            1 => {
                let [x, y] = c.f()?;
                b.line_to(x, y);
            }
            2 => {
                let [x, y, u, v] = c.f()?;
                b.quad_to(x, y, u, v);
            }
            3 => {
                let [x, y, u, v, s, t] = c.f()?;
                b.cubic_to(x, y, u, v, s, t);
            }
            _ => b.close(),
        }
    }
    Some(b.finish())
}

fn round_rect([l, t, r, b]: [f32; 4], rx: f32, ry: f32) -> Option<Path> {
    const K: f32 = 0.552_285;
    let (rx, ry) = (rx.min((r - l) / 2.0), ry.min((b - t) / 2.0));
    let (kx, ky) = (rx * (1.0 - K), ry * (1.0 - K));
    let mut p = PathBuilder::new();
    p.move_to(l + rx, t);
    p.line_to(r - rx, t);
    p.cubic_to(r - kx, t, r, t + ky, r, t + ry);
    p.line_to(r, b - ry);
    p.cubic_to(r, b - ky, r - kx, b, r - rx, b);
    p.line_to(l + rx, b);
    p.cubic_to(l + kx, b, l, b - ky, l, b - ry);
    p.line_to(l, t + ry);
    p.cubic_to(l, t + ky, l + kx, t, l + rx, t);
    p.close();
    p.finish()
}

fn read_paint<'a>(c: &mut Cur) -> Option<(Paint<'a>, Style)> {
    let mut p = Paint {
        anti_alias: true,
        ..Paint::default()
    };
    let argb = c.i32()?;
    p.set_color(color(argb));
    let kind = c.u8()?;
    let w = c.f32()?;
    if c.u8()? == 1 {
        let [x0, y0, x1, y1] = c.f()?;
        let mut stops = vec![];
        for _ in 0..c.i32()? {
            let k = color(c.i32()?);
            stops.push(GradientStop::new(c.f32()?, k));
        }
        if let Some(s) = LinearGradient::new(
            Point::from_xy(x0, y0),
            Point::from_xy(x1, y1),
            stops,
            SpreadMode::Pad,
            Transform::identity(),
        ) {
            p.shader = s;
        }
    }
    let style = match kind {
        0 => Style::Fill,
        1 => Style::Stroke(w),
        _ => Style::Both(w),
    };
    Some((p, style))
}

impl Renderer {
    /// Executes a display list. Malformed lists stop early; pixels drawn so far stay.
    pub fn render(&self, list: &[u8], pm: &mut Pixmap) {
        let full = [0.0, 0.0, pm.width() as f32, pm.height() as f32];
        let mut st = vec![State {
            ts: Transform::identity(),
            clip: full,
            path: None,
        }];
        let mut c = Cur(list);
        while !c.0.is_empty() {
            if self.op(&mut c, pm, &mut st).is_none() {
                tracing::warn!("malformed display list");
                return;
            }
        }
    }

    fn op(&self, c: &mut Cur, pm: &mut Pixmap, st: &mut Vec<State>) -> Option<()> {
        let top = st.len() - 1;
        match c.u8()? {
            1 => st.push(st[top].clone()),
            2 => {
                if top > 0 {
                    st.pop();
                }
            }
            3 => {
                let [a, b, d, e, x, y] = c.f()?;
                st[top].ts = st[top].ts.pre_concat(Transform::from_row(a, b, d, e, x, y));
            }
            4 => {
                let [l, t, r, b] = c.f()?;
                let q = Rect::from_ltrb(l, t, r, b).and_then(|q| q.transform(st[top].ts));
                let k = &mut st[top].clip;
                match q {
                    Some(q) => {
                        // Whole-pixel clips, as hardware scissor does.
                        *k = [
                            k[0].max(q.left().round()),
                            k[1].max(q.top().round()),
                            k[2].min(q.right().round()),
                            k[3].min(q.bottom().round()),
                        ]
                    }
                    None => *k = [0.0; 4],
                }
            }
            5 => {
                let [l, t, r, b] = c.f()?;
                let (p, s) = read_paint(c)?;
                let path = Rect::from_ltrb(l, t, r, b).map(PathBuilder::from_rect);
                draw(pm, &st[top], path, p, s);
            }
            6 => {
                let r = c.f()?;
                let [rx, ry] = c.f()?;
                let (p, s) = read_paint(c)?;
                draw(pm, &st[top], round_rect(r, rx, ry), p, s);
            }
            7 => {
                let [l, t, r, b] = c.f()?;
                let (p, s) = read_paint(c)?;
                let path = Rect::from_ltrb(l, t, r, b).and_then(PathBuilder::from_oval);
                draw(pm, &st[top], path, p, s);
            }
            9 => {
                let path = read_path(c)?;
                let (p, s) = read_paint(c)?;
                draw(pm, &st[top], path, p, s);
            }
            10 => {
                let [x, y, size] = c.f()?;
                let (flags, argb, n) = (c.i32()?, c.i32()?, c.i32()?);
                let s = std::str::from_utf8(c.bytes(usize::try_from(n).ok()?)?).ok()?;
                draw_text(pm, &st[top], s, (x, y), size, flags, argb);
            }
            11 => {
                let id = c.i32()?;
                let src = c.f()?;
                let dst = c.f()?;
                let [alpha] = c.f()?;
                if let Some(i) = self.images.get(&id) {
                    draw_image(pm, &st[top], i.as_ref(), src, dst, alpha);
                }
            }
            12 => {
                let k = color(c.i32()?);
                pm.fill(k);
            }
            13 => {
                let path = read_path(c)?;
                let s = &mut st[top];
                let mut m = match s.path.take() {
                    Some(m) => m,
                    None => {
                        let mut m = Mask::new(pm.width(), pm.height())?;
                        m.data_mut().fill(255);
                        m
                    }
                };
                match path {
                    Some(p) => m.intersect_path(&p, FillRule::Winding, true, s.ts),
                    None => m.clear(),
                }
                s.path = Some(m);
            }
            _ => return None,
        }
        Some(())
    }
}

/// What clipping a draw with these device bounds needs.
enum Clip {
    None,
    Skip,
    Mask(Mask),
}

fn clip(pm: &Pixmap, s: &State, b: [f32; 4]) -> Clip {
    let k = s.clip;
    if k[0] >= k[2] || k[1] >= k[3] {
        return Clip::Skip;
    }
    if b[2] <= k[0] || b[0] >= k[2] || b[3] <= k[1] || b[1] >= k[3] {
        return Clip::Skip;
    }
    let inside = b[0] >= k[0] && b[1] >= k[1] && b[2] <= k[2] && b[3] <= k[3];
    let full = k == [0.0, 0.0, pm.width() as f32, pm.height() as f32];
    if s.path.is_none() && (inside || full) {
        return Clip::None;
    }
    let mut m = match &s.path {
        Some(m) => m.clone(),
        None => {
            let Some(mut m) = Mask::new(pm.width(), pm.height()) else {
                return Clip::Skip;
            };
            m.data_mut().fill(255);
            m
        }
    };
    if let Some(r) = Rect::from_ltrb(k[0], k[1], k[2], k[3]) {
        let p = PathBuilder::from_rect(r);
        m.intersect_path(&p, FillRule::Winding, false, Transform::identity());
    }
    Clip::Mask(m)
}

fn bounds(r: Rect, ts: Transform, pad: f32) -> [f32; 4] {
    match r.transform(ts) {
        Some(r) => [
            r.left() - pad,
            r.top() - pad,
            r.right() + pad,
            r.bottom() + pad,
        ],
        None => [0.0; 4],
    }
}

fn draw(pm: &mut Pixmap, s: &State, path: Option<Path>, p: Paint, style: Style) {
    let Some(path) = path else { return };
    let (fill, stroke) = match style {
        Style::Fill => (true, None),
        Style::Stroke(w) => (false, Some(w)),
        Style::Both(w) => (true, Some(w)),
    };
    let scale = s.ts.get_scale();
    let pad = stroke.unwrap_or(0.0).max(1.0) * scale.0.max(scale.1) * 2.0;
    let mask = match clip(pm, s, bounds(path.bounds(), s.ts, pad)) {
        Clip::Skip => return,
        Clip::None => None,
        Clip::Mask(m) => Some(m),
    };
    if fill {
        pm.fill_path(&path, &p, FillRule::Winding, s.ts, mask.as_ref());
    }
    if let Some(w) = stroke {
        let st = Stroke {
            width: w.max(0.0),
            ..Stroke::default()
        };
        pm.stroke_path(&path, &p, &st, s.ts, mask.as_ref());
    }
}

fn draw_image(pm: &mut Pixmap, s: &State, i: PixmapRef, src: [f32; 4], dst: [f32; 4], a: f32) {
    let (sw, sh) = (src[2] - src[0], src[3] - src[1]);
    let Some(d) = Rect::from_ltrb(dst[0], dst[1], dst[2], dst[3]) else {
        return;
    };
    if sw <= 0.0 || sh <= 0.0 {
        return;
    }
    let mask = match clip(pm, s, bounds(d, s.ts, 0.0)) {
        Clip::Skip => return,
        Clip::None => None,
        Clip::Mask(m) => Some(m),
    };
    let quality = tiny_skia::FilterQuality::Bilinear;
    let whole = src == [0.0, 0.0, i.width() as f32, i.height() as f32];
    let ts = Transform::from_row(d.width() / sw, 0.0, 0.0, d.height() / sh, d.left(), d.top());
    if whole {
        let p = PixmapPaint {
            opacity: a,
            quality,
            ..PixmapPaint::default()
        };
        pm.draw_pixmap(0, 0, i, &p, s.ts.pre_concat(ts), mask.as_ref());
    } else {
        let p = Paint {
            shader: Pattern::new(
                i,
                SpreadMode::Pad,
                quality,
                a,
                ts.pre_translate(-src[0], -src[1]),
            ),
            ..Paint::default()
        };
        pm.fill_rect(d, &p, s.ts, mask.as_ref());
    }
}

fn draw_text(
    pm: &mut Pixmap,
    s: &State,
    t: &str,
    (x, y): (f32, f32),
    size: f32,
    flags: i32,
    argb: i32,
) {
    let mut o = [Point::from_xy(x, y)];
    s.ts.map_points(&mut o);
    // Text honours translation and scale; rotation only moves the origin.
    let size = size * s.ts.get_scale().1;
    let (w, h) = (pm.width() as i32, pm.height() as i32);
    let k = [
        (s.clip[0] as i32).max(0),
        (s.clip[1] as i32).max(0),
        (s.clip[2] as i32).min(w),
        (s.clip[3] as i32).min(h),
    ];
    if o[0].y + size < k[1] as f32 || o[0].y - size * 1.5 > k[3] as f32 {
        return;
    }
    let data = pm.data_mut();
    let Ok(mut e) = text::engine().lock() else {
        return;
    };
    e.draw(
        t,
        size,
        flags,
        (o[0].x, o[0].y),
        argb as u32,
        |x, y, c, a| {
            if a == 0 || x < k[0] || y < k[1] || x >= k[2] || y >= k[3] {
                return;
            }
            let i = (y * w + x) as usize;
            let mut a = a as u32;
            if let Some(m) = &s.path {
                a = a * m.data()[i] as u32 / 255;
            }
            let px = &mut data[i * 4..i * 4 + 4];
            for (d, v) in px.iter_mut().zip([c[0], c[1], c[2], 255]) {
                *d = ((v as u32 * a + *d as u32 * (255 - a) + 127) / 255) as u8;
            }
        },
    );
}

#[cfg(test)]
mod tests {
    use super::*;

    fn rect(l: f32, t: f32, r: f32, b: f32, argb: u32) -> Vec<u8> {
        let mut v = vec![5];
        for x in [l, t, r, b] {
            v.extend(x.to_le_bytes());
        }
        v.extend(argb.to_le_bytes());
        v.push(0);
        v.extend(0f32.to_le_bytes());
        v.push(0);
        v
    }

    #[test]
    fn clip_limits_fill() {
        let mut v = vec![4];
        for x in [0f32, 0.0, 5.0, 10.0] {
            v.extend(x.to_le_bytes());
        }
        v.extend(rect(0.0, 0.0, 10.0, 10.0, 0xffff_0000));
        let mut pm = Pixmap::new(10, 10).unwrap();
        Renderer::default().render(&v, &mut pm);
        assert_eq!(pm.pixel(4, 5).unwrap().red(), 255);
        assert_eq!(pm.pixel(6, 5).unwrap().alpha(), 0);
    }

    #[test]
    fn garbage_is_safe() {
        let mut pm = Pixmap::new(4, 4).unwrap();
        for op in 0..=255u8 {
            Renderer::default().render(&[op, 1, 2, 3, 4, 5, 6, 7, 8, 9], &mut pm);
        }
    }
}

//! Executes display lists recorded by `android.graphics.Canvas` with tiny-skia.
//!
//! The wire format is little-endian and documented in `docs/L5-PLATFORM.md`.

use crate::text;
use std::cell::RefCell;
use std::collections::HashMap;
use std::rc::Rc;
use tiny_skia::{
    BlendMode, Color, FillRule, GradientStop, LinearGradient, Mask, Paint, Path, PathBuilder,
    Pattern, Pixmap, PixmapPaint, PixmapRef, Point, RadialGradient, Rect, Shader, SpreadMode,
    Stroke, Transform,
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
    path: Option<Rc<Mask>>,
    /// The last mask made of both clips, as many things are drawn with the same ones.
    cache: RefCell<Option<([f32; 4], Rc<Mask>)>>,
    /// Multiplies the opacity of everything drawn.
    alpha: f32,
}

/// Pixels below an open layer, to be restored at a state depth.
struct Layer {
    depth: usize,
    below: Pixmap,
    alpha: f32,
    mode: BlendMode,
}

/// Deeper layers are drawn directly, which bounds memory.
const MAX_LAYERS: usize = 8;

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
    // Radii too large shrink together, as Skia does: a huge radius makes a pill, not an ellipse.
    let (w, h) = (r - l, b - t);
    let mut k: f32 = 1.0;
    if rx * 2.0 > w && rx > 0.0 {
        k = k.min(w / (rx * 2.0));
    }
    if ry * 2.0 > h && ry > 0.0 {
        k = k.min(h / (ry * 2.0));
    }
    let (rx, ry) = ((rx * k).max(0.0), (ry * k).max(0.0));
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

/// Blend mode of an `android.graphics.PorterDuff.Mode` ordinal.
fn blend(m: u8) -> BlendMode {
    use BlendMode::*;
    const MODES: [BlendMode; 18] = [
        Clear,
        Source,
        Destination,
        SourceOver,
        DestinationOver,
        SourceIn,
        DestinationIn,
        SourceOut,
        DestinationOut,
        SourceAtop,
        DestinationAtop,
        Xor,
        Darken,
        Lighten,
        Multiply,
        Screen,
        Plus,
        Overlay,
    ];
    MODES.get(m as usize).copied().unwrap_or(SourceOver)
}

fn read_paint<'a>(
    c: &mut Cur,
    images: &'a Images,
    sweep: &'a mut Option<Pixmap>,
) -> Option<(Paint<'a>, Style)> {
    let mut p = Paint {
        anti_alias: true,
        ..Paint::default()
    };
    let argb = c.i32()?;
    p.set_color(color(argb));
    let kind = c.u8()?;
    p.blend_mode = blend(c.u8()?);
    let w = c.f32()?;
    let shader = c.u8()?;
    if shader != 0 {
        let [a, b, d, e, x, y] = c.f()?;
        let ts = Transform::from_row(a, b, d, e, x, y);
        let mode = match c.u8()? {
            1 => SpreadMode::Repeat,
            2 => SpreadMode::Reflect,
            _ => SpreadMode::Pad,
        };
        let s = match shader {
            1 => {
                let [x0, y0, x1, y1] = c.f()?;
                let (a, b) = (Point::from_xy(x0, y0), Point::from_xy(x1, y1));
                LinearGradient::new(a, b, stops(c)?, mode, ts)
            }
            2 => {
                let [x, y, r] = c.f()?;
                let o = Point::from_xy(x, y);
                RadialGradient::new(o, o, r, stops(c)?, mode, ts)
            }
            3 => {
                let [x, y] = c.f()?;
                *sweep = sweep_image(&stops(c)?);
                let half = SWEEP as f32 / 2.0;
                sweep.as_ref().map(|i| {
                    let ts = ts.pre_translate(x - half, y - half);
                    Pattern::new(i.as_ref(), mode, BILINEAR, 1.0, ts)
                })
            }
            _ => {
                let id = c.i32()?;
                images
                    .get(&id)
                    .map(|i| Pattern::new(i.as_ref(), mode, BILINEAR, 1.0, ts))
            }
        };
        // Without its shader a shape would be a block of the paint's colour.
        p.shader = s.unwrap_or(Shader::SolidColor(Color::TRANSPARENT));
        p.shader.apply_opacity((argb as u32 >> 24) as f32 / 255.0);
    }
    let style = match kind {
        0 => Style::Fill,
        1 => Style::Stroke(w),
        _ => Style::Both(w),
    };
    Some((p, style))
}
const BILINEAR: tiny_skia::FilterQuality = tiny_skia::FilterQuality::Bilinear;
const SWEEP: u32 = 512;

fn stops(c: &mut Cur) -> Option<Vec<GradientStop>> {
    let mut v = vec![];
    for _ in 0..c.i32()? {
        let k = color(c.i32()?);
        v.push(GradientStop::new(c.f32()?, k));
    }
    Some(v)
}
/// A picture of a sweep gradient around its middle, drawn as narrow sectors.
fn sweep_image(stops: &[GradientStop]) -> Option<Pixmap> {
    let mut pm = Pixmap::new(SWEEP, SWEEP)?;
    let h = SWEEP as f32 / 2.0;
    let mut lin = Pixmap::new(720, 1)?;
    let p = Paint {
        shader: LinearGradient::new(
            Point::from_xy(0.0, 0.0),
            Point::from_xy(720.0, 0.0),
            stops.to_vec(),
            SpreadMode::Pad,
            Transform::identity(),
        )?,
        ..Paint::default()
    };
    let full = Rect::from_xywh(0.0, 0.0, 720.0, 1.0)?;
    lin.fill_rect(full, &p, Transform::identity(), None);
    for y in 0..SWEEP {
        for x in 0..SWEEP {
            let a = (y as f32 + 0.5 - h).atan2(x as f32 + 0.5 - h);
            let t = a.rem_euclid(std::f32::consts::TAU) / std::f32::consts::TAU;
            let k = lin.pixels()[((t * 720.0) as usize).min(719)];
            pm.pixels_mut()[(y * SWEEP + x) as usize] = k;
        }
    }
    Some(pm)
}

impl Renderer {
    /// Executes a display list. Malformed lists stop early; pixels drawn so far stay.
    pub fn render(&self, list: &[u8], pm: &mut Pixmap) {
        let full = [0.0, 0.0, pm.width() as f32, pm.height() as f32];
        let mut st = vec![State {
            ts: Transform::identity(),
            clip: full,
            path: None,
            cache: RefCell::default(),
            alpha: 1.0,
        }];
        let mut filter = None;
        let mut c = Cur(list);
        let mut layers = vec![];
        while !c.0.is_empty() {
            if self
                .op(&mut c, pm, &mut st, &mut layers, &mut filter)
                .is_none()
            {
                tracing::warn!("malformed display list");
                break;
            }
        }
        while let Some(l) = layers.pop() {
            close_layer(pm, l, None);
        }
    }

    fn op(
        &self,
        c: &mut Cur,
        pm: &mut Pixmap,
        st: &mut Vec<State>,
        layers: &mut Vec<Layer>,
        filter: &mut Option<[f32; 20]>,
    ) -> Option<()> {
        let top = st.len() - 1;
        let mut sweep = None;
        match c.u8()? {
            1 => st.push(st[top].clone()),
            2 => {
                if top > 0 {
                    st.pop();
                    if layers.last().is_some_and(|l| l.depth == top) {
                        let l = layers.pop()?;
                        close_layer(pm, l, st.last());
                    }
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
                let (p, s) = read_paint(c, &self.images, &mut sweep)?;
                let path = Rect::from_ltrb(l, t, r, b).map(PathBuilder::from_rect);
                draw(pm, &st[top], path, p, s);
            }
            6 => {
                let r = c.f()?;
                let [rx, ry] = c.f()?;
                let (p, s) = read_paint(c, &self.images, &mut sweep)?;
                draw(pm, &st[top], round_rect(r, rx, ry), p, s);
            }
            7 => {
                let [l, t, r, b] = c.f()?;
                let (p, s) = read_paint(c, &self.images, &mut sweep)?;
                let path = Rect::from_ltrb(l, t, r, b).and_then(PathBuilder::from_oval);
                draw(pm, &st[top], path, p, s);
            }
            o @ (9 | 15) => {
                let path = read_path(c)?;
                let (p, s) = read_paint(c, &self.images, &mut sweep)?;
                let rule = if o == 15 {
                    FillRule::EvenOdd
                } else {
                    FillRule::Winding
                };
                draw_rule(pm, &st[top], path, p, s, rule);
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
                let tint = c.i32()?;
                let mode = blend(c.u8()?);
                if let Some(i) = self.images.get(&id) {
                    let alpha = alpha * st[top].alpha;
                    if let Some(m) = filter.take() {
                        let i = filtered(i, &m);
                        draw_image(pm, &st[top], i.as_ref(), src, dst, (alpha, mode));
                    } else if tint == 0 {
                        draw_image(pm, &st[top], i.as_ref(), src, dst, (alpha, mode));
                    } else {
                        let i = tinted(i, tint);
                        draw_image(pm, &st[top], i.as_ref(), src, dst, (alpha, mode));
                    }
                }
            }
            12 => {
                let k = color(c.i32()?);
                if st[top].alpha < 1.0 {
                    let mut p = Paint::default();
                    p.set_color(k);
                    let full = Rect::from_xywh(0.0, 0.0, pm.width() as f32, pm.height() as f32);
                    let s = State {
                        ts: Transform::identity(),
                        ..st[top].clone()
                    };
                    draw(pm, &s, full.map(PathBuilder::from_rect), p, Style::Fill);
                } else {
                    pm.fill(k);
                }
            }
            o @ (13 | 17) => {
                let path = read_path(c)?;
                let rule = if o == 17 {
                    FillRule::EvenOdd
                } else {
                    FillRule::Winding
                };
                let s = &mut st[top];
                s.cache = RefCell::default();
                let mut m = match s.path.take() {
                    Some(m) => Rc::unwrap_or_clone(m),
                    None => {
                        let mut m = Mask::new(pm.width(), pm.height())?;
                        m.data_mut().fill(255);
                        m
                    }
                };
                match path {
                    Some(p) => {
                        if !contained(|| m.intersect_path(&p, rule, true, s.ts)) {
                            contained(|| m.intersect_path(&p, rule, false, s.ts));
                        }
                    }
                    None => m.clear(),
                }
                s.path = Some(Rc::new(m));
            }
            16 => {
                let [alpha] = c.f()?;
                let mode = blend(c.u8()?);
                st.push(st[top].clone());
                if layers.len() < MAX_LAYERS {
                    if let Some(p) = Pixmap::new(pm.width(), pm.height()) {
                        layers.push(Layer {
                            depth: top + 1,
                            below: std::mem::replace(pm, p),
                            alpha: alpha * st[top].alpha,
                            mode,
                        });
                        st[top + 1].alpha = 1.0;
                    }
                }
            }
            18 => *filter = Some(c.f()?),
            14 => {
                let [a] = c.f()?;
                st[top].alpha *= a.clamp(0.0, 1.0);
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
    Mask(Rc<Mask>),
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
    if let (Some(m), true) = (&s.path, full) {
        return Clip::Mask(m.clone());
    }
    if let Some((at, m)) = &*s.cache.borrow() {
        if *at == k {
            return Clip::Mask(m.clone());
        }
    }
    let mut m = match &s.path {
        Some(m) => Mask::clone(m),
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
    let m = Rc::new(m);
    *s.cache.borrow_mut() = Some((k, m.clone()));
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

/// The image with its colours put through a 4 by 5 matrix.
fn filtered(i: &Pixmap, m: &[f32; 20]) -> Pixmap {
    let mut o = i.clone();
    for p in o.pixels_mut() {
        let c = p.demultiply();
        let v = [c.red(), c.green(), c.blue(), c.alpha()].map(f32::from);
        let [r, g, b, a] = [0, 5, 10, 15].map(|k| {
            let s: f32 = (0..4).map(|n| m[k + n] * v[n]).sum();
            (s + m[k + 4]).round().clamp(0.0, 255.0) as u8
        });
        *p = tiny_skia::ColorU8::from_rgba(r, g, b, a).premultiply();
    }
    o
}

/// The image's shape in one colour.
fn tinted(i: &Pixmap, argb: i32) -> Pixmap {
    let mut o = i.clone();
    let k = color(argb).premultiply().to_color_u8();
    for p in o.pixels_mut() {
        let a = p.alpha() as u16;
        let m = |v: u8| (v as u16 * a / 255) as u8;
        if let Some(q) = tiny_skia::PremultipliedColorU8::from_rgba(
            m(k.red()),
            m(k.green()),
            m(k.blue()),
            m(k.alpha()),
        ) {
            *p = q;
        }
    }
    o
}

fn draw(pm: &mut Pixmap, s: &State, path: Option<Path>, p: Paint, style: Style) {
    draw_rule(pm, s, path, p, style, FillRule::Winding);
}

/// Runs drawing code. tiny-skia 0.11 panics on some shapes, which must not end the app.
fn contained(f: impl FnOnce()) -> bool {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)).is_ok()
}

/// Draws, and tries again without anti-aliasing if that fails.
fn guarded(p: &mut Paint, mut f: impl FnMut(&Paint)) {
    if !contained(|| f(p)) {
        p.anti_alias = false;
        if !contained(|| f(p)) {
            tracing::warn!("a shape could not be drawn");
        }
    }
}

fn draw_rule(
    pm: &mut Pixmap,
    s: &State,
    path: Option<Path>,
    mut p: Paint,
    style: Style,
    rule: FillRule,
) {
    let Some(path) = path else { return };
    if s.alpha < 1.0 {
        p.shader.apply_opacity(s.alpha);
    }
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
        guarded(&mut p, |p| {
            pm.fill_path(&path, p, rule, s.ts, mask.as_deref())
        });
    }
    if let Some(w) = stroke {
        let st = Stroke {
            width: w.max(0.0),
            ..Stroke::default()
        };
        guarded(&mut p, |p| {
            pm.stroke_path(&path, p, &st, s.ts, mask.as_deref())
        });
    }
}

/// Draws a finished layer over the pixels below it.
fn close_layer(pm: &mut Pixmap, l: Layer, s: Option<&State>) {
    let top = std::mem::replace(pm, l.below);
    let mask = match s.map(|s| clip(pm, s, [0.0, 0.0, pm.width() as f32, pm.height() as f32])) {
        Some(Clip::Skip) => return,
        Some(Clip::Mask(m)) => Some(m),
        _ => None,
    };
    let p = PixmapPaint {
        opacity: l.alpha,
        blend_mode: l.mode,
        ..PixmapPaint::default()
    };
    pm.draw_pixmap(
        0,
        0,
        top.as_ref(),
        &p,
        Transform::identity(),
        mask.as_deref(),
    );
}

/// A rectangle in device space within the clip, if its sides stay on the axes.
fn upright(s: &State, d: Rect) -> Option<Rect> {
    if s.ts.kx != 0.0 || s.ts.ky != 0.0 {
        return None;
    }
    let (r, k) = (d.transform(s.ts)?, s.clip);
    Rect::from_ltrb(
        r.left().max(k[0]),
        r.top().max(k[1]),
        r.right().min(k[2]),
        r.bottom().min(k[3]),
    )
}

fn draw_image(
    pm: &mut Pixmap,
    s: &State,
    i: PixmapRef,
    src: [f32; 4],
    dst: [f32; 4],
    (a, blend_mode): (f32, BlendMode),
) {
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
    let inner = match &mask {
        // Rectangles on the pixel axes need no mask for a rectangular clip.
        Some(_) if s.path.is_none() => upright(s, d),
        _ => None,
    };
    let whole = src == [0.0, 0.0, i.width() as f32, i.height() as f32];
    let ts = Transform::from_row(d.width() / sw, 0.0, 0.0, d.height() / sh, d.left(), d.top());
    if whole && inner.is_none() {
        let p = PixmapPaint {
            opacity: a,
            blend_mode,
            quality,
        };
        pm.draw_pixmap(0, 0, i, &p, s.ts.pre_concat(ts), mask.as_deref());
    } else {
        let p = Paint {
            shader: Pattern::new(
                i,
                SpreadMode::Pad,
                quality,
                a,
                ts.pre_translate(-src[0], -src[1]),
            ),
            blend_mode,
            ..Paint::default()
        };
        match inner {
            Some(r) => {
                let mut p = p;
                p.shader.transform(s.ts);
                p.anti_alias = false;
                pm.fill_rect(r, &p, Transform::identity(), None)
            }
            None => pm.fill_rect(d, &p, s.ts, mask.as_deref()),
        };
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
    let [a, rgb @ ..] = (argb as u32).to_be_bytes();
    let a = (a as f32 * s.alpha).round() as u8;
    let argb = u32::from_be_bytes([a, rgb[0], rgb[1], rgb[2]]) as i32;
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
        v.push(3);
        v.extend(0f32.to_le_bytes());
        v.push(0);
        v
    }

    #[test]
    fn huge_radii_make_pills() {
        // 100 by 20 with radius 1000: semicircle ends of radius 10, as Skia draws it.
        let p = round_rect([0.0, 0.0, 100.0, 20.0], 1000.0, 1000.0).unwrap();
        let pts: Vec<_> = p.points().to_vec();
        assert!(
            pts.iter().any(|q| (q.x - 10.0).abs() < 0.01 && q.y == 0.0),
            "{pts:?}"
        );
        assert!(
            pts.iter().any(|q| (q.x - 90.0).abs() < 0.01 && q.y == 0.0),
            "{pts:?}"
        );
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
    fn layers_blend_and_clear() {
        let mut v = rect(0.0, 0.0, 10.0, 10.0, 0xff00_ff00);
        v.push(16);
        v.extend(1f32.to_le_bytes());
        v.push(3);
        v.extend(rect(0.0, 0.0, 10.0, 10.0, 0xffff_0000));
        let mut hole = rect(5.0, 0.0, 10.0, 10.0, 0xff00_0000);
        hole[22] = 0; // CLEAR
        v.extend(hole);
        v.push(2);
        let mut pm = Pixmap::new(10, 10).unwrap();
        Renderer::default().render(&v, &mut pm);
        assert_eq!(pm.pixel(2, 5).unwrap().red(), 255);
        assert_eq!(pm.pixel(7, 5).unwrap().green(), 255);
    }

    #[test]
    fn panics_are_contained() {
        let mut calls = 0;
        guarded(&mut Paint::default(), |p| {
            calls += 1;
            assert!(!p.anti_alias, "expected by this test");
        });
        assert_eq!(calls, 2);
    }

    #[test]
    fn alpha_is_scoped() {
        let mut v = vec![1, 14];
        v.extend(0.5f32.to_le_bytes());
        v.extend(rect(0.0, 0.0, 5.0, 10.0, 0xffff_0000));
        v.push(2);
        v.extend(rect(5.0, 0.0, 10.0, 10.0, 0xffff_0000));
        let mut pm = Pixmap::new(10, 10).unwrap();
        Renderer::default().render(&v, &mut pm);
        assert!((126..=129).contains(&pm.pixel(2, 5).unwrap().alpha()));
        assert_eq!(pm.pixel(7, 5).unwrap().alpha(), 255);
    }

    #[test]
    fn garbage_is_safe() {
        let mut pm = Pixmap::new(4, 4).unwrap();
        for op in 0..=255u8 {
            Renderer::default().render(&[op, 1, 2, 3, 4, 5, 6, 7, 8, 9], &mut pm);
        }
    }
}

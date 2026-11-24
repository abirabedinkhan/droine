//! Text shaping, measuring and rasterising with cosmic-text.

use cosmic_text::{fontdb, Attrs, Buffer, Color, Family, FontSystem, Metrics, Shaping, SwashCache};
use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};

/// Text style bits shared with `android.graphics.Typeface`.
pub const BOLD: i32 = 1;
/// Monospace family bit.
pub const MONO: i32 = 4;

/// Shapes and draws text. One instance is shared by the UI thread and the renderer.
pub struct TextEngine {
    fonts: FontSystem,
    swash: SwashCache,
    cache: HashMap<(String, u32, i32), Buffer>,
}

/// The process-wide text engine.
pub fn engine() -> &'static Mutex<TextEngine> {
    static E: OnceLock<Mutex<TextEngine>> = OnceLock::new();
    E.get_or_init(|| {
        let mut db = fontdb::Database::new();
        // System fonts provide scripts Roboto lacks, and emoji.
        db.load_system_fonts();
        db.load_font_data(include_bytes!("../../../assets/Roboto.ttf").to_vec());
        Mutex::new(TextEngine {
            fonts: FontSystem::new_with_locale_and_db("en-US".into(), db),
            swash: SwashCache::new(),
            cache: HashMap::new(),
        })
    })
}

impl TextEngine {
    fn shape(&mut self, text: &str, size: f32, flags: i32) -> &Buffer {
        if self.cache.len() > 1024 {
            self.cache.clear();
        }
        let fonts = &mut self.fonts;
        self.cache
            .entry((text.to_owned(), size.to_bits(), flags))
            .or_insert_with(|| {
                let size = size.clamp(1.0, 2000.0);
                let mut b = Buffer::new(fonts, Metrics::new(size, size * 1.2));
                b.set_size(fonts, None, None);
                let family = match flags & MONO {
                    0 => Family::Name("Roboto"),
                    _ => Family::Monospace,
                };
                let line: String = text
                    .chars()
                    .map(|c| if c.is_control() { ' ' } else { c })
                    .collect();
                let attrs = Attrs::new().family(family);
                b.set_text(fonts, &line, attrs, Shaping::Advanced);
                b.shape_until_scroll(fonts, false);
                b
            })
    }

    /// Cumulative advance before each UTF-16 unit, plus the total at the end.
    pub fn advances(&mut self, text: &str, size: f32, flags: i32) -> Vec<f32> {
        let n = text.encode_utf16().count();
        let mut w = vec![0f32; n + 1];
        // Byte offset -> UTF-16 index. Control characters are one byte, like their stand-in.
        let mut at = vec![0usize; text.len() + 1];
        let mut k = 0;
        for (i, c) in text.char_indices() {
            at[i] = k;
            k += c.len_utf16();
        }
        at[text.len()] = n;
        let ascii = text.chars().all(|c| !c.is_control() || c.len_utf8() == 1);
        if ascii {
            for run in self.shape(text, size, flags).layout_runs() {
                for g in run.glyphs {
                    if let Some(s) = at.get(g.start) {
                        w[(*s).min(n)] += g.w;
                    }
                }
            }
        }
        let mut sum = 0.0;
        for x in &mut w {
            let here = *x;
            *x = sum;
            sum += here;
        }
        w
    }

    /// Rasterises `text` with its baseline at (x, y), calling `f(x, y, rgb, alpha)` per pixel.
    pub fn draw(
        &mut self,
        text: &str,
        size: f32,
        flags: i32,
        (x, y): (f32, f32),
        argb: u32,
        mut f: impl FnMut(i32, i32, [u8; 3], u8),
    ) {
        self.shape(text, size, flags);
        let Some(b) = self
            .cache
            .get(&(text.to_owned(), size.to_bits(), flags))
            .cloned()
        else {
            return;
        };
        let base = b.layout_runs().next().map_or(0.0, |r| r.line_y);
        let color = Color(argb);
        // The bundled face is regular only; bold is drawn twice with a small offset.
        let passes = if flags & BOLD != 0 {
            [0.0, (size / 28.0).max(0.5)].to_vec()
        } else {
            vec![0.0]
        };
        for dx in passes {
            let (ox, oy) = ((x + dx).round() as i32, (y - base).round() as i32);
            b.draw(
                &mut self.fonts,
                &mut self.swash,
                color,
                |px, py, w, h, c| {
                    for j in 0..h as i32 {
                        for i in 0..w as i32 {
                            f(ox + px + i, oy + py + j, [c.r(), c.g(), c.b()], c.a());
                        }
                    }
                },
            );
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn advances_grow_and_cover_utf16() {
        let mut e = engine().lock().unwrap();
        let w = e.advances("Hello 😀", 20.0, 0);
        assert_eq!(w.len(), 9);
        assert!(w.windows(2).all(|p| p[1] >= p[0]));
        assert!(w[8] > 40.0);
    }
}

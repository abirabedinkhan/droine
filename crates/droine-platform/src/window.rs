//! The native window (winit + softbuffer) and the headless test driver.

use crate::{host, lock, Event, Wake};
use std::num::NonZeroU32;
use std::rc::Rc;
use tiny_skia::Pixmap;
use winit::application::ApplicationHandler;
use winit::dpi::{LogicalSize, PhysicalPosition};
use winit::event::{ElementState, Ime, MouseButton, MouseScrollDelta, WindowEvent};
use winit::event_loop::{ActiveEventLoop, EventLoop};
use winit::keyboard::{Key, ModifiersState, NamedKey};
use winit::window::{Window, WindowId};

type Surface = softbuffer::Surface<Rc<Window>, Rc<Window>>;

/// Default window size in dp, a common phone portrait size.
pub const SIZE_DP: (u32, u32) = (411, 731);

struct App {
    title: String,
    icon: Option<Pixmap>,
    win: Option<(Rc<Window>, Surface)>,
    pm: Option<Pixmap>,
    pos: PhysicalPosition<f64>,
    down: bool,
    mods: ModifiersState,
    /// The title bar's colour, 0x00RRGGBB, once set.
    bar: Option<u32>,
    webs: crate::web::Webs,
}

/// The colour of the top of the picture: what a phone's status bar would show over it.
fn top_colour(pm: &Pixmap) -> Option<u32> {
    let w = pm.width() as usize;
    let row = pm.pixels().get(..w)?;
    let (mut r, mut g, mut b) = (0usize, 0usize, 0usize);
    for p in row {
        (r, g, b) = (
            r + p.red() as usize,
            g + p.green() as usize,
            b + p.blue() as usize,
        );
    }
    let n = w.max(1);
    Some(((r / n) as u32) << 16 | ((g / n) as u32) << 8 | (b / n) as u32)
}

/// Colours the title bar like the app's status bar area, with dark buttons and text on light.
#[cfg(windows)]
fn colour_bar(w: &Window, rgb: u32) {
    use windows_sys::Win32::Graphics::Dwm::{
        DwmSetWindowAttribute, DWMWA_CAPTION_COLOR, DWMWA_TEXT_COLOR,
    };
    use winit::raw_window_handle::{HasWindowHandle, RawWindowHandle};
    let Ok(h) = w.window_handle() else { return };
    let RawWindowHandle::Win32(h) = h.as_raw() else {
        return;
    };
    let (r, g, b) = (rgb >> 16 & 0xff, rgb >> 8 & 0xff, rgb & 0xff);
    let dark = r * 299 + g * 587 + b * 114 < 128_000;
    w.set_theme(Some(if dark {
        winit::window::Theme::Dark
    } else {
        winit::window::Theme::Light
    }));
    let caption: u32 = b << 16 | g << 8 | r;
    let text: u32 = if dark { 0x00ff_ffff } else { 0 };
    // SAFETY: the handle is this live window's; the values are COLORREFs of the given size.
    unsafe {
        let hwnd = h.hwnd.get() as _;
        DwmSetWindowAttribute(
            hwnd,
            DWMWA_CAPTION_COLOR as u32,
            &caption as *const u32 as _,
            4,
        );
        DwmSetWindowAttribute(hwnd, DWMWA_TEXT_COLOR as u32, &text as *const u32 as _, 4);
    }
}
#[cfg(not(windows))]
fn colour_bar(_: &Window, _: u32) {}

/// Android key code for a named key.
fn key_code(k: &Key) -> Option<i32> {
    Some(match k {
        Key::Named(n) => match n {
            NamedKey::Escape | NamedKey::BrowserBack => 4,
            NamedKey::ArrowUp => 19,
            NamedKey::ArrowDown => 20,
            NamedKey::ArrowLeft => 21,
            NamedKey::ArrowRight => 22,
            NamedKey::Tab => 61,
            NamedKey::Space => 62,
            NamedKey::Enter => 66,
            NamedKey::Backspace => 67,
            NamedKey::Delete => 112,
            NamedKey::Home => 122,
            NamedKey::End => 123,
            NamedKey::PageUp => 92,
            NamedKey::PageDown => 93,
            NamedKey::F1 => 82,   // menu
            NamedKey::F12 => 142, // logs the view tree
            _ => return None,
        },
        Key::Character(s) => {
            let c = s.chars().next()?.to_ascii_lowercase();
            match c {
                'a'..='z' => 29 + c as i32 - 'a' as i32,
                '0'..='9' => 7 + c as i32 - '0' as i32,
                _ => return None,
            }
        }
        _ => return None,
    })
}

impl App {
    fn resize(&mut self) {
        let Some((w, s)) = &mut self.win else { return };
        let z = w.inner_size();
        if let (Some(x), Some(y)) = (NonZeroU32::new(z.width), NonZeroU32::new(z.height)) {
            if let Err(e) = s.resize(x, y) {
                tracing::error!("surface resize: {e}");
                return;
            }
            self.pm = Pixmap::new(z.width, z.height);
            host().set_size(z.width, z.height, w.scale_factor() as f32);
        }
    }

    fn redraw(&mut self) {
        let (Some((_, s)), Some(pm)) = (&mut self.win, &mut self.pm) else {
            return;
        };
        host().paint(pm);
        let Ok(mut b) = s.buffer_mut() else { return };
        for (d, p) in b.iter_mut().zip(pm.pixels()) {
            *d = (p.red() as u32) << 16 | (p.green() as u32) << 8 | p.blue() as u32;
        }
        if let Err(e) = b.present() {
            tracing::error!("present: {e}");
        }
        let top = top_colour(pm);
        if top.is_some() && top != self.bar {
            self.bar = top;
            if let (Some((w, _)), Some(c)) = (&self.win, top) {
                colour_bar(w, c);
            }
        }
    }
}

impl ApplicationHandler<Wake> for App {
    fn resumed(&mut self, el: &ActiveEventLoop) {
        if self.win.is_some() {
            return;
        }
        let icon = self.icon.take().and_then(|p| {
            let (w, h) = (p.width(), p.height());
            let rgba = p
                .pixels()
                .iter()
                .flat_map(|c| {
                    let c = c.demultiply();
                    [c.red(), c.green(), c.blue(), c.alpha()]
                })
                .collect();
            winit::window::Icon::from_rgba(rgba, w, h).ok()
        });
        let attrs = Window::default_attributes()
            .with_title(&self.title)
            .with_window_icon(icon)
            .with_inner_size(LogicalSize::new(SIZE_DP.0, SIZE_DP.1));
        let made = el
            .create_window(attrs)
            .map_err(|e| e.to_string())
            .and_then(|w| {
                let w = Rc::new(w);
                let c = softbuffer::Context::new(w.clone()).map_err(|e| e.to_string())?;
                let s = softbuffer::Surface::new(&c, w.clone()).map_err(|e| e.to_string())?;
                Ok((w, s))
            });
        match made {
            Ok((w, s)) => {
                w.set_ime_allowed(true);
                self.win = Some((w, s));
                self.resize();
            }
            Err(e) => {
                tracing::error!("cannot create window: {e}");
                el.exit();
            }
        }
    }

    fn user_event(&mut self, el: &ActiveEventLoop, w: Wake) {
        match (w, &self.win) {
            (Wake::Frame, Some((w, _))) => w.request_redraw(),
            (Wake::Title(t), Some((w, _))) => w.set_title(&t),
            (Wake::Quit, _) => el.exit(),
            (Wake::Minimize, Some((w, _))) => w.set_minimized(true),
            (Wake::Web(c), Some((w, _))) => {
                let w = w.clone();
                self.webs.handle(&w, c);
            }
            _ => {}
        }
    }

    fn window_event(&mut self, _: &ActiveEventLoop, _: WindowId, e: WindowEvent) {
        let h = host();
        let (x, y) = (self.pos.x as f32, self.pos.y as f32);
        match e {
            WindowEvent::CloseRequested => h.send(Event::close()),
            WindowEvent::Resized(_) | WindowEvent::ScaleFactorChanged { .. } => self.resize(),
            WindowEvent::RedrawRequested => self.redraw(),
            WindowEvent::Focused(f) => h.send(Event::focus(f)),
            WindowEvent::ModifiersChanged(m) => self.mods = m.state(),
            WindowEvent::CursorMoved { position, .. } => {
                self.pos = position;
                if self.down {
                    h.send(Event::touch(
                        2,
                        position.x as f32,
                        position.y as f32,
                        0.0,
                        0.0,
                    ));
                }
            }
            WindowEvent::MouseInput { state, button, .. } => match (button, state) {
                (MouseButton::Left, s) => {
                    self.down = s == ElementState::Pressed;
                    h.send(Event::touch(!self.down as i32, x, y, 0.0, 0.0));
                }
                (MouseButton::Back, s) => {
                    h.send(Event::key((s == ElementState::Released) as i32, 4, 0))
                }
                _ => {}
            },
            WindowEvent::MouseWheel { delta, .. } => {
                let (dx, dy) = match delta {
                    MouseScrollDelta::LineDelta(a, b) => (a, b),
                    MouseScrollDelta::PixelDelta(p) => (p.x as f32 / 48.0, p.y as f32 / 48.0),
                };
                h.send(Event::touch(8, x, y, dx, dy));
            }
            WindowEvent::Ime(Ime::Commit(s)) => h.send(Event::text(&s)),
            WindowEvent::KeyboardInput { event, .. } => {
                let up = event.state == ElementState::Released;
                let m = self.mods;
                let meta = m.shift_key() as i32
                    | (m.alt_key() as i32) << 1
                    | (m.control_key() as i32) << 12;
                if let Some(c) = key_code(&event.logical_key) {
                    h.send(Event::key(up as i32, c, meta));
                }
                if let (false, false, Some(t)) = (up, m.control_key(), &event.text) {
                    if !t.chars().any(char::is_control) {
                        h.send(Event::text(t));
                    }
                }
            }
            _ => {}
        }
    }
}

/// Runs the window on the calling (main) thread until the app quits.
pub fn run(title: String, icon_png: Option<Vec<u8>>, ready: impl FnOnce()) -> Result<(), String> {
    let el = EventLoop::<Wake>::with_user_event()
        .build()
        .map_err(|e| e.to_string())?;
    let proxy = el.create_proxy();
    *lock(&host().wake) = Some(Box::new(move |w| {
        let _ = proxy.send_event(w);
    }));
    ready();
    let mut app = App {
        title,
        icon: icon_png.and_then(|b| Pixmap::decode_png(&b).ok()),
        win: None,
        pm: None,
        pos: PhysicalPosition::new(0.0, 0.0),
        down: false,
        mods: ModifiersState::empty(),
        bar: None,
        webs: Default::default(),
    };
    el.run_app(&mut app).map_err(|e| e.to_string())
}

/// Runs without a window, driven by a script such as
/// `wait:500;tap:100,200;text:hi;key:4;scroll:50,50,-3;shot:out.png;quit`.
pub fn run_headless(script: &str, ready: impl FnOnce()) -> Result<(), String> {
    let h = host();
    let (w, z) = SIZE_DP;
    h.set_size(w, z, 1.0);
    ready();
    let mut pm = Pixmap::new(w, z).ok_or("pixmap")?;
    for cmd in script.split(';').map(str::trim).filter(|s| !s.is_empty()) {
        let (op, arg) = cmd.split_once(':').unwrap_or((cmd, ""));
        let n: Vec<f32> = arg.split(',').filter_map(|s| s.parse().ok()).collect();
        let g = |i: usize| n.get(i).copied().unwrap_or(0.0);
        let nap = |ms: u64| std::thread::sleep(std::time::Duration::from_millis(ms));
        match op {
            "wait" => nap(g(0) as u64),
            "frame" => {
                // Waits for the first frame, up to 30 s.
                for _ in 0..300 {
                    if lock(&h.frame).is_some() {
                        break;
                    }
                    nap(100);
                }
                nap(300);
            }
            "tap" => {
                h.send(Event::touch(0, g(0), g(1), 0.0, 0.0));
                nap(60);
                h.send(Event::touch(1, g(0), g(1), 0.0, 0.0));
                nap(400);
            }
            "down" => h.send(Event::touch(0, g(0), g(1), 0.0, 0.0)),
            "up" => h.send(Event::touch(1, g(0), g(1), 0.0, 0.0)),
            "drag" => {
                h.send(Event::touch(0, g(0), g(1), 0.0, 0.0));
                for i in 1..=10 {
                    let t = i as f32 / 10.0;
                    let x = g(0) + (g(2) - g(0)) * t;
                    let y = g(1) + (g(3) - g(1)) * t;
                    h.send(Event::touch(2, x, y, 0.0, 0.0));
                    nap(16);
                }
                h.send(Event::touch(1, g(2), g(3), 0.0, 0.0));
                nap(400);
            }
            "scroll" => {
                h.send(Event::touch(8, g(0), g(1), 0.0, g(2)));
                nap(300);
            }
            "text" => {
                h.send(Event::text(arg));
                nap(200);
            }
            "key" => {
                h.send(Event::key(0, g(0) as i32, 0));
                h.send(Event::key(1, g(0) as i32, 0));
                nap(300);
            }
            "shot" => {
                h.paint(&mut pm);
                pm.save_png(arg).map_err(|e| e.to_string())?;
            }
            "quit" => h.send(Event::close()),
            _ => return Err(format!("unknown script command: {cmd}")),
        }
    }
    Ok(())
}

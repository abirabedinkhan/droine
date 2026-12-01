//! L5: windows, input, rendering, and the JNI functions behind `dev.droine.host.Native`.
#![warn(missing_docs)]
#![allow(clippy::chunks_exact_to_as_chunks)]

mod audio;
pub mod bridge;
mod gl;
pub mod render;
mod sql;
pub mod text;
mod web;
pub mod window;

use droine_apk::{arsc::Config, Apk};
use render::Renderer;
use std::sync::mpsc::{channel, Receiver, Sender};
use std::sync::{Mutex, OnceLock};
use tiny_skia::Pixmap;

/// Wakes the window thread.
#[derive(Debug, Clone)]
pub enum Wake {
    /// A frame is ready.
    Frame,
    /// Change the window title.
    Title(String),
    /// Close the window and end the process.
    Quit,
    /// Minimise the window, as Android moves a task to the back.
    Minimize,
    /// A command for the web views.
    Web(web::Web),
}

type Waker = Box<dyn Fn(Wake) + Send>;

/// State shared between the JVM threads and the window thread.
pub struct Host {
    events: Sender<Vec<u8>>,
    inbox: Mutex<Receiver<Vec<u8>>>,
    wake: Mutex<Option<Waker>>,
    frame: Mutex<Option<Vec<u8>>>,
    renderer: Mutex<Renderer>,
    apk: Mutex<Apk>,
    config: Mutex<Config>,
    log: Mutex<Option<std::fs::File>>,
}

static HOST: OnceLock<Host> = OnceLock::new();

/// The resource configuration apps see, dark when Windows shows apps dark.
fn config(lang: &str, density: u16, w: u16, h: u16) -> Config {
    let mut c = droine_apk::arsc::Table::host_config(lang, density, w, h);
    if night_now() {
        c.ui_mode = c.ui_mode & !0x30 | 0x20;
    }
    c
}

/// 0: as Windows; 1: day; 2: night, as the app asked (AppCompat's night mode).
static NIGHT_NOW: std::sync::atomic::AtomicU8 = std::sync::atomic::AtomicU8::new(0);
/// True if resources are chosen for night now.
pub fn night_now() -> bool {
    match NIGHT_NOW.load(std::sync::atomic::Ordering::Relaxed) {
        0 => night(),
        k => k == 2,
    }
}
/// Switches resources to day or night for the whole app.
pub fn set_night(on: bool) {
    NIGHT_NOW.store(if on { 2 } else { 1 }, std::sync::atomic::Ordering::Relaxed);
    if let Some(h) = HOST.get() {
        let mut c = lock(&h.config);
        c.ui_mode = c.ui_mode & !0x30 | if on { 0x20 } else { 0x10 };
    }
}

/// True if Windows' setting "Choose your app mode" is Dark. Tests always see light.
pub fn night() -> bool {
    static N: OnceLock<bool> = OnceLock::new();
    *N.get_or_init(|| {
        // DROINE_NIGHT=1 or 0 decides, for tests; otherwise tests are light.
        if let Some(v) = std::env::var_os("DROINE_NIGHT") {
            return v == "1";
        }
        if std::env::var_os("DROINE_HEADLESS").is_some() {
            return false;
        }
        #[cfg(windows)]
        {
            use windows_sys::Win32::System::Registry::{
                RegGetValueW, HKEY_CURRENT_USER, RRF_RT_REG_DWORD,
            };
            let w = |s: &str| s.encode_utf16().chain([0]).collect::<Vec<u16>>();
            let (key, name) = (
                w(r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize"),
                w("AppsUseLightTheme"),
            );
            let (mut v, mut n) = (1u32, 4u32);
            // SAFETY: reads one DWORD into `v`, whose size is passed in `n`.
            let r = unsafe {
                RegGetValueW(
                    HKEY_CURRENT_USER,
                    key.as_ptr(),
                    name.as_ptr(),
                    RRF_RT_REG_DWORD,
                    std::ptr::null_mut(),
                    &mut v as *mut u32 as _,
                    &mut n,
                )
            };
            r == 0 && v == 0
        }
        #[cfg(not(windows))]
        false
    })
}

/// Installs the host state. `log` receives logcat-style lines.
pub fn install(apk: Apk, log: Option<std::fs::File>) {
    let (tx, rx) = channel();
    let cfg = config("en", 160, 411, 731);
    let _ = HOST.set(Host {
        events: tx,
        inbox: Mutex::new(rx),
        wake: Mutex::new(None),
        frame: Mutex::new(None),
        renderer: Mutex::new(Renderer::default()),
        apk: Mutex::new(apk),
        config: Mutex::new(cfg),
        log: Mutex::new(log),
    });
}

/// The installed host.
pub(crate) fn host() -> &'static Host {
    HOST.get().expect("platform::install was not called")
}

/// Asks the window thread to finish.
pub fn quit() {
    host().wake(Wake::Quit);
}

fn lock<T>(m: &Mutex<T>) -> std::sync::MutexGuard<'_, T> {
    // A panic while holding the lock leaves plain data behind, which is still usable.
    m.lock().unwrap_or_else(|e| e.into_inner())
}

impl Host {
    fn send(&self, e: Vec<u8>) {
        let _ = self.events.send(e);
    }
    fn wake(&self, w: Wake) {
        if let Some(f) = &*lock(&self.wake) {
            f(w);
        }
    }
    fn set_size(&self, w: u32, h: u32, scale: f32) {
        let dp = |p: u32| (p as f32 / scale) as u16;
        *lock(&self.config) = config("en", (scale * 160.0) as u16, dp(w), dp(h));
        self.send(Event::resize(w, h, scale));
    }
    fn paint(&self, pm: &mut Pixmap) {
        let f = lock(&self.frame).clone();
        if let Some(f) = f {
            lock(&self.renderer).render(&f, pm);
        }
    }
}

/// Encodes events for `dev.droine.host.Native.nextEvent`.
pub(crate) struct Event;
impl Event {
    fn make(kind: u8, ints: &[i32], floats: &[f32], text: &str) -> Vec<u8> {
        let mut v = vec![kind];
        ints.iter().for_each(|i| v.extend(i.to_le_bytes()));
        floats.iter().for_each(|f| v.extend(f.to_le_bytes()));
        v.extend(text.as_bytes());
        v
    }
    /// 1: action, x, y, scroll x, scroll y.
    pub fn touch(action: i32, x: f32, y: f32, dx: f32, dy: f32) -> Vec<u8> {
        Self::make(1, &[action], &[x, y, dx, dy], "")
    }
    /// 2: action, Android key code, meta state.
    pub fn key(action: i32, code: i32, meta: i32) -> Vec<u8> {
        Self::make(2, &[action, code, meta], &[], "")
    }
    /// 3: committed text.
    pub fn text(s: &str) -> Vec<u8> {
        Self::make(3, &[], &[], s)
    }
    /// 4: width, height, density.
    pub fn resize(w: u32, h: u32, scale: f32) -> Vec<u8> {
        Self::make(4, &[w as i32, h as i32], &[scale], "")
    }
    /// 5: window closed by the user.
    pub fn close() -> Vec<u8> {
        vec![5]
    }
    /// 7: web view id, what happened, a number, and text (see `web::send`).
    pub fn web(id: i32, what: i32, extra: i32, text: &str) -> Vec<u8> {
        Self::make(7, &[id, what, extra], &[], text)
    }
    /// 6: focus gained or lost.
    pub fn focus(on: bool) -> Vec<u8> {
        vec![6, on as u8]
    }
}

/// Asks the user a Yes/No question in a native dialog. Headless runs answer no.
#[cfg(windows)]
fn prompt(title: &str, msg: &str) -> bool {
    use windows_sys::Win32::UI::WindowsAndMessaging as w;
    if std::env::var_os("DROINE_HEADLESS").is_some() {
        return false;
    }
    let z = |s: &str| s.encode_utf16().chain([0]).collect::<Vec<u16>>();
    let (t, m) = (z(title), z(msg));
    let style = w::MB_YESNO | w::MB_ICONQUESTION | w::MB_SETFOREGROUND | w::MB_DEFBUTTON2;
    // SAFETY: both strings are NUL-terminated and outlive the call; no owner window is passed.
    unsafe { w::MessageBoxW(std::ptr::null_mut(), m.as_ptr(), t.as_ptr(), style) == w::IDYES }
}

/// No prompt backend on this platform: deny.
#[cfg(not(windows))]
fn prompt(_: &str, _: &str) -> bool {
    false
}

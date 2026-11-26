//! Web pages inside apps: an Android WebView is shown as a WebView2 child window (through wry)
//! placed over the view's area. The window thread owns the web views; Java sends commands and
//! receives page events.

use crate::{host, Event};
use std::collections::HashMap;
use std::sync::OnceLock;
use winit::window::Window;
use wry::dpi::{PhysicalPosition, PhysicalSize};
use wry::{PageLoadEvent, Rect, WebContext, WebView, WebViewBuilder};

/// A command for the window thread.
#[derive(Debug, Clone)]
pub enum Web {
    /// Shows a new web view at x, y, width, height.
    Open(i32, [i32; 4], bool),
    Bounds(i32, [i32; 4], bool),
    Url(i32, String),
    Html(i32, String),
    /// Runs a script; a callback id of 0 or more gets the result back.
    Eval(i32, String, i32),
    Close(i32),
}

/// Message a page sends when Esc is pressed in it.
const BACK: &str = "droine:back";
/// Script in every page: Esc goes to the app as the back key.
const ESC: &str = "document.addEventListener('keydown',function(e){if(e.key==='Escape'){window.ipc.postMessage('droine:back');}},true);";

/// Folder for the web views' data (cookies, cache), set once by Java.
pub(crate) static DATA: OnceLock<String> = OnceLock::new();

/// Page events for Java: 0 started, 1 finished, 2 message from a page, 3 script result,
/// 4 navigation to another app (refused here), 5 title.
fn send(id: i32, what: i32, extra: i32, text: &str) {
    host().send(Event::web(id, what, extra, text));
}

#[derive(Default)]
pub(crate) struct Webs {
    views: HashMap<i32, WebView>,
    ctx: Option<WebContext>,
}

fn rect(b: [i32; 4]) -> Rect {
    Rect {
        position: PhysicalPosition::new(b[0], b[1]).into(),
        size: PhysicalSize::new(b[2].max(1) as u32, b[3].max(1) as u32).into(),
    }
}

/// Addresses a web view shows itself; others belong to apps (tel:, intent:, market:, ...).
fn web_scheme(url: &str) -> bool {
    let s = url.split(':').next().unwrap_or("").to_ascii_lowercase();
    matches!(
        s.as_str(),
        "http" | "https" | "about" | "data" | "blob" | "file" | "javascript"
    )
}

impl Webs {
    pub(crate) fn handle(&mut self, w: &Window, cmd: Web) {
        match cmd {
            Web::Open(id, b, visible) => {
                let ctx = self
                    .ctx
                    .get_or_insert_with(|| WebContext::new(DATA.get().map(Into::into)));
                let built = WebViewBuilder::new_with_web_context(ctx)
                    .with_bounds(rect(b))
                    .with_visible(visible)
                    .with_url("about:blank")
                    .with_devtools(false)
                    // Esc in a page is the back key, as everywhere else in Droine.
                    .with_initialization_script(ESC)
                    .with_ipc_handler(move |r| {
                        if r.body() == BACK {
                            host().send(Event::key(0, 4, 0));
                            host().send(Event::key(1, 4, 0));
                        } else {
                            send(id, 2, 0, r.body());
                        }
                    })
                    .with_on_page_load_handler(move |e, url| {
                        send(
                            id,
                            if matches!(e, PageLoadEvent::Started) {
                                0
                            } else {
                                1
                            },
                            0,
                            &url,
                        )
                    })
                    .with_document_title_changed_handler(move |t| send(id, 5, 0, &t))
                    .with_navigation_handler(move |url| {
                        if web_scheme(&url) {
                            return true;
                        }
                        send(id, 4, 0, &url);
                        false
                    })
                    .build_as_child(w);
                match built {
                    Ok(v) => {
                        self.views.insert(id, v);
                    }
                    Err(e) => tracing::warn!("web view: {e}"),
                }
            }
            Web::Bounds(id, b, visible) => {
                if let Some(v) = self.views.get(&id) {
                    let _ = v.set_bounds(rect(b));
                    let _ = v.set_visible(visible);
                }
            }
            Web::Url(id, url) => {
                if let Some(v) = self.views.get(&id) {
                    if let Err(e) = v.load_url(&url) {
                        tracing::warn!("web view: {e}");
                    }
                }
            }
            Web::Html(id, html) => {
                if let Some(v) = self.views.get(&id) {
                    let _ = v.load_html(&html);
                }
            }
            Web::Eval(id, js, cb) => {
                if let Some(v) = self.views.get(&id) {
                    if cb >= 0 {
                        let _ = v.evaluate_script_with_callback(&js, move |r| send(id, 3, cb, &r));
                    } else {
                        let _ = v.evaluate_script(&js);
                    }
                }
            }
            Web::Close(id) => {
                self.views.remove(&id);
            }
        }
    }
}

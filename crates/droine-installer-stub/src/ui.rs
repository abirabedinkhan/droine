//! Minimal Win32 user interface. The only unsafe code in the installer.

use std::path::PathBuf;
use windows_sys::Win32::Foundation::{HWND, MAX_PATH};
use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
use windows_sys::Win32::UI::Controls as c;
use windows_sys::Win32::UI::Shell::{SHGetFolderPathW, CSIDL_DESKTOPDIRECTORY};
use windows_sys::Win32::UI::WindowsAndMessaging as w;

fn z(s: &str) -> Vec<u16> {
    s.encode_utf16().chain([0]).collect()
}

fn show(title: &str, text: &str, style: u32) -> i32 {
    let (t, m) = (z(title), z(text));
    // SAFETY: both strings are NUL-terminated and outlive the call; a null owner is allowed.
    unsafe { w::MessageBoxW(std::ptr::null_mut(), m.as_ptr(), t.as_ptr(), style) }
}

/// Yes/No question.
pub fn ask(title: &str, text: &str) -> bool {
    show(title, text, w::MB_YESNO | w::MB_ICONQUESTION) == w::IDYES
}

/// Message with an OK button.
pub fn message(title: &str, text: &str, error: bool) {
    let icon = if error {
        w::MB_ICONERROR
    } else {
        w::MB_ICONINFORMATION
    };
    show(title, text, w::MB_OK | icon);
}

/// The user's desktop folder (may be redirected, e.g. to OneDrive).
pub fn desktop() -> Option<PathBuf> {
    let mut b = [0u16; MAX_PATH as usize];
    // SAFETY: the buffer holds MAX_PATH characters as the API requires; other handles may be null.
    let r = unsafe {
        SHGetFolderPathW(
            std::ptr::null_mut(),
            CSIDL_DESKTOPDIRECTORY as i32,
            std::ptr::null_mut(),
            0,
            b.as_mut_ptr(),
        )
    };
    let n = b.iter().position(|x| *x == 0)?;
    (r == 0).then(|| PathBuf::from(String::from_utf16_lossy(&b[..n])))
}

/// A small window with a progress bar.
pub struct Progress {
    win: HWND,
    bar: HWND,
    last: usize,
}

impl Progress {
    pub fn new(title: &str) -> Self {
        let icc = c::INITCOMMONCONTROLSEX {
            dwSize: std::mem::size_of::<c::INITCOMMONCONTROLSEX>() as u32,
            dwICC: c::ICC_PROGRESS_CLASS,
        };
        let (t, frame, cls) = (z(title), z("#32770"), z("msctls_progress32"));
        let null = std::ptr::null_mut;
        // SAFETY: all strings are NUL-terminated and outlive the calls, the window classes are
        // system classes, and the handles are destroyed in Drop on the same thread.
        unsafe {
            c::InitCommonControlsEx(&icc);
            let inst = GetModuleHandleW(std::ptr::null());
            let x = (w::GetSystemMetrics(w::SM_CXSCREEN) - 420) / 2;
            let y = (w::GetSystemMetrics(w::SM_CYSCREEN) - 110) / 2;
            let win = w::CreateWindowExW(
                0,
                frame.as_ptr(),
                t.as_ptr(),
                w::WS_OVERLAPPED | w::WS_CAPTION | w::WS_VISIBLE,
                x,
                y,
                420,
                110,
                null(),
                null(),
                inst,
                std::ptr::null(),
            );
            let bar = w::CreateWindowExW(
                0,
                cls.as_ptr(),
                std::ptr::null(),
                w::WS_CHILD | w::WS_VISIBLE,
                20,
                24,
                364,
                22,
                win,
                null(),
                inst,
                std::ptr::null(),
            );
            w::SendMessageW(bar, c::PBM_SETRANGE32, 0, 1000);
            Self { win, bar, last: 0 }
        }
    }

    /// Updates the bar and handles pending window messages.
    pub fn set(&mut self, p: f32) {
        let v = (p * 1000.0) as usize;
        if v == self.last {
            return;
        }
        self.last = v;
        // SAFETY: `bar` is a live window of this thread and `msg` is a plain output struct.
        unsafe {
            w::SendMessageW(self.bar, c::PBM_SETPOS, v, 0);
            let mut msg = std::mem::zeroed::<w::MSG>();
            while w::PeekMessageW(&mut msg, std::ptr::null_mut(), 0, 0, w::PM_REMOVE) != 0 {
                w::TranslateMessage(&msg);
                w::DispatchMessageW(&msg);
            }
        }
    }
}

impl Drop for Progress {
    fn drop(&mut self) {
        // SAFETY: the window was created by this thread and is destroyed once.
        unsafe {
            w::DestroyWindow(self.win);
        }
    }
}

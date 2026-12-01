//! Reports of faults in Droine's own code while it serves a call from native app code, which
//! otherwise end the process without a word: which host function ran, the address it could not
//! read, and the guest code that called it.

use std::cell::Cell;

thread_local! {
    /// The host function running for the guest on this thread, and its caller (lr); 0 if none.
    static HOOK: Cell<(u64, u64, u64, u64)> = const { Cell::new((0, 0, 0, 0)) };
}

/// The host call running on this thread.
pub type Call = (u64, u64, u64, u64);
/// Notes the host function about to run (hook address, lr, x0, x1); returns the one it runs
/// within, as host functions may call back into the guest.
pub fn enter(hook: u64, lr: u64, x0: u64, x1: u64) -> Call {
    HOOK.with(|h| h.replace((hook, lr, x0, x1)))
}
/// Notes that the host function ended.
pub fn leave(outer: Call) {
    HOOK.with(|h| h.set(outer));
}

/// Installs the handler once.
#[cfg(windows)]
pub fn install() {
    use windows_sys::Win32::System::Diagnostics::Debug::AddVectoredExceptionHandler;
    static ONCE: std::sync::Once = std::sync::Once::new();
    // SAFETY: the handler only reads the exception record and thread-local state.
    ONCE.call_once(|| unsafe {
        AddVectoredExceptionHandler(0, Some(on_fault));
    });
}
#[cfg(not(windows))]
pub fn install() {}

/// Start and end of droine-host's image: faults elsewhere (the JVM's own) are not ours.
#[cfg(windows)]
fn image() -> (u64, u64) {
    use windows_sys::Win32::System::LibraryLoader::GetModuleHandleW;
    static I: std::sync::OnceLock<(u64, u64)> = std::sync::OnceLock::new();
    *I.get_or_init(|| {
        // SAFETY: the module's own image is mapped and starts with valid PE headers.
        unsafe {
            let base = GetModuleHandleW(std::ptr::null()) as u64;
            if base == 0 {
                return (0, 0);
            }
            let pe = base + *((base + 0x3c) as *const u32) as u64;
            let size = *((pe + 24 + 56) as *const u32) as u64;
            (base, base + size)
        }
    })
}

#[cfg(windows)]
unsafe extern "system" fn on_fault(
    p: *mut windows_sys::Win32::System::Diagnostics::Debug::EXCEPTION_POINTERS,
) -> i32 {
    const ACCESS_VIOLATION: i32 = 0xC000_0005_u32 as i32;
    const CONTINUE_SEARCH: i32 = 0;
    // SAFETY: Windows passes valid records to vectored handlers.
    let (r, ctx) = unsafe { (&*(*p).ExceptionRecord, &*(*p).ContextRecord) };
    if r.ExceptionCode != ACCESS_VIOLATION {
        return CONTINUE_SEARCH;
    }
    let (start, end) = image();
    let rip = ctx.Rip;
    if !(start..end).contains(&rip) {
        return CONTINUE_SEARCH;
    }
    let (hook, lr, x0, x1) = HOOK.with(|h| h.get());
    if hook == 0 {
        return CONTINUE_SEARCH;
    }
    crate::libc::rt_log(
        7,
        "droine-native",
        &format!(
            "host fault in {} at droine-host+{:#x}, address {:#x}; x0={:#x} x1={:#x}; called from {}",
            crate::libc::hook_name(hook),
            rip - start,
            r.ExceptionInformation[1],
            x0,
            x1,
            crate::bridge::place(lr)
        ),
    );
    CONTINUE_SEARCH
}

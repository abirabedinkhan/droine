//! L4: runs ARM native libraries: AArch64, and 32-bit ARM in [`a32`].
//!
//! [`cpu`] interprets guest code, [`elf`] loads shared objects, [`libc`] replaces the system
//! libraries and [`jni`] connects the guest with the JVM. See `docs/L4-NATIVE.md`.
#![warn(missing_docs)]
#![allow(clippy::chunks_exact_to_as_chunks)]

pub mod a32;
pub mod bridge;
pub mod cpu;
pub mod elf;
mod events;
mod extra;
mod fault;
pub mod files;
pub mod fmt;
mod fork;
mod gl;
mod jit;
pub mod jni;
pub mod libc;
mod net;
mod opensl;
pub mod rt;
mod signals;
mod simd;
mod vk;
mod window;

use droine_common::Unsupported;

/// The ABI Droine prefers.
pub const ABI: &str = "arm64-v8a";

/// The ABI whose libraries Droine runs for an app that ships `abis`: arm64-v8a, else 32-bit
/// ARM. None if there is none of them.
pub fn choose_abi(abis: &[String]) -> Option<&'static str> {
    [ABI, a32::ABIS[0], a32::ABIS[1]]
        .into_iter()
        .find(|x| abis.iter().any(|a| a == x))
}

/// Explains why an app's native libraries cannot run, or `None` if they can be tried.
pub fn check_abis(abis: &[String]) -> Option<Unsupported> {
    if abis.is_empty() || choose_abi(abis).is_some() {
        return None;
    }
    Some(Unsupported {
        api: "native libraries".into(),
        reason: format!(
            "app ships only {}; Droine executes arm64-v8a, armeabi-v7a and armeabi libraries",
            abis.join(", ")
        ),
        tracking_doc: "docs/L4-NATIVE.md".into(),
    })
}

/// Reports imported functions that will fail if called.
pub fn missing_symbols(libs: &[Vec<u8>]) -> Vec<Unsupported> {
    elf::missing(libs)
        .into_iter()
        .map(|s| Unsupported {
            api: format!("native function {s}"),
            reason: "not implemented".into(),
            tracking_doc: "docs/L4-NATIVE.md".into(),
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn abi_choice() {
        let v = |l: &[&str]| l.iter().map(|s| s.to_string()).collect::<Vec<_>>();
        assert_eq!(check_abis(&[]), None);
        assert_eq!(check_abis(&v(&["arm64-v8a", "armeabi-v7a"])), None);
        assert_eq!(check_abis(&v(&["armeabi-v7a"])), None);
        assert_eq!(choose_abi(&v(&["armeabi", "x86", "mips"])), Some("armeabi"));
        assert_eq!(
            choose_abi(&v(&["armeabi-v7a", "arm64-v8a"])),
            Some("arm64-v8a")
        );
        assert!(check_abis(&v(&["x86", "mips"])).is_some());
    }

    #[test]
    fn libc_image_parses() {
        // The synthetic libc the host presents at LIBC_PATH must read back through the same
        // ELF parser protection libraries use, with its functions among the exports.
        let file = libc::libc_file();
        let (_, exports) = elf::symbols(&file).expect("libc image is a valid AArch64 object");
        for want in ["malloc", "free", "dlsym", "pthread_create", "open"] {
            assert!(exports.iter().any(|s| s == want), "libc exports {want}");
        }
    }

    #[test]
    fn rejects_garbage() {
        assert!(elf::symbols(b"\x7fELF").is_err());
        let mut b = vec![0u8; 64];
        b[..6].copy_from_slice(b"\x7fELF\x02\x01");
        b[16] = 3;
        b[18] = 62;
        assert_eq!(elf::symbols(&b), Err("not an AArch64 object"));
    }
}

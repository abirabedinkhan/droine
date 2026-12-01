//! L4: runs AArch64 native libraries.
//!
//! [`cpu`] interprets guest code, [`elf`] loads shared objects, [`libc`] replaces the system
//! libraries and [`jni`] connects the guest with the JVM. See `docs/L4-NATIVE.md`.
#![warn(missing_docs)]
#![allow(clippy::chunks_exact_to_as_chunks)]

pub mod bridge;
pub mod cpu;
pub mod elf;
mod events;
mod extra;
mod fault;
pub mod files;
pub mod fmt;
mod jit;
pub mod jni;
pub mod libc;
mod net;
mod opensl;
pub mod rt;
mod simd;
mod window;

use droine_common::Unsupported;

/// The ABI Droine executes.
pub const ABI: &str = "arm64-v8a";

/// Explains why an app's native libraries cannot run, or `None` if they can be tried.
pub fn check_abis(abis: &[String]) -> Option<Unsupported> {
    if abis.is_empty() || abis.iter().any(|a| a == ABI) {
        return None;
    }
    Some(Unsupported {
        api: "native libraries".into(),
        reason: format!(
            "app ships only {}; Droine executes {ABI} libraries",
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
        assert!(check_abis(&v(&["armeabi-v7a"])).is_some());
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

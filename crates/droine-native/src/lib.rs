//! L4: native library support checks and ELF inspection.
//!
//! The loader itself is not implemented; see `docs/L4-NATIVE.md`.
#![forbid(unsafe_code)]
#![warn(missing_docs)]

use droine_common::Unsupported;

/// Explains why an app's native libraries cannot run, or `None` if it ships none.
pub fn check_abis(abis: &[String]) -> Option<Unsupported> {
    if abis.is_empty() {
        return None;
    }
    let reason = if abis.iter().any(|a| a == "x86_64") {
        "app ships x86_64 native libraries; the L4 ELF loader is not implemented yet".into()
    } else {
        format!(
            "app ships only {}; ARM binary translation is out of scope for v1",
            abis.join(", ")
        )
    };
    Some(Unsupported {
        api: "native libraries".into(),
        reason,
        tracking_doc: "docs/L4-NATIVE.md".into(),
    })
}

/// Facts read from an ELF header.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Elf {
    /// `e_machine`.
    pub machine: u16,
    /// Number of program headers.
    pub program_headers: u16,
}

/// Reads an ELF64 little-endian shared object header.
pub fn parse_elf(b: &[u8]) -> Result<Elf, Unsupported> {
    let bad = |r: &str| Unsupported::new("ELF", r);
    if b.len() < 64 || !b.starts_with(b"\x7fELF") {
        return Err(bad("not an ELF file"));
    }
    if b[4] != 2 || b[5] != 1 {
        return Err(bad("only 64-bit little-endian objects are supported"));
    }
    let u16at = |p: usize| u16::from_le_bytes([b[p], b[p + 1]]);
    if u16at(16) != 3 {
        return Err(bad("not a shared object"));
    }
    Ok(Elf {
        machine: u16at(18),
        program_headers: u16at(56),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn arm_only_message() {
        let e = check_abis(&["arm64-v8a".into()]).unwrap();
        assert_eq!(
            e.reason,
            "app ships only arm64-v8a; ARM binary translation is out of scope for v1"
        );
        assert_eq!(check_abis(&[]), None);
    }

    #[test]
    fn elf_header() {
        let mut b = vec![0u8; 64];
        b[..6].copy_from_slice(b"\x7fELF\x02\x01");
        b[16] = 3;
        b[18] = 62;
        assert_eq!(parse_elf(&b).unwrap().machine, 62);
        assert!(parse_elf(&b[..63]).is_err());
    }
}

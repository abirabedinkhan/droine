//! Runs the same Rust code natively and as 32-bit ARM code (Thumb-2 and A32) and compares the
//! results. A separate test binary: a process runs libraries of one width.
use droine_native::{a32, elf};
use std::path::PathBuf;

#[path = "../../../tests/native/kernels.rs"]
mod kernels;

fn check(lib: &str) {
    let dir = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../.tools/guest");
    let so = dir.join(lib);
    if !so.exists() {
        eprintln!("skipped: run `cargo xtask guest` first");
        return;
    }
    let m = elf::load(&so).unwrap_or_else(|e| panic!("{e}"));
    assert!(m.arm32);
    let f = m.syms["droine_kernel"] as u32;
    let mut bad = vec![];
    for i in 0..kernels::COUNT {
        for seed in [1u64, 0x9e37_79b9_7f4a_7c15, 77_777_777_777] {
            let want = kernels::kernel(i, seed);
            // (u32 i, u64 seed): seed in r2:r3.
            match a32::cpu().call64(f, &[i, 0, seed as u32, (seed >> 32) as u32]) {
                Ok(got) if got == want => {}
                r => bad.push(format!("kernel {i} seed {seed:#x}: {r:x?}, want {want:x}")),
            }
        }
    }
    assert!(bad.is_empty(), "{lib}:\n{}", bad.join("\n"));
    let n = 300_000u64;
    let t = std::time::Instant::now();
    a32::cpu()
        .call64(m.syms["droine_spin"] as u32, &[n as u32, (n >> 32) as u32])
        .unwrap();
    let s = t.elapsed().as_secs_f64();
    eprintln!("{lib}: {:.1} million loop iterations/s", n as f64 / s / 1e6);
}

#[test]
fn all() {
    // One test: the libraries share the process.
    check("libguest32_t2_o3.so");
    check("libguest32_a32_o3.so");
    check("libguest32_t2_o0.so");
}

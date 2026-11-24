//! Runs the same Rust code natively and as AArch64 code and compares the results.
use droine_native::{elf, rt};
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
    let f = m.syms["droine_kernel"];
    let mut bad = vec![];
    for i in 0..kernels::COUNT {
        for seed in [1u64, 0x9e37_79b9_7f4a_7c15, 77_777_777_777] {
            let want = kernels::kernel(i, seed);
            match rt::cpu().call(f, &[i as u64, seed]) {
                Ok(got) if got == want => {}
                r => bad.push(format!("kernel {i} seed {seed:#x}: {r:x?}, want {want:x}")),
            }
        }
    }
    assert!(bad.is_empty(), "{lib}:\n{}", bad.join("\n"));
    let n = 300_000;
    let t = std::time::Instant::now();
    rt::cpu().call(m.syms["droine_spin"], &[n]).unwrap();
    let s = t.elapsed().as_secs_f64();
    eprintln!("{lib}: {:.1} million loop iterations/s", n as f64 / s / 1e6);
}

#[test]
fn optimised() {
    check("libguest_o3.so");
}

#[test]
fn unoptimised() {
    check("libguest_o0.so");
}

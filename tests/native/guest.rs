//! Guest library for the differential test.
#[path = "kernels.rs"]
mod kernels;

#[no_mangle]
pub extern "C" fn droine_kernel(i: u32, seed: u64) -> u64 {
    kernels::kernel(i, seed)
}

/// A busy loop for speed measurements.
#[no_mangle]
pub extern "C" fn droine_spin(n: u64) -> u64 {
    let mut x = 1u64;
    for i in 0..n {
        x = std::hint::black_box(x.wrapping_mul(6364136223846793005).wrapping_add(i) ^ (x >> 7));
    }
    x
}

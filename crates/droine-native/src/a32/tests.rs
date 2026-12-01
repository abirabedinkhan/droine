use super::*;

/// Places code words in guest memory; returns its address.
fn code(words: &[u32]) -> u32 {
    let p = mem::map(4096, 4096);
    for (i, w) in words.iter().enumerate() {
        crate::rt::write(p as u64 + 4 * i as u64, &w.to_le_bytes());
    }
    p
}
fn thumb(halves: &[u16]) -> u32 {
    let p = mem::map(4096, 4096);
    for (i, h) in halves.iter().enumerate() {
        crate::rt::write(p as u64 + 2 * i as u64, &h.to_le_bytes());
    }
    p | 1
}

#[test]
fn arm_and_thumb_functions_return() {
    assert!(activate());
    // mov r0, #5; add r0, r0, r1; bx lr
    let f = code(&[0xe3a0_0005, 0xe080_0001, 0xe12f_ff1e]);
    assert_eq!(cpu().call(f, &[0, 37]), Ok(42));
    // movs r0, #7; adds r0, r0, r1; bx lr
    let g = thumb(&[0x2007, 0x1840, 0x4770]);
    assert_eq!(cpu().call(g, &[0, 3]), Ok(10));
}

#[test]
fn thumb2_and_conditions() {
    assert!(activate());
    // cmp r0, r1; ite lt; movlt r0, r1; addge.w r0, r0, #0x100; bx lr
    let f = thumb(&[0x4288, 0xbfb4, 0x4608, 0xf500, 0x7080, 0x4770]);
    assert_eq!(cpu().call(f, &[1, 9]), Ok(9));
    assert_eq!(cpu().call(f, &[10, 9]), Ok(0x10a));
    // A32: umull r2, r3, r0, r1; mov r0, r3; bx lr
    let g = code(&[0xe083_2190, 0xe1a0_0003, 0xe12f_ff1e]);
    assert_eq!(cpu().call(g, &[0xffff_ffff, 0xffff_ffff]), Ok(0xffff_fffe));
}

#[test]
fn host_functions_from_32_bit_code() {
    assert!(activate());
    let strlen = libc::symbol("strlen").unwrap();
    let s = mem::cstring(b"droine");
    // push {lr}; blx r2; pop {pc}
    let f = code(&[0xe52d_e004, 0xe12f_ff32, 0xe49d_f004]);
    assert_eq!(cpu().call(f, &[s, 0, strlen]), Ok(6));
    let sn = libc::symbol("snprintf").unwrap();
    let buf = mem::malloc(64, 8, true);
    let fmt_ = mem::cstring(b"%d-%s-%lld-%.1f");
    let mut c = cpu();
    let n = c
        .call(
            sn,
            &[buf, 64, fmt_, (-5i32) as u32, s, 7, 0, 3, 0, 0x4004_0000],
        )
        .unwrap();
    assert_eq!(crate::rt::cstr(buf as u64), "-5-droine-12884901888-2.5");
    assert_eq!(n, 25);
}

//! Translated code must do exactly what the interpreter does: random instructions of each
//! class run through both from the same state, and registers, flags, memory and traps must match.

use super::*;

struct Rng(u64);
impl Rng {
    fn next(&mut self) -> u64 {
        self.0 ^= self.0 << 13;
        self.0 ^= self.0 >> 7;
        self.0 ^= self.0 << 17;
        self.0
    }
    fn u32(&mut self) -> u32 {
        self.next() as u32
    }
    fn below(&mut self, n: u64) -> u64 {
        self.next() % n
    }
}

const CODE_WORDS: usize = 4096;
const MID: usize = CODE_WORDS / 2;
const DATA: usize = 256 << 10;

struct Bench {
    code: Vec<u32>,
    data: Vec<u8>,
}
impl Bench {
    fn new() -> Bench {
        Bench {
            code: vec![0; CODE_WORDS],
            data: vec![0; DATA],
        }
    }
    fn at(&self) -> u64 {
        self.code.as_ptr() as u64 + 4 * MID as u64
    }
    fn mid(&self) -> u64 {
        (self.data.as_ptr() as u64 + DATA as u64 / 2) & !15
    }
}

fn state(r: &mut Rng, b: &Bench) -> Cpu {
    let mut c = Cpu::default();
    for x in &mut c.x {
        *x = match r.below(4) {
            0 => r.below(256),
            1 => r.next() as u32 as u64,
            _ => r.next(),
        };
    }
    for v in &mut c.v {
        *v = (r.next() as u128) << 64 | r.next() as u128;
    }
    c.nzcv = [0, 1, 2, 3].map(|_| r.below(2) == 1);
    c.sp = b.mid();
    c.tp = r.next();
    c.pc = b.at();
    c
}

fn same(a: &Cpu, b: &Cpu, what: &str) {
    assert_eq!(a.x, b.x, "x registers after {what}");
    assert_eq!(a.sp, b.sp, "sp after {what}");
    assert_eq!(a.pc, b.pc, "pc after {what}");
    assert_eq!(a.nzcv, b.nzcv, "flags after {what}");
    assert_eq!(a.v, b.v, "vector registers after {what}");
    assert_eq!(a.tp, b.tp, "tp after {what}");
}

/// Runs `words` at the bench from `start` in both engines and compares.
fn check(b: &mut Bench, words: &[u32], start: &Cpu) {
    b.code.fill(0);
    b.code[MID..MID + words.len()].copy_from_slice(words);
    let what = words
        .iter()
        .map(|w| format!("{w:#010x}"))
        .collect::<Vec<_>>()
        .join(" ");
    let init = b.data.clone();

    let end = start.pc + 4 * words.len() as u64;
    let inside = |pc: u64| pc >= start.pc && pc < end;
    let mut i = start.clone();
    let mut ri = Ok(());
    for _ in 0..words.len() {
        ri = i.step();
        if ri.is_err() || !inside(i.pc) {
            break;
        }
    }
    let di = b.data.clone();
    b.data.copy_from_slice(&init);

    flush();
    let mut j = start.clone();
    let mut rj = Ok(());
    for _ in 0..words.len() {
        rj = run(&mut j);
        if rj.is_err() || !inside(j.pc) {
            break;
        }
    }
    assert_eq!(ri, rj, "result of {what}");
    if ri.is_ok() {
        same(&i, &j, &what);
    } else {
        // After a trap only the registers written before it are defined alike.
        assert_eq!(i.x, j.x, "x registers after trapping {what}");
    }
    assert!(di == b.data, "memory after {what}");
}

/// Random words with `fixed` bits forced to `value`.
fn word(r: &mut Rng, fixed: u32, value: u32) -> u32 {
    r.u32() & !fixed | value
}
/// Small branch displacements, so that targets stay in the bench.
fn near(r: &mut Rng, w: u32) -> u32 {
    let d = |r: &mut Rng, bits: u32| ((r.below(600) as i64 - 300) as u32) & ((1 << bits) - 1);
    if w & 0x7c00_0000 == 0x1400_0000 {
        w & !0x03ff_ffff | d(r, 26)
    } else if w & 0x7e00_0000 == 0x3600_0000 {
        w & !(0x3fff << 5) | d(r, 14) << 5
    } else if w & 0x7e00_0000 == 0x3400_0000 || w & 0xff00_0000 == 0x5400_0000 {
        w & !(0x7_ffff << 5) | d(r, 19) << 5
    } else {
        w
    }
}

#[test]
fn data_processing() {
    let mut r = Rng(0x9e37_79b9_7f4a_7c15);
    let mut b = Bench::new();
    for _ in 0..6000 {
        let w = if r.below(2) == 0 {
            word(&mut r, 0x1c00_0000, 0x1000_0000)
        } else {
            word(&mut r, 0x0e00_0000, 0x0a00_0000)
        };
        let s = state(&mut r, &b);
        check(&mut b, &[w], &s);
    }
}

#[test]
fn sequences() {
    let mut r = Rng(0x1234_5678_9abc_def1);
    let mut b = Bench::new();
    for _ in 0..1500 {
        let n = 2 + r.below(12) as usize;
        let ws: Vec<u32> = (0..n)
            .map(|_| {
                if r.below(2) == 0 {
                    word(&mut r, 0x1c00_0000, 0x1000_0000)
                } else {
                    word(&mut r, 0x0e00_0000, 0x0a00_0000)
                }
            })
            .collect();
        let s = state(&mut r, &b);
        check(&mut b, &ws, &s);
    }
}

#[test]
fn loads_and_stores() {
    let mut r = Rng(0xdead_beef_cafe_f00d);
    let mut b = Bench::new();
    for k in 0..6000 {
        let mut w = word(&mut r, 1 << 25 | 1 << 27, 1 << 27);
        // Base x1 (or sp), index x2.
        let base = if r.below(4) == 0 { 31 } else { 1 };
        w = w & !(31 << 5) | base << 5;
        w = w & !(31 << 16) | 2 << 16;
        if w & 0x3b00_0000 == 0x1800_0000 {
            w = w & !(0x7_ffff << 5) | (((r.below(600) as i64 - 300) as u32) & 0x7_ffff) << 5;
        }
        let mut s = state(&mut r, &b);
        s.x[1] = if k % 20 == 0 { 0x10 } else { b.mid() };
        s.x[2] = r.below(256);
        for (i, v) in b.data.iter_mut().enumerate() {
            *v = (i as u8).wrapping_mul(31).wrapping_add(k as u8);
        }
        check(&mut b, &[w], &s);
    }
}

#[test]
fn branches() {
    let mut r = Rng(0x0bad_c0de_1234_5678);
    let mut b = Bench::new();
    let mut tried = 0;
    while tried < 5000 {
        let w0 = word(&mut r, 0x1c00_0000, 0x1400_0000);
        let w = near(&mut r, w0);
        // No system calls or exception generation; no clocks, which differ between two runs.
        if w & 0xff00_0000 == 0xd400_0000 || matches!(w & 0xffff_ffe0, 0xd53b_e040 | 0xd53b_e020) {
            continue;
        }
        // Not MSR to system registers other than the few the interpreter models.
        if w & 0xfff0_0000 == 0xd510_0000 && w & 0xffff_ffe0 != 0xd51b_d040 {
            continue;
        }
        tried += 1;
        let s = state(&mut r, &b);
        check(&mut b, &[w], &s);
    }
}

#[test]
fn chained_loop() {
    // x0 = 0; x1 = 1000; loop: add x0, x0, x1; subs x1, x1, #1; b.ne loop; then udf.
    let mut b = Bench::new();
    let words = [
        0xd280_0000,
        0xd280_7d01,
        0x8b01_0000,
        0xf100_0421,
        0x54ff_ffc1,
    ];
    let mut r = Rng(7);
    let s = state(&mut r, &b);
    b.code.fill(0);
    b.code[MID..MID + words.len()].copy_from_slice(&words);
    flush();
    let mut j = s.clone();
    let end = s.pc + 4 * words.len() as u64;
    while j.pc != end {
        run(&mut j).unwrap();
    }
    assert_eq!(j.x[0], 500_500);
    assert_eq!(j.x[1], 0);
}

/// `cargo test --release -p droine-native speed -- --ignored --nocapture`
#[test]
#[ignore]
fn speed() {
    // x1 = 50M; loop: add x0, x0, x1; eor x2, x2, x0, lsl #3; subs x1, x1, #1; b.ne loop
    let mut b = Bench::new();
    let words = [
        0xd280_0000,
        0xd2a0_5f41,
        0xf2803c01,
        0x8b01_0000,
        0xca00_0c42,
        0xf100_0421,
        0x54ff_ffa1,
    ];
    b.code.fill(0);
    b.code[MID..MID + words.len()].copy_from_slice(&words);
    let mut r = Rng(1);
    let s = state(&mut r, &b);
    let end = s.pc + 4 * words.len() as u64;
    let t = std::time::Instant::now();
    let mut i = s.clone();
    while i.pc != end {
        i.step().unwrap();
    }
    let ti = t.elapsed();
    flush();
    let t = std::time::Instant::now();
    let mut j = s.clone();
    while j.pc != end {
        run(&mut j).unwrap();
    }
    let tj = t.elapsed();
    assert_eq!((i.x[0], i.x[2]), (j.x[0], j.x[2]));
    println!(
        "interpreter {ti:?}, translated {tj:?}: {:.1}x",
        ti.as_secs_f64() / tj.as_secs_f64()
    );
}

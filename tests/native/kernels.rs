// Computations run both natively and as AArch64 code; results must match bit for bit.
// Compiled into the guest library by `cargo xtask guest` and included by the host test.
use std::collections::{BTreeMap, HashMap};
use std::fmt::Write as _;
use std::hint::black_box;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Condvar, Mutex};

#[allow(dead_code)]
pub const COUNT: u32 = 16;

struct Rng(u64);
impl Rng {
    fn next(&mut self) -> u64 {
        self.0 ^= self.0 << 13;
        self.0 ^= self.0 >> 7;
        self.0 ^= self.0 << 17;
        self.0
    }
}
fn mix(h: u64, v: u64) -> u64 {
    (h ^ v).wrapping_mul(0x100_0000_01b3).rotate_left(23)
}
fn bytes(r: &mut Rng, n: usize) -> Vec<u8> {
    (0..n).map(|_| r.next() as u8).collect()
}
macro_rules! lanes {
    ($h:ident, $r:ident, $t:ty) => {{
        let a: Vec<$t> = (0..67).map(|_| $r.next() as $t).collect();
        let b: Vec<$t> = (0..67).map(|_| $r.next() as $t).collect();
        let (a, b) = (black_box(a), black_box(b));
        let mut o = vec![0 as $t; 67];
        macro_rules! op {
            ($f:expr) => {{
                let f = $f;
                for i in 0..67 {
                    o[i] = f(a[i], b[i]);
                }
                for x in black_box(&o) {
                    $h = mix($h, *x as u64);
                }
            }};
        }
        op!(|x: $t, y: $t| x.wrapping_add(y));
        op!(|x: $t, y: $t| x.wrapping_mul(y));
        op!(|x: $t, y: $t| x.saturating_add(y));
        op!(|x: $t, y: $t| x.saturating_sub(y));
        op!(|x: $t, y: $t| x.max(y) ^ x.min(y));
        op!(|x: $t, y: $t| x.abs_diff(y) as $t);
        op!(|x: $t, y: $t| if x > y { x & !y } else { x | y });
        op!(|x: $t, y: $t| x.wrapping_shl(y as u32) ^ x.wrapping_shr(y as u32));
        op!(|x: $t, y: $t| (x.count_ones() + y.leading_zeros() + x.trailing_zeros()) as $t);
        op!(|x: $t, _: $t| x.reverse_bits() ^ x.swap_bytes());
        op!(|x: $t, y: $t| x
            .checked_div(y)
            .unwrap_or(1)
            .wrapping_add(x.checked_rem(y).unwrap_or(2)));
        $h = mix($h, o.iter().fold(0u64, |s, x| s.wrapping_add(*x as u64)));
        $h = mix($h, *o.iter().max().unwrap() as u64);
        $h = mix($h, *o.iter().min().unwrap() as u64);
    }};
}
macro_rules! floats {
    ($h:ident, $r:ident, $t:ty) => {{
        let a: Vec<$t> = (0..67).map(|_| ($r.next() as i32 as $t) / 1024.0).collect();
        let b: Vec<$t> = (0..67)
            .map(|_| ($r.next() as i16 as $t) / 64.0 + 0.5)
            .collect();
        let (a, b) = (black_box(a), black_box(b));
        let mut o = vec![0 as $t; 67];
        macro_rules! op {
            ($f:expr) => {{
                let f = $f;
                for i in 0..67 {
                    o[i] = f(a[i], b[i]);
                }
                for x in black_box(&o) {
                    $h = mix($h, x.to_bits() as u64);
                }
            }};
        }
        op!(|x: $t, y: $t| x + y * 2.0);
        op!(|x: $t, y: $t| x / y - 1.5);
        op!(|x: $t, y: $t| x.abs().sqrt() - y.abs());
        op!(|x: $t, y: $t| x.max(y) - x.min(y));
        op!(|x: $t, _: $t| x.floor() + x.ceil() * 3.0 - x.trunc() + x.round());
        op!(|x: $t, y: $t| x.mul_add(y, 1.25));
        op!(|x: $t, y: $t| if x < y { -x } else { x.copysign(y) });
        op!(|x: $t, y: $t| (x as i32).wrapping_add(y as i64 as i32) as $t);
        op!(|x: $t, y: $t| (x as u32 as u64 + y as u8 as u64 + x as u64) as $t);
        for (x, y) in a.iter().zip(&b) {
            let c = x.partial_cmp(y).map_or(9, |c| c as i8 as u64);
            $h = mix($h, (*x as f32 as f64 as i64 as u64) ^ c);
        }
    }};
}
fn sha256(d: &[u8]) -> [u32; 8] {
    let mut pr = vec![];
    let mut n = 2u32;
    while pr.len() < 64 {
        if (2..n)
            .take_while(|k| k * k <= n)
            .all(|k| !n.is_multiple_of(k))
        {
            pr.push(n);
        }
        n += 1;
    }
    let frac = |x: f64| ((x - x.floor()) * 4294967296.0) as u32;
    let cbrt = |n: u32| {
        let mut x = n as f64 / 3.0 + 1.0;
        for _ in 0..60 {
            x -= (x * x * x - n as f64) / (3.0 * x * x);
        }
        x
    };
    let k: Vec<u32> = pr.iter().map(|p| frac(cbrt(*p))).collect();
    let mut h: Vec<u32> = pr[..8].iter().map(|p| frac((*p as f64).sqrt())).collect();
    let mut m = d.to_vec();
    m.push(0x80);
    while m.len() % 64 != 56 {
        m.push(0);
    }
    m.extend((d.len() as u64 * 8).to_be_bytes());
    for c in m.chunks(64) {
        let mut w: Vec<u32> = c
            .chunks(4)
            .map(|b| u32::from_be_bytes(b.try_into().unwrap()))
            .collect();
        for i in 16..64 {
            let (a, b) = (w[i - 15], w[i - 2]);
            let s0 = a.rotate_right(7) ^ a.rotate_right(18) ^ (a >> 3);
            let s1 = b.rotate_right(17) ^ b.rotate_right(19) ^ (b >> 10);
            w.push(
                w[i - 16]
                    .wrapping_add(s0)
                    .wrapping_add(w[i - 7])
                    .wrapping_add(s1),
            );
        }
        let mut v = h.clone();
        for i in 0..64 {
            let s1 = v[4].rotate_right(6) ^ v[4].rotate_right(11) ^ v[4].rotate_right(25);
            let t1 = v[7]
                .wrapping_add(s1)
                .wrapping_add((v[4] & v[5]) ^ (!v[4] & v[6]))
                .wrapping_add(k[i])
                .wrapping_add(w[i]);
            let s0 = v[0].rotate_right(2) ^ v[0].rotate_right(13) ^ v[0].rotate_right(22);
            let t2 = s0.wrapping_add((v[0] & v[1]) ^ (v[0] & v[2]) ^ (v[1] & v[2]));
            v.rotate_right(1);
            v[4] = v[4].wrapping_add(t1);
            v[0] = t1.wrapping_add(t2);
        }
        for i in 0..8 {
            h[i] = h[i].wrapping_add(v[i]);
        }
    }
    h.try_into().unwrap()
}
fn text(r: &mut Rng) -> u64 {
    let mut h = 1;
    let mut s = String::new();
    for _ in 0..50 {
        let (a, b) = (r.next(), f64::from_bits(r.next() & 0x47ff_ffff_ffff_ffff));
        write!(s, "{a:x}|{:e}|{b:.3}|{:>9}|é{:?};", b, a as i16, b as f32).unwrap();
    }
    for t in s.split(';') {
        let k = t.bytes().fold(7, |a, b| a * 31 % 65521 + b as u64);
        h = mix(h, t.len() as u64 ^ k);
    }
    for t in s.split('|') {
        h = mix(h, t.parse::<f64>().unwrap_or(0.5).to_bits());
    }
    h
}
fn threads(seed: u64) -> u64 {
    let n = Arc::new(AtomicU64::new(seed));
    let m = Arc::new((Mutex::new(0u64), Condvar::new()));
    let t: Vec<_> = (0..4)
        .map(|k| {
            let (n, m) = (n.clone(), m.clone());
            std::thread::spawn(move || {
                for i in 0..500 {
                    n.fetch_add(i * k, Ordering::SeqCst);
                    *m.0.lock().unwrap() += 1;
                }
                m.1.notify_all();
                let mut g = m.0.lock().unwrap();
                while *g < 2000 {
                    g = m.1.wait(g).unwrap();
                }
                *g
            })
        })
        .collect();
    let mut h = 2;
    for x in t {
        h = mix(h, x.join().unwrap());
    }
    mix(h, n.load(Ordering::SeqCst))
}

pub fn kernel(i: u32, seed: u64) -> u64 {
    let mut r = Rng(seed | 1);
    let mut h = 0xcbf2_9ce4_8422_2325u64;
    match i {
        0 => {
            lanes!(h, r, u8);
            lanes!(h, r, i8);
        }
        1 => {
            lanes!(h, r, u16);
            lanes!(h, r, i16);
        }
        2 => {
            lanes!(h, r, u32);
            lanes!(h, r, i32);
        }
        3 => {
            lanes!(h, r, u64);
            lanes!(h, r, i64);
        }
        4 => floats!(h, r, f32),
        5 => floats!(h, r, f64),
        6 => {
            for x in sha256(&bytes(&mut r, 1000)) {
                h = mix(h, x as u64);
            }
        }
        7 => {
            let mut v: Vec<u64> = (0..500).map(|_| r.next() % 1000).collect();
            v.sort_unstable();
            v.dedup();
            for x in v {
                h = mix(h, x);
            }
        }
        8 => {
            let mut m = HashMap::new();
            for _ in 0..500 {
                *m.entry(r.next() % 97).or_insert(0u64) += r.next() % 10;
            }
            let m: BTreeMap<_, _> = m.into_iter().collect();
            for (k, v) in m {
                h = mix(mix(h, k), v);
            }
        }
        9 => h = text(&mut r),
        10 => {
            // u8 and i8 dot products and a matrix product.
            let (a, b) = (bytes(&mut r, 1024), bytes(&mut r, 1024));
            let d: i32 = a
                .iter()
                .zip(&b)
                .map(|(x, y)| *x as i8 as i32 * *y as i8 as i32)
                .sum();
            let e: u64 = a.iter().zip(&b).map(|(x, y)| x.abs_diff(*y) as u64).sum();
            h = mix(mix(h, d as u64), e);
            let mut o = [[0f32; 16]; 16];
            for (y, row) in o.iter_mut().enumerate() {
                for (x, c) in row.iter_mut().enumerate() {
                    for k in 0..16 {
                        *c += a[y * 16 + k] as f32 * b[k * 16 + x] as f32;
                    }
                }
            }
            for x in o.iter().flatten() {
                h = mix(h, x.to_bits() as u64);
            }
        }
        11 => {
            for _ in 0..200 {
                let (a, b) = (r.next() as u128 * r.next() as u128, r.next() as u128 | 1);
                h = mix(mix(h, (a / b) as u64), (a % b) as u64);
                h = mix(h, (a as i128 >> (b % 127) as u32) as u64);
                h = mix(h, (a as f64).to_bits());
                h = mix(h, (b as i64 as i128 * -7 % 1001) as u64);
            }
        }
        12 => h = threads(seed),
        13 => {
            let s: String = (0..300)
                .map(|_| char::from_u32((r.next() % 0x2fff) as u32).unwrap_or('x'))
                .collect();
            let u: Vec<u16> = s.encode_utf16().collect();
            assert_eq!(String::from_utf16(&u).unwrap(), s);
            for b in s.to_uppercase().bytes().rev() {
                h = mix(h, b as u64);
            }
            let mut v = bytes(&mut r, 256);
            v.reverse();
            v.rotate_left(37);
            for w in v.chunks(16) {
                let mut z = [0u8; 16];
                for i in 0..16 {
                    z[i] = w[15 - i] ^ w[(i * 7) % 16];
                }
                h = mix(h, u128::from_le_bytes(z) as u64);
            }
        }
        14 => {
            thread_local!(static T: std::cell::Cell<u64> = const { std::cell::Cell::new(5) });
            T.with(|t| t.set(seed & 0xff));
            let o = std::thread::spawn(|| T.with(|t| t.get())).join().unwrap();
            h = mix(mix(h, o), T.with(|t| t.get()));
            let d: Vec<Box<dyn Fn(u64) -> u64>> = vec![
                Box::new(|x| x.wrapping_add(1)),
                Box::new(move |x| x ^ seed),
                Box::new(|x| x.rotate_left(3)),
            ];
            for k in 0..30 {
                h = mix(h, d[k % 3](h));
            }
        }
        _ => {
            let mut p = [0f64; 4];
            for k in 0..400 {
                let t = k as f64 * 0.01;
                p[0] += t * t;
                p[1] = p[1] * 0.99 + t;
                p[2] -= 1.0 / (t + 1.0);
                p[3] = (p[3] + t).rem_euclid(1.5);
            }
            for x in p {
                h = mix(h, x.to_bits());
            }
        }
    }
    h
}

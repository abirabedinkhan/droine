//! zlib, wide-character parsing, address conversion, and functions that report failure because
//! their subsystem is missing.

use crate::cpu::{Cpu, Trap};
use crate::fmt::{parse_float, parse_int, wide};
use crate::libc::{leak, Entry};
use crate::rt::{bytes, cstr, errno, read, write};
use flate2::{Compress, Compression, Decompress, FlushCompress, FlushDecompress, Status};
use std::collections::HashMap;
use std::net::{Ipv4Addr, Ipv6Addr};
use std::sync::{Mutex, OnceLock};

type R = Result<(), Trap>;

enum Z {
    In(Decompress, i32),
    Out(Compress, i32, u32),
}
fn streams() -> std::sync::MutexGuard<'static, HashMap<u64, Z>> {
    static S: OnceLock<Mutex<HashMap<u64, Z>>> = OnceLock::new();
    S.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
fn ret(c: &mut Cpu, v: i64) -> R {
    c.x[0] = v as u64;
    Ok(())
}
/// Fails with an errno value.
fn fail(c: &mut Cpu, e: i32) -> R {
    errno(e);
    ret(c, -1)
}
/// Window bits: negative raw, above 15 gzip or automatic.
fn inflater(bits: i32) -> Decompress {
    match bits {
        b if b < 0 => Decompress::new(false),
        b if b >= 40 => Decompress::new(true),
        b if b > 15 => Decompress::new_gzip(15),
        _ => Decompress::new(true),
    }
}
fn deflater(level: i32, bits: i32) -> Compress {
    let l = if (0..=9).contains(&level) {
        Compression::new(level as u32)
    } else {
        Compression::default()
    };
    match bits {
        b if b < 0 => Compress::new(l, false),
        b if b > 15 => Compress::new_gzip(l, 15),
        _ => Compress::new(l, true),
    }
}
fn init(c: &mut Cpu, z: Z) -> R {
    let p = c.x[0];
    for o in [16, 40, 48] {
        write(p + o, &0u64.to_le_bytes());
    }
    streams().insert(p, z);
    ret(c, 0)
}
fn run(c: &mut Cpu) -> R {
    let (p, flush) = (c.x[0], c.x[1]);
    let (ni, ai): (u64, u32) = (read(p), read(p + 8));
    let (no, ao): (u64, u32) = (read(p + 24), read(p + 32));
    let input = bytes(ni, ai as usize);
    let mut out = vec![0u8; ao as usize];
    let mut s = streams();
    let Some(z) = s.get_mut(&p) else {
        return ret(c, -2);
    };
    // Automatic header detection (window bits 32 and up): pick gzip by its magic.
    if let Z::In(d, b) = z {
        if *b >= 40 && d.total_in() == 0 && input.starts_with(&[0x1f, 0x8b]) {
            *z = Z::In(Decompress::new_gzip(15), 31);
        }
    }
    let (r, di, dout) = match z {
        Z::In(d, _) => {
            let (i0, o0) = (d.total_in(), d.total_out());
            let f = if flush == 4 {
                FlushDecompress::Finish
            } else {
                FlushDecompress::Sync
            };
            let r = d.decompress(&input, &mut out, f).map_err(|_| ());
            (r, d.total_in() - i0, d.total_out() - o0)
        }
        Z::Out(d, ..) => {
            let (i0, o0) = (d.total_in(), d.total_out());
            let f = match flush {
                0 => FlushCompress::None,
                1 => FlushCompress::Partial,
                2 => FlushCompress::Sync,
                3 => FlushCompress::Full,
                _ => FlushCompress::Finish,
            };
            let r = d.compress(&input, &mut out, f).map_err(|_| ());
            (r, d.total_in() - i0, d.total_out() - o0)
        }
    };
    write(no, &out[..dout as usize]);
    write(p, &(ni + di).to_le_bytes());
    write(p + 8, &(ai - di as u32).to_le_bytes());
    write(p + 16, &(read::<u64>(p + 16) + di).to_le_bytes());
    write(p + 24, &(no + dout).to_le_bytes());
    write(p + 32, &(ao - dout as u32).to_le_bytes());
    write(p + 40, &(read::<u64>(p + 40) + dout).to_le_bytes());
    ret(
        c,
        match r {
            Ok(Status::StreamEnd) => 1,
            Ok(_) if di == 0 && dout == 0 => -5,
            Ok(_) => 0,
            Err(()) => -3,
        },
    )
}
fn end(c: &mut Cpu) -> R {
    let r = streams().remove(&c.x[0]).is_some();
    ret(c, if r { 0 } else { -2 })
}
fn reset(c: &mut Cpu) -> R {
    let mut s = streams();
    let Some(z) = s.get_mut(&c.x[0]) else {
        return ret(c, -2);
    };
    *z = match z {
        Z::In(_, b) => Z::In(inflater(*b), *b),
        Z::Out(_, b, l) => Z::Out(deflater(*l as i32, *b), *b, *l),
    };
    let p = c.x[0];
    write(p + 16, &0u64.to_le_bytes());
    write(p + 40, &0u64.to_le_bytes());
    ret(c, 0)
}
fn compress(c: &mut Cpu, level: u32) -> R {
    let (d, dl, s, n) = (c.x[0], c.x[1], c.x[2], c.x[3] as usize);
    let cap: u64 = read(dl);
    let mut out = vec![0; cap as usize];
    let mut z = Compress::new(Compression::new(level), true);
    let r = z.compress(&bytes(s, n), &mut out, FlushCompress::Finish);
    if !matches!(r, Ok(Status::StreamEnd)) {
        return ret(c, -5);
    }
    write(d, &out[..z.total_out() as usize]);
    write(dl, &z.total_out().to_le_bytes());
    ret(c, 0)
}
fn crc(c: &mut Cpu, poly: u32) -> R {
    if c.x[1] == 0 {
        return ret(c, 0);
    }
    let mut v = !(c.x[0] as u32);
    for b in bytes(c.x[1], c.x[2] as u32 as usize) {
        v ^= b as u32;
        for _ in 0..8 {
            v = v >> 1 ^ if v & 1 != 0 { poly } else { 0 };
        }
    }
    ret(c, !v as i64)
}
fn adler(c: &mut Cpu) -> R {
    if c.x[1] == 0 {
        return ret(c, 1);
    }
    let (mut a, mut b) = (c.x[0] as u32 & 0xffff, c.x[0] as u32 >> 16);
    for x in bytes(c.x[1], c.x[2] as u32 as usize) {
        a = (a + x as u32) % 65521;
        b = (b + a) % 65521;
    }
    ret(c, (b << 16 | a) as i64)
}
fn wcs_int(c: &mut Cpu) -> R {
    let (p, end) = (c.x[0], c.x[1]);
    let s = wide(p);
    let (v, n) = parse_int(s.as_bytes(), c.x[2] as u32);
    if end != 0 {
        write(end, &(p + 4 * n as u64).to_le_bytes());
    }
    c.x[0] = v as u64;
    Ok(())
}
fn wcs_float(c: &mut Cpu) -> f64 {
    let (p, end) = (c.x[0], c.x[1]);
    let s = wide(p);
    let (v, n) = parse_float(s.as_bytes());
    if end != 0 {
        write(end, &(p + 4 * n as u64).to_le_bytes());
    }
    v
}
fn class(c: &mut Cpu, f: fn(char) -> bool) -> R {
    let r = char::from_u32(c.x[0] as u32).is_some_and(f);
    ret(c, r as i64)
}
fn pton(c: &mut Cpu) -> R {
    let (s, d) = (cstr(c.x[1]), c.x[2]);
    match c.x[0] {
        2 => match s.parse::<Ipv4Addr>() {
            Ok(a) => write(d, &a.octets()),
            Err(_) => return ret(c, 0),
        },
        10 => match s.parse::<Ipv6Addr>() {
            Ok(a) => write(d, &a.octets()),
            Err(_) => return ret(c, 0),
        },
        _ => return fail(c, 97),
    }
    ret(c, 1)
}
fn ntop(c: &mut Cpu) -> R {
    let s = match c.x[0] {
        2 => Ipv4Addr::from(read::<[u8; 4]>(c.x[1])).to_string(),
        10 => Ipv6Addr::from(read::<[u8; 16]>(c.x[1])).to_string(),
        _ => {
            errno(97);
            return ret(c, 0);
        }
    };
    if s.len() as u64 >= c.x[3] {
        errno(28);
        return ret(c, 0);
    }
    write(c.x[2], s.as_bytes());
    write(c.x[2] + s.len() as u64, &[0]);
    let d = c.x[2];
    ret(c, d as i64)
}
/// POSIX dirname: the directory part of a path, written back into the buffer.
fn dirname(c: &mut Cpu) -> R {
    if c.x[0] == 0 {
        let p = leak(".");
        return ret(c, p as i64);
    }
    let s = cstr(c.x[0]);
    let trimmed = s.trim_end_matches('/');
    let dir = match trimmed.rfind('/') {
        Some(0) => "/",
        Some(i) => &trimmed[..i],
        None => ".",
    };
    let mut bytes = dir.as_bytes().to_vec();
    bytes.push(0);
    write(c.x[0], &bytes);
    ret(c, c.x[0] as i64)
}
fn no_process(c: &mut Cpu) -> R {
    no_programs("new processes");
    fail(c, 1) // EPERM
}
/// Says once why terminals and child processes fail: Droine runs an app's libraries inside the
/// app, and has no Linux processes to run programs (a shell, Termux's packages) in.
pub fn no_programs(what: &str) {
    static SAID: std::sync::Once = std::sync::Once::new();
    SAID.call_once(|| {
        crate::libc::rt_log(
            5,
            "droine",
            &format!("Unsupported: {what}: Droine cannot run Linux programs, only an app's own libraries (see docs/L4-NATIVE.md)"),
        )
    });
}

/// Function table.
#[rustfmt::skip]
pub const TABLE: &[Entry] = &[
    ("inflateInit_", |c| init(c, Z::In(inflater(15), 15))), ("inflateInit2_", |c| { let b = c.x[1] as i32; init(c, Z::In(inflater(b), b)) }),
    ("deflateInit_", |c| { let l = c.x[1] as i32; init(c, Z::Out(deflater(l, 15), 15, l as u32)) }), ("deflateInit2_", |c| { let (l, b) = (c.x[1] as i32, c.x[3] as i32); init(c, Z::Out(deflater(l, b), b, l as u32)) }),
    ("inflate", run), ("deflate", run), ("inflateEnd", end), ("deflateEnd", end), ("inflateReset", reset), ("deflateReset", reset),
    ("compress", |c| compress(c, 6)), ("compress2", |c| { let l = c.x[4] as u32; compress(c, l.min(9)) }), ("compressBound", |c| { let n = c.x[0]; ret(c, (n + (n >> 12) + (n >> 14) + (n >> 25) + 64) as i64) }),
    // deflateBound(strm, n): zlib's bound with room for a gzip header.
    ("deflateBound", |c| { let n = c.x[1]; ret(c, (n + (n >> 12) + (n >> 14) + (n >> 25) + 64) as i64) }),
    ("crc32", |c| crc(c, 0xedb8_8320)), ("adler32", adler), ("zlibVersion", |c| { let p = leak("1.2.13"); ret(c, p as i64) }),
    ("__pthread_cleanup_push", |c| { let (p, f, a) = (c.x[0], c.x[1], c.x[2]); write(p + 8, &f.to_le_bytes()); write(p + 16, &a.to_le_bytes()); Ok(()) }),
    ("__pthread_cleanup_pop", |c| { let (p, run) = (c.x[0], c.x[1] as u32); if run != 0 { let (f, a): (u64, u64) = (read(p + 8), read(p + 16)); c.call(f, &[a])?; } Ok(()) }),
    ("pthread_attr_getschedpolicy", |c| { write(c.x[1], &0u32.to_le_bytes()); ret(c, 0) }), ("pthread_attr_getdetachstate", |c| { write(c.x[1], &0u32.to_le_bytes()); ret(c, 0) }),
    ("pthread_attr_getschedparam", |c| { write(c.x[1], &0u32.to_le_bytes()); ret(c, 0) }),
    ("getitimer", |c| { if c.x[1] != 0 { for i in 0..4 { write(c.x[1] + i * 4, &0u32.to_le_bytes()); } } ret(c, 0) }),
    ("if_indextoname", |c| { write(c.x[1], b"eth0\0"); ret(c, c.x[1] as i64) }),
    ("dirname", dirname),
    ("wcstol", wcs_int), ("wcstoll", wcs_int), ("wcstoul", wcs_int), ("wcstoull", wcs_int),
    ("wcstod", |c| { let v = wcs_float(c); c.v[0] = v.to_bits() as u128; Ok(()) }), ("wcstof", |c| { let v = wcs_float(c); c.v[0] = (v as f32).to_bits() as u128; Ok(()) }), ("wcstold", |c| { let v = wcs_float(c); c.v[0] = crate::fmt::f64_to_quad(v); Ok(()) }),
    ("nan", |c| { c.v[0] = f64::NAN.to_bits() as u128; Ok(()) }), ("nanf", |c| { c.v[0] = f32::NAN.to_bits() as u128; Ok(()) }),
    ("iswalpha_l", |c| class(c, char::is_alphabetic)), ("iswblank_l", |c| class(c, |x| x == ' ' || x == '\t')), ("iswcntrl_l", |c| class(c, char::is_control)), ("iswdigit_l", |c| class(c, |x| x.is_ascii_digit())), ("iswlower_l", |c| class(c, char::is_lowercase)), ("iswupper_l", |c| class(c, char::is_uppercase)),
    ("iswprint_l", |c| class(c, |x| !x.is_control())), ("iswpunct_l", |c| class(c, |x| x.is_ascii_punctuation())), ("iswspace_l", |c| class(c, char::is_whitespace)), ("iswxdigit_l", |c| class(c, |x| x.is_ascii_hexdigit())),
    ("towlower_l", |c| { if let Some(x) = char::from_u32(c.x[0] as u32).and_then(|x| x.to_lowercase().next()) { c.x[0] = x as u64; } Ok(()) }), ("towupper_l", |c| { if let Some(x) = char::from_u32(c.x[0] as u32).and_then(|x| x.to_uppercase().next()) { c.x[0] = x as u64; } Ok(()) }),
    ("wcscoll_l", |c| { let r = wide(c.x[0]).cmp(&wide(c.x[1])) as i64; ret(c, r) }),
    ("inet_pton", pton), ("inet_ntop", ntop),
    ("inet_addr", |c| { let r = cstr(c.x[0]).parse::<Ipv4Addr>().map_or(0xffff_ffff, |a| u32::from_le_bytes(a.octets())); ret(c, r as i64) }),
    ("inet_aton", |c| match cstr(c.x[0]).parse::<Ipv4Addr>() { Ok(a) => { write(c.x[1], &a.octets()); ret(c, 1) } Err(_) => ret(c, 0) }),
    ("inet_ntoa", |c| { let p = leak(&Ipv4Addr::from((c.x[0] as u32).to_le_bytes()).to_string()); ret(c, p as i64) }),
    ("gai_strerror", |c| { let p = leak("name lookup failed"); ret(c, p as i64) }), ("if_nametoindex", |c| ret(c, 0)),
    ("gethostbyname", |c| ret(c, 0)), ("gethostbyname2", |c| ret(c, 0)),
    ("gethostname", |c| { write(c.x[0], b"localhost\0"); ret(c, 0) }),
    // Processes cannot be created and identities cannot change.
    ("fork", crate::fork::fork), ("vfork", crate::fork::fork), ("clone", no_process), ("execl", no_process), ("execv", no_process), ("ptrace", |c| { let r = crate::fork::ptrace(c.x[0], c.x[1] as i32, c.x[2], c.x[3], false); if r < 0 && c.x[0] != 1 && c.x[0] != 2 { return fail(c, -r as i32); } ret(c, r) }), ("system", no_process), ("popen", |c| { errno(1); ret(c, 0) }), ("waitpid", crate::fork::waitpid),
    ("setuid", no_process), ("setgid", no_process), ("seteuid", no_process), ("setegid", no_process), ("nice", |c| ret(c, 0)), ("alarm", |c| ret(c, 0)), ("sigismember", |c| ret(c, 0)), ("setitimer", |c| ret(c, 0)),
    ("basename", |c| { let s = cstr(c.x[0]); let p = leak(s.rsplit(['/', '\\']).next().unwrap_or("")); ret(c, p as i64) }),
    ("flock", |c| ret(c, 0)),
];

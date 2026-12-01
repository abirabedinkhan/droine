//! TCP and UDP sockets for guest code, over the host's network stack.

use crate::cpu::{Cpu, Trap};
use crate::events;
use crate::libc::Entry;
use crate::rt::{bytes, cstr, errno, free, malloc, read, write};
use socket2::{Domain, Protocol, SockAddr, Socket, Type};
use std::io::ErrorKind;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, Shutdown, SocketAddr, ToSocketAddrs};
use std::time::Duration;

type R = Result<(), Trap>;

fn ret(c: &mut Cpu, v: i64) -> R {
    c.x[0] = v as u64;
    Ok(())
}
fn fail(c: &mut Cpu, e: i32) -> R {
    errno(e);
    ret(c, -1)
}
/// Linux errno of a host error.
pub fn code(e: &std::io::Error) -> i32 {
    match e.kind() {
        ErrorKind::WouldBlock => 11,
        ErrorKind::PermissionDenied => 13,
        ErrorKind::InvalidInput => 22,
        ErrorKind::BrokenPipe => 32,
        ErrorKind::AddrInUse => 98,
        ErrorKind::AddrNotAvailable => 99,
        ErrorKind::NetworkUnreachable => 101,
        ErrorKind::ConnectionAborted => 103,
        ErrorKind::ConnectionReset => 104,
        ErrorKind::NotConnected => 107,
        ErrorKind::TimedOut => 110,
        ErrorKind::ConnectionRefused => 111,
        ErrorKind::HostUnreachable => 113,
        _ => 5,
    }
}
fn done(c: &mut Cpu, r: std::io::Result<usize>) -> R {
    match r {
        Ok(n) => ret(c, n as i64),
        Err(e) => fail(c, code(&e)),
    }
}
/// Reads a guest `sockaddr_in` or `sockaddr_in6`.
fn addr_in(p: u64, len: u64) -> Option<SocketAddr> {
    let port = u16::from_be_bytes(read(p + 2));
    match read::<u16>(p) {
        2 if len >= 16 => {
            let ip = Ipv4Addr::from(read::<[u8; 4]>(p + 4));
            Some(SocketAddr::new(IpAddr::V4(ip), port))
        }
        10 if len >= 28 => {
            let ip = Ipv6Addr::from(read::<[u8; 16]>(p + 8));
            Some(SocketAddr::new(IpAddr::V6(ip), port))
        }
        _ => None,
    }
}
fn encode(a: &SocketAddr) -> Vec<u8> {
    let mut v = vec![];
    match a {
        SocketAddr::V4(a) => {
            v.extend(2u16.to_le_bytes());
            v.extend(a.port().to_be_bytes());
            v.extend(a.ip().octets());
            v.resize(16, 0);
        }
        SocketAddr::V6(a) => {
            v.extend(10u16.to_le_bytes());
            v.extend(a.port().to_be_bytes());
            v.extend([0; 4]);
            v.extend(a.ip().octets());
            v.extend([0; 4]);
        }
    }
    v
}
/// Stores an address and its length, truncating to the space given.
fn addr_out(a: Option<SocketAddr>, p: u64, len: u64) {
    if p == 0 || len == 0 {
        return;
    }
    let b = a.map(|a| encode(&a)).unwrap_or_default();
    let n = b.len().min(read::<u32>(len) as usize);
    write(p, &b[..n]);
    write(len, &(b.len() as u32).to_le_bytes());
}
fn sock(c: &Cpu) -> Option<Socket> {
    events::socket(c.x[0] as i32)
}

fn socket(c: &mut Cpu) -> R {
    let domain = match c.x[0] {
        2 => Domain::IPV4,
        10 => Domain::IPV6,
        _ => return fail(c, 97),
    };
    let (ty, proto) = match c.x[1] & 0xf {
        1 => (Type::STREAM, Protocol::TCP),
        2 => (Type::DGRAM, Protocol::UDP),
        _ => return fail(c, 94),
    };
    let nb = c.x[1] & 0x800 != 0;
    match Socket::new(domain, ty, Some(proto)) {
        Ok(s) => {
            let _ = s.set_nonblocking(nb);
            let fd = events::add_socket(s, nb);
            ret(c, fd as i64)
        }
        Err(e) => fail(c, code(&e)),
    }
}
/// `DROINE_OFFLINE` runs apps without a network.
fn offline() -> bool {
    use std::sync::OnceLock;
    static OFF: OnceLock<bool> = OnceLock::new();
    *OFF.get_or_init(|| std::env::var_os("DROINE_OFFLINE").is_some())
}
/// Connection events for the log: never addresses or content.
pub fn note(s: &str) {
    crate::libc::rt_log(3, "droine-net", s);
}
fn connect(c: &mut Cpu) -> R {
    let Some(s) = sock(c) else {
        return fail(c, 9);
    };
    let Some(a) = addr_in(c.x[1], c.x[2]) else {
        return fail(c, 22);
    };
    if offline() && !a.ip().is_loopback() {
        return fail(c, 101);
    }
    note(&format!("connect {} port {}", c.x[0], a.port()));
    match s.connect(&SockAddr::from(a)) {
        Ok(()) => ret(c, 0),
        // Windows reports a connect in progress as "would block".
        Err(e) if e.kind() == ErrorKind::WouldBlock => fail(c, 115),
        Err(e) if e.raw_os_error() == Some(10056) => fail(c, 106),
        Err(e) if matches!(e.raw_os_error(), Some(10035..=10037)) => fail(c, 115),
        Err(e) => fail(c, code(&e)),
    }
}
fn bind(c: &mut Cpu) -> R {
    let (Some(s), Some(a)) = (sock(c), addr_in(c.x[1], c.x[2])) else {
        return fail(c, 22);
    };
    let r = s.bind(&SockAddr::from(a)).map(|_| 0);
    done(c, r)
}
fn listen(c: &mut Cpu) -> R {
    let Some(s) = sock(c) else {
        return fail(c, 9);
    };
    let r = s.listen(c.x[1] as i32).map(|_| 0);
    done(c, r)
}
fn accept(c: &mut Cpu, flags: u64) -> R {
    let Some(s) = sock(c) else {
        return fail(c, 9);
    };
    match s.accept() {
        Ok((n, a)) => {
            let nb = flags & 0x800 != 0;
            let _ = n.set_nonblocking(nb);
            addr_out(a.as_socket(), c.x[1], c.x[2]);
            let fd = events::add_socket(n, nb);
            ret(c, fd as i64)
        }
        Err(e) => fail(c, code(&e)),
    }
}
fn send(c: &mut Cpu) -> R {
    let (fd, b) = (c.x[0] as i32, bytes(c.x[1], c.x[2] as usize));
    write_any(c, fd, &b)
}
fn write_any(c: &mut Cpu, fd: i32, b: &[u8]) -> R {
    match events::write_fd(fd, b) {
        Ok(n) => ret(c, n as i64),
        Err(e) => fail(c, e),
    }
}
fn sendto(c: &mut Cpu) -> R {
    if c.x[4] == 0 {
        return send(c);
    }
    if offline() {
        return fail(c, 101);
    }
    let (Some(s), Some(a)) = (sock(c), addr_in(c.x[4], c.x[5])) else {
        return fail(c, 22);
    };
    let r = s.send_to(&bytes(c.x[1], c.x[2] as usize), &SockAddr::from(a));
    done(c, r)
}
/// Receives into a buffer; `flags` may peek (2) or not wait (0x40).
fn receive(
    fd: i32,
    s: &Socket,
    n: usize,
    flags: u64,
) -> std::io::Result<(Vec<u8>, Option<SocketAddr>)> {
    let r = take(s, n, flags);
    if flags & 2 == 0 {
        events::note_read(fd, n, r.as_ref().map(|b| b.0.len()).map_err(code));
    }
    r
}
fn take(s: &Socket, n: usize, flags: u64) -> std::io::Result<(Vec<u8>, Option<SocketAddr>)> {
    if flags & 0x40 != 0 && !events::socket_ready(s) {
        return Err(ErrorKind::WouldBlock.into());
    }
    let mut b: Vec<std::mem::MaybeUninit<u8>> = vec![std::mem::MaybeUninit::new(0); n];
    let (k, a) = if flags & 2 != 0 {
        (s.peek(&mut b)?, None)
    } else if s.r#type()? == Type::DGRAM {
        let (k, a) = s.recv_from(&mut b)?;
        (k, a.as_socket())
    } else {
        (s.recv(&mut b)?, None)
    };
    // SAFETY: every element was initialised above and the first `k` were overwritten.
    let v = b[..k].iter().map(|x| unsafe { x.assume_init() }).collect();
    Ok((v, a))
}
fn recv(c: &mut Cpu) -> R {
    events::was_read(c.x[0] as i32);
    let (p, n, f) = (c.x[1], c.x[2] as usize, c.x[3]);
    let r = match sock(c) {
        Some(s) => receive(c.x[0] as i32, &s, n, f).map(|x| x.0),
        None => match events::read_fd(c.x[0] as i32, n) {
            Ok(b) => Ok(b),
            Err(e) => return fail(c, e),
        },
    };
    let r = r.map(|b| {
        write(p, &b);
        b.len()
    });
    done(c, r)
}
fn recvfrom(c: &mut Cpu) -> R {
    events::was_read(c.x[0] as i32);
    let Some(s) = sock(c) else {
        return recv(c);
    };
    let r = receive(c.x[0] as i32, &s, c.x[2] as usize, c.x[3]).map(|(b, a)| {
        write(c.x[1], &b);
        addr_out(a, c.x[4], c.x[5]);
        b.len()
    });
    done(c, r)
}
/// `struct msghdr`: name, namelen, iov, iovlen, control, controllen, flags.
fn sendmsg(c: &mut Cpu) -> R {
    let (fd, m) = (c.x[0] as i32, c.x[1]);
    let mut b = vec![];
    for i in 0..read::<u64>(m + 24) {
        let v = read::<u64>(m + 16) + 16 * i;
        b.extend(bytes(read(v), read::<u64>(v + 8) as usize));
    }
    let name: u64 = read(m);
    if name != 0 && offline() {
        return fail(c, 101);
    }
    if name == 0 {
        return write_any(c, fd, &b);
    }
    let (Some(s), Some(a)) = (sock(c), addr_in(name, read::<u32>(m + 8) as u64)) else {
        return fail(c, 22);
    };
    let r = s.send_to(&b, &SockAddr::from(a));
    done(c, r)
}
fn recvmsg(c: &mut Cpu) -> R {
    events::was_read(c.x[0] as i32);
    let (m, f) = (c.x[1], c.x[2]);
    let Some(s) = sock(c) else {
        return fail(c, 9);
    };
    let iov: Vec<(u64, usize)> = (0..read::<u64>(m + 24))
        .map(|i| {
            let v = read::<u64>(m + 16) + 16 * i;
            (read(v), read::<u64>(v + 8) as usize)
        })
        .collect();
    let r = receive(c.x[0] as i32, &s, iov.iter().map(|x| x.1).sum(), f).map(|(b, a)| {
        let mut rest = &b[..];
        for (p, n) in iov {
            let k = n.min(rest.len());
            write(p, &rest[..k]);
            rest = &rest[k..];
        }
        addr_out(a, read(m), m + 8);
        write(m + 40, &0u64.to_le_bytes());
        write(m + 48, &0u32.to_le_bytes());
        b.len()
    });
    done(c, r)
}
fn setsockopt(c: &mut Cpu) -> R {
    let Some(s) = sock(c) else {
        return fail(c, 9);
    };
    let (level, name, p) = (c.x[1], c.x[2], c.x[3]);
    let v = || read::<i32>(p);
    let time = || {
        let d = Duration::from_secs(read::<u64>(p)) + Duration::from_micros(read(p + 8));
        (!d.is_zero()).then_some(d)
    };
    let r = match (level, name) {
        (1, 2) => s.set_reuse_address(v() != 0),
        (1, 6) => s.set_broadcast(v() != 0),
        (1, 7) => s.set_send_buffer_size(v().max(0) as usize),
        (1, 8) => s.set_recv_buffer_size(v().max(0) as usize),
        (1, 9) => s.set_keepalive(v() != 0),
        (1, 20) => s.set_read_timeout(time()),
        (1, 21) => s.set_write_timeout(time()),
        (6, 1) => s.set_nodelay(v() != 0),
        (41, 26) => s.set_only_v6(v() != 0),
        // Tuning options without a counterpart are accepted.
        _ => Ok(()),
    };
    done(c, r.map(|_| 0))
}
fn getsockopt(c: &mut Cpu) -> R {
    let Some(s) = sock(c) else {
        return fail(c, 9);
    };
    let v = match (c.x[1], c.x[2]) {
        (1, 3) => match s.r#type() {
            Ok(t) if t == Type::STREAM => 1,
            _ => 2,
        },
        (1, 4) => match s.take_error() {
            Ok(Some(e)) => code(&e),
            _ => 0,
        },
        (1, 7) => s.send_buffer_size().unwrap_or(0) as i32,
        (1, 8) => s.recv_buffer_size().unwrap_or(0) as i32,
        (6, 1) => s.nodelay().unwrap_or(false) as i32,
        (6, 11) => return tcp_info(c, &s),
        // TCP_CONGESTION: Linux's default algorithm, which programs look up in their tables.
        (6, 13) => {
            if c.x[3] != 0 && c.x[4] != 0 {
                let name = b"cubic\0";
                let n = (read::<u32>(c.x[4]) as usize).min(name.len());
                write(c.x[3], &name[..n]);
                write(c.x[4], &(n as u32).to_le_bytes());
            }
            return ret(c, 0);
        }
        _ => 0,
    };
    if c.x[3] != 0 {
        write(c.x[3], &v.to_le_bytes());
        write(c.x[4], &4u32.to_le_bytes());
    }
    ret(c, 0)
}
/// TCP_INFO: the connection's state, which programs check after a connect, and typical
/// figures for what Windows does not tell.
fn tcp_info(c: &mut Cpu, s: &socket2::Socket) -> R {
    const ESTABLISHED: u8 = 1;
    const SYN_SENT: u8 = 2;
    const CLOSE: u8 = 7;
    let state = if s.peer_addr().is_ok() {
        ESTABLISHED
    } else if matches!(s.take_error(), Ok(Some(_))) {
        CLOSE
    } else {
        SYN_SENT
    };
    // struct tcp_info as Linux lays it out, up to total_retrans.
    let mut v = [0u8; 104];
    v[0] = state;
    let mut put = |at: usize, x: u32| v[at..at + 4].copy_from_slice(&x.to_le_bytes());
    put(8, 200_000); // rto, microseconds
    put(12, 40_000); // ato
    put(16, 1448); // snd_mss
    put(20, 1448); // rcv_mss
    put(60, 1500); // pmtu
    put(64, 65_535); // rcv_ssthresh
    put(68, 50_000); // rtt
    put(72, 25_000); // rttvar
    put(76, 0x7fff_ffff); // snd_ssthresh
    put(80, 10); // snd_cwnd
    put(84, 1448); // advmss
    put(88, 3); // reordering
    put(96, 65_535); // rcv_space
    if c.x[3] != 0 && c.x[4] != 0 {
        let n = (read::<u32>(c.x[4]) as usize).min(v.len());
        write(c.x[3], &v[..n]);
        write(c.x[4], &(n as u32).to_le_bytes());
    }
    ret(c, 0)
}
fn name(c: &mut Cpu, peer: bool) -> R {
    let Some(s) = sock(c) else {
        return fail(c, 9);
    };
    let a = if peer { s.peer_addr() } else { s.local_addr() };
    match a {
        Ok(a) => {
            addr_out(a.as_socket(), c.x[1], c.x[2]);
            ret(c, 0)
        }
        Err(e) => fail(c, code(&e)),
    }
}
fn shutdown(c: &mut Cpu) -> R {
    let Some(s) = sock(c) else {
        return fail(c, 9);
    };
    let how = match c.x[1] {
        0 => Shutdown::Read,
        1 => Shutdown::Write,
        _ => Shutdown::Both,
    };
    done(c, s.shutdown(how).map(|_| 0))
}

/// getaddrinfo(node, service, hints, res): numeric services only.
fn getaddrinfo(c: &mut Cpu) -> R {
    if offline() {
        return ret(c, 7);
    }
    let (node, service, hints, res) = (c.x[0], c.x[1], c.x[2], c.x[3]);
    let port = if service == 0 {
        0
    } else {
        match cstr(service).as_str() {
            "http" => 80,
            "https" => 443,
            s => match s.parse::<u16>() {
                Ok(p) => p,
                Err(_) => return ret(c, 8),
            },
        }
    };
    let (flags, family, mut ty) = if hints == 0 {
        (0, 0, 0)
    } else {
        (
            read::<i32>(hints),
            read::<i32>(hints + 4),
            read::<i32>(hints + 8),
        )
    };
    if ty == 0 {
        ty = 1;
    }
    let host = match node {
        0 if flags & 1 != 0 => "0.0.0.0".to_owned(),
        0 => "127.0.0.1".to_owned(),
        n => cstr(n),
    };
    if flags & 4 != 0 && host.parse::<IpAddr>().is_err() {
        return ret(c, 8); // AI_NUMERICHOST
    }
    let Ok(found) = (host.as_str(), port).to_socket_addrs() else {
        return ret(c, 8);
    };
    let found: Vec<SocketAddr> = found
        .filter(|a| match family {
            2 => a.is_ipv4(),
            10 => a.is_ipv6(),
            _ => true,
        })
        .collect();
    let mut next = 0u64;
    for a in found.iter().rev() {
        let b = encode(a);
        // addrinfo followed by its address in one block.
        let p = malloc(48 + b.len(), 16, true);
        let fam = if a.is_ipv4() { 2i32 } else { 10 };
        for (o, v) in [(4, fam), (8, ty), (12, if ty == 1 { 6 } else { 17 })] {
            write(p + o, &v.to_le_bytes());
        }
        write(p + 16, &(b.len() as u32).to_le_bytes());
        write(p + 32, &(p + 48).to_le_bytes());
        write(p + 40, &next.to_le_bytes());
        write(p + 48, &b);
        next = p;
    }
    if next == 0 {
        return ret(c, 7);
    }
    write(res, &next.to_le_bytes());
    ret(c, 0)
}
fn freeaddrinfo(c: &mut Cpu) -> R {
    let mut p = c.x[0];
    while p != 0 {
        let n = read(p + 40);
        free(p);
        p = n;
    }
    Ok(())
}
/// getnameinfo with numeric results.
fn getnameinfo(c: &mut Cpu) -> R {
    let Some(a) = addr_in(c.x[0], c.x[1]) else {
        return ret(c, 5);
    };
    for (p, n, s) in [
        (c.x[2], c.x[3], a.ip().to_string()),
        (c.x[4], c.x[5], a.port().to_string()),
    ] {
        if p != 0 {
            if s.len() as u64 >= n {
                return ret(c, 14);
            }
            write(p, s.as_bytes());
            write(p + s.len() as u64, &[0]);
        }
    }
    ret(c, 0)
}

/// Function table.
pub const TABLE: &[Entry] = &[
    ("socket", socket),
    ("connect", connect),
    ("bind", bind),
    ("listen", listen),
    ("accept", |c| accept(c, 0)),
    ("accept4", |c| {
        let f = c.x[3];
        accept(c, f)
    }),
    ("send", send),
    ("sendto", sendto),
    ("sendmsg", sendmsg),
    ("recv", recv),
    ("recvfrom", recvfrom),
    ("recvmsg", recvmsg),
    ("setsockopt", setsockopt),
    ("getsockopt", getsockopt),
    ("getsockname", |c| name(c, false)),
    ("getpeername", |c| name(c, true)),
    ("shutdown", shutdown),
    ("getaddrinfo", getaddrinfo),
    ("freeaddrinfo", freeaddrinfo),
    ("getnameinfo", getnameinfo),
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn loopback_and_addresses() {
        let l = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let port = l.local_addr().unwrap().port();
        let s = Socket::new(Domain::IPV4, Type::STREAM, None).unwrap();
        let a: SocketAddr = format!("127.0.0.1:{port}").parse().unwrap();
        assert_eq!(addr_in(encode(&a).as_ptr() as u64, 16), Some(a));
        s.connect(&SockAddr::from(a)).unwrap();
        let fd = events::add_socket(s, false);
        let (mut peer, _) = l.accept().unwrap();
        assert_eq!(events::write_fd(fd, b"ping"), Ok(4));
        let mut b = [0; 4];
        std::io::Read::read_exact(&mut peer, &mut b).unwrap();
        std::io::Write::write_all(&mut peer, b"pong").unwrap();
        assert_eq!(events::read_fd(fd, 16), Ok(b"pong".to_vec()));
        assert!(events::close(fd));
    }
}

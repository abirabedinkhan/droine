//! eventfd, pipes, epoll, poll and select over in-process objects.
//!
//! Waiting polls every two milliseconds, which is simple and good enough for event loops.

use crate::cpu::{Cpu, Trap};
use crate::libc::Entry;
use crate::rt::{errno, read, write};
use std::collections::{HashMap, VecDeque};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

type R = Result<(), Trap>;
/// Descriptors from here on belong to this module.
pub const FIRST: i32 = 256;
/// Files opened beyond the numbers below FIRST get numbers from here.
pub const FILES_HIGH: i32 = 100_000;
/// True for sockets, pipes, event and timer descriptors. Their numbers stay below 1024 while
/// possible, since programs keep them in `fd_set`s of 1024 bits.
pub fn is_event(fd: i32) -> bool {
    (FIRST..FILES_HIGH).contains(&fd)
}

/// Linux event bits.
const IN: u32 = 1;
const OUT: u32 = 4;
const ERR: u32 = 8;
const HUP: u32 = 16;
const RDHUP: u32 = 0x2000;
const ONESHOT: u32 = 1 << 30;
const EDGE: u32 = 1 << 31;

/// One descriptor in an epoll set.
struct Watch {
    want: u32,
    data: u64,
    /// Edge-triggered events already reported and not consumed since.
    seen: u32,
}
impl Watch {
    /// Events to report now, given what is ready.
    fn report(&mut self, ready: u32) -> u32 {
        if self.want == ONESHOT {
            return 0;
        }
        let r = ready & (self.want | ERR | HUP) & !(EDGE | ONESHOT);
        let mut new = r;
        if self.want & EDGE != 0 {
            // A condition that went away counts as new when it returns.
            self.seen &= r;
            if r & !self.seen == 0 {
                return 0;
            }
            self.seen = r;
            new = r;
        }
        if new != 0 && self.want & ONESHOT != 0 {
            self.want = ONESHOT;
        }
        new
    }
}

enum Kind {
    Event(u64, bool),
    /// Next expiry on the monotonic clock and the interval, both in nanoseconds; zero is off.
    Timer(u64, u64),
    /// Read end: queued bytes and whether the writer is open.
    Read(VecDeque<u8>),
    /// Write end of the pipe whose read end is this descriptor.
    Write(i32),
    Epoll(HashMap<i32, Watch>),
    /// `/dev/urandom` (true) or `/dev/null`.
    Device(bool),
    Sock(socket2::Socket),
    /// One end of a socket pair: received bytes and the other end.
    Pair(VecDeque<u8>, i32),
}
struct Fd {
    kind: Kind,
    nonblock: bool,
}
#[derive(Default)]
struct State {
    fds: HashMap<i32, Fd>,
}
fn st() -> std::sync::MutexGuard<'static, State> {
    static S: OnceLock<Mutex<State>> = OnceLock::new();
    S.get_or_init(Default::default)
        .lock()
        .unwrap_or_else(|e| e.into_inner())
}
impl State {
    fn add(&mut self, kind: Kind, nonblock: bool) -> i32 {
        // The lowest free number, as the system gives.
        let mut fd = FIRST;
        while self.fds.contains_key(&fd) {
            fd += 1;
        }
        self.fds.insert(fd, Fd { kind, nonblock });
        fd
    }
    /// Ready events: 1 readable, 4 writable, 16 hang-up.
    fn ready(&self, fd: i32) -> u32 {
        match self.fds.get(&fd).map(|f| &f.kind) {
            Some(Kind::Timer(at, _)) => (*at != 0 && *at <= now()) as u32,
            Some(Kind::Event(n, _)) => (*n > 0) as u32 | 4,
            Some(Kind::Read(q)) => {
                let open = self
                    .fds
                    .values()
                    .any(|f| matches!(f.kind, Kind::Write(r) if r == fd));
                !q.is_empty() as u32 | if open { 0 } else { 17 }
            }
            Some(Kind::Write(_)) => 4,
            Some(Kind::Device(_)) => 5,
            Some(Kind::Sock(s)) => poll_socket(s, 5),
            Some(Kind::Pair(q, o)) => {
                (!q.is_empty()) as u32 | if self.fds.contains_key(o) { 4 } else { 17 }
            }
            Some(Kind::Epoll(m)) => m
                .iter()
                .any(|(k, v)| self.ready(*k) & v.want & !v.seen & (IN | OUT) != 0)
                as u32,
            // Ordinary files are always ready; closed descriptors never are.
            None if !is_event(fd) => IN | OUT,
            None => 0,
        }
    }
}
/// Registers a socket.
pub fn add_socket(s: socket2::Socket, nonblock: bool) -> i32 {
    st().add(Kind::Sock(s), nonblock)
}
/// A second handle to a socket, so that blocking calls hold no lock. Windows does not carry
/// non-blocking mode over to a duplicate, so it is set on each one: otherwise a connect that
/// should report "in progress" waits for the connection.
pub fn socket(fd: i32) -> Option<socket2::Socket> {
    let s = st();
    let f = s.fds.get(&fd)?;
    let Kind::Sock(k) = &f.kind else { return None };
    let c = k.try_clone().ok()?;
    let _ = c.set_nonblocking(f.nonblock);
    Some(c)
}
/// True if data can be read now.
pub fn socket_ready(s: &socket2::Socket) -> bool {
    poll_socket(s, 1) & 17 != 0
}
#[cfg(windows)]
fn poll_socket(s: &socket2::Socket, want: u32) -> u32 {
    use std::os::windows::io::AsRawSocket;
    use windows_sys::Win32::Networking::WinSock as w;
    let mut events = 0;
    if want & 1 != 0 {
        events |= w::POLLRDNORM;
    }
    if want & 4 != 0 {
        events |= w::POLLWRNORM;
    }
    let mut p = w::WSAPOLLFD {
        fd: s.as_raw_socket() as usize,
        events,
        revents: 0,
    };
    // SAFETY: one valid descriptor structure, zero timeout.
    unsafe { w::WSAPoll(&mut p, 1, 0) };
    let has = |f: i16| p.revents & f != 0;
    linux_events(
        has(w::POLLRDNORM),
        has(w::POLLWRNORM),
        has(w::POLLERR),
        has(w::POLLHUP),
    )
}
/// Windows reports a connection closed by the peer as a hang-up. Linux reports it as readable, and the
/// read then returns nothing, which is how programs notice.
fn linux_events(rd: bool, wr: bool, err: bool, hup: bool) -> u32 {
    let mut r = if rd { IN } else { 0 } | if wr { OUT } else { 0 };
    if hup {
        r |= IN | RDHUP;
    }
    if err {
        r |= ERR | HUP | IN | OUT;
    }
    r
}
/// Only Windows hosts run apps; elsewhere sockets count as ready.
#[cfg(not(windows))]
fn poll_socket(_: &socket2::Socket, want: u32) -> u32 {
    want
}
fn ret(c: &mut Cpu, v: i64) -> R {
    c.x[0] = v as u64;
    Ok(())
}
fn fail(c: &mut Cpu, e: i32) -> R {
    errno(e);
    ret(c, -1)
}
fn now() -> u64 {
    // Zero means a disarmed timer.
    crate::libc::monotonic_nanos().max(1)
}
fn nap() {
    std::thread::sleep(Duration::from_millis(2));
}

/// Edge-triggered sets report these events again once they hold after an operation.
fn consumed(fd: i32, bits: u32) {
    for f in st().fds.values_mut() {
        if let Kind::Epoll(m) = &mut f.kind {
            if let Some(w) = m.get_mut(&fd) {
                w.seen &= !bits;
            }
        }
    }
}
/// Notes that a socket was read.
pub fn was_read(fd: i32) {
    consumed(fd, IN | RDHUP);
}

/// Logs the size of what a socket received, or that it ended.
pub fn note_read(fd: i32, wanted: usize, r: Result<usize, i32>) {
    match r {
        Ok(0) if wanted > 0 => crate::net::note(&format!("closed by peer {fd}")),
        Ok(n) => crate::net::note(&format!("received {fd} {n}")),
        Err(11) => {}
        Err(e) => crate::net::note(&format!("read error {fd} {e}")),
    }
}

/// Reads from an event or pipe descriptor.
pub fn read_fd(fd: i32, n: usize) -> Result<Vec<u8>, i32> {
    was_read(fd);
    if let Some(s) = socket(fd) {
        let mut b = vec![0; n];
        let r = std::io::Read::read(&mut &s, &mut b).map_err(|e| crate::net::code(&e));
        note_read(fd, n, r);
        let k = r?;
        b.truncate(k);
        return Ok(b);
    }
    loop {
        {
            let mut s = st();
            let hung = s.ready(fd) & 16 != 0;
            let f = s.fds.get_mut(&fd).ok_or(9)?;
            match &mut f.kind {
                Kind::Device(random) => {
                    let mut b = vec![0; if *random { n } else { 0 }];
                    getrandom::fill(&mut b).map_err(|_| 5)?;
                    return Ok(b);
                }
                Kind::Timer(at, every) if *at != 0 && *at <= now() => {
                    let late = now() - *at;
                    let n = 1 + late.checked_div(*every).unwrap_or(0);
                    *at = if *every == 0 { 0 } else { *at + n * *every };
                    return Ok(n.to_le_bytes().to_vec());
                }
                Kind::Event(v, sem) if *v > 0 => {
                    let r = if *sem { 1 } else { *v };
                    *v -= r;
                    return Ok(r.to_le_bytes().to_vec());
                }
                Kind::Pair(q, _) if !q.is_empty() || hung => {
                    let k = n.min(q.len());
                    return Ok(q.drain(..k).collect());
                }
                Kind::Read(q) if !q.is_empty() || hung => {
                    let k = n.min(q.len());
                    return Ok(q.drain(..k).collect());
                }
                Kind::Event(..) | Kind::Timer(..) | Kind::Read(_) | Kind::Pair(..) => {
                    if f.nonblock {
                        return Err(11);
                    }
                }
                _ => return Err(22),
            }
        }
        if crate::fork::killed() {
            return Err(4);
        }
        nap();
    }
}
/// Writes to an event or pipe descriptor.
pub fn write_fd(fd: i32, b: &[u8]) -> Result<usize, i32> {
    consumed(fd, OUT);
    if let Some(s) = socket(fd) {
        let r = s.send(b).map_err(|e| crate::net::code(&e));
        match r {
            Ok(n) => crate::net::note(&format!("sent {fd} {n}")),
            Err(11) => {}
            Err(e) => crate::net::note(&format!("send error {fd} {e}")),
        }
        return r;
    }
    let mut s = st();
    let to = match &mut s.fds.get_mut(&fd).ok_or(9)?.kind {
        Kind::Event(v, _) if b.len() >= 8 => {
            let mut x = [0; 8];
            x.copy_from_slice(&b[..8]);
            *v = v.saturating_add(u64::from_le_bytes(x));
            return Ok(8);
        }
        Kind::Write(r) | Kind::Pair(_, r) => *r,
        Kind::Device(_) => return Ok(b.len()),
        _ => return Err(22),
    };
    match s.fds.get_mut(&to).map(|f| &mut f.kind) {
        Some(Kind::Read(q) | Kind::Pair(q, _)) => {
            q.extend(b);
            drop(s);
            // More data is a new edge for the reader.
            consumed(to, IN);
            Ok(b.len())
        }
        _ => Err(32),
    }
}
/// Opens a supported device node.
pub fn device(path: &str) -> Option<i32> {
    let random = match path {
        "/dev/urandom" | "/dev/random" => true,
        "/dev/null" => false,
        _ => return None,
    };
    Some(st().add(Kind::Device(random), false))
}
/// Descriptors open in this module.
pub fn open_fds() -> Vec<i32> {
    st().fds.keys().copied().collect()
}
/// Closes a descriptor; false if it is not ours.
pub fn close(fd: i32) -> bool {
    let mut s = st();
    for f in s.fds.values_mut() {
        if let Kind::Epoll(m) = &mut f.kind {
            m.remove(&fd);
        }
    }
    s.fds.remove(&fd).is_some()
}
/// F_GETFL, F_SETFL and lock queries; other commands succeed without effect.
pub fn fcntl(c: &mut Cpu) -> R {
    let (fd, cmd, arg) = (c.x[0] as i32, c.x[1], c.x[2]);
    let mut s = st();
    let r = match (s.fds.get_mut(&fd), cmd) {
        (Some(f), 3) => 2 | (f.nonblock as i64) << 11,
        (Some(f), 4) => {
            f.nonblock = arg & 0x800 != 0;
            if let Kind::Sock(s) = &f.kind {
                let _ = s.set_nonblocking(f.nonblock);
            }
            0
        }
        // F_GETLK, F_OFD_GETLK: there is one process, so no other one holds a lock. SQLite
        // reads l_type back and would otherwise see its own request as a conflict.
        (_, 5 | 36) if arg != 0 => {
            write(arg, &2u16.to_le_bytes());
            0
        }
        _ => 0,
    };
    ret(c, r)
}

/// ioctl: FIONBIO and FIONREAD on sockets, pipes and event descriptors; files are not
/// terminals (ENOTTY).
pub fn ioctl(c: &mut Cpu) -> R {
    const FIONREAD: u64 = 0x541b;
    const FIONBIO: u64 = 0x5421;
    let (fd, req, arg) = (c.x[0] as i32, c.x[1] & 0xffff_ffff, c.x[2]);
    let mut s = st();
    let Some(f) = s.fds.get_mut(&fd) else {
        drop(s);
        crate::rt::errno(25);
        return ret(c, -1);
    };
    match req {
        FIONBIO if arg != 0 => {
            f.nonblock = read::<u32>(arg) != 0;
            if let Kind::Sock(k) = &f.kind {
                let _ = k.set_nonblocking(f.nonblock);
            }
            ret(c, 0)
        }
        FIONREAD if arg != 0 => {
            let n = match &f.kind {
                Kind::Read(q) | Kind::Pair(q, _) => q.len(),
                Kind::Sock(k) => readable_bytes(k),
                _ => 0,
            };
            write(arg, &(n.min(i32::MAX as usize) as i32).to_le_bytes());
            ret(c, 0)
        }
        _ => {
            drop(s);
            crate::rt::errno(25);
            ret(c, -1)
        }
    }
}
/// Bytes that a socket can read now.
#[cfg(windows)]
fn readable_bytes(k: &socket2::Socket) -> usize {
    use std::os::windows::io::AsRawSocket;
    use windows_sys::Win32::Networking::WinSock as w;
    let mut n = 0u32;
    // SAFETY: a valid socket and a valid out pointer.
    let r = unsafe { w::ioctlsocket(k.as_raw_socket() as usize, w::FIONREAD, &mut n) };
    if r == 0 {
        n as usize
    } else {
        0
    }
}
#[cfg(not(windows))]
fn readable_bytes(_: &socket2::Socket) -> usize {
    0
}

fn pipe(c: &mut Cpu, flags: u64) -> R {
    let mut s = st();
    let nb = flags & 0x800 != 0;
    let r = s.add(Kind::Read(VecDeque::new()), nb);
    let w = s.add(Kind::Write(r), nb);
    write(c.x[0], &r.to_le_bytes());
    write(c.x[0] + 4, &w.to_le_bytes());
    ret(c, 0)
}
/// Both ends of a local stream or datagram pair.
fn socketpair(c: &mut Cpu) -> R {
    let mut s = st();
    let nb = c.x[1] & 0x800 != 0;
    let a = s.add(Kind::Pair(VecDeque::new(), 0), nb);
    let b = s.add(Kind::Pair(VecDeque::new(), a), nb);
    if let Some(Fd {
        kind: Kind::Pair(_, o),
        ..
    }) = s.fds.get_mut(&a)
    {
        *o = b;
    }
    write(c.x[3], &a.to_le_bytes());
    write(c.x[3] + 4, &b.to_le_bytes());
    ret(c, 0)
}
pub fn eventfd(c: &mut Cpu) -> R {
    let (v, f) = (c.x[0] as u32 as u64, c.x[1]);
    let fd = st().add(Kind::Event(v, f & 1 != 0), f & 0x800 != 0);
    ret(c, fd as i64)
}
pub fn timerfd_create(c: &mut Cpu) -> R {
    let fd = st().add(Kind::Timer(0, 0), c.x[1] & 0x800 != 0);
    ret(c, fd as i64)
}
fn put_timer(p: u64, at: u64, every: u64) {
    let left = if at == 0 {
        0
    } else {
        at.saturating_sub(now()).max(1)
    };
    for (i, n) in [every, left].iter().enumerate() {
        write(p + 16 * i as u64, &(n / 1_000_000_000).to_le_bytes());
        write(p + 16 * i as u64 + 8, &(n % 1_000_000_000).to_le_bytes());
    }
}
/// `timerfd_settime(fd, flags, new, old)`; absolute times are on the monotonic clock.
pub fn timerfd_settime(c: &mut Cpu) -> R {
    let (fd, abs, new, old) = (c.x[0] as i32, c.x[1] & 1 != 0, c.x[2], c.x[3]);
    let nanos = |p: u64| {
        read::<u64>(p)
            .wrapping_mul(1_000_000_000)
            .wrapping_add(read::<u64>(p + 8))
    };
    let (every, value) = (nanos(new), nanos(new + 16));
    let mut s = st();
    let Some(Kind::Timer(at, iv)) = s.fds.get_mut(&fd).map(|f| &mut f.kind) else {
        return fail(c, 9);
    };
    if old != 0 {
        put_timer(old, *at, *iv);
    }
    *iv = every;
    *at = match value {
        0 => 0,
        v if abs => v,
        v => now().saturating_add(v),
    };
    drop(s);
    consumed(fd, IN);
    ret(c, 0)
}
pub fn timerfd_gettime(c: &mut Cpu) -> R {
    let s = st();
    let Some(Kind::Timer(at, every)) = s.fds.get(&(c.x[0] as i32)).map(|f| &f.kind) else {
        return fail(c, 9);
    };
    put_timer(c.x[1], *at, *every);
    ret(c, 0)
}

/// A descriptor that a thread's message loop watches.
#[derive(Clone)]
struct Looped {
    thread: u64,
    fd: i32,
    want: u32,
    callback: u64,
    data: u64,
}
static LOOPED: Mutex<Vec<Looped>> = Mutex::new(Vec::new());
fn looped() -> std::sync::MutexGuard<'static, Vec<Looped>> {
    LOOPED.lock().unwrap_or_else(|e| e.into_inner())
}
/// A thread's looper is known by the thread's number.
fn looper(c: &mut Cpu) -> R {
    ret(c, crate::rt::tid() as i64)
}
/// `ALooper_addFd(looper, fd, ident, events, callback, data)`. Without a callback the loop would
/// return the identifier, which Java loops do not.
fn looper_add(c: &mut Cpu) -> R {
    let x = c.x;
    let mut l = looped();
    l.retain(|w| (w.thread, w.fd) != (x[0], x[1] as i32));
    if x[4] == 0 {
        return ret(c, -1);
    }
    // ALOOPER_EVENT_INPUT is 1 and OUTPUT 2.
    let want = (x[3] as u32 & 1) | (x[3] as u32 & 2) << 1;
    l.push(Looped {
        thread: x[0],
        fd: x[1] as i32,
        want,
        callback: x[4],
        data: x[5],
    });
    ret(c, 1)
}
fn looper_remove(c: &mut Cpu) -> R {
    let key = (c.x[0], c.x[1] as i32);
    let mut l = looped();
    let n = l.len();
    l.retain(|w| (w.thread, w.fd) != key);
    let gone = n != l.len();
    ret(c, gone as i64)
}
/// Runs the callbacks of this thread's ready descriptors. Returns how many it watches.
pub fn poll_looper() -> Result<usize, Trap> {
    let mine: Vec<Looped> = {
        let l = looped();
        if l.is_empty() {
            return Ok(0);
        }
        let t = crate::rt::tid() as u64;
        l.iter().filter(|w| w.thread == t).cloned().collect()
    };
    for w in &mine {
        let r = st().ready(w.fd);
        if r & (w.want | ERR | HUP) == 0 {
            continue;
        }
        // ERROR is 4 and HANGUP 8 for loopers.
        let ev = (r & w.want & IN) | (r & w.want & OUT) >> 1 | (r & ERR) >> 1 | (r & HUP) >> 1;
        let mut c = crate::rt::cpu();
        c.x[0] = w.fd as u64;
        c.x[1] = ev as u64;
        c.x[2] = w.data;
        c.enter(w.callback)?;
        if c.x[0] as i32 == 0 {
            looped().retain(|x| (x.thread, x.fd) != (w.thread, w.fd));
        }
    }
    Ok(mine.len())
}
fn epoll_ctl(c: &mut Cpu) -> R {
    let (ep, op, fd, ev) = (c.x[0] as i32, c.x[1], c.x[2] as i32, c.x[3]);
    let mut s = st();
    let Some(Kind::Epoll(m)) = s.fds.get_mut(&ep).map(|f| &mut f.kind) else {
        return fail(c, 9);
    };
    if op == 2 {
        m.remove(&fd);
    } else {
        // struct epoll_event is 16 bytes on arm64.
        let w = Watch {
            want: read(ev),
            data: read(ev + 8),
            seen: 0,
        };
        m.insert(fd, w);
    }
    ret(c, 0)
}
fn deadline(ms: i32) -> Option<Instant> {
    (ms >= 0).then(|| Instant::now() + Duration::from_millis(ms as u64))
}
fn expired(d: Option<Instant>) -> bool {
    d.is_some_and(|d| Instant::now() >= d)
}
fn epoll_wait(c: &mut Cpu) -> R {
    let (ep, out, max) = (c.x[0] as i32, c.x[1], c.x[2] as usize);
    let end = deadline(c.x[3] as i32);
    loop {
        {
            let mut s = st();
            let Some(Kind::Epoll(m)) = s.fds.get(&ep).map(|f| &f.kind) else {
                return fail(c, 9);
            };
            let ready: Vec<(i32, u32)> = m.keys().map(|fd| (*fd, s.ready(*fd))).collect();
            let Some(Kind::Epoll(m)) = s.fds.get_mut(&ep).map(|f| &mut f.kind) else {
                return fail(c, 9);
            };
            let mut n = 0;
            for (fd, r) in ready {
                let Some(w) = m.get_mut(&fd) else { continue };
                if n == max {
                    break;
                }
                let r = w.report(r);
                if r != 0 {
                    write(out + 16 * n as u64, &r.to_le_bytes());
                    write(out + 16 * n as u64 + 8, &w.data.to_le_bytes());
                    n += 1;
                }
            }
            if n > 0 || expired(end) {
                return ret(c, n as i64);
            }
        }
        nap();
    }
}
fn poll(c: &mut Cpu) -> R {
    let (p, n) = (c.x[0], c.x[1]);
    let end = deadline(c.x[2] as i32);
    loop {
        {
            let s = st();
            let mut k = 0;
            for i in 0..n {
                let a = p + 8 * i;
                let (fd, want): (i32, u16) = (read(a), read(a + 4));
                let r = if fd < 0 {
                    0
                } else if is_event(fd) && !s.fds.contains_key(&fd) {
                    32
                } else {
                    s.ready(fd) as u16 & (want | 24)
                };
                write(a + 6, &r.to_le_bytes());
                k += (r != 0) as i64;
            }
            if k > 0 || expired(end) {
                return ret(c, k);
            }
        }
        nap();
    }
}
fn select(c: &mut Cpu) -> R {
    let n = c.x[0].min(1024) as i32;
    let sets = [c.x[1], c.x[2]];
    let end = match c.x[4] {
        0 => None,
        p => {
            let us = read::<i64>(p) * 1_000_000 + read::<i64>(p + 8);
            Some(Instant::now() + Duration::from_micros(us.max(0) as u64))
        }
    };
    let get = |p: u64, fd: i32| p != 0 && read::<u64>(p + fd as u64 / 64 * 8) >> (fd % 64) & 1 != 0;
    loop {
        {
            let s = st();
            let mut hits = vec![];
            for (i, p) in sets.iter().enumerate() {
                let bit = if i == 0 { 25 } else { 12 };
                hits.extend(
                    (0..n)
                        .filter(|fd| get(*p, *fd) && s.ready(*fd) & bit != 0)
                        .map(|f| (i, f)),
                );
            }
            if !hits.is_empty() || expired(end) {
                // Only the words that hold the first n bits, as the sets may be that small.
                let words = (n as usize).div_ceil(64) * 8;
                for p in [c.x[1], c.x[2], c.x[3]] {
                    if p != 0 {
                        write(p, &vec![0; words]);
                    }
                }
                for (i, fd) in &hits {
                    let a = sets[*i] + *fd as u64 / 64 * 8;
                    write(a, &(read::<u64>(a) | 1 << (fd % 64)).to_le_bytes());
                }
                return ret(c, hits.len() as i64);
            }
        }
        nap();
    }
}
/// The word and bit of `fd` in the fd_set of FD_SET, FD_CLR and FD_ISSET(fd, set, size). None
/// for numbers an fd_set cannot hold (bionic aborts there; ignoring them keeps the app alive).
fn fd_bit(c: &Cpu) -> Option<(u64, u64)> {
    let (fd, p) = (c.x[0] as i32, c.x[1]);
    let size = if c.x[2] == 0 { 128 } else { c.x[2].min(128) };
    if fd < 0 || fd as u64 >= size * 8 || p < 0x1_0000 {
        static ONCE: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
        if !ONCE.swap(true, std::sync::atomic::Ordering::Relaxed) {
            crate::jni::rt_log(&format!("FD_SET/FD_ISSET with descriptor {fd}: ignored"));
        }
        return None;
    }
    Some((p + fd as u64 / 64 * 8, 1 << (fd % 64)))
}
fn enosys(c: &mut Cpu) -> R {
    fail(c, 38)
}

/// Function table. The last group reports ENOSYS.
#[rustfmt::skip]
pub const TABLE: &[Entry] = &[
    ("eventfd", eventfd), ("timerfd_create", timerfd_create), ("timerfd_settime", timerfd_settime), ("timerfd_gettime", timerfd_gettime),
    ("ALooper_prepare", looper), ("ALooper_forThread", looper), ("ALooper_acquire", |_| Ok(())), ("ALooper_release", |_| Ok(())), ("ALooper_wake", |_| Ok(())),
    ("ALooper_addFd", looper_add), ("ALooper_removeFd", looper_remove),
    ("getifaddrs", enosys), ("freeifaddrs", |_| Ok(())), ("android_fdsan_exchange_owner_tag", |_| Ok(())),
    ("socketpair", socketpair), ("pipe", |c| pipe(c, 0)), ("pipe2", |c| { let f = c.x[1]; pipe(c, f) }),
    ("epoll_create", |c| { let fd = st().add(Kind::Epoll(HashMap::new()), false); ret(c, fd as i64) }), ("epoll_create1", |c| { let fd = st().add(Kind::Epoll(HashMap::new()), false); ret(c, fd as i64) }),
    ("epoll_ctl", epoll_ctl), ("epoll_wait", epoll_wait), ("epoll_pwait", epoll_wait), ("poll", poll), ("ppoll", enosys), ("select", select), ("fcntl", fcntl), ("ioctl", ioctl),
    ("__FD_SET_chk", |c| { if let Some((a, b)) = fd_bit(c) { write(a, &(read::<u64>(a) | b).to_le_bytes()); } Ok(()) }),
    ("__FD_CLR_chk", |c| { if let Some((a, b)) = fd_bit(c) { write(a, &(read::<u64>(a) & !b).to_le_bytes()); } Ok(()) }),
    ("__FD_ISSET_chk", |c| { let r = fd_bit(c).is_some_and(|(a, b)| read::<u64>(a) & b != 0); ret(c, r as i64) }),
    ("statfs", enosys), ("statfs64", enosys), ("fstatfs", enosys), ("statvfs", enosys), ("fstatvfs", enosys), ("link", enosys), ("symlink", enosys), ("mremap", enosys), ("inotify_init", enosys), ("inotify_init1", enosys), ("inotify_add_watch", enosys), ("inotify_rm_watch", enosys), ("sendfile", enosys), ("fchown", enosys), ("chown", enosys), ("fchmodat", enosys), ("chdir", enosys), ("times", enosys), ("pathconf", enosys), ("sendmmsg", enosys), ("sched_setscheduler", enosys), ("scandir", enosys), ("fdopendir", enosys), ("readdir_r", enosys), ("fnmatch", enosys), ("regcomp", enosys), ("regexec", enosys), ("res_search", enosys), ("getservbyname", enosys), ("getpwuid", enosys), ("getline", enosys), ("__fgets_chk", enosys), ("setgroups", enosys), ("setregid", enosys), ("setresgid", enosys), ("setresuid", enosys), ("setreuid", enosys), ("mallinfo", enosys), ("tmpfile", enosys), ("swprintf", enosys), ("getwc", enosys), ("ungetwc", enosys), ("fputwc", enosys), ("getchar", enosys), ("execlp", enosys), ("pclose", enosys), ("sched_getparam", enosys), ("__cmsg_nxthdr", enosys), ("regfree", |_| Ok(())),
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn timers_count_expiries() {
        let fd = st().add(Kind::Timer(now(), 1_000_000), true);
        std::thread::sleep(Duration::from_millis(5));
        assert_eq!(st().ready(fd), IN);
        let b = read_fd(fd, 8).unwrap();
        assert!(u64::from_le_bytes(b.try_into().unwrap()) >= 4);
        let off = st().add(Kind::Timer(0, 0), true);
        assert_eq!(st().ready(off), 0);
        assert_eq!(read_fd(off, 8), Err(11));
    }

    fn pair() -> (i32, std::net::TcpStream) {
        let l = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let s = std::net::TcpStream::connect(l.local_addr().unwrap()).unwrap();
        let (peer, _) = l.accept().unwrap();
        let s = socket2::Socket::from(s);
        s.set_nonblocking(true).unwrap();
        (add_socket(s, true), peer)
    }
    fn wait(fd: i32, bit: u32) -> bool {
        (0..500).any(|_| {
            std::thread::sleep(Duration::from_millis(2));
            st().ready(fd) & bit != 0
        })
    }

    #[test]
    fn peer_close_is_readable_end_of_file() {
        let (fd, peer) = pair();
        assert_eq!(st().ready(fd) & (IN | HUP), 0);
        drop(peer);
        assert!(wait(fd, IN));
        assert_eq!(read_fd(fd, 16), Ok(vec![]));
        assert!(close(fd));
        assert_eq!(st().ready(fd), 0);
    }

    #[test]
    fn edges_report_once_until_consumed() {
        let mut w = Watch {
            want: IN | OUT | EDGE,
            data: 0,
            seen: 0,
        };
        assert_eq!(w.report(OUT), OUT);
        assert_eq!(w.report(OUT), 0);
        assert_eq!(w.report(IN | OUT), IN | OUT);
        assert_eq!(w.report(IN | OUT), 0);
        w.seen &= !IN;
        assert_eq!(w.report(IN | OUT), IN | OUT);
        assert_eq!(w.report(OUT), 0);
        assert_eq!(w.report(IN | OUT), IN | OUT);
    }

    #[test]
    fn one_shot_stops() {
        let mut w = Watch {
            want: IN | ONESHOT,
            data: 0,
            seen: 0,
        };
        assert_eq!(w.report(IN), IN);
        assert_eq!(w.report(IN), 0);
    }

    #[test]
    fn errors_wake_every_waiter() {
        assert_eq!(
            linux_events(false, false, true, true) & (IN | OUT | ERR),
            IN | OUT | ERR
        );
        assert_eq!(linux_events(false, true, false, true), IN | OUT | RDHUP);
    }
}

#[cfg(test)]
mod socket_tests {
    use super::*;

    #[test]
    fn duplicates_keep_non_blocking_mode() {
        use socket2::{Domain, Protocol, SockAddr, Socket, Type};
        let s = Socket::new(Domain::IPV4, Type::STREAM, Some(Protocol::TCP)).unwrap();
        let fd = add_socket(s, true);
        let c = socket(fd).unwrap();
        // An address that does not answer: a blocking connect would wait for the timeout.
        let blocked = std::net::SocketAddr::from(([10, 255, 255, 1], 9));
        let r = c.connect(&SockAddr::from(blocked));
        assert!(
            matches!(&r, Err(e) if e.kind() == std::io::ErrorKind::WouldBlock || e.raw_os_error() == Some(10035)),
            "{r:?}"
        );
        close(fd);
    }
}

//! Memory below 4 GiB for 32-bit guests.
//!
//! Guest pointers are host pointers here too, so everything a 32-bit guest can address
//! (libraries, stacks, heap blocks, strings Droine hands out, JNI tables) lives in regions
//! reserved below 4 GiB. Hook addresses lie in a reserved range that is never committed.

use std::collections::{BTreeMap, HashMap};
use std::sync::{Mutex, OnceLock};

const PAGE: u64 = 4096;
const CHUNK: u64 = 64 << 20;
/// Hook slots: each host function the guest can call has one 4-byte slot.
pub const HOOKS: u32 = 1 << 18;

#[cfg(windows)]
fn reserve(len: u64, commit: bool) -> Option<u64> {
    use windows_sys::Win32::System::Memory as m;
    // Walk the free regions below 4 GiB, high addresses first: the JVM prefers low ones for
    // its compressed heap.
    let mut at: u64 = 0xf000_0000u64.saturating_sub(len) & !0xffff;
    while at >= 0x100_0000 {
        // SAFETY: the structure is plain data that the call fills in.
        let mut i: m::MEMORY_BASIC_INFORMATION = unsafe { std::mem::zeroed() };
        // SAFETY: querying any address is allowed; the buffer has the given size.
        let k = unsafe { m::VirtualQuery(at as *const _, &mut i, std::mem::size_of_val(&i)) };
        if k == 0 {
            return None;
        }
        let (rb, rs) = (i.BaseAddress as u64, i.RegionSize as u64);
        if i.State == m::MEM_FREE && rb + rs >= at + len {
            let (kind, prot) = if commit {
                (m::MEM_RESERVE | m::MEM_COMMIT, m::PAGE_READWRITE)
            } else {
                (m::MEM_RESERVE, m::PAGE_NOACCESS)
            };
            // SAFETY: reserving fresh pages at a free address touches nothing else.
            let p = unsafe { m::VirtualAlloc(at as *const _, len as usize, kind, prot) };
            if !p.is_null() {
                return Some(p as u64);
            }
            at = at.saturating_sub(0x1_0000);
        } else {
            // Continue below this region.
            at = rb.saturating_sub(len) & !0xffff;
        }
    }
    None
}
#[cfg(not(windows))]
fn reserve(_: u64, _: bool) -> Option<u64> {
    None
}

struct Heap {
    /// Free page ranges: start to length.
    free: BTreeMap<u64, u64>,
    /// Free blocks by size class.
    lists: [Vec<u32>; CLASSES],
    /// Blocks bigger than any class: user address to (pages, length).
    large: HashMap<u32, (u64, u64)>,
}

const CLASSES: usize = 9; // blocks of 32 .. 8192 bytes, header included
/// Bytes in front of a small block; its last eight hold size and kind.
const HEAD: u32 = 16;
const MAGIC: u32 = 0xa320_0000;
const FREED: u32 = 0xa32f_0000;
const LARGE: u32 = 0xffff;

fn heap() -> std::sync::MutexGuard<'static, Heap> {
    static H: OnceLock<Mutex<Heap>> = OnceLock::new();
    H.get_or_init(|| {
        Mutex::new(Heap {
            free: BTreeMap::new(),
            lists: Default::default(),
            large: HashMap::new(),
        })
    })
    .lock()
    .unwrap_or_else(|e| e.into_inner())
}

/// Base of the hook range: `HOOKS` four-byte slots that are never mapped; 0 if none could be
/// reserved.
pub fn hooks() -> u32 {
    static B: OnceLock<u32> = OnceLock::new();
    *B.get_or_init(|| reserve(HOOKS as u64 * 4, false).unwrap_or(0) as u32)
}

/// True if 32-bit guests can run on this host.
pub fn available() -> bool {
    static A: OnceLock<bool> = OnceLock::new();
    *A.get_or_init(|| hooks() != 0 && map(PAGE as u32, PAGE as u32) != 0)
}

impl Heap {
    fn pages(&mut self, len: u64, align: u64) -> u64 {
        let len = (len + PAGE - 1) & !(PAGE - 1);
        let align = align.max(PAGE);
        let found = self.free.iter().find_map(|(&s, &l)| {
            let a = (s + align - 1) & !(align - 1);
            (a + len <= s + l).then_some((s, l, a))
        });
        let (s, l, a) = match found {
            Some(f) => f,
            None => {
                let n = ((len + align + 0xffff) & !0xffff).max(CHUNK);
                let Some(b) = reserve(n, true) else { return 0 };
                let a = (b + align - 1) & !(align - 1);
                (b, n, a)
            }
        };
        self.free.remove(&s);
        if a > s {
            self.free.insert(s, a - s);
        }
        if a + len < s + l {
            self.free.insert(a + len, s + l - a - len);
        }
        // SAFETY: the range is committed memory of this heap that nobody else uses.
        unsafe { std::ptr::write_bytes(a as *mut u8, 0, len as usize) };
        a
    }
    fn release(&mut self, a: u64, len: u64) {
        let (mut a, mut len) = (a, (len + PAGE - 1) & !(PAGE - 1));
        if let Some((&s, &l)) = self.free.range(..a).next_back() {
            if s + l == a {
                self.free.remove(&s);
                a = s;
                len += l;
            }
        }
        if let Some(l) = self.free.remove(&(a + len)) {
            len += l;
        }
        self.free.insert(a, len);
    }
}

/// Zeroed pages, aligned to `align` (at least a page); 0 if memory is exhausted.
pub fn map(len: u32, align: u32) -> u32 {
    heap().pages(len.max(1) as u64, align as u64) as u32
}
/// Returns pages from [`map`].
pub fn unmap(a: u32, len: u32) {
    if a != 0 {
        heap().release(a as u64, len as u64);
    }
}

fn class(size: u32) -> Option<usize> {
    let total = size.checked_add(HEAD)?.max(32);
    let k = (32 - (total - 1).leading_zeros()) as usize;
    (k - 5 < CLASSES).then_some(k - 5)
}

/// A heap block of `size` bytes aligned to `align` (at least 16); 0 if memory is exhausted.
/// The eight bytes in front of it hold its size and kind.
pub fn malloc(size: u32, align: u32, zero: bool) -> u32 {
    let align = align.max(16);
    let mut h = heap();
    match class(size).filter(|_| align <= 16) {
        Some(k) => {
            if h.lists[k].is_empty() {
                let bs = 32u32 << k;
                let slab = h.pages(64 * 1024, PAGE);
                if slab == 0 {
                    return 0;
                }
                for i in (0..64 * 1024 / bs).rev() {
                    h.lists[k].push(slab as u32 + i * bs + HEAD);
                }
            }
            let Some(p) = h.lists[k].pop() else { return 0 };
            write_head(p, size, MAGIC | k as u32);
            if zero {
                // SAFETY: the block holds 32 << k bytes, header included.
                unsafe { std::ptr::write_bytes(p as *mut u8, 0, (32usize << k) - HEAD as usize) };
            }
            p
        }
        None => {
            let total = size as u64 + align as u64 + 8;
            if total >= 1 << 31 {
                return 0;
            }
            let base = h.pages(total, PAGE);
            if base == 0 {
                return 0;
            }
            let p = ((base + 8 + align as u64 - 1) & !(align as u64 - 1)) as u32;
            h.large.insert(p, (base, total));
            write_head(p, size, MAGIC | LARGE);
            p
        }
    }
}
fn write_head(p: u32, size: u32, tag: u32) {
    crate::rt::write(p as u64 - 8, &size.to_le_bytes());
    crate::rt::write(p as u64 - 4, &tag.to_le_bytes());
}
fn tag(p: u32) -> Option<(u32, u32)> {
    if p < 0x1_0000 || p & 7 != 0 || !crate::rt::readable(p as u64 - 8) {
        return None;
    }
    let (s, t): (u32, u32) = (crate::rt::read(p as u64 - 8), crate::rt::read(p as u64 - 4));
    (t & 0xffff_0000 == MAGIC).then_some((s, t & 0xffff))
}
/// Size of a live block; 0 for other pointers.
pub fn msize(p: u32) -> u32 {
    tag(p).map_or(0, |t| t.0)
}
/// Frees a block. False if `p` is not a live block; nothing is freed then.
pub fn free(p: u32) -> bool {
    if p == 0 {
        return true;
    }
    let mut h = heap();
    let Some((_, k)) = tag(p) else { return false };
    crate::rt::write(p as u64 - 4, &FREED.to_le_bytes());
    if k == LARGE {
        if let Some((b, n)) = h.large.remove(&p) {
            h.release(b, n);
        }
    } else if (k as usize) < CLASSES {
        h.lists[k as usize].push(p);
    }
    true
}
/// Resizes a block.
pub fn realloc(p: u32, size: u32) -> u32 {
    if p == 0 {
        return malloc(size, 8, false);
    }
    let Some((old, k)) = tag(p) else { return 0 };
    if k != LARGE && class(size) == Some(k as usize) {
        write_head(p, size, MAGIC | k);
        return p;
    }
    let n = malloc(size, 8, false);
    if n != 0 {
        // SAFETY: both blocks hold at least the smaller size and are distinct.
        unsafe {
            std::ptr::copy_nonoverlapping(p as *const u8, n as *mut u8, old.min(size) as usize)
        };
        free(p);
    }
    n
}
/// Copies bytes into a new block, with a terminating zero.
pub fn cstring(b: &[u8]) -> u32 {
    let p = malloc(b.len() as u32 + 1, 8, true);
    if p != 0 {
        crate::rt::write(p as u64, b);
    }
    p
}

#[cfg(all(test, windows))]
mod tests {
    use super::*;
    #[test]
    fn blocks_stay_low_and_apart() {
        assert!(available());
        let a = malloc(10, 8, true);
        let b = malloc(10, 8, true);
        let c = malloc(100_000, 64, true);
        assert!(a != 0 && b != 0 && c != 0 && a != b);
        assert_eq!(c % 64, 0);
        assert_eq!((msize(a), msize(c)), (10, 100_000));
        crate::rt::write(c as u64 + 99_999, &[1]);
        assert!(free(a) && !free(a));
        let r = realloc(b, 5000);
        assert_eq!(msize(r), 5000);
        assert!(free(r) && free(c));
    }
}

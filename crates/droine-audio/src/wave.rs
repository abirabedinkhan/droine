//! Windows wave devices.

use std::collections::VecDeque;
use std::sync::atomic::{AtomicU32, Ordering};
use windows_sys::Win32::Media::Audio::*;
use windows_sys::Win32::Media::{MMTIME, MMTIME_0, TIME_BYTES};

const HDR: u32 = std::mem::size_of::<WAVEHDR>() as u32;

fn format(rate: u32, ch: u16) -> WAVEFORMATEX {
    WAVEFORMATEX {
        wFormatTag: WAVE_FORMAT_PCM as u16,
        nChannels: ch,
        nSamplesPerSec: rate,
        nAvgBytesPerSec: rate * ch as u32 * 2,
        nBlockAlign: ch * 2,
        wBitsPerSample: 16,
        cbSize: 0,
    }
}
/// A block of samples with its header. Both stay in place while the device uses them.
struct Block {
    h: Box<WAVEHDR>,
    data: Vec<i16>,
}
impl Block {
    fn new(mut data: Vec<i16>) -> Block {
        // SAFETY: the header is plain data.
        let mut h: Box<WAVEHDR> = Box::new(unsafe { std::mem::zeroed() });
        h.lpData = data.as_mut_ptr() as *mut u8;
        h.dwBufferLength = data.len() as u32 * 2;
        Block { h, data }
    }
    fn done(&self) -> bool {
        let p = std::ptr::addr_of!(self.h.dwFlags) as *mut u32;
        // SAFETY: the driver sets the flags of a live header from its own thread. The field is
        // aligned although the structure is declared packed: the header starts on 8 bytes.
        let f = unsafe { AtomicU32::from_ptr(p) };
        f.load(Ordering::Acquire) & WHDR_DONE != 0
    }
}

/// An output device.
pub struct Out {
    h: HWAVEOUT,
    blocks: VecDeque<Block>,
    align: u64,
    /// Bytes played: the device counts in 32 bits.
    total: u64,
    last: u32,
}
// SAFETY: wave handles may be used from any thread; access is serialised by the owner's lock.
unsafe impl Send for Out {}
impl Out {
    pub fn open(rate: u32, ch: u16) -> Result<Out, u32> {
        let mut h = std::ptr::null_mut();
        let f = format(rate, ch);
        // SAFETY: the pointers are valid during the call; no callback is used.
        let r = unsafe { waveOutOpen(&mut h, WAVE_MAPPER, &f, 0, 0, CALLBACK_NULL) };
        if r != 0 {
            return Err(r);
        }
        // SAFETY: the handle is open.
        unsafe { waveOutPause(h) };
        Ok(Out {
            h,
            blocks: VecDeque::new(),
            align: ch as u64 * 2,
            total: 0,
            last: 0,
        })
    }
    fn collect(&mut self) {
        while self.blocks.front().is_some_and(Block::done) {
            if let Some(mut b) = self.blocks.pop_front() {
                // SAFETY: the device has finished with the header.
                unsafe { waveOutUnprepareHeader(self.h, &mut *b.h, HDR) };
            }
        }
    }
    pub fn write(&mut self, data: Vec<i16>) -> bool {
        self.collect();
        let mut b = Block::new(data);
        // SAFETY: header and data live in `blocks` until the device is done with them.
        let r = unsafe {
            match waveOutPrepareHeader(self.h, &mut *b.h, HDR) {
                0 => waveOutWrite(self.h, &mut *b.h, HDR),
                e => e,
            }
        };
        if r == 0 {
            self.blocks.push_back(b);
        }
        r == 0
    }
    /// Frames played.
    pub fn position(&mut self) -> u64 {
        let mut t = MMTIME {
            wType: TIME_BYTES,
            u: MMTIME_0 { cb: 0 },
        };
        // SAFETY: the structure is valid and its size is given.
        let cb = unsafe {
            waveOutGetPosition(self.h, &mut t, std::mem::size_of::<MMTIME>() as u32);
            t.u.cb
        };
        self.total += cb.wrapping_sub(self.last) as u64;
        self.last = cb;
        self.total / self.align
    }
    pub fn pause(&mut self, p: bool) {
        // SAFETY: the handle is open.
        unsafe {
            if p {
                waveOutPause(self.h);
            } else {
                waveOutRestart(self.h);
            }
        }
    }
    pub fn reset(&mut self, paused: bool) {
        // SAFETY: the handle is open; a reset returns all blocks.
        unsafe { waveOutReset(self.h) };
        self.collect();
        self.total = 0;
        self.last = 0;
        self.pause(paused);
    }
}
impl Drop for Out {
    fn drop(&mut self) {
        self.reset(true);
        // SAFETY: the handle is open and no block is in use.
        unsafe { waveOutClose(self.h) };
    }
}

/// A microphone.
pub struct In {
    h: HWAVEIN,
    /// In the order in which the device fills them.
    blocks: VecDeque<Block>,
    at: usize,
}
// SAFETY: as for `Out`.
unsafe impl Send for In {}
impl In {
    pub fn open(rate: u32, ch: u16) -> Result<In, u32> {
        let mut h = std::ptr::null_mut();
        let f = format(rate, ch);
        // SAFETY: the pointers are valid during the call; no callback is used.
        let r = unsafe { waveInOpen(&mut h, WAVE_MAPPER, &f, 0, 0, CALLBACK_NULL) };
        if r != 0 {
            return Err(r);
        }
        let mut i = In {
            h,
            blocks: VecDeque::new(),
            at: 0,
        };
        // 20 ms blocks, up to half a second behind.
        for _ in 0..25 {
            i.add(Block::new(vec![0; (rate / 50) as usize * ch as usize]));
        }
        // SAFETY: the handle is open.
        match unsafe { waveInStart(h) } {
            0 => Ok(i),
            e => Err(e),
        }
    }
    fn add(&mut self, mut b: Block) {
        b.h.dwFlags = 0;
        b.h.dwBytesRecorded = 0;
        // SAFETY: header and data live in `blocks` while the device uses them.
        unsafe {
            if waveInPrepareHeader(self.h, &mut *b.h, HDR) == 0 {
                waveInAddBuffer(self.h, &mut *b.h, HDR);
            }
        }
        self.blocks.push_back(b);
    }
    /// Takes what is there.
    pub fn read(&mut self, out: &mut [i16]) -> usize {
        let mut n = 0;
        while n < out.len() && self.blocks.front().is_some_and(Block::done) {
            let Some(mut b) = self.blocks.pop_front() else {
                break;
            };
            let have = (b.h.dwBytesRecorded as usize / 2).min(b.data.len());
            let k = have.saturating_sub(self.at).min(out.len() - n);
            out[n..n + k].copy_from_slice(&b.data[self.at..self.at + k]);
            n += k;
            self.at += k;
            if self.at < have {
                self.blocks.push_front(b);
            } else {
                self.at = 0;
                // SAFETY: the device has finished with the header.
                unsafe { waveInUnprepareHeader(self.h, &mut *b.h, HDR) };
                self.add(b);
            }
        }
        n
    }
}
impl Drop for In {
    fn drop(&mut self) {
        // SAFETY: the handle is open; a reset returns all blocks.
        unsafe {
            waveInReset(self.h);
            for b in &mut self.blocks {
                waveInUnprepareHeader(self.h, &mut *b.h, HDR);
            }
            waveInClose(self.h);
        }
    }
}

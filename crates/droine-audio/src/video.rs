//! Video decoding with the decoders of Windows.

use crate::lock;
use std::sync::{Mutex, Once};
use windows::core::{Interface, Result, GUID};
use windows::Win32::Media::MediaFoundation::*;
use windows::Win32::System::Com::{CoIncrementMTAUsage, CoTaskMemFree};

/// A decoded picture: NV12 without padding.
pub struct Frame {
    /// Width in pixels, even.
    pub width: u32,
    /// Height in pixels, even.
    pub height: u32,
    /// Presentation time in microseconds.
    pub time: i64,
    /// Brightness, then interleaved colour at half the resolution.
    pub data: Vec<u8>,
}
impl Frame {
    /// The picture as ARGB.
    pub fn argb(&self) -> Vec<i32> {
        let (w, h) = (self.width as usize, self.height as usize);
        let (luma, chroma) = self.data.split_at(w * h);
        let mut out = Vec::with_capacity(w * h);
        for y in 0..h {
            let row = &luma[y * w..(y + 1) * w];
            let uv = &chroma[y / 2 * w..(y / 2 + 1) * w];
            for x in 0..w {
                // BT.709 for high definition, BT.601 below, as decoders assume.
                let c = (row[x] as i32 - 16) * 298;
                let d = uv[x & !1] as i32 - 128;
                let e = uv[x | 1] as i32 - 128;
                let (r, g, b) = if h >= 720 {
                    (459 * e, -55 * d - 136 * e, 541 * d)
                } else {
                    (409 * e, -100 * d - 208 * e, 516 * d)
                };
                let k = |v: i32| ((c + v + 128) >> 8).clamp(0, 255);
                out.push(0xff << 24 | k(r) << 16 | k(g) << 8 | k(b));
            }
        }
        out
    }
}

struct State {
    t: IMFTransform,
    width: u32,
    height: u32,
    stride: u32,
    /// Lines of the buffer, with padding.
    lines: u32,
    out_size: u32,
    own_samples: bool,
}
/// A video decoder. Methods may be called from any thread.
pub struct Video(Mutex<State>);
// SAFETY: decoder transforms are free-threaded in the multithreaded apartment, which is kept alive.
unsafe impl Send for Video {}
// SAFETY: as above; access is serialised.
unsafe impl Sync for Video {}

pub(crate) fn start() {
    static ONCE: Once = Once::new();
    ONCE.call_once(|| {
        // SAFETY: process-wide initialisation without preconditions.
        unsafe {
            let _ = CoIncrementMTAUsage();
            let _ = MFStartup(MF_VERSION, MFSTARTUP_LITE);
        }
    });
}
fn subtype(mime: &str) -> Option<GUID> {
    Some(match mime {
        "video/avc" => MFVideoFormat_H264,
        "video/hevc" => MFVideoFormat_HEVC,
        "video/x-vnd.on2.vp9" => MFVideoFormat_VP90,
        "video/av01" => MFVideoFormat_AV1,
        _ => return None,
    })
}
/// Finds the system's decoder for a format.
fn find(sub: GUID) -> Option<IMFTransform> {
    let info = MFT_REGISTER_TYPE_INFO {
        guidMajorType: MFMediaType_Video,
        guidSubtype: sub,
    };
    let (mut list, mut n) = (std::ptr::null_mut(), 0);
    // SAFETY: the array is allocated by the call and freed below; every entry is released.
    unsafe {
        MFTEnumEx(
            MFT_CATEGORY_VIDEO_DECODER,
            MFT_ENUM_FLAG_SYNCMFT | MFT_ENUM_FLAG_LOCALMFT | MFT_ENUM_FLAG_SORTANDFILTER,
            Some(&info),
            None,
            &mut list,
            &mut n,
        )
        .ok()?;
        let mut found = None;
        for i in 0..n as usize {
            let a = (*list.add(i)).take();
            if found.is_none() {
                found = a.and_then(|a| a.ActivateObject::<IMFTransform>().ok());
            }
        }
        CoTaskMemFree(Some(list as *const _));
        found
    }
}
/// True if Windows can decode the format.
pub fn supported(mime: &str) -> bool {
    start();
    subtype(mime).is_some_and(|s| find(s).is_some())
}
pub(crate) fn pack(a: u32, b: u32) -> u64 {
    (a as u64) << 32 | b as u64
}

impl Video {
    /// Opens a decoder. H.264 and HEVC data must be Annex B.
    pub fn open(mime: &str, width: u32, height: u32) -> Option<Video> {
        start();
        let sub = subtype(mime)?;
        let t = find(sub)?;
        let make = || -> Result<State> {
            // SAFETY: plain use of an owned transform.
            unsafe {
                if let Ok(a) = t.GetAttributes() {
                    let _ = a.SetUINT32(&MF_LOW_LATENCY, 1);
                }
                let m = MFCreateMediaType()?;
                m.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Video)?;
                m.SetGUID(&MF_MT_SUBTYPE, &sub)?;
                m.SetUINT64(&MF_MT_FRAME_SIZE, pack(width.max(16), height.max(16)))?;
                m.SetUINT64(&MF_MT_PIXEL_ASPECT_RATIO, pack(1, 1))?;
                m.SetUINT32(
                    &MF_MT_INTERLACE_MODE,
                    MFVideoInterlace_MixedInterlaceOrProgressive.0 as u32,
                )?;
                t.SetInputType(0, &m, 0)?;
                let mut s = State {
                    t: t.clone(),
                    width: 0,
                    height: 0,
                    stride: 0,
                    lines: 0,
                    out_size: 0,
                    own_samples: false,
                };
                s.negotiate()?;
                t.ProcessMessage(MFT_MESSAGE_NOTIFY_BEGIN_STREAMING, 0)?;
                t.ProcessMessage(MFT_MESSAGE_NOTIFY_START_OF_STREAM, 0)?;
                Ok(s)
            }
        };
        match make() {
            Ok(s) => Some(Video(Mutex::new(s))),
            Err(e) => {
                tracing::warn!("no decoder for {mime}: {e}");
                None
            }
        }
    }
    /// Passes one access unit. False if output must be taken first.
    pub fn send(&self, data: &[u8], time: i64) -> bool {
        let s = lock(&self.0);
        let run = || -> Result<()> {
            // SAFETY: the buffer holds `data.len()` bytes while locked.
            unsafe {
                let b = MFCreateMemoryBuffer(data.len() as u32)?;
                let mut p = std::ptr::null_mut();
                b.Lock(&mut p, None, None)?;
                std::ptr::copy_nonoverlapping(data.as_ptr(), p, data.len());
                b.Unlock()?;
                b.SetCurrentLength(data.len() as u32)?;
                let x = MFCreateSample()?;
                x.AddBuffer(&b)?;
                x.SetSampleTime(time * 10)?;
                s.t.ProcessInput(0, &x, 0)
            }
        };
        match run() {
            Err(e) if e.code() == MF_E_NOTACCEPTING => false,
            Err(e) => {
                // A damaged unit is dropped.
                tracing::debug!("video unit dropped: {e}");
                true
            }
            Ok(()) => true,
        }
    }
    /// Takes a decoded picture.
    pub fn receive(&self) -> Option<Frame> {
        let mut s = lock(&self.0);
        s.receive()
            .map_err(|e| tracing::warn!("video decoder: {e}"))
            .ok()?
    }
    /// Drops everything in progress.
    pub fn flush(&self) {
        // SAFETY: plain use of an owned transform.
        unsafe {
            let _ = lock(&self.0).t.ProcessMessage(MFT_MESSAGE_COMMAND_FLUSH, 0);
        }
    }
    /// Makes the remaining pictures available.
    pub fn drain(&self) {
        let s = lock(&self.0);
        // SAFETY: plain use of an owned transform.
        unsafe {
            let _ = s.t.ProcessMessage(MFT_MESSAGE_NOTIFY_END_OF_STREAM, 0);
            let _ = s.t.ProcessMessage(MFT_MESSAGE_COMMAND_DRAIN, 0);
        }
    }
}
impl State {
    /// Chooses NV12 output and learns its geometry.
    fn negotiate(&mut self) -> Result<()> {
        // SAFETY: plain use of an owned transform; the aperture is read into a structure of its size.
        unsafe {
            let mut i = 0;
            let m = loop {
                let m = self.t.GetOutputAvailableType(0, i)?;
                if m.GetGUID(&MF_MT_SUBTYPE)? == MFVideoFormat_NV12 {
                    break m;
                }
                i += 1;
            };
            self.t.SetOutputType(0, &m, 0)?;
            let size = m.GetUINT64(&MF_MT_FRAME_SIZE)?;
            let (w, h) = ((size >> 32) as u32, size as u32);
            self.stride = m.GetUINT32(&MF_MT_DEFAULT_STRIDE).unwrap_or(w).max(w);
            self.lines = h;
            (self.width, self.height) = (w, h);
            let mut area = MFVideoArea::default();
            let bytes = std::slice::from_raw_parts_mut(
                &mut area as *mut MFVideoArea as *mut u8,
                std::mem::size_of::<MFVideoArea>(),
            );
            if m.GetBlob(&MF_MT_MINIMUM_DISPLAY_APERTURE, bytes, None)
                .is_ok()
                && area.Area.cx > 0
                && area.Area.cy > 0
            {
                self.width = (area.Area.cx as u32).min(w);
                self.height = (area.Area.cy as u32).min(h);
            }
            self.width &= !1;
            self.height &= !1;
            let info = self.t.GetOutputStreamInfo(0)?;
            let own =
                MFT_OUTPUT_STREAM_PROVIDES_SAMPLES.0 | MFT_OUTPUT_STREAM_CAN_PROVIDE_SAMPLES.0;
            self.own_samples = info.dwFlags & own as u32 != 0;
            self.out_size = info.cbSize.max(self.stride * h * 3 / 2);
        }
        Ok(())
    }
    fn receive(&mut self) -> Result<Option<Frame>> {
        loop {
            // SAFETY: the sample and buffers are owned; the wrapper's fields are released below.
            unsafe {
                let sample = if self.own_samples {
                    None
                } else {
                    let x = MFCreateSample()?;
                    x.AddBuffer(&MFCreateMemoryBuffer(self.out_size)?)?;
                    Some(x)
                };
                let mut out = [MFT_OUTPUT_DATA_BUFFER {
                    dwStreamID: 0,
                    pSample: std::mem::ManuallyDrop::new(sample),
                    dwStatus: 0,
                    pEvents: std::mem::ManuallyDrop::new(None),
                }];
                let mut status = 0;
                let r = self.t.ProcessOutput(0, &mut out, &mut status);
                let [o] = out;
                let sample = std::mem::ManuallyDrop::into_inner(o.pSample);
                drop(std::mem::ManuallyDrop::into_inner(o.pEvents));
                match r {
                    Ok(()) => {}
                    Err(e) if e.code() == MF_E_TRANSFORM_STREAM_CHANGE => {
                        self.negotiate()?;
                        continue;
                    }
                    Err(e) if e.code() == MF_E_TRANSFORM_NEED_MORE_INPUT => return Ok(None),
                    Err(e) => return Err(e),
                }
                let Some(x) = sample else { return Ok(None) };
                let time = x.GetSampleTime().unwrap_or(0) / 10;
                let b = x.ConvertToContiguousBuffer()?;
                let data = self.copy(&b)?;
                return Ok(Some(Frame {
                    width: self.width,
                    height: self.height,
                    time,
                    data,
                }));
            }
        }
    }
    /// Copies the visible part.
    fn copy(&self, b: &IMFMediaBuffer) -> Result<Vec<u8>> {
        let (w, h) = (self.width as usize, self.height as usize);
        rows(b, w, h, self.stride as usize, self.lines as usize)
    }
}
/// Copies an NV12 picture whose buffer has `lines` lines, without padding.
pub(crate) fn rows(
    b: &IMFMediaBuffer,
    w: usize,
    h: usize,
    stride: usize,
    lines: usize,
) -> Result<Vec<u8>> {
    let mut out = Vec::with_capacity(w * h * 3 / 2);
    // SAFETY: rows are read within the length or pitch that the buffer reports.
    unsafe {
        if let Ok(d) = b.cast::<IMF2DBuffer>() {
            let (mut p, mut pitch) = (std::ptr::null_mut(), 0);
            if d.Lock2D(&mut p, &mut pitch).is_ok() {
                for y in 0..h {
                    let row = p.offset(y as isize * pitch as isize);
                    out.extend_from_slice(std::slice::from_raw_parts(row, w));
                }
                for y in 0..h / 2 {
                    let row = p.offset((lines + y) as isize * pitch as isize);
                    out.extend_from_slice(std::slice::from_raw_parts(row, w));
                }
                let _ = d.Unlock2D();
                return Ok(out);
            }
        }
        let (mut p, mut n) = (std::ptr::null_mut(), 0);
        b.Lock(&mut p, None, Some(&mut n))?;
        let all = std::slice::from_raw_parts(p, n as usize);
        let start = stride * lines;
        let rows = (0..h)
            .map(|y| y * stride)
            .chain((0..h / 2).map(|y| start + y * stride));
        for at in rows {
            match all.get(at..at + w) {
                Some(r) => out.extend_from_slice(r),
                None => out.resize(out.len() + w, 128),
            }
        }
        b.Unlock()?;
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn colours() {
        let f = Frame {
            width: 2,
            height: 2,
            time: 0,
            data: vec![235, 16, 81, 81, 128, 128],
        };
        let v = f.argb();
        assert_eq!(v[0] as u32, 0xffff_ffff);
        assert_eq!(v[1] as u32, 0xff00_0000);
        assert_eq!((v[2] as u32) & 0xff, (v[2] as u32) >> 8 & 0xff);
    }
    #[test]
    fn unknown_formats() {
        assert!(Video::open("video/none", 16, 16).is_none());
        assert!(!supported("video/none"));
    }
}

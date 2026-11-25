//! Pictures of the first camera, as Windows provides it.

use crate::video::{pack, rows, start, Frame};
use std::sync::atomic::{AtomicBool, Ordering::SeqCst};
use std::time::{Duration, Instant};
use windows::core::Result;
use windows::Win32::Media::MediaFoundation::*;
use windows::Win32::System::Com::CoTaskMemFree;

const STREAM: u32 = MF_SOURCE_READER_FIRST_VIDEO_STREAM.0 as u32;

/// Cameras that are present, at most one. Asking does not turn it on.
pub fn count() -> usize {
    if crate::silent() {
        return 1;
    }
    start();
    devices().len().min(1)
}
fn devices() -> Vec<IMFActivate> {
    let mut out = vec![];
    // SAFETY: the array is allocated by the call, its entries are taken and it is freed.
    unsafe {
        let Ok(a) = attributes() else { return out };
        let key = &MF_DEVSOURCE_ATTRIBUTE_SOURCE_TYPE;
        let _ = a.SetGUID(key, &MF_DEVSOURCE_ATTRIBUTE_SOURCE_TYPE_VIDCAP_GUID);
        let (mut list, mut n) = (std::ptr::null_mut(), 0);
        if MFEnumDeviceSources(&a, &mut list, &mut n).is_ok() {
            for i in 0..n as usize {
                out.extend((*list.add(i)).take());
            }
            CoTaskMemFree(Some(list as *const _));
        }
    }
    out
}
fn attributes() -> Result<IMFAttributes> {
    let mut a = None;
    // SAFETY: plain creation.
    unsafe { MFCreateAttributes(&mut a, 1)? };
    a.ok_or_else(windows::core::Error::empty)
}

struct Device {
    source: IMFMediaSource,
    reader: IMFSourceReader,
}
impl Device {
    fn open(width: u32, height: u32) -> Result<Device> {
        start();
        let first = devices().into_iter().next();
        let d =
            first.ok_or_else(|| windows::core::Error::from(MF_E_NO_CAPTURE_DEVICES_AVAILABLE))?;
        // SAFETY: plain use of owned objects.
        unsafe {
            let source: IMFMediaSource = d.ActivateObject()?;
            match Self::reader(&source, width, height) {
                Ok(reader) => Ok(Device { source, reader }),
                Err(e) => {
                    let _ = source.Shutdown();
                    Err(e)
                }
            }
        }
    }
    fn reader(source: &IMFMediaSource, width: u32, height: u32) -> Result<IMFSourceReader> {
        // SAFETY: plain use of owned objects.
        unsafe {
            let a = attributes()?;
            a.SetUINT32(&MF_SOURCE_READER_ENABLE_VIDEO_PROCESSING, 1)?;
            let r = MFCreateSourceReaderFromMediaSource(source, &a)?;
            // The device's own format that is nearest to what was asked for.
            let mut best = None;
            let mut i = 0;
            while let Ok(m) = r.GetNativeMediaType(STREAM, i) {
                i += 1;
                let z = m.GetUINT64(&MF_MT_FRAME_SIZE).unwrap_or(0);
                let f = m.GetUINT64(&MF_MT_FRAME_RATE).unwrap_or(0);
                let fps = (f >> 32) / (f & 0xffff_ffff).max(1);
                let (w, h) = ((z >> 32) as u32, z as u32);
                let slow = if fps < 24 { 300 } else { 0 };
                let miss = w.abs_diff(width) + h.abs_diff(height) + slow;
                if w > 0 && best.as_ref().is_none_or(|(b, _, _)| miss < *b) {
                    best = Some((miss, z, m));
                }
            }
            let t = MFCreateMediaType()?;
            t.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Video)?;
            t.SetGUID(&MF_MT_SUBTYPE, &MFVideoFormat_NV12)?;
            if let Some((_, z, m)) = &best {
                r.SetCurrentMediaType(STREAM, None, m)?;
                t.SetUINT64(&MF_MT_FRAME_SIZE, *z)?;
            }
            t.SetUINT64(&MF_MT_PIXEL_ASPECT_RATIO, pack(1, 1))?;
            r.SetCurrentMediaType(STREAM, None, &t)?;
            Ok(r)
        }
    }
    fn read(&self) -> Result<Option<Frame>> {
        // SAFETY: plain use of owned objects.
        unsafe {
            let (mut flags, mut sample) = (0, None);
            self.reader
                .ReadSample(STREAM, 0, None, Some(&mut flags), None, Some(&mut sample))?;
            if flags & (MF_SOURCE_READERF_ERROR.0 | MF_SOURCE_READERF_ENDOFSTREAM.0) as u32 != 0 {
                return Err(MF_E_END_OF_STREAM.into());
            }
            let Some(x) = sample else { return Ok(None) };
            let m = self.reader.GetCurrentMediaType(STREAM)?;
            let z = m.GetUINT64(&MF_MT_FRAME_SIZE)?;
            let (w, h) = ((z >> 32) as u32, z as u32);
            let stride = m.GetUINT32(&MF_MT_DEFAULT_STRIDE).unwrap_or(w).max(w);
            let (width, height) = (w & !1, h & !1);
            let b = x.ConvertToContiguousBuffer()?;
            Ok(Some(Frame {
                width,
                height,
                time: 0,
                data: rows(
                    &b,
                    width as usize,
                    height as usize,
                    stride as usize,
                    h as usize,
                )?,
            }))
        }
    }
}
impl Drop for Device {
    fn drop(&mut self) {
        // SAFETY: the source is owned; this turns the camera off.
        unsafe {
            let _ = self.source.Shutdown();
        }
    }
}

/// An open camera. `read` may run on one thread while another closes it.
pub struct Camera {
    dev: std::sync::Mutex<Option<Device>>,
    closed: AtomicBool,
    began: Instant,
    size: (u32, u32),
}
// SAFETY: source and reader live in the multithreaded apartment; access is serialised.
unsafe impl Send for Camera {}
// SAFETY: as above.
unsafe impl Sync for Camera {}
impl Camera {
    /// Turns the camera on, with a size near the one given.
    pub fn open(width: u32, height: u32) -> Option<Camera> {
        let dev = if crate::silent() {
            None
        } else {
            let d = Device::open(width, height);
            Some(d.map_err(|e| tracing::warn!("camera: {e}")).ok()?)
        };
        Some(Camera {
            dev: dev.into(),
            closed: false.into(),
            began: Instant::now(),
            size: ((width & !1).max(2), (height & !1).max(2)),
        })
    }
    /// Waits for a picture. None once it is closed or the device failed.
    pub fn read(&self) -> Option<Frame> {
        if crate::silent() {
            std::thread::sleep(Duration::from_millis(33));
            return (!self.closed.load(SeqCst)).then(|| self.pattern());
        }
        let mut d = crate::lock(&self.dev);
        while !self.closed.load(SeqCst) {
            match d.as_ref()?.read() {
                Ok(Some(f)) => return Some(f),
                Ok(None) => {}
                Err(e) => {
                    tracing::warn!("camera: {e}");
                    break;
                }
            }
        }
        *d = None;
        None
    }
    /// Turns the camera off. A read in progress ends with its picture first.
    pub fn close(&self) {
        self.closed.store(true, SeqCst);
        crate::lock(&self.dev).take();
    }
    /// What tests see: a moving ramp.
    fn pattern(&self) -> Frame {
        let (w, h) = self.size;
        let shift = self.began.elapsed().as_millis() as u32 / 20;
        let mut data = Vec::with_capacity((w * h * 3 / 2) as usize);
        for y in 0..h {
            data.extend((0..w).map(|x| (16 + (x + y * 2 + shift) % 200) as u8));
        }
        for y in 0..h / 2 {
            for x in 0..w / 2 {
                data.extend([(y * 510 / h) as u8, (x * 510 / w) as u8]);
            }
        }
        Frame {
            width: w,
            height: h,
            time: 0,
            data,
        }
    }
}

/// What the sensor of a front camera held upright would give: the middle of the picture as a
/// portrait of `h` x `w`, turned a quarter clockwise into `w` x `h`.
pub fn sensor(f: &Frame, w: u32, h: u32) -> Frame {
    let (w, h) = ((w & !1).max(2) as usize, (h & !1).max(2) as usize);
    let (fw, fh) = (f.width as usize, f.height as usize);
    // The part of the picture with the portrait's proportions.
    let (cw, ch) = if fw * w > fh * h {
        (fh * h / w, fh)
    } else {
        (fw, fw * w / h)
    };
    let (left, top) = ((fw - cw) / 2, (fh - ch) / 2);
    let (luma, chroma) = f.data.split_at(fw * fh);
    let mut data = Vec::with_capacity(w * h * 3 / 2);
    for y in 0..h {
        let sx = left + y * cw / h;
        data.extend((0..w).map(|x| luma[(top + (w - 1 - x) * ch / w) * fw + sx]));
    }
    for y in 0..h / 2 {
        let sx = (left + y * 2 * cw / h) & !1;
        for x in 0..w / 2 {
            let at = (top + (w - 2 - x * 2) * ch / w) / 2 * fw + sx;
            data.extend([chroma[at], chroma[at + 1]]);
        }
    }
    Frame {
        width: w as u32,
        height: h as u32,
        time: f.time,
        data,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pictures_without_device() {
        std::env::set_var("DROINE_HEADLESS", "1");
        assert_eq!(count(), 1);
        let c = Camera::open(64, 48).unwrap();
        let f = c.read().unwrap();
        assert_eq!((f.width, f.height, f.data.len()), (64, 48, 64 * 48 * 3 / 2));
        let s = sensor(&f, 32, 24);
        assert_eq!((s.width, s.height, s.data.len()), (32, 24, 32 * 24 * 3 / 2));
        c.close();
        assert!(c.read().is_none());
    }
    #[test]
    fn turned_clockwise() {
        let mut data = vec![0u8; 4 * 4 * 3 / 2];
        // The top left goes to the top right.
        data[0] = 9;
        let f = Frame {
            width: 4,
            height: 4,
            time: 0,
            data,
        };
        assert_eq!(sensor(&f, 4, 4).data[3], 9);
    }
}

//! AAC decoding with the decoder of Windows, for MediaCodec ("audio/mp4a-latm"): raw access
//! units in, 16-bit PCM out.

use crate::lock;
use crate::video::start;
use std::sync::Mutex;
use windows::core::Result;
use windows::Win32::Media::MediaFoundation::*;
use windows::Win32::System::Com::CoTaskMemFree;

struct State {
    t: IMFTransform,
    rate: u32,
    channels: u32,
    out_size: u32,
    own_samples: bool,
}
/// An AAC decoder. Methods may be called from any thread.
pub struct Aac(Mutex<State>);
// SAFETY: decoder transforms are free-threaded in the multithreaded apartment, which is kept alive.
unsafe impl Send for Aac {}
// SAFETY: as above; access is serialised.
unsafe impl Sync for Aac {}

fn find() -> Option<IMFTransform> {
    let info = MFT_REGISTER_TYPE_INFO {
        guidMajorType: MFMediaType_Audio,
        guidSubtype: MFAudioFormat_AAC,
    };
    let (mut list, mut n) = (std::ptr::null_mut(), 0);
    // SAFETY: the array is allocated by the call and freed below; every entry is released.
    unsafe {
        MFTEnumEx(
            MFT_CATEGORY_AUDIO_DECODER,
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

/// True if Windows can decode AAC.
pub fn supported() -> bool {
    start();
    find().is_some()
}

/// Rate and channels from an AudioSpecificConfig, for streams that give no others.
fn from_config(c: &[u8]) -> Option<(u32, u32)> {
    const RATES: [u32; 13] = [
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350,
    ];
    let v = u16::from_be_bytes([*c.first()?, *c.get(1)?]);
    let rate = *RATES.get(((v >> 7) & 15) as usize)?;
    Some((rate, ((v >> 3) & 15) as u32))
}

impl Aac {
    /// Opens a decoder for a stream with this AudioSpecificConfig ("csd-0"); rate and channels
    /// of 0 are taken from it.
    pub fn open(rate: u32, channels: u32, config: &[u8]) -> Option<Aac> {
        start();
        let t = find()?;
        let (r0, c0) = from_config(config).unwrap_or((44100, 2));
        let (rate, channels) = (
            if rate == 0 { r0 } else { rate },
            if channels == 0 { c0.max(1) } else { channels },
        );
        let make = || -> Result<State> {
            // SAFETY: plain use of an owned transform.
            unsafe {
                let m = MFCreateMediaType()?;
                m.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Audio)?;
                m.SetGUID(&MF_MT_SUBTYPE, &MFAudioFormat_AAC)?;
                m.SetUINT32(&MF_MT_AUDIO_SAMPLES_PER_SECOND, rate)?;
                m.SetUINT32(&MF_MT_AUDIO_NUM_CHANNELS, channels)?;
                m.SetUINT32(&MF_MT_AUDIO_BITS_PER_SAMPLE, 16)?;
                m.SetUINT32(&MF_MT_AAC_PAYLOAD_TYPE, 0)?;
                // HEAACWAVEINFO after WAVEFORMATEX: payload 0 (raw), profile unknown, then the config.
                let mut user = vec![0u8, 0, 0xfe, 0, 0, 0, 0, 0, 0, 0, 0, 0];
                user.extend_from_slice(config);
                m.SetBlob(&MF_MT_USER_DATA, &user)?;
                t.SetInputType(0, &m, 0)?;
                let mut s = State {
                    t: t.clone(),
                    rate,
                    channels,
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
            Ok(s) => Some(Aac(Mutex::new(s))),
            Err(e) => {
                tracing::warn!("no AAC decoder: {e}");
                None
            }
        }
    }
    /// Rate and channels of the PCM that comes out.
    pub fn shape(&self) -> (u32, u32) {
        let s = lock(&self.0);
        (s.rate, s.channels)
    }
    /// Decodes one access unit; the PCM that is ready, interleaved (often one unit behind).
    pub fn decode(&self, data: &[u8], time: i64) -> Vec<i16> {
        let mut s = lock(&self.0);
        let mut pcm = vec![];
        let _ = s.drain_into(&mut pcm);
        let put = || -> Result<()> {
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
        if !data.is_empty() {
            if let Err(e) = put() {
                tracing::debug!("AAC unit dropped: {e}");
            }
        }
        let _ = s.drain_into(&mut pcm);
        pcm
    }
    /// Drops everything in progress.
    pub fn flush(&self) {
        // SAFETY: plain use of an owned transform.
        unsafe {
            let _ = lock(&self.0).t.ProcessMessage(MFT_MESSAGE_COMMAND_FLUSH, 0);
        }
    }
}

impl State {
    /// Chooses 16-bit PCM output.
    fn negotiate(&mut self) -> Result<()> {
        // SAFETY: plain use of an owned transform.
        unsafe {
            let mut i = 0;
            let m = loop {
                let m = self.t.GetOutputAvailableType(0, i)?;
                if m.GetGUID(&MF_MT_SUBTYPE)? == MFAudioFormat_PCM
                    && m.GetUINT32(&MF_MT_AUDIO_BITS_PER_SAMPLE).unwrap_or(0) == 16
                {
                    break m;
                }
                i += 1;
            };
            self.t.SetOutputType(0, &m, 0)?;
            self.rate = m
                .GetUINT32(&MF_MT_AUDIO_SAMPLES_PER_SECOND)
                .unwrap_or(self.rate);
            self.channels = m
                .GetUINT32(&MF_MT_AUDIO_NUM_CHANNELS)
                .unwrap_or(self.channels);
            let info = self.t.GetOutputStreamInfo(0)?;
            let own =
                MFT_OUTPUT_STREAM_PROVIDES_SAMPLES.0 | MFT_OUTPUT_STREAM_CAN_PROVIDE_SAMPLES.0;
            self.own_samples = info.dwFlags & own as u32 != 0;
            // An access unit gives up to 2048 frames (HE-AAC).
            self.out_size = info.cbSize.max(2048 * 2 * self.channels.max(2) * 2);
        }
        Ok(())
    }
    /// Takes all the PCM the decoder has.
    fn drain_into(&mut self, pcm: &mut Vec<i16>) -> Result<()> {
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
                    Err(e) if e.code() == MF_E_TRANSFORM_NEED_MORE_INPUT => return Ok(()),
                    Err(e) => return Err(e),
                }
                let Some(x) = sample else { return Ok(()) };
                let b = x.ConvertToContiguousBuffer()?;
                let (mut p, mut n) = (std::ptr::null_mut(), 0);
                b.Lock(&mut p, None, Some(&mut n))?;
                let bytes = std::slice::from_raw_parts(p, n as usize);
                pcm.extend(
                    bytes
                        .chunks_exact(2)
                        .map(|c| i16::from_le_bytes([c[0], c[1]])),
                );
                b.Unlock()?;
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn config() {
        // AAC LC, 44100 Hz, stereo.
        assert_eq!(from_config(&[0x12, 0x10]), Some((44100, 2)));
        // 48000 Hz, mono.
        assert_eq!(from_config(&[0x11, 0x88]), Some((48000, 1)));
    }
    /// Encodes a tone with Windows' AAC encoder: the frames and the stream's config.
    fn encode_tone() -> Option<(Vec<Vec<u8>>, Vec<u8>)> {
        start();
        let info = MFT_REGISTER_TYPE_INFO {
            guidMajorType: MFMediaType_Audio,
            guidSubtype: MFAudioFormat_AAC,
        };
        let (mut list, mut n) = (std::ptr::null_mut(), 0);
        // SAFETY: test use of Media Foundation as in the decoder above.
        unsafe {
            MFTEnumEx(
                MFT_CATEGORY_AUDIO_ENCODER,
                MFT_ENUM_FLAG_SYNCMFT | MFT_ENUM_FLAG_SORTANDFILTER,
                None,
                Some(&info),
                &mut list,
                &mut n,
            )
            .ok()?;
            if n == 0 {
                return None;
            }
            let t: IMFTransform = (*list).take()?.ActivateObject().ok()?;
            CoTaskMemFree(Some(list as *const _));
            let o = MFCreateMediaType().ok()?;
            o.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Audio).ok()?;
            o.SetGUID(&MF_MT_SUBTYPE, &MFAudioFormat_AAC).ok()?;
            o.SetUINT32(&MF_MT_AUDIO_BITS_PER_SAMPLE, 16).ok()?;
            o.SetUINT32(&MF_MT_AUDIO_SAMPLES_PER_SECOND, 44100).ok()?;
            o.SetUINT32(&MF_MT_AUDIO_NUM_CHANNELS, 2).ok()?;
            o.SetUINT32(&MF_MT_AUDIO_AVG_BYTES_PER_SECOND, 16000).ok()?;
            t.SetOutputType(0, &o, 0).ok()?;
            let i = MFCreateMediaType().ok()?;
            i.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Audio).ok()?;
            i.SetGUID(&MF_MT_SUBTYPE, &MFAudioFormat_PCM).ok()?;
            i.SetUINT32(&MF_MT_AUDIO_BITS_PER_SAMPLE, 16).ok()?;
            i.SetUINT32(&MF_MT_AUDIO_SAMPLES_PER_SECOND, 44100).ok()?;
            i.SetUINT32(&MF_MT_AUDIO_NUM_CHANNELS, 2).ok()?;
            t.SetInputType(0, &i, 0).ok()?;
            let cur = t.GetOutputCurrentType(0).ok()?;
            let mut user = vec![0u8; 64];
            let mut len = 0;
            cur.GetBlob(&MF_MT_USER_DATA, &mut user, Some(&mut len))
                .ok()?;
            let config = user[12..len as usize].to_vec();
            let pcm: Vec<u8> = (0..44100)
                .flat_map(|k| {
                    let v = ((k as f32 * 440.0 * std::f32::consts::TAU / 44100.0).sin() * 12000.0)
                        as i16;
                    [v.to_le_bytes(), v.to_le_bytes()].concat()
                })
                .collect();
            let b = MFCreateMemoryBuffer(pcm.len() as u32).ok()?;
            let mut p = std::ptr::null_mut();
            b.Lock(&mut p, None, None).ok()?;
            std::ptr::copy_nonoverlapping(pcm.as_ptr(), p, pcm.len());
            b.Unlock().ok()?;
            b.SetCurrentLength(pcm.len() as u32).ok()?;
            let x = MFCreateSample().ok()?;
            x.AddBuffer(&b).ok()?;
            x.SetSampleTime(0).ok()?;
            x.SetSampleDuration(10_000_000).ok()?;
            t.ProcessInput(0, &x, 0).ok()?;
            let _ = t.ProcessMessage(MFT_MESSAGE_COMMAND_DRAIN, 0);
            let mut frames = vec![];
            loop {
                let size = t.GetOutputStreamInfo(0).ok()?.cbSize.max(8192);
                let x = MFCreateSample().ok()?;
                x.AddBuffer(&MFCreateMemoryBuffer(size).ok()?).ok()?;
                let mut out = [MFT_OUTPUT_DATA_BUFFER {
                    dwStreamID: 0,
                    pSample: std::mem::ManuallyDrop::new(Some(x)),
                    dwStatus: 0,
                    pEvents: std::mem::ManuallyDrop::new(None),
                }];
                let mut st = 0;
                let r = t.ProcessOutput(0, &mut out, &mut st);
                let [o] = out;
                let x = std::mem::ManuallyDrop::into_inner(o.pSample);
                drop(std::mem::ManuallyDrop::into_inner(o.pEvents));
                if r.is_err() {
                    break;
                }
                let b = x?.ConvertToContiguousBuffer().ok()?;
                let (mut p, mut n) = (std::ptr::null_mut(), 0);
                b.Lock(&mut p, None, Some(&mut n)).ok()?;
                frames.push(std::slice::from_raw_parts(p, n as usize).to_vec());
                b.Unlock().ok()?;
            }
            Some((frames, config))
        }
    }
    #[test]
    fn decodes_what_windows_encodes() {
        let Some((frames, config)) = encode_tone() else {
            return;
        };
        assert!(frames.len() > 20, "{} frames", frames.len());
        let a = Aac::open(0, 0, &config).expect("decoder");
        assert_eq!(a.shape(), (44100, 2));
        let mut pcm = vec![];
        for (i, f) in frames.iter().enumerate() {
            pcm.extend(a.decode(f, i as i64 * 23_220));
        }
        // Most of the second of tone comes back, loud.
        assert!(pcm.len() > 2 * 44100 * 3 / 4, "{} samples", pcm.len());
        let peak = pcm.iter().map(|v| v.unsigned_abs()).max().unwrap_or(0);
        assert!(peak > 6000, "peak {peak}");
    }
    #[test]
    fn opens() {
        if supported() {
            let a = Aac::open(44100, 2, &[0x12, 0x10]).expect("decoder");
            assert_eq!(a.shape(), (44100, 2));
            // Silence in, no error out.
            let _ = a.decode(&[0x21, 0x10, 0x04, 0x60, 0x8c, 0x1c], 0);
        }
    }
}

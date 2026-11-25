//! Sound files: WAV and Ogg Vorbis here, everything else through Windows Media Foundation.

/// Decoded sound.
#[derive(Debug, Clone, Default, PartialEq)]
pub struct Pcm {
    /// Frames per second.
    pub rate: u32,
    /// Interleaved channels, 1 or 2.
    pub channels: u16,
    /// Samples.
    pub data: Vec<i16>,
}

/// Decodes a whole file. `None` if its format is not known.
pub fn decode(b: &[u8]) -> Option<Pcm> {
    let p = wav(b).or_else(|| ogg(b)).or_else(|| system(b))?;
    Some(stereo(p))
}
/// Keeps at most two channels.
fn stereo(p: Pcm) -> Pcm {
    let n = p.channels as usize;
    if n <= 2 {
        return p;
    }
    let data = p.data.chunks_exact(n).flat_map(|f| [f[0], f[1]]).collect();
    Pcm {
        channels: 2,
        data,
        ..p
    }
}
fn u16_at(b: &[u8], i: usize) -> Option<u16> {
    Some(u16::from_le_bytes(b.get(i..i + 2)?.try_into().ok()?))
}
fn u32_at(b: &[u8], i: usize) -> Option<u32> {
    Some(u32::from_le_bytes(b.get(i..i + 4)?.try_into().ok()?))
}
fn wav(b: &[u8]) -> Option<Pcm> {
    if b.get(..4)? != b"RIFF" || b.get(8..12)? != b"WAVE" {
        return None;
    }
    let (mut i, mut f) = (12usize, None);
    loop {
        let n = u32_at(b, i + 4)? as usize;
        let at = i + 8;
        match b.get(i..i + 4)? {
            b"fmt " => {
                f = Some((
                    u16_at(b, at)?,
                    u16_at(b, at + 2)?,
                    u32_at(b, at + 4)?,
                    u16_at(b, at + 14)?,
                ))
            }
            b"data" => {
                let (kind, channels, rate, bits) = f?;
                let d = b.get(at..b.len().min(at.checked_add(n)?))?;
                let data = match (kind, bits) {
                    (1 | 0xfffe, 8) => d.iter().map(|x| (*x as i16 - 128) << 8).collect(),
                    (1 | 0xfffe, 16) => d
                        .chunks_exact(2)
                        .map(|x| i16::from_le_bytes([x[0], x[1]]))
                        .collect(),
                    _ => return None,
                };
                return (channels > 0).then_some(Pcm {
                    rate,
                    channels,
                    data,
                });
            }
            _ => {}
        }
        i = at.checked_add(n)?.checked_add(n & 1)?;
    }
}
fn ogg(b: &[u8]) -> Option<Pcm> {
    if b.get(..4)? != b"OggS" {
        return None;
    }
    let mut r = lewton::inside_ogg::OggStreamReader::new(std::io::Cursor::new(b)).ok()?;
    let mut data = vec![];
    while let Ok(Some(p)) = r.read_dec_packet_itl() {
        data.extend(p);
    }
    Some(Pcm {
        rate: r.ident_hdr.audio_sample_rate,
        channels: r.ident_hdr.audio_channels as u16,
        data,
    })
}

#[cfg(not(windows))]
fn system(_: &[u8]) -> Option<Pcm> {
    None
}
#[cfg(windows)]
fn system(b: &[u8]) -> Option<Pcm> {
    let b = b.to_vec();
    // On a thread of its own: the caller's COM apartment may not suit.
    let r = std::thread::spawn(move || media_foundation(&b))
        .join()
        .ok()?;
    r.map_err(|e| tracing::warn!("sound not decoded: {e}")).ok()
}
#[cfg(windows)]
fn media_foundation(b: &[u8]) -> windows::core::Result<Pcm> {
    use windows::Win32::Media::MediaFoundation::*;
    use windows::Win32::System::Com::{CoInitializeEx, COINIT_MULTITHREADED};
    use windows::Win32::UI::Shell::SHCreateMemStream;
    const AUDIO: u32 = MF_SOURCE_READER_FIRST_AUDIO_STREAM.0 as u32;
    // SAFETY: plain Media Foundation use; every interface is owned by this function.
    unsafe {
        let _ = CoInitializeEx(None, COINIT_MULTITHREADED);
        MFStartup(MF_VERSION, MFSTARTUP_LITE)?;
        let s = SHCreateMemStream(Some(b))
            .ok_or_else(|| windows::core::Error::from(windows::Win32::Foundation::E_OUTOFMEMORY))?;
        let stream = MFCreateMFByteStreamOnStream(&s)?;
        let r = MFCreateSourceReaderFromByteStream(&stream, None)?;
        let t = MFCreateMediaType()?;
        t.SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Audio)?;
        t.SetGUID(&MF_MT_SUBTYPE, &MFAudioFormat_PCM)?;
        t.SetUINT32(&MF_MT_AUDIO_BITS_PER_SAMPLE, 16)?;
        r.SetCurrentMediaType(AUDIO, None, &t)?;
        let t = r.GetCurrentMediaType(AUDIO)?;
        let mut p = Pcm {
            rate: t.GetUINT32(&MF_MT_AUDIO_SAMPLES_PER_SECOND)?,
            channels: t.GetUINT32(&MF_MT_AUDIO_NUM_CHANNELS)? as u16,
            data: vec![],
        };
        loop {
            let (mut flags, mut sample) = (0, None);
            r.ReadSample(AUDIO, 0, None, Some(&mut flags), None, Some(&mut sample))?;
            if let Some(s) = sample {
                let buf = s.ConvertToContiguousBuffer()?;
                let (mut q, mut n) = (std::ptr::null_mut(), 0);
                buf.Lock(&mut q, None, Some(&mut n))?;
                let d = std::slice::from_raw_parts(q, n as usize);
                p.data
                    .extend(d.chunks_exact(2).map(|x| i16::from_le_bytes([x[0], x[1]])));
                buf.Unlock()?;
            }
            if flags & MF_SOURCE_READERF_ENDOFSTREAM.0 as u32 != 0 {
                return Ok(p);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_wav_and_rejects_garbage() {
        let mut b = b"RIFF\0\0\0\0WAVEfmt \x10\0\0\0\x01\0\x01\0".to_vec();
        b.extend(8000u32.to_le_bytes());
        b.extend(16000u32.to_le_bytes());
        b.extend([2, 0, 16, 0]);
        b.extend(b"data\x04\0\0\0\x01\0\xff\xff");
        let p = decode(&b).unwrap();
        assert_eq!((p.rate, p.channels), (8000, 1));
        assert_eq!(p.data, [1, -1]);
        for n in 0..b.len() {
            let _ = wav(&b[..n]);
            let _ = ogg(&b[..n]);
        }
        assert_eq!(decode(b"OggSxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"), None);
    }
}

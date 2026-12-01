//! Thumbnails of pictures and videos, as Windows makes them for File Explorer (and caches).

use windows::core::HSTRING;
use windows::Win32::Foundation::SIZE;
use windows::Win32::Graphics::Gdi::{
    DeleteObject, GetDC, GetDIBits, GetObjectW, ReleaseDC, BITMAP, BITMAPINFO, BITMAPINFOHEADER,
    BI_RGB, DIB_RGB_COLORS, HGDIOBJ,
};
use windows::Win32::System::Com::{CoInitializeEx, CoUninitialize, COINIT_APARTMENTTHREADED};
use windows::Win32::UI::Shell::{
    IShellItemImageFactory, SHCreateItemFromParsingName, SIIGBF_BIGGERSIZEOK, SIIGBF_THUMBNAILONLY,
};

/// A thumbnail of the file about `w` by `h` (keeping its shape), as width, height and argb
/// pixels; `None` if Windows has none for it (no thumbnail handler, or no such file). Only the
/// thumbnail is read into memory, however large the file.
pub fn of(path: &str, w: u32, h: u32) -> Option<(u32, u32, Vec<i32>)> {
    let path = path.to_owned();
    // Thumbnail handlers expect a single-threaded apartment, which callers' threads may not be.
    std::thread::spawn(move || {
        // SAFETY: COM on this thread alone, balanced below.
        let init = unsafe { CoInitializeEx(None, COINIT_APARTMENTTHREADED) }.is_ok();
        let r = shell(&path, w.max(1), h.max(1));
        if init {
            // SAFETY: as above.
            unsafe { CoUninitialize() };
        }
        r
    })
    .join()
    .ok()
    .flatten()
}

fn shell(path: &str, w: u32, h: u32) -> Option<(u32, u32, Vec<i32>)> {
    // SAFETY: the item and bitmap are owned here; the bitmap is deleted before returning.
    unsafe {
        let item: IShellItemImageFactory =
            SHCreateItemFromParsingName(&HSTRING::from(path), None).ok()?;
        let size = SIZE {
            cx: w as i32,
            cy: h as i32,
        };
        let bmp = item
            .GetImage(size, SIIGBF_THUMBNAILONLY | SIIGBF_BIGGERSIZEOK)
            .ok()?;
        let mut info = BITMAP::default();
        let ok = GetObjectW(
            HGDIOBJ(bmp.0),
            std::mem::size_of::<BITMAP>() as i32,
            Some(&mut info as *mut BITMAP as *mut _),
        ) != 0;
        let (bw, bh) = (info.bmWidth, info.bmHeight.abs());
        let mut px = vec![0u32; (bw.max(0) * bh) as usize];
        let read = ok && bw > 0 && bh > 0 && {
            let mut bi = BITMAPINFO {
                bmiHeader: BITMAPINFOHEADER {
                    biSize: std::mem::size_of::<BITMAPINFOHEADER>() as u32,
                    biWidth: bw,
                    biHeight: -bh,
                    biPlanes: 1,
                    biBitCount: 32,
                    biCompression: BI_RGB.0,
                    ..Default::default()
                },
                ..Default::default()
            };
            let dc = GetDC(None);
            let n = GetDIBits(
                dc,
                bmp,
                0,
                bh as u32,
                Some(px.as_mut_ptr() as *mut _),
                &mut bi,
                DIB_RGB_COLORS,
            );
            ReleaseDC(None, dc);
            n == bh
        };
        let _ = DeleteObject(HGDIOBJ(bmp.0));
        if !read {
            return None;
        }
        // Pixels are BGRA, which read as little-endian words are ARGB. Photos often come without
        // alpha: all of it zero means opaque.
        let opaque = px.iter().all(|p| p >> 24 == 0);
        let px = px
            .into_iter()
            .map(|p| (if opaque { p | 0xff00_0000 } else { p }) as i32)
            .collect();
        Some((bw as u32, bh as u32, px))
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn pictures_have_thumbnails_and_others_none() {
        // A 4 by 4 red bitmap file.
        let (w, h) = (4u32, 4u32);
        let px: Vec<u8> = (0..w * h).flat_map(|_| [0u8, 0, 255, 255]).collect();
        let mut f = Vec::new();
        f.extend(b"BM");
        f.extend((54 + px.len() as u32).to_le_bytes());
        f.extend([0u8; 4]);
        f.extend(54u32.to_le_bytes());
        f.extend(40u32.to_le_bytes());
        f.extend((w as i32).to_le_bytes());
        f.extend((h as i32).to_le_bytes());
        f.extend(1u16.to_le_bytes());
        f.extend(32u16.to_le_bytes());
        f.extend([0u8; 24]);
        f.extend(&px);
        let dir = std::env::temp_dir().join(format!("droine-thumb-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let p = dir.join("red.bmp");
        std::fs::write(&p, f).unwrap();
        let t = super::of(p.to_str().unwrap(), 64, 64);
        let missing = super::of(dir.join("none.jpg").to_str().unwrap(), 64, 64);
        let _ = std::fs::remove_dir_all(&dir);
        let (tw, th, px) = t.expect("a thumbnail of a bitmap file");
        assert!(tw > 0 && th > 0 && px.len() == (tw * th) as usize);
        let mid = px[px.len() / 2] as u32;
        assert_eq!(mid & 0x00ff_ffff, 0x00ff_0000, "red, got {mid:08x}");
        assert!(missing.is_none());
    }
}

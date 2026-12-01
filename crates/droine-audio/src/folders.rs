//! The user's known folders (Pictures, Downloads, ...), wherever Windows keeps them.

use std::path::PathBuf;
use windows::Win32::System::Com::CoTaskMemFree;
use windows::Win32::UI::Shell::{
    FOLDERID_Documents, FOLDERID_Downloads, FOLDERID_Music, FOLDERID_Pictures, FOLDERID_Videos,
    SHGetKnownFolderPath, KF_FLAG_DEFAULT,
};

/// The folder for a name: Pictures, Downloads, Videos, Music or Documents.
pub fn known(name: &str) -> Option<PathBuf> {
    let id = match name {
        "Pictures" => FOLDERID_Pictures,
        "Downloads" => FOLDERID_Downloads,
        "Videos" => FOLDERID_Videos,
        "Music" => FOLDERID_Music,
        "Documents" => FOLDERID_Documents,
        _ => return None,
    };
    // SAFETY: the returned string is read, then freed with the allocator that made it.
    unsafe {
        let p = SHGetKnownFolderPath(&id, KF_FLAG_DEFAULT, None).ok()?;
        let s = p.to_string().ok();
        CoTaskMemFree(Some(p.0 as *const _));
        s.map(PathBuf::from)
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn finds_the_users_folders() {
        let p = super::known("Pictures").expect("a Pictures folder");
        assert!(p.is_absolute());
        assert!(super::known("Windows").is_none());
    }
}

//! Installer executable template.
//!
//! `setup.exe [/S]` installs the appended payload; `uninstall.exe /uninstall <pkg> [/S] [/purge]`
//! removes an app. Runs without administrator rights.
#![windows_subsystem = "windows"]

#[cfg(windows)]
mod ui;

#[cfg(not(windows))]
fn main() {
    eprintln!("Droine installers run on Windows only");
    std::process::exit(1);
}

#[cfg(windows)]
fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let has = |f: &str| args.iter().any(|a| a.eq_ignore_ascii_case(f));
    let silent = has("/S");
    let r = match args
        .iter()
        .position(|a| a.eq_ignore_ascii_case("/uninstall"))
    {
        Some(i) => win::uninstall(args.get(i + 1).map_or("", |s| s), silent, &args),
        None => win::install(silent),
    };
    if let Err(e) = r {
        if silent {
            eprintln!("error: {e}");
        } else {
            ui::message("Droine Setup", &e.to_string(), true);
        }
        std::process::exit(1);
    }
}

#[cfg(windows)]
mod win {
    use crate::ui;
    use droine_common::AppMeta;
    use droine_installer as di;
    use std::path::{Path, PathBuf};
    use std::{fs, process::Command};
    use winreg::{enums::HKEY_CURRENT_USER, RegKey};

    type Res = Result<(), Box<dyn std::error::Error>>;
    const KEY: &str = r"Software\Microsoft\Windows\CurrentVersion\Uninstall";

    /// Tests set this to leave the registry and Start Menu alone.
    fn no_shell() -> bool {
        std::env::var_os("DROINE_NO_SHELL").is_some()
    }

    fn links(label: &str) -> Vec<PathBuf> {
        let name: String = label
            .chars()
            .filter(|c| !r#"\/:*?"<>|"#.contains(*c) && !c.is_control())
            .collect();
        let name = name.trim().trim_end_matches('.');
        let name = format!("{}.lnk", if name.is_empty() { "App" } else { name });
        // Tests redirect shortcuts to a folder of their own.
        if let Some(d) = std::env::var_os("DROINE_SHELL_DIR") {
            return vec![PathBuf::from(d).join(&name)];
        }
        if no_shell() {
            return vec![];
        }
        let mut v = vec![];
        if let Some(a) = std::env::var_os("APPDATA") {
            let menu = PathBuf::from(a).join(r"Microsoft\Windows\Start Menu\Programs");
            v.push(menu.join(&name));
        }
        if let Some(d) = ui::desktop() {
            v.push(d.join(&name));
        }
        v
    }

    fn shortcut(meta: &AppMeta, app: &Path, host: &Path) -> Res {
        for l in links(&meta.label) {
            let mut s = mslnk::ShellLink::new(host)?;
            s.set_arguments(Some(format!("\"{}\"", app.display())));
            s.set_working_dir(Some(app.display().to_string()));
            s.set_name(Some(meta.label.clone()));
            let ico = app.join("app.ico");
            if ico.exists() {
                s.set_icon_location(Some(ico.display().to_string()));
            }
            s.create_lnk(&l)?;
        }
        Ok(())
    }

    pub fn install(silent: bool) -> Res {
        let exe = fs::read(std::env::current_exe()?)?;
        let z = di::payload(&exe)?;
        let h = di::header(z)?;
        let m = &h.meta;
        let l = di::Layout::user()?;
        let app = l.app(&m.package);
        if !silent {
            let verb = if app.exists() { "Update" } else { "Install" };
            let q = format!(
                "{verb} {} {}?\n\nIt will be installed for you only, in\n{}\n\nOnly install apps you trust.",
                m.label,
                m.version_name,
                app.display()
            );
            if !ui::ask("Droine Setup", &q) {
                return Ok(());
            }
        }
        let mut bar = (!silent).then(|| ui::Progress::new(&format!("Installing {}", m.label)));
        di::install(z, &l, |p| {
            if let Some(b) = &mut bar {
                b.set(p);
            }
        })?;
        drop(bar);
        // The uninstaller is this program without its payload.
        let start = z.as_ptr() as usize - exe.as_ptr() as usize;
        let stub = &exe[..start];
        let un = app.join("uninstall.exe");
        fs::write(&un, stub)?;
        let host = l.runtime(&m.runtime_version).join("droine-host.exe");
        shortcut(m, &app, &host)?;
        if !no_shell() {
            let root = RegKey::predef(HKEY_CURRENT_USER);
            let (k, _) = root.create_subkey(format!(r"{KEY}\Droine_{}", m.package))?;
            let cmd = format!("\"{}\" /uninstall {}", un.display(), m.package);
            k.set_value("DisplayName", &m.label)?;
            k.set_value("DisplayVersion", &m.version_name)?;
            k.set_value("Publisher", &"Installed with Droine")?;
            k.set_value("InstallLocation", &app.display().to_string())?;
            k.set_value("DisplayIcon", &app.join("app.ico").display().to_string())?;
            k.set_value("UninstallString", &cmd)?;
            k.set_value("QuietUninstallString", &format!("{cmd} /S"))?;
            k.set_value("NoModify", &1u32)?;
            k.set_value("NoRepair", &1u32)?;
        }
        if !silent
            && ui::ask(
                "Droine Setup",
                &format!("{} is installed. Start it now?", m.label),
            )
        {
            Command::new(host).arg(&app).spawn()?;
        }
        Ok(())
    }

    pub fn uninstall(package: &str, silent: bool, args: &[String]) -> Res {
        if !AppMeta::valid_package(package) {
            return Err("invalid package name".into());
        }
        let l = di::Layout::user()?;
        let app = l.app(package);
        let me = std::env::current_exe()?;
        if me.starts_with(&app) {
            // Windows cannot delete a running program, so continue from a temporary copy.
            let tmp =
                std::env::temp_dir().join(format!("droine-uninstall-{}.exe", std::process::id()));
            fs::copy(&me, &tmp)?;
            let mut c = Command::new(&tmp).args(args).spawn()?;
            if silent {
                // Give the copy time to find this process gone before it deletes the folder.
                let _ = c.try_wait();
            }
            return Ok(());
        }
        let label = fs::read(app.join("app.json"))
            .ok()
            .and_then(|b| serde_json::from_slice::<AppMeta>(&b).ok())
            .map_or_else(|| package.to_owned(), |m| m.label);
        if !silent && !ui::ask("Droine", &format!("Uninstall {label}?")) {
            return Ok(());
        }
        let purge = if silent {
            args.iter().any(|a| a.eq_ignore_ascii_case("/purge"))
        } else {
            ui::ask("Droine", &format!("Also delete the saved data of {label}?"))
        };
        let mut tries = 0;
        while let Err(e) = di::uninstall(package, &l, purge) {
            tries += 1;
            if tries > 20 {
                return Err(e.into());
            }
            std::thread::sleep(std::time::Duration::from_millis(250));
        }
        for f in links(&label) {
            let _ = fs::remove_file(f);
        }
        if !no_shell() {
            let root = RegKey::predef(HKEY_CURRENT_USER);
            let _ = root.delete_subkey_all(format!(r"{KEY}\Droine_{package}"));
        }
        if !silent {
            ui::message("Droine", &format!("{label} was removed."), false);
        }
        Ok(())
    }
}

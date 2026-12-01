use crate::Res;
use droine_apk::Apk;
use droine_translate::{api::ApiIndex, dex::Dex, insn};
use std::{
    fs,
    path::{Path, PathBuf},
};

/// Loads DEX files from an APK or a bare DEX.
fn load_dexes(file: &Path) -> Res<Vec<Dex>> {
    let b = fs::read(file)?;
    if b.starts_with(b"dex\n") {
        return Ok(vec![Dex::parse(&b)?]);
    }
    let mut a = Apk::open(b)?;
    let mut v = vec![];
    for n in a.dex_names() {
        v.push(Dex::parse(&a.read(&n)?).map_err(|e| format!("{n}: {e}"))?);
    }
    Ok(v)
}

/// Problems that make an APK unrunnable or degrade it.
fn warnings(a: &Apk) -> Vec<String> {
    let mut w = vec![];
    if let Some(e) = droine_native::check_abis(&a.abis()) {
        w.push(e.to_string());
    }
    if a.manifest.launcher().is_none() {
        w.push("no MAIN/LAUNCHER activity: the app cannot be started".into());
    }
    let s = a.signatures;
    if s.v1 || s.v2 || s.v3 {
        w.push("signature present but not verified".into());
    } else {
        w.push("APK is not signed".into());
    }
    w
}

pub fn inspect(file: &Path, dex: bool, disasm: bool) -> Res {
    if dex {
        for d in load_dexes(file)? {
            println!("dex 0{}: {} classes", d.version, d.classes.len());
            for c in &d.classes {
                println!("{}", c.name);
                for m in &c.methods {
                    let r = d.method(m.idx)?;
                    println!("  {}{}", r.name, r.proto.descriptor());
                    if let (true, Some(code)) = (disasm, &m.code) {
                        for l in insn::disasm(&d, code).lines() {
                            println!("    {l}");
                        }
                    }
                }
            }
        }
        return Ok(());
    }
    let a = Apk::open(fs::read(file)?)?;
    let m = &a.manifest;
    println!("package      {}", m.package);
    println!("label        {}", a.label());
    println!("version      {} ({})", m.version_name, m.version_code);
    println!("sdk          min {} target {}", m.min_sdk, m.target_sdk);
    println!(
        "launcher     {}",
        m.launcher().map_or("-", |c| c.name.as_str())
    );
    println!("abis         {}", a.abis().join(" "));
    println!("dex files    {}", a.dex_names().len());
    println!("resources    {}", a.table.len());
    println!("signatures   {:?}", a.signatures);
    for p in &m.permissions {
        println!("permission   {p}");
    }
    for c in &m.components {
        println!("{:<12} {}", c.kind, c.name);
    }
    for w in warnings(&a) {
        println!("warning: {w}");
    }
    Ok(())
}

pub fn translate(files: &[PathBuf], out: &Path) -> Res {
    let mut dexes = vec![];
    for f in files {
        dexes.extend(load_dexes(f)?);
    }
    let t0 = std::time::Instant::now();
    let t = droine_translate::translate(&dexes, &ApiIndex::default());
    println!(
        "{} classes, {} methods, {} problems in {:.2?}",
        t.classes.len(),
        t.methods,
        t.problems.len(),
        t0.elapsed()
    );
    for p in &t.problems {
        println!("{p}");
    }
    fs::write(out, droine_translate::pack(&t.classes)?)?;
    Ok(())
}

/// The user's known folders, for the default settings.
pub(crate) fn known(name: &str) -> Option<PathBuf> {
    #[cfg(windows)]
    return droine_audio::folders::known(name);
    #[cfg(not(windows))]
    return {
        let _ = name;
        None
    };
}

/// `droine config`: writes config.toml if there is none, then shows it and what it decides.
pub fn config() -> Res {
    use droine_common::config::Config;
    let p = Config::defaults(&known).create_file()?;
    let c = Config::load(&known)?;
    println!("settings file: {}", p.display());
    println!();
    print!("{}", fs::read_to_string(&p)?);
    println!();
    println!(
        "video decoding: {}",
        if c.hardware_acceleration {
            "graphics card where possible"
        } else {
            "processor only"
        }
    );
    println!("/sdcard: {}", c.storage.display());
    for (name, _) in droine_common::config::SHARED_FOLDERS {
        println!("/sdcard/{name}: {}", c.folder(name).display());
    }
    Ok(())
}

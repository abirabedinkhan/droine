//! `droine build`, `run` and `doctor`.

use crate::Res;
use droine_apk::Apk;
use droine_common::{AppMeta, Unsupported};
use droine_installer::{png_to_ico, Builder};
use droine_translate::{api::ApiIndex, dex::Dex};
use std::collections::hash_map::DefaultHasher;
use std::hash::{Hash, Hasher};
use std::path::{Path, PathBuf};
use std::{fs, process::Command};

/// Directory with the host, stub, framework jar and JRE.
pub fn home() -> Res<PathBuf> {
    let exe = std::env::current_exe()?;
    let dir = exe.parent().ok_or("no exe directory")?;
    let mut tries: Vec<PathBuf> = std::env::var_os("DROINE_HOME")
        .map(PathBuf::from)
        .into_iter()
        .collect();
    tries.push(dir.into());
    tries.push(dir.join("../../.tools/home"));
    tries
        .into_iter()
        .find(|d| d.join("droine-framework.jar").exists())
        .ok_or_else(|| "runtime files not found; run `cargo xtask dist` or set DROINE_HOME".into())
}

/// A translated app ready to be packed or run.
pub struct App {
    pub meta: AppMeta,
    pub files: Vec<(String, Vec<u8>)>,
    pub report: Report,
}

/// What will not work, as found at build time.
#[derive(serde::Serialize)]
pub struct Report {
    pub package: String,
    pub classes: usize,
    pub methods: usize,
    pub untranslated: Vec<Unsupported>,
    pub missing_apis: Vec<Unsupported>,
    pub missing_native: Vec<Unsupported>,
}

pub fn prepare(apk_path: &Path, home: &Path) -> Res<App> {
    let bytes = fs::read(apk_path).map_err(|e| format!("{}: {e}", apk_path.display()))?;
    let mut apk = Apk::open(bytes)?;
    let m = apk.manifest.clone();
    if !AppMeta::valid_package(&m.package) {
        return Err(format!("invalid package name {:?}", m.package).into());
    }
    if let Some(e) = droine_native::check_abis(&apk.abis()) {
        return Err(Box::new(e));
    }
    let launcher = m
        .launcher()
        .ok_or("no MAIN/LAUNCHER activity: the app cannot be started")?;
    let mut dexes = vec![];
    for n in apk.dex_names() {
        dexes.push(Dex::parse(&apk.read(&n)?).map_err(|e| format!("{n}: {e}"))?);
    }
    if dexes.is_empty() {
        return Err("the APK contains no code".into());
    }
    let jar = fs::read(home.join("droine-framework.jar"))?;
    let api = ApiIndex::from_jar(&jar)?;
    // Generated stubs satisfy the linker but not the report, which looks at real classes only.
    let real = ApiIndex::from_jar(&fs::read(home.join("droine-api.jar"))?)?;
    let t = droine_translate::translate(&dexes, &api);
    let abi = droine_native::choose_abi(&apk.abis()).unwrap_or(droine_native::ABI);
    let prefix = format!("lib/{abi}/");
    let names: Vec<String> = apk
        .names
        .iter()
        .filter(|n| n.starts_with(&prefix) && n.ends_with(".so"))
        .cloned()
        .collect();
    let mut libs = vec![];
    for n in &names {
        libs.push(apk.read(n)?);
    }
    let report = Report {
        package: m.package.clone(),
        classes: t.classes.len(),
        methods: t.methods,
        missing_apis: real.scan(&dexes),
        missing_native: droine_native::missing_symbols(&libs),
        untranslated: t.problems,
    };
    let meta = AppMeta {
        package: m.package.clone(),
        label: apk.label(),
        version_name: m.version_name.clone(),
        version_code: m.version_code,
        launcher_activity: launcher.name.clone(),
        application_class: m.application.clone(),
        permissions: m.permissions.clone(),
        target_sdk: m.target_sdk,
        activities: m
            .components
            .iter()
            .filter(|c| c.kind == "activity")
            .map(|c| (c.name.clone(), if c.theme != 0 { c.theme } else { m.theme }))
            .collect(),
        theme: m.theme,
        runtime_version: runtime_version(home, &jar)?,
    };
    let mut files = vec![
        ("app.json".to_owned(), serde_json::to_vec_pretty(&meta)?),
        ("app.jar".to_owned(), droine_translate::pack(&t.classes)?),
        ("base.apk".to_owned(), fs::read(apk_path)?),
    ];
    for (n, d) in names.iter().zip(libs) {
        if let Some(f) = n.rsplit('/').next() {
            files.push((format!("lib/{f}"), d));
        }
    }
    if let Some(png) = apk.icon_png() {
        files.extend(png_to_ico(&png).map(|i| ("app.ico".to_owned(), i)));
        files.push(("icon.png".to_owned(), png));
    }
    Ok(App {
        meta,
        files,
        report,
    })
}

/// Changes whenever the host or framework changes, so runtimes never mix.
fn runtime_version(home: &Path, jar: &[u8]) -> Res<String> {
    let mut h = DefaultHasher::new();
    jar.hash(&mut h);
    if let Ok(b) = fs::read(home.join("droine-host.exe")) {
        b.hash(&mut h);
    }
    if let Ok(b) = fs::read(home.join("jre/release")) {
        b.hash(&mut h);
    }
    Ok(format!("{}-{:016x}", env!("CARGO_PKG_VERSION"), h.finish()))
}

fn print_report(r: &Report) {
    println!("translated {} classes, {} methods", r.classes, r.methods);
    for (what, list) in [
        ("untranslated methods", &r.untranslated),
        ("missing framework APIs", &r.missing_apis),
        ("missing native functions", &r.missing_native),
    ] {
        if !list.is_empty() {
            println!(
                "warning: {} {what} (these parts will fail at run time)",
                list.len()
            );
            for u in list.iter().take(15) {
                println!("  {}: {}", u.api, u.reason);
            }
            if list.len() > 15 {
                println!("  ... use --report <file> for the full list");
            }
        }
    }
}

pub struct Options {
    pub out_dir: PathBuf,
    pub shared: bool,
    pub report: Option<PathBuf>,
    pub sign: Option<PathBuf>,
}

pub fn build(apk: &Path, o: &Options) -> Res {
    let home = home()?;
    let app = prepare(apk, &home)?;
    print_report(&app.report);
    if let Some(p) = &o.report {
        fs::write(p, serde_json::to_vec_pretty(&app.report)?)?;
    }
    let read =
        |n: &str| fs::read(home.join(n)).map_err(|e| format!("{n}: {e}; run `cargo xtask dist`"));
    let mut b = Builder::default();
    for (n, d) in app.files {
        b.add(format!("app/{n}"), d);
    }
    if !o.shared {
        b.add("runtime/droine-host.exe", read("droine-host.exe")?);
        b.add(
            "runtime/droine-framework.jar",
            read("droine-framework.jar")?,
        );
        b.add_dir("runtime/jre", &home.join("jre"))?;
    }
    let exe = b.finish(&app.meta, &read("droine-installer-stub.exe")?, 12)?;
    fs::create_dir_all(&o.out_dir)?;
    let stem = apk.file_stem().ok_or("bad file name")?.to_string_lossy();
    let out = o.out_dir.join(format!("{stem}_installer.exe"));
    fs::write(&out, &exe)?;
    if let Some(pfx) = &o.sign {
        let mut c = Command::new("signtool");
        c.args(["sign", "/fd", "sha256", "/f"]).arg(pfx);
        if let Some(p) = std::env::var_os("DROINE_SIGN_PASSWORD") {
            c.arg("/p").arg(p);
        }
        let s = c.arg(&out).status().map_err(|e| format!("signtool: {e}"))?;
        if !s.success() {
            return Err("signtool failed".into());
        }
    }
    println!("wrote {} ({:.1} MB)", out.display(), exe.len() as f64 / 1e6);
    Ok(())
}

pub fn run(apk: &Path) -> Res {
    let home = home()?;
    let bytes = fs::read(apk).map_err(|e| format!("{}: {e}", apk.display()))?;
    let mut h = DefaultHasher::new();
    bytes.hash(&mut h);
    fs::read(std::env::current_exe()?)?.hash(&mut h);
    runtime_version(&home, &fs::read(home.join("droine-framework.jar"))?)?.hash(&mut h);
    // Classes whose log calls are copied to the app's log, with numbers masked; for debugging.
    if let Ok(t) = fs::read_to_string(home.join("trace.txt")) {
        t.hash(&mut h);
        println!("tracing the classes in trace.txt");
        std::env::set_var("DROINE_TRACE", t);
    }
    let key = format!("{:016x}", h.finish());
    let package = Apk::open(bytes)?.manifest.package.clone();
    if !AppMeta::valid_package(&package) {
        return Err(format!("invalid package name {package:?}").into());
    }
    let dir = std::env::temp_dir().join(format!("droine-run-{package}"));
    let stamp = dir.join("translated");
    if fs::read_to_string(&stamp).is_ok_and(|s| s == key) {
        println!("using the existing translation");
    } else {
        let _ = fs::remove_file(&stamp);
        let app = prepare(apk, &home)?;
        print_report(&app.report);
        store(&dir, &app.files)?;
        // Last, so that an interrupted run is not mistaken for a finished one.
        write_synced(&stamp, key.as_bytes())?;
    }
    // Run from copies, so that an open app does not lock the files `cargo xtask dist` replaces.
    let host = dir.join("droine-host.exe");
    fs::copy(home.join("droine-host.exe"), &host)
        .map_err(|e| format!("droine-host.exe: {e} (is the app already running?)"))?;
    let jar = dir.join("droine-framework.jar");
    fs::copy(home.join("droine-framework.jar"), &jar)?;
    let started = std::time::SystemTime::now();
    let s = Command::new(host)
        .arg(&dir)
        .env("DROINE_HOME", &home)
        .env("DROINE_FRAMEWORK", &jar)
        .status()
        .map_err(|e| format!("droine-host.exe: {e}; run `cargo xtask dist`"))?;
    if !s.success() {
        return Err(format!("the app ended with {s}{}", last_crash(&package, started)).into());
    }
    Ok(())
}

fn store(dir: &Path, files: &[(String, Vec<u8>)]) -> Res {
    fs::create_dir_all(dir)?;
    for (n, d) in files {
        let p = dir.join(n);
        if let Some(d) = p.parent() {
            fs::create_dir_all(d)?;
        }
        write_synced(&p, d)?;
    }
    Ok(())
}

/// Writes through to the disk, so that a power failure cannot leave a file with missing content.
fn write_synced(p: &Path, d: &[u8]) -> std::io::Result<()> {
    let mut f = fs::File::create(p)?;
    std::io::Write::write_all(&mut f, d)?;
    f.sync_all()
}

/// Where the crash report of this run is and what it says.
fn last_crash(package: &str, since: std::time::SystemTime) -> String {
    let root = match std::env::var_os("DROINE_DATA") {
        Some(d) => PathBuf::from(d),
        None => match std::env::var_os("LOCALAPPDATA") {
            Some(d) => PathBuf::from(d).join("Droine/data"),
            None => return String::new(),
        },
    };
    let newest = fs::read_dir(root.join(package).join("crash"))
        .into_iter()
        .flatten()
        .flatten()
        // Reports of earlier runs say nothing about this one.
        .filter(|e| {
            e.metadata()
                .and_then(|m| m.modified())
                .is_ok_and(|t| t >= since)
        })
        .map(|e| e.path())
        .max();
    let Some(p) = newest else {
        return "
  no crash report; a native crash leaves hs_err_pid*.log in the current directory"
            .into();
    };
    let text = fs::read_to_string(&p).unwrap_or_default();
    let causes: Vec<&str> = text
        .lines()
        .skip(6)
        .enumerate()
        .filter(|(i, l)| *i == 0 || l.starts_with("Caused by"))
        .map(|x| x.1)
        .collect();
    format!(
        "\n  {}\n  full report: {}",
        causes.join("\n  "),
        p.display()
    )
}

pub fn doctor() -> Res {
    let home = home()?;
    println!("home       {}", home.display());
    let mut ok = cfg!(windows);
    println!(
        "windows    {}",
        if ok {
            "ok"
        } else {
            "NO: apps run on Windows only"
        }
    );
    for f in [
        "droine-host.exe",
        "droine-installer-stub.exe",
        "droine-framework.jar",
        "jre/bin/server/jvm.dll",
    ] {
        let e = home.join(f).exists();
        ok &= e;
        println!("{:<28} {}", f, if e { "ok" } else { "MISSING" });
    }
    if ok {
        Ok(())
    } else {
        Err("environment is incomplete; run `cargo xtask dist`".into())
    }
}

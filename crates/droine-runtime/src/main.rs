//! `droine-host <app-dir>`: runs an installed app in a native window.
#![forbid(unsafe_code)]
#![windows_subsystem = "windows"]

use droine_apk::Apk;
use droine_common::AppMeta;
use droine_platform::{bridge::log_line, window};
use droine_runtime::{ExecutionBackend, JvmBackend, LaunchSpec};
use std::path::PathBuf;

type Res<T> = Result<T, Box<dyn std::error::Error>>;

fn data_dir(package: &str) -> Res<PathBuf> {
    if let Some(d) = std::env::var_os("DROINE_DATA") {
        return Ok(PathBuf::from(d).join(package));
    }
    let base = std::env::var_os("LOCALAPPDATA")
        .or_else(|| std::env::var_os("HOME"))
        .ok_or("LOCALAPPDATA is not set")?;
    Ok(PathBuf::from(base).join("Droine/data").join(package))
}

fn run() -> Res<i32> {
    let app = PathBuf::from(
        std::env::args_os()
            .nth(1)
            .ok_or("usage: droine-host <app-dir>")?,
    );
    let meta: AppMeta = serde_json::from_slice(&std::fs::read(app.join("app.json"))?)?;
    if !AppMeta::valid_package(&meta.package) {
        return Err("invalid package name".into());
    }
    let exe = std::env::current_exe()?;
    let home = match std::env::var_os("DROINE_HOME") {
        Some(h) => PathBuf::from(h),
        None => exe.parent().ok_or("no exe directory")?.to_path_buf(),
    };
    let data = data_dir(&meta.package)?;
    for d in ["files", "cache", "databases", "shared_prefs"] {
        std::fs::create_dir_all(data.join(d))?;
    }
    let apk = Apk::open(std::fs::read(app.join("base.apk"))?)?;
    // The logs of earlier runs stay for a while.
    for i in (1..4).rev() {
        let name = |n: i32| match n {
            0 => data.join("logcat.log"),
            n => data.join(format!("logcat.{n}.log")),
        };
        let _ = std::fs::rename(name(i - 1), name(i));
    }
    let log = std::fs::File::create(data.join("logcat.log")).ok();
    droine_platform::install(apk, log);

    let icon = std::fs::read(app.join("icon.png")).ok();
    let title = meta.label.clone();
    let spec = LaunchSpec {
        home,
        app,
        data,
        meta,
    };
    let (tx, rx) = std::sync::mpsc::channel();
    let start = move || {
        let t = std::thread::Builder::new()
            .name("main".into())
            .stack_size(16 << 20)
            .spawn(move || {
                let ok = match JvmBackend.run(&spec) {
                    Ok(()) => true,
                    Err(e) => {
                        log_line(6, "droine", &e.to_string());
                        false
                    }
                };
                let _ = tx.send(ok);
                droine_platform::quit();
            });
        if let Err(e) = t {
            log_line(6, "droine", &e.to_string());
        }
    };
    match std::env::var("DROINE_HEADLESS") {
        Ok(script) => window::run_headless(&script, start)?,
        Err(_) => window::run(title, icon, start)?,
    }
    // Crashes end the process themselves; an app that is slow to finish closing is not one.
    let wait = std::time::Duration::from_secs(5);
    Ok(match rx.recv_timeout(wait) {
        Ok(ok) => !ok as i32,
        Err(_) => {
            log_line(4, "droine", "the app was still closing after 5 s; ended it");
            0
        }
    })
}

fn main() {
    droine_common::init_logging();
    let code = run().unwrap_or_else(|e| {
        eprintln!("error: {e}");
        2
    });
    // The JVM owns non-daemon threads of its own; leave without waiting for them.
    std::process::exit(code);
}

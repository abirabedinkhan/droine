//! L2: starts the bundled JVM in-process and runs a translated app.
#![forbid(unsafe_code)]
#![warn(missing_docs)]

use droine_common::{AppMeta, Unsupported};
use jni::objects::{JObject, JValue};
use jni::{InitArgsBuilder, JNIVersion, JavaVM};
use std::path::{Path, PathBuf};

/// Everything a backend needs to run one app.
#[derive(Debug, Clone)]
pub struct LaunchSpec {
    /// Directory with `jre/` and `droine-framework.jar`.
    pub home: PathBuf,
    /// Directory with `app.json`, `app.jar` and `base.apk`.
    pub app: PathBuf,
    /// Per-app writable data directory.
    pub data: PathBuf,
    /// App metadata.
    pub meta: AppMeta,
}

/// A way of executing app code. Route J is [`JvmBackend`]; Route A would be ART.
pub trait ExecutionBackend {
    /// Runs the app on the calling thread until it finishes.
    fn run(&self, spec: &LaunchSpec) -> Result<(), Box<dyn std::error::Error>>;
}

/// Route J: translated classes on HotSpot.
#[derive(Debug, Default)]
pub struct JvmBackend;

/// Placeholder for Route A, see `docs/ROUTE-A-ART-PORT.md`.
#[derive(Debug, Default)]
pub struct ArtBackend;

impl ExecutionBackend for ArtBackend {
    fn run(&self, _: &LaunchSpec) -> Result<(), Box<dyn std::error::Error>> {
        Err(Box::new(Unsupported {
            api: "ART backend".into(),
            reason: "ART has not been ported to Windows".into(),
            tracking_doc: "docs/ROUTE-A-ART-PORT.md".into(),
        }))
    }
}

/// Path of the JVM library inside a runtime image.
pub fn jvm_library(home: &Path) -> PathBuf {
    if cfg!(windows) {
        home.join("jre/bin/server/jvm.dll")
    } else {
        home.join("jre/lib/server/libjvm.so")
    }
}

/// Applies config.toml (and the command line's overrides) to this process; returns the
/// system properties that tell the framework.
fn settings() -> Result<Vec<(String, String)>, Box<dyn std::error::Error>> {
    #[cfg(windows)]
    let known = |n: &str| droine_audio::folders::known(n);
    #[cfg(not(windows))]
    let known = |_: &str| None;
    let c = droine_common::config::Config::load(&known)?;
    #[cfg(windows)]
    droine_audio::video::set_hardware(c.hardware_acceleration);
    std::fs::create_dir_all(&c.storage)
        .map_err(|e| format!("shared storage {}: {e}", c.storage.display()))?;
    let mut props = vec![
        ("hwaccel".to_string(), c.hardware_acceleration.to_string()),
        ("storage".to_string(), c.storage.display().to_string()),
    ];
    let mut folders = vec![];
    for (name, _) in droine_common::config::SHARED_FOLDERS {
        let p = c.folder(name).display().to_string();
        props.push((format!("storage.{name}"), p.clone()));
        folders.push((name.to_string(), p));
    }
    droine_native::files::set_storage(c.storage.display().to_string(), folders);
    Ok(props)
}

impl ExecutionBackend for JvmBackend {
    fn run(&self, s: &LaunchSpec) -> Result<(), Box<dyn std::error::Error>> {
        let dll = jvm_library(&s.home);
        if !dll.exists() {
            return Err(format!("runtime is incomplete: {} not found", dll.display()).into());
        }
        // jvm.dll needs vcruntime and friends from jre/bin.
        let mut path = s.home.join("jre/bin").into_os_string();
        path.push(if cfg!(windows) { ";" } else { ":" });
        path.push(std::env::var_os("PATH").unwrap_or_default());
        std::env::set_var("PATH", path);

        let framework = std::env::var_os("DROINE_FRAMEWORK")
            .map_or_else(|| s.home.join("droine-framework.jar"), PathBuf::from);
        let sep = if cfg!(windows) { ';' } else { ':' };
        let cp = format!(
            "-Djava.class.path={}{sep}{}{sep}{}",
            framework.display(),
            s.app.join("app.jar").display(),
            // Files that libraries read with Class.getResource.
            s.app.join("base.apk").display()
        );
        let settings = settings()?;
        let m = &s.meta;
        droine_native::files::set_app(m.package.clone(), s.data.display().to_string());
        droine_native::files::set_install(&m.package, s.app.display().to_string());
        let acts: Vec<String> = m
            .activities
            .iter()
            .map(|(n, t)| format!("{n}={t}"))
            .collect();
        let props = [
            ("package", m.package.clone()),
            ("label", m.label.clone()),
            ("versionName", m.version_name.clone()),
            ("versionCode", m.version_code.to_string()),
            ("launcher", m.launcher_activity.clone()),
            (
                "application",
                m.application_class.clone().unwrap_or_default(),
            ),
            ("permissions", m.permissions.join(",")),
            ("activities", acts.join(",")),
            ("theme", m.theme.to_string()),
            ("targetSdk", m.target_sdk.to_string()),
            ("data", s.data.display().to_string()),
            ("lib", s.app.join("lib").display().to_string()),
            ("apk", s.app.join("base.apk").display().to_string()),
            // The paths a device reports to the app (ApplicationInfo, getPackageCodePath). The host
            // paths above stay for the framework's own file access; the native layer maps these
            // back to the real files when the app opens them.
            ("dataPath", format!("/data/user/0/{}", m.package)),
            ("libPath", format!("/data/app/{}-1/lib/arm64", m.package)),
            ("apkPath", format!("/data/app/{}-1/base.apk", m.package)),
            // The Windows folder the install (base.apk, lib/) lives in, so the Java file layer can
            // map the /data/app/<package>-1 paths back the way the native layer does.
            ("app", s.app.display().to_string()),
        ];
        let mut b = InitArgsBuilder::new()
            .version(JNIVersion::V8)
            .option(cp)
            .option("-XX:+UseSerialGC")
            .option("-XX:MaxRAMPercentage=25")
            .option("-Dfile.encoding=UTF-8")
            .option("-Djava.awt.headless=true");
        for (k, v) in props {
            b = b.option(format!("-Ddroine.{k}={v}"));
        }
        for (k, v) in settings {
            b = b.option(format!("-Ddroine.{k}={v}"));
        }
        let vm = JavaVM::with_libjvm(b.build()?, || Ok(dll.clone()))?;
        let mut env = vm.attach_current_thread()?;
        droine_platform::bridge::register(&mut env)?;
        droine_native::libc::set_logger(droine_platform::bridge::log_line);
        droine_native::jni::set_asset_reader(droine_platform::bridge::read_apk);
        droine_native::bridge::register(&mut env)?;
        let main = env.find_class("dev/droine/host/Main")?;
        let r = env.call_static_method(
            main,
            "main",
            "([Ljava/lang/String;)V",
            &[JValue::Object(&JObject::null())],
        );
        if env.exception_check()? {
            let _ = env.exception_describe();
            env.exception_clear()?;
        }
        Ok(r.map(drop)?)
    }
}

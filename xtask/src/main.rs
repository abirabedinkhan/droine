//! Build automation: `cargo xtask framework | runtime | fixtures | dist`.
#![forbid(unsafe_code)]

use sha2::{Digest, Sha256};
use std::{
    fs,
    path::{Path, PathBuf},
    process::Command,
};

type Res<T = ()> = Result<T, Box<dyn std::error::Error>>;

struct Dl(&'static str, &'static str, &'static str);
const JDK: Dl = Dl("jdk.zip", "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip", "bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2");
const R8: Dl = Dl(
    "r8.jar",
    "https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.13.25/r8-8.13.25.jar",
    "0d4f2f68c4fcbc9434eff122f41feb6fb1d98efd2faa530cec1abacab1cea03d",
);
const AAPT2: Dl = Dl("aapt2.jar", "https://dl.google.com/dl/android/maven2/com/android/tools/build/aapt2/8.13.2-14304508/aapt2-8.13.2-14304508-windows.jar", "5dc730c3dc454b76d779a46036c06fd9c874039a31e22214434ecdbe64c3300a");
const ANDROID: Dl = Dl("android-all.jar", "https://repo1.maven.org/maven2/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar", "6be2218c6a53fe3c57bc22ebdc723edcb7270a8a6f187545708aa5c0ed813977");
/// Android's optional `org.apache.http.legacy` library is HttpClient 4.0.
const HTTP: [Dl; 3] = [
    Dl(
        "httpcore.jar",
        "https://repo1.maven.org/maven2/org/apache/httpcomponents/httpcore/4.0.1/httpcore-4.0.1.jar",
        "3b6bf92affa85d4169a91547ce3c7093ed993b41ad2df80469fc768ad01e6b6b",
    ),
    Dl(
        "httpclient.jar",
        "https://repo1.maven.org/maven2/org/apache/httpcomponents/httpclient/4.0.1/httpclient-4.0.1.jar",
        "752596ebdc7c9ae5d9a655de3bb06d078734679a9de23321dbf284ee44563c03",
    ),
    Dl(
        "commons-logging.jar",
        "https://repo1.maven.org/maven2/commons-logging/commons-logging/1.1.1/commons-logging-1.1.1.jar",
        "ce6f913cad1f0db3aad70186d65c5bc7ffcc9a99e3fe8e0b137312819f7c362f",
    ),
];
const JDK_DIR: &str = "jdk-21.0.13.1+2";
/// Modules kept by jlink; documented in docs/L2-RUNTIME.md.
const MODULES: &str = "java.base,java.logging,java.xml,java.net.http,java.sql,java.naming,java.management,jdk.crypto.ec,jdk.unsupported,jdk.zipfs";

fn root() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR"))
        .parent()
        .unwrap()
        .to_path_buf()
}
fn tools() -> PathBuf {
    root().join(".tools")
}
/// Distribution folder; DROINE_DIST overrides it when a running app locks the default.
fn home() -> PathBuf {
    std::env::var_os("DROINE_DIST").map_or_else(|| tools().join("home"), PathBuf::from)
}
fn run(c: &mut Command) -> Res {
    let s = c.status().map_err(|e| format!("{c:?}: {e}"))?;
    if s.success() {
        Ok(())
    } else {
        Err(format!("{c:?} failed: {s}").into())
    }
}
fn fetch(d: &Dl) -> Res<PathBuf> {
    let p = tools().join("dl").join(d.0);
    if !p.exists() {
        fs::create_dir_all(p.parent().unwrap())?;
        println!("downloading {}", d.0);
        run(Command::new("curl")
            .args(["-fsSL", "--retry", "3", "-o"])
            .arg(&p)
            .arg(d.1))?;
    }
    let got = format!("{:x}", Sha256::digest(fs::read(&p)?));
    if got != d.2 {
        fs::remove_file(&p)?;
        return Err(format!("{}: checksum mismatch ({got})", d.0).into());
    }
    Ok(p)
}
fn unzip(zip: &Path, to: &Path) -> Res {
    fs::create_dir_all(to)?;
    // Windows ships bsdtar, which reads zip. Use its full path: GNU tar does not.
    let sys = std::env::var("SystemRoot").unwrap_or("C:\\Windows".into());
    run(Command::new(Path::new(&sys).join("System32/tar.exe"))
        .arg("-xf")
        .arg(zip)
        .arg("-C")
        .arg(to))
}
fn jdk() -> Res<PathBuf> {
    let d = tools().join("jdk").join(JDK_DIR);
    if !d.join("bin/javac.exe").exists() {
        unzip(&fetch(&JDK)?, &tools().join("jdk"))?;
    }
    Ok(d)
}
fn files(dir: &Path, ext: &str, out: &mut Vec<PathBuf>) -> Res {
    for e in fs::read_dir(dir)? {
        let p = e?.path();
        if p.is_dir() {
            files(&p, ext, out)?;
        } else if p.extension().is_some_and(|x| x == ext) {
            out.push(p);
        }
    }
    out.sort();
    Ok(())
}
fn fresh(p: &Path) -> Res {
    if p.exists() {
        fs::remove_dir_all(p)?;
    }
    Ok(fs::create_dir_all(p)?)
}
fn argfile(list: &[PathBuf], to: &Path) -> Res<String> {
    let s: String = list
        .iter()
        .map(|p| format!("\"{}\"\n", p.display().to_string().replace('\\', "/")))
        .collect();
    fs::write(to, s)?;
    Ok(format!("@{}", to.display()))
}
/// Compiles `framework/src` and packs `droine-framework.jar`.
fn framework() -> Res<PathBuf> {
    let jdk = jdk()?;
    let out = tools().join("framework");
    fresh(&out)?;
    let mut src = vec![];
    files(&root().join("framework/src"), "java", &mut src)?;
    let af = argfile(&src, &tools().join("fw.args"))?;
    run(Command::new(jdk.join("bin/javac"))
        .args(["--source", "21", "--target", "21", "-nowarn", "-Xlint:none"])
        .args(["-encoding", "UTF-8", "-cp"])
        // Types Droine does not define come from AOSP; Complete.java provides them at run time.
        .arg(fetch(&ANDROID)?)
        .arg("-d")
        .arg(&out)
        .arg(af))?;
    let jar = home().join("droine-api.jar");
    fs::create_dir_all(jar.parent().unwrap())?;
    if jar.exists() && fs::rename(&jar, &jar).is_err() {
        return Err(format!(
            "{} is in use: close running Droine apps, or set DROINE_DIST to another folder",
            jar.display()
        )
        .into());
    }
    run(Command::new(jdk.join("bin/jar"))
        .args(["--create", "--date=2020-01-01T00:00:00Z", "--file"])
        .arg(&jar)
        .arg("-C")
        .arg(&out)
        .arg("."))?;
    run(Command::new(jdk.join("bin/java"))
        .args([
            "--add-exports",
            "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED",
        ])
        .args([
            "--add-exports",
            "java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED",
        ])
        .arg(root().join("xtask/Complete.java"))
        .arg(&out)
        .arg(fetch(&ANDROID)?)
        .arg(home().join("droine-framework.jar"))
        .args(HTTP.iter().map(fetch).collect::<Res<Vec<_>>>()?))?;
    Ok(jar)
}
fn runtime() -> Res {
    framework()?;
    let jre = home().join("jre");
    if !jre.join("bin/server/jvm.dll").exists() {
        if jre.exists() {
            fs::remove_dir_all(&jre)?;
        }
        run(Command::new(jdk()?.join("bin/jlink"))
            .args(["--add-modules", MODULES, "--strip-debug"])
            .args(["--no-header-files", "--no-man-pages"])
            .args(["--compress=zip-6", "--output"])
            .arg(&jre))?;
    }
    println!("runtime ready in {}", home().display());
    Ok(())
}
/// Rebuilds every fixture APK from source.
fn fixtures() -> Res {
    let jdk = jdk()?;
    let fw = framework()?;
    let r8 = fetch(&R8)?;
    let android = fetch(&ANDROID)?;
    let mut cp = fw.into_os_string();
    cp.push(";");
    cp.push(&android);
    let aapt = tools().join("aapt2/aapt2.exe");
    if !aapt.exists() {
        unzip(&fetch(&AAPT2)?, aapt.parent().unwrap())?;
    }
    for e in fs::read_dir(root().join("tests/fixtures/src"))? {
        let dir = e?.path();
        let name = dir.file_name().unwrap().to_string_lossy().into_owned();
        let w = tools().join("fixture").join(&name);
        fresh(&w)?;
        let apk = w.join("app.apk");
        let mut link = Command::new(&aapt);
        link.arg("link").arg("-I").arg(&android).arg("--manifest");
        link.arg(dir.join("AndroidManifest.xml"));
        link.args(["--min-sdk-version", "26", "--target-sdk-version", "34"]);
        link.arg("--java").arg(w.join("gen")).arg("-o").arg(&apk);
        if dir.join("assets").exists() {
            link.arg("-A").arg(dir.join("assets"));
        }
        if dir.join("res").exists() {
            let z = w.join("res.zip");
            run(Command::new(&aapt)
                .arg("compile")
                .arg("--dir")
                .arg(dir.join("res"))
                .arg("-o")
                .arg(&z))?;
            link.arg(z);
        }
        run(&mut link)?;
        let mut src = vec![];
        files(&dir.join("java"), "java", &mut src)?;
        if w.join("gen").exists() {
            files(&w.join("gen"), "java", &mut src)?;
        }
        let cls = w.join("cls");
        run(Command::new(jdk.join("bin/javac"))
            .args(["--release", "17", "-g", "-nowarn", "-cp"])
            .arg(&cp)
            .arg("-d")
            .arg(&cls)
            .args(&src))?;
        let mut cl = vec![];
        files(&cls, "class", &mut cl)?;
        run(Command::new(jdk.join("bin/java"))
            .arg("-cp")
            .arg(&r8)
            .args(["com.android.tools.r8.D8", "--min-api", "26", "--lib"])
            .arg(&android)
            .arg("--output")
            .arg(&w)
            .args(&cl))?;
        run(Command::new(jdk.join("bin/jar"))
            .current_dir(&w)
            .args(["--update", "--date=2020-01-01T00:00:00Z", "--no-manifest"])
            .args(["--file", "app.apk", "classes.dex"]))?;
        if dir.join("native.rs").exists() {
            // The same app with a 32-bit ARM library instead (`rustup target add
            // armv7-linux-androideabi`).
            let w32 = w.join("arm32");
            fresh(&w32)?;
            fs::copy(&apk, w32.join("app.apk"))?;
            let so = w32.join("lib/armeabi-v7a");
            fs::create_dir_all(&so)?;
            arm32(
                &dir.join("native.rs"),
                &so.join(format!("lib{name}.so")),
                "2",
                &w,
                false,
            )?;
            run(Command::new(jdk.join("bin/jar"))
                .current_dir(&w32)
                .args(["--update", "--date=2020-01-01T00:00:00Z", "--no-manifest"])
                .args(["--file", "app.apk", "lib"]))?;
            fs::copy(
                w32.join("app.apk"),
                root().join("tests/fixtures").join(format!("{name}32.apk")),
            )?;
            let so = w.join("lib/arm64-v8a");
            fs::create_dir_all(&so)?;
            let so = so.join(format!("lib{name}.so"));
            arm64(&dir.join("native.rs"), &so, "2", &w)?;
            run(Command::new(jdk.join("bin/jar"))
                .current_dir(&w)
                .args(["--update", "--date=2020-01-01T00:00:00Z", "--no-manifest"])
                .args(["--file", "app.apk", "lib"]))?;
        }
        fs::copy(
            &apk,
            root().join("tests/fixtures").join(format!("{name}.apk")),
        )?;
        println!("built {name}.apk");
    }
    Ok(())
}
fn arm64(src: &Path, out: &Path, opt: &str, libs: &Path) -> Res {
    run(Command::new("rustc")
        .args(["--target", "aarch64-linux-android", "--edition", "2021"])
        .args(["--crate-type", "cdylib", "-C", "panic=abort"])
        .args(["-C", "linker=rust-lld", "-C", "linker-flavor=ld.lld"])
        .args(["-C", "strip=symbols", "-C", "overflow-checks=off"])
        .args(["-C", "debug-assertions=off", "-C"])
        .arg(format!("opt-level={opt}"))
        .arg("-L")
        .arg(libs)
        .arg("-o")
        .arg(out)
        .arg(src))
}
/// Cross-compiles a 32-bit ARM test library; `arm` selects A32 instead of Thumb-2.
fn arm32(src: &Path, out: &Path, opt: &str, libs: &Path, arm: bool) -> Res {
    let mut c = Command::new("rustc");
    c.args(["--target", "armv7-linux-androideabi", "--edition", "2021"])
        .args(["--crate-type", "cdylib", "-C", "panic=abort"])
        .args(["-C", "linker=rust-lld", "-C", "linker-flavor=ld.lld"])
        .args(["-C", "strip=symbols", "-C", "overflow-checks=off"])
        .args(["-C", "debug-assertions=off", "-C"])
        .arg(format!("opt-level={opt}"));
    if arm {
        c.args(["-C", "target-feature=-thumb-mode"]);
    }
    run(c.arg("-L").arg(libs).arg("-o").arg(out).arg(src))
}
/// Cross-compiles the AArch64 and 32-bit ARM test libraries with the Rust toolchain's own
/// linker.
fn guest() -> Res {
    let w = tools().join("guest");
    fresh(&w)?;
    // System libraries are resolved by Droine at load time; the linker needs only placeholders.
    for l in ["c", "m", "dl", "log", "gcc", "unwind"] {
        fs::write(
            w.join(format!("lib{l}.a")),
            "!<arch>
",
        )?;
    }
    for (name, opt) in [("guest_o3", "3"), ("guest_o0", "0")] {
        let out = w.join(format!("lib{name}.so"));
        arm64(&root().join("tests/native/guest.rs"), &out, opt, &w)?;
    }
    // Needs `rustup target add armv7-linux-androideabi`.
    for (name, opt, arm) in [
        ("t2_o3", "3", false),
        ("t2_o0", "0", false),
        ("a32_o3", "3", true),
    ] {
        let out = w.join(format!("libguest32_{name}.so"));
        arm32(&root().join("tests/native/guest.rs"), &out, opt, &w, arm)?;
    }
    Ok(())
}
fn dist() -> Res {
    runtime()?;
    run(Command::new("cargo").current_dir(root()).args([
        "build",
        "--release",
        "--workspace",
        "--exclude",
        "xtask",
    ]))?;
    for b in ["droine", "droine-host", "droine-installer-stub"] {
        let f = format!("{b}.exe");
        fs::copy(root().join("target/release").join(&f), home().join(&f)).map_err(|e| {
            format!(
                "error: cannot replace {} ({e}): close running Droine apps, or set DROINE_DIST to another folder",
                home().join(&f).display()
            )
        })?;
    }
    println!("distribution in {}", home().display());
    Ok(())
}
fn main() -> Res {
    match std::env::args().nth(1).as_deref() {
        Some("framework") => framework().map(|_| ()),
        Some("runtime") => runtime(),
        Some("fixtures") => fixtures(),
        Some("guest") => guest(),
        Some("dist") => dist(),
        _ => Err("usage: cargo xtask <framework|runtime|fixtures|guest|dist>".into()),
    }
}

//! Translates real D8 output and compares its behaviour with the original program.
use droine_translate::{api::ApiIndex, dex::Dex, insn, pack, translate};
use std::{path::PathBuf, process::Command};

fn root() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../..")
}

/// One test, because the switch is an environment variable of the process.
#[test]
fn torture_matches_jvm() {
    run();
    std::env::set_var("DROINE_INTERPRET", "1");
    run();
}

fn run() {
    let dir = root().join("tests/translate");
    let dex = Dex::parse(&std::fs::read(dir.join("Torture.dex")).unwrap()).unwrap();
    for c in &dex.classes {
        for code in c.methods.iter().filter_map(|m| m.code.as_ref()) {
            assert!(!insn::disasm(&dex, code).contains(".invalid"));
        }
    }
    let t = translate(&[dex], &ApiIndex::default());
    assert!(t.problems.is_empty(), "{:?}", t.problems);
    let java = root().join(".tools/jdk/jdk-21.0.13.1+2/bin/java.exe");
    let fw = root().join(".tools/home/droine-framework.jar");
    if !java.exists() || !fw.exists() {
        eprintln!("skipped execution: run `cargo xtask runtime` first");
        return;
    }
    let jar = std::env::temp_dir().join(format!("droine-torture-{}.jar", std::process::id()));
    std::fs::write(&jar, pack(&t.classes).unwrap()).unwrap();
    let out = Command::new(java)
        .args(["-Xverify:all", "-cp"])
        .arg(format!("{};{}", jar.display(), fw.display()))
        .arg("Torture")
        .output()
        .unwrap();
    let _ = std::fs::remove_file(&jar);
    let err = String::from_utf8_lossy(&out.stderr);
    let got = String::from_utf8_lossy(&out.stdout).replace('\r', "");
    let want = std::fs::read_to_string(dir.join("Torture.expected")).unwrap();
    assert_eq!(got, want.replace('\r', ""), "{err}");
}

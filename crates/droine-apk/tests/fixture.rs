//! Reads an APK produced by aapt2 and D8.
use droine_apk::{arsc::Table, Apk};

#[test]
fn demo_apk() {
    let p = concat!(env!("CARGO_MANIFEST_DIR"), "/../../tests/fixtures/demo.apk");
    let mut a = Apk::open(std::fs::read(p).unwrap()).unwrap();
    assert_eq!(a.manifest.package, "dev.droine.demo");
    assert_eq!(a.label(), "Droine Demo");
    let l = a.manifest.launcher().unwrap();
    assert_eq!(l.name, "dev.droine.demo.MainActivity");
    assert_eq!(a.manifest.target_sdk, 34);
    assert_eq!(a.dex_names(), ["classes.dex"]);
    assert!(a.icon_png().unwrap().starts_with(b"\x89PNG"));
    let cfg = Table::host_config("en", 160, 411, 731);
    let id = a.table.find("string", "greeting").unwrap();
    let s = a.table.string(id, &cfg).unwrap();
    assert_eq!(s, "Hello, %1$s! Tapped %2$d times.");
    assert_eq!(a.table.name(id).unwrap().1, "string");
}

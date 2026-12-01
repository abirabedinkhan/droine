# Testing

| What | Command |
|---|---|
| Unit and property tests | `cargo test --workspace` |
| Translator execution test | same, after `cargo xtask runtime` (otherwise it skips execution) |
| ARM64 and 32-bit ARM differential tests | `rustup target add aarch64-linux-android armv7-linux-androideabi`, `cargo xtask guest`, `cargo test --release -p droine-native` |
| Rebuild fixtures | `cargo xtask fixtures` |
| End to end | `cargo xtask dist` then `pwsh tests/e2e/run.ps1` (`-Bless` updates the golden image) |

The end-to-end run builds and silently installs the demo, opens a real window and closes it, drives
the app headless (typing, taps, scrolling, dialog, menus, results, persistence), compares a
screenshot, upgrades with a shared installer, rejects a damaged one, and uninstalls. Files stay in a
temporary folder and the registry is not touched.

`Torture.dex` is rebuilt with `javac --release 10` and
`D8 --min-api 34 --no-desugaring`, so that `invoke-custom` and `invoke-polymorphic` survive.

The differential test compiles `tests/native/kernels.rs` for the host and for AArch64 at two
optimisation levels and requires identical results. `differential32` does the same for ARMv7 as
Thumb-2 (`-O3`, `-O0`) and as A32 (`-O3`), in a process of its own. The end-to-end run drives the
native fixture twice: with its arm64-v8a library and, as `nativedemo32.apk`, with an armeabi-v7a
build of the same code. If a running app locks `.tools/home`, set
`DROINE_DIST` to another folder.

## Baseline (12 threads, Windows 11, release build)

| Measure | Value |
|---|---|
| Translate 8.9 MB DEX | 0.64 s |
| Launch, first frame, exit (headless, includes a 0.8 s scripted wait) | about 1.2 s |
| ARM64 interpreter | 20 million iterations/s of a 7-instruction loop |
| Demo installer, bundled runtime | 27 MB |
| Runtime on disk | 37 MB JRE plus host |

Not set up: `cargo-fuzz`, `dexdump` comparison, third-party app runs. CI has not run yet.

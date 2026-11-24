# Testing

| What | Command |
|---|---|
| Unit and property tests | `cargo test --workspace` |
| Translator execution test | same, after `cargo xtask runtime` (otherwise it skips execution) |
| Rebuild fixtures | `cargo xtask fixtures` |
| End to end | `cargo xtask dist` then `pwsh tests/e2e/run.ps1` (`-Bless` updates the golden image) |

The end-to-end run builds and silently installs the demo, opens a real window and closes it, drives
the app headless (typing, taps, scrolling, dialog, menus, results, persistence), compares a
screenshot, upgrades with a shared installer, rejects a damaged one, and uninstalls. Files stay in a
temporary folder and the registry is not touched.

`Torture.dex` is rebuilt with `javac --release 10` and
`D8 --min-api 34 --no-desugaring`, so that `invoke-custom` and `invoke-polymorphic` survive.

## Baseline (12 threads, Windows 11, release build)

| Measure | Value |
|---|---|
| Translate 8.9 MB DEX | 0.64 s |
| Launch, first frame, exit (headless, includes a 0.8 s scripted wait) | about 1.2 s |
| Demo installer, bundled runtime | 27 MB |
| Runtime on disk | 37 MB JRE plus host |

Not set up: `cargo-fuzz`, `dexdump` comparison, third-party app runs. CI has not run yet.

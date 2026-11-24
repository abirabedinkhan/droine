# Contributing

1. `cargo xtask runtime` once, so the translator test can execute what it translates.
2. Before each commit: `cargo fmt --all`, `cargo clippy --workspace --all-targets -- -D warnings`,
   `cargo test --workspace`. For framework, host or installer changes also `cargo xtask dist` and
   `pwsh tests/e2e/run.ps1`.
3. Conventional Commits, small changes, docs and `CHANGELOG.md` in the same commit.
4. Never fake an API. Throw `dev.droine.rt.UnsupportedError`, or list a no-op as `Stub` in
   `docs/COMPATIBILITY.md`.
5. Write original code. AOSP (Apache-2.0) may be consulted and must be attributed in `NOTICE` if
   reused. Do not copy from Android Translation Layer (GPL-3.0).
6. `unsafe` needs a `// SAFETY:` comment and belongs in `droine-platform` or the installer UI.
7. Fixtures must be redistributable; record them in `tests/fixtures/LICENSES.md`.

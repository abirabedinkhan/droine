# Droine: Claude Code Master Prompt

Paste everything below the line into Claude Code, from an empty directory.

---

## ROLE AND GOAL

You are the lead engineer of **Droine**, an Android-to-Windows translation layer written in Rust. It works in the spirit of Wine, but in reverse: Android apps run on Windows without an emulator VM or a full Android system image.

**Core user flow:**

```
droine build  my_app.apk  [-o out_dir]   ->   my_app_installer.exe
```

The produced `my_app_installer.exe` is a self-contained Windows installer. When run, it installs the app plus the minimal Droine runtime it needs, creates a Start Menu / Desktop shortcut and an uninstaller, and the app launches as a normal Windows window.

Build this incrementally and honestly. Do not fake functionality. Where something is not implemented, return a clear `Unsupported` error that names the missing API, and record it in `docs/COMPATIBILITY.md`.

## PRIOR ART (read before designing)

- **Windows Subsystem for Android (WSA)** ran a full Android in a Hyper-V VM. Microsoft ended support on 5 March 2025. Droine must NOT depend on a VM or on Hyper-V.
- **Android Translation Layer (ATL)**, https://gitlab.com/android_translation_layer/android_translation_layer, is the closest existing project. It runs APKs on desktop Linux without a container, reusing AOSP's **ART + libcore** (packaged as `art_standalone`), a **`bionic_translation`** shim that maps Android's libc (bionic) onto the host libc, and a reimplementation of the Android Java framework on top of GTK. It is **GPL-3.0**. Study its architecture. **Do not copy its code** unless you deliberately choose a GPL-3.0 licence for Droine; if so, say so in `LICENSE` and the README. Default plan: write original code, MIT OR Apache-2.0.
- **AOSP** is Apache-2.0 and may be consulted and reused (with attribution in `NOTICE`). Relevant parts: `art/` (runtime, `dex2oat`), `libcore/` (Java core libs), `frameworks/base/` (android.* API surface and the public API definition files, i.e. `current.txt` / `api/`), `bionic/` (libc, linker), `frameworks/native/`, and the DEX format spec at source.android.com.

## WHAT AOSP LAYERS DROINE HAS TO REPLACE

Research and confirm each in `docs/AOSP-MAP.md`, mapping each Android layer to the Droine layer that replaces it:

| Android layer | What it does | Droine replacement |
|---|---|---|
| APK / ZIP + `AndroidManifest.xml` (binary XML, AXML) + `resources.arsc` + compiled XML | Package format and resources | **L0 `droine-apk`**: pure Rust parsers |
| DEX bytecode (Dalvik) | App code | **L1 `droine-translate`** |
| ART / Dalvik runtime + libcore | Executes code, GC, core Java libs | **L2 `droine-runtime`** (bundled JVM, see Design Decision A) |
| `android.*` framework (`Activity`, `Context`, `View`, `Intent`, `Looper/Handler`, `Resources`, `SharedPreferences`, `SQLite`, `Canvas`, etc.) | The API apps call | **L3 `droine-framework`** (Java shim + Rust host calls) |
| JNI + app native `.so` libs (ELF, bionic) | Native code in apps | **L4 `droine-native`** (ELF loader + bionic shim) |
| HAL / SurfaceFlinger / AudioFlinger / Binder system services / Zygote / ActivityManager | OS services | **L5 `droine-platform`** (Windows backends) and in-process stub system services |
| `adb install` / PackageManager | Installation | **L6 `droine-installer`** |

## DESIGN DECISIONS (follow these; record rationale in `docs/DESIGN.md`)

**A. Execution strategy.** Porting AOSP ART to Windows is unsupported upstream (host ART targets Linux/macOS) and is a very large effort. Use this staged plan:
1. **Primary route ("Route J"):** translate DEX to JVM `.class` files at build time (Rust implementation: register-to-stack conversion, type inference, exception tables, switch/array payloads, 64-bit register pairs, `invoke-polymorphic` and `invoke-custom` handling), and run them on a **bundled, `jlink`-trimmed OpenJDK for Windows x64** (Temurin or similar, GPLv2+Classpath exception, record the licence). The Android API is satisfied by **L3**, our own Java implementation of `android.*`, `androidx` compatibility where needed, plus `dalvik.system`, `libcore` shims and `org.apache.http` legacy as needed.
2. **Stretch route ("Route A"):** investigate building AOSP ART + libcore for Windows (MinGW/clang-cl). Only as a researched spike documented in `docs/ROUTE-A-ART-PORT.md`; do not block the main line on it.
3. Put execution behind a Rust trait `ExecutionBackend` so both routes can coexist.

**B. Rendering.** Android's `View` system is reimplemented in Java in L3. Drawing goes through a `Canvas` implementation that issues display-list commands to the Rust host over JNI, rendered with `tiny-skia` (CPU, v1) and later `wgpu`/Skia. Windows are created with `winit`; text uses `cosmic-text` or DirectWrite. Do not use Swing or AWT for the final UI path (they would break Android semantics and add weight), but you may use a headless/AWT fallback in the first spike to prove the lifecycle.

**C. Native libraries.** Many apps ship ARM-only `.so` files. v1 supports only APKs containing **`x86_64`** libs. A clear error is produced for ARM-only apps ("app ships only arm64-v8a; ARM binary translation is out of scope for v1"). L4 provides a custom **ELF loader** in Rust (parse, map, relocate, resolve symbols, run init arrays, TLS) and a **bionic-to-Windows shim** (a Win64 ABI-correct trampoline layer; note the SysV vs Microsoft x64 calling convention difference, which is the hard part: generate thunks for every exported shim function). Document this in `docs/L4-NATIVE.md`.

**D. Google services.** There is no Google Play Services. Provide a stub package surface for common `com.google.android.gms` entry points that fails gracefully, document that apps depending on Play Integrity, SafetyNet, FCM or Google Sign-In will not work, and do not try to bypass DRM or attestation.

**E. Installer.** `droine build` emits a single `.exe` made of a small prebuilt Rust **installer stub** plus an appended, zstd-compressed, hash-verified payload (translated classes, resources, manifest metadata, native libs, and a shared runtime reference). Support two modes: `--runtime bundled` (self-contained, large) and `--runtime shared` (installs or reuses `%LOCALAPPDATA%\Droine\runtime\<version>`, de-duplicated across apps). Installer: GUI via a minimal Win32/`windows-rs` window with a progress bar, plus `/S` silent mode; installs to `%LOCALAPPDATA%\Droine\apps\<package>`; writes an uninstall entry under `HKCU\...\Uninstall`; creates Start Menu shortcut with the app icon (extract the adaptive/legacy launcher icon from the APK and convert to `.ico`). No admin rights required.

**F. App sandbox.** Per-app data dir (`files/`, `cache/`, `databases/`, `shared_prefs/`) under `%LOCALAPPDATA%\Droine\data\<package>`. Android permissions map to a Windows-side prompt dialog. Never auto-grant sensitive permissions silently.

## REPOSITORY LAYOUT

Cargo workspace, Rust 2021+, stable toolchain, `#![forbid(unsafe_code)]` everywhere except crates that truly need it (`droine-native`, `droine-platform`), where every `unsafe` block has a `// SAFETY:` comment.

```
droine/
  Cargo.toml                 (workspace)
  README.md  LICENSE  NOTICE  CONTRIBUTING.md  CHANGELOG.md
  docs/
    OVERVIEW.md  DESIGN.md  AOSP-MAP.md  COMPATIBILITY.md
    L0-APK.md  L1-TRANSLATE.md  L2-RUNTIME.md  L3-FRAMEWORK.md
    L4-NATIVE.md  L5-PLATFORM.md  L6-INSTALLER.md
    ROUTE-A-ART-PORT.md  TESTING.md  SECURITY.md  ROADMAP.md
  crates/
    droine-cli/        (binary `droine`)
    droine-apk/        (L0)
    droine-translate/  (L1)
    droine-runtime/    (L2)
    droine-native/     (L4)
    droine-platform/   (L5)
    droine-installer/  (L6 builder lib)
    droine-installer-stub/ (the prebuilt installer exe template)
    droine-common/     (errors, logging, types)
  framework/           (L3: Java sources, built with Gradle or plain javac + a Rust build step)
  tests/
    fixtures/          (tiny hand-built and open-source sample APKs, see TESTING)
    e2e/
  xtask/               (build automation: `cargo xtask runtime`, `cargo xtask dist`)
  .github/workflows/ci.yml   (windows-latest + ubuntu-latest)
```

## GIT WORKFLOW (MANDATORY)

- Work **directly on `main`**. Run `git init` first if needed, and set a sensible `.gitignore`.
- **After every completed part (each numbered milestone and each meaningful sub-step), commit to `main` with a descriptive message**, then `git push origin main` if a remote exists.
- Use Conventional Commits: `type(scope): subject` (<= 72 chars), then a blank line, then a body (wrap at about 72 columns) explaining **what** changed, **why**, how it was tested, and any known limitations. Types: `feat`, `fix`, `docs`, `test`, `refactor`, `build`, `ci`, `chore`.
- Example:
  ```
  feat(apk): parse binary AndroidManifest.xml (AXML)

  Implements a streaming AXML decoder: string pool, resource map,
  namespaces, and typed attribute values. Extracts package, versionCode,
  activities, intent filters, permissions, and the launcher activity.
  Tested against 6 fixture manifests plus a fuzz target; malformed
  chunks return ApkError::BadChunk rather than panicking.
  Limitation: compiled-XML resource references resolve only after
  resources.arsc support lands (next commit).
  ```
- **Never commit code that does not build.** Before each commit run `cargo fmt --all`, `cargo clippy --workspace --all-targets -- -D warnings`, and `cargo test --workspace`. Commit docs for a layer in the same commit as (or immediately after) the code they describe.
- No force-pushes, no history rewriting, no committing secrets or large binaries (fetch the JDK and sample APKs via `xtask` with pinned SHA-256 checksums).

## DOCUMENTATION REQUIREMENTS (MANDATORY)

1. **`README.md`** at the root: what Droine is, the one-line pitch, a diagram (Mermaid or ASCII) of the layer stack, status badges, quick start (`cargo install --path crates/droine-cli`, `droine build app.apk`), supported/unsupported features table, honest limitations (ARM-only native libs, Play Services, DRM, games using Vulkan heavy paths, etc.), how to build from source on Windows, how to contribute, licence, and a legal note: only translate apps you own or have the right to use.
2. **One doc per layer** in `docs/` (`L0` to `L6`), each with the same structure: *Purpose, What it replaces in AOSP, Inputs/Outputs, Data structures, Algorithm walkthrough, Public API, Error model, Testing, Known gaps, References (AOSP paths / spec links)*.
3. **`docs/OVERVIEW.md`**: an end-to-end walkthrough following one APK through `droine build` and then through the installed app's startup, showing which layer acts at each step.
4. **`docs/COMPATIBILITY.md`**: a living table of Android API packages/classes with status (`Implemented` / `Partial` / `Stub` / `Missing`), plus tested-apps list.
5. Rust public items need `///` doc comments; `cargo doc --no-deps` must be warning-free.
6. Update `CHANGELOG.md` and the relevant docs in every feature commit.

## MILESTONES

Execute in order. Each ends with passing tests, updated docs, and a commit to `main`. Where a milestone has multiple sub-steps, commit after each.

### M0: Bootstrap
Workspace, crates skeleton, `droine-common` (error type with `thiserror`, `tracing` logging), CLI with `clap` (`build`, `inspect`, `doctor`), CI for Windows + Linux, LICENSE/NOTICE, README stub, `docs/AOSP-MAP.md` and `docs/DESIGN.md` containing the decisions above and your research notes.

### M1: L0 APK reader (`droine-apk`)
ZIP reading (with zip-bomb and path-traversal guards), **AXML decoder**, **`resources.arsc` decoder** (package, type specs, configs, entries, plurals, styles, references), compiled XML layouts/drawables/menus/etc. (`res/*.xml`), APK signature **detection** (v1/v2/v3; verify v2/v3 if feasible, otherwise record "signature present but not verified" and document it), ABI inventory of `lib/*`, DEX file listing (`classes*.dex`), `assets/`. `droine inspect app.apk` prints package, versions, SDK levels, permissions, components, launcher activity, ABIs, dex count, and warnings about unsupported features. Fuzz the parsers (`cargo-fuzz` targets) and use `proptest` where sensible.

### M2: DEX parser and verifier
Full DEX format (header, string/type/proto/field/method IDs, class defs, code items, debug info, annotations, static values, map list), versions 035 to 041, multi-dex, adler32 and SHA-1 checks, and a **disassembler** (`droine inspect --dex --disasm`) covering all Dalvik opcodes. Golden tests against `dexdump` output where available.

### M3: L1 DEX to JVM translator (`droine-translate`), part 1
Control-flow graph building, register liveness, type inference over the untyped Dalvik registers (including the null/zero/`int`-vs-`boolean`-vs-`float` ambiguity and wide pairs), stack-code emission, exception handler mapping, `StackMapTable` frame computation (target Java 8 class version 52 first, which allows legacy verification fallback, then 17+). Emit `.class` bytes with an in-house class writer. Verify output by loading with the bundled JVM's verifier (`-Xverify:all`). Test on hand-assembled DEX plus compiled-from-Java samples (`d8` output).

### M4: L1 part 2, full instruction coverage
All opcodes, `invoke-polymorphic`, `invoke-custom` (lambda metafactory / string concat desugaring as D8 emits it), interface default/static methods, `fill-array-data`, packed/sparse switch, `monitor-enter/exit`, `move-exception`, `const-method-handle/type`. Class-level: annotations (runtime-visible only), inner-class attributes, enum and record handling. Produce a single `app.jar`-like archive layout (we store a custom pack; document it). Performance target: translate a 10 MB DEX in under 30 s, parallelised with `rayon`.

### M5: L2 runtime host (`droine-runtime`)
`cargo xtask runtime` downloads a pinned OpenJDK for Windows x64 (checksum verified) and produces a trimmed runtime via `jlink` (list required modules in `docs/L2-RUNTIME.md`). Rust launcher that starts the JVM through JNI invocation (`jni` crate) in-process (no console window), sets classpath (translated app + L3 framework jar), system properties, memory flags, and a crash handler that writes a report to the app data dir. Implement `ExecutionBackend`. Prove "hello world": a translated `main` prints through our log bridge.

### M6: L3 framework, part 1 (Java, `framework/`)
Package `android.*` core: `Context`/`ContextWrapper`/`Application`, `Activity` lifecycle (`onCreate` to `onDestroy`, `onSaveInstanceState`, configuration changes minimal), `Intent`/`IntentFilter`/`Bundle`/`Parcel` (real implementation, byte-compatible), `Looper`/`Handler`/`Message`/`MessageQueue`/`HandlerThread` (main looper bound to the host UI thread), `AsyncTask`, `SharedPreferences` (XML-compatible), `Resources`/`AssetManager` backed by the Rust-parsed `resources.arsc` through JNI, `Log`, `SystemClock`, `Build`, `PackageManager` (read-only subset), `SystemService` registry (stubs returning clear errors). Launch a translated app's launcher activity and see `onCreate` run.

### M7: L5 platform + rendering path
`winit` window per Activity/task, event loop bridging to the Android main looper (input to `MotionEvent`/`KeyEvent`, DPI scaling to `density`, window insets), clipboard, `tiny-skia` renderer consuming display lists from Java `Canvas`/`Paint`/`Path`/`Bitmap`/`Matrix`/`Shader`, text layout and fonts (bundle Roboto-compatible OFL font or Noto), `SurfaceView` and `TextureView` v1 stubs. Show a solid-colour-then-text Activity.

### M8: L3 part 2: View system
`View`, `ViewGroup`, measure/layout/draw passes, `LinearLayout`, `FrameLayout`, `RelativeLayout`, `ConstraintLayout` compatibility (via the app's bundled `androidx` jar, which is just translated code), `TextView`, `EditText` (IME bridge to Windows text input), `Button`, `ImageView`, `ScrollView`, `RecyclerView` (also via bundled androidx), `LayoutInflater` using compiled XML from L0, themes and styles resolution, `Drawable` family, animations (`ValueAnimator`, `Choreographer` driven by the host vsync). Target: run an unmodified open-source "hello" and a simple list app.

### M9: Services, storage, networking
SQLite (`android.database.sqlite` backed by `rusqlite` or `sqlite-jdbc` through a thin layer, bundled SQLite), `ContentProvider`/`ContentResolver` in-process, `Service` (started/bound in-process), `BroadcastReceiver` (manifest and dynamic), `Notification` to Windows toast, `AlarmManager`/`JobScheduler` subset, `ConnectivityManager`, HTTP via the JVM (`HttpURLConnection`, plus OkHttp running as translated app code), `WebView` as **Missing** with a clear error (later: WebView2 spike in `docs/ROADMAP.md`), media: `MediaPlayer`/`AudioTrack` via `cpal` + `symphonia`, `Camera`/`Sensors` as stubs returning "unavailable". Permissions dialog flow.

### M10: L4 native layer
ELF64 loader, relocations (x86_64 `R_X86_64_*`), TLS, init/fini, `dlopen`/`dlsym` emulation, a JNI function table implementation that bridges native code back to the JVM, bionic shim (`libc`, `libm`, `libdl`, `liblog`, `libandroid` subset, `libz` through a host zlib) with SysV-to-Win64 thunks, `System.loadLibrary` resolution. Document the calling-convention thunk generator in depth. Test with a small NDK-built `x86_64` sample. ARM-only APKs produce the planned clear error.

### M11: L6 installer builder and stub
`droine build` end to end: inspect, translate, collect payload, pack, compress, hash, append to a copy of the prebuilt stub, emit `<apk_name>_installer.exe`. Stub UI, install/uninstall, shortcuts, `.ico` generation from the APK icon, `/S` silent flag, version upgrade-in-place, data retention on uninstall (ask the user). Optional Authenticode signing hook (`--sign <pfx>`), documented. Provide `droine run app.apk` for developer testing without installing.

### M12: Compatibility harness and hardening
Automated compatibility suite: for each fixture app, launch headless, assert reaching `onResume`, take a screenshot, compare to a golden image with tolerance. A `droine doctor` command that checks the environment. Crash-report format, telemetry **off** by default (no network calls by Droine itself). Security review documented in `docs/SECURITY.md` (zip-slip, installer integrity, sandbox boundaries, path handling, that the installer never needs admin rights, and the risks of running untrusted apps). Performance baseline recorded in `docs/TESTING.md`.

### M13: Polish and release
Reproducible release builds, signed-checksum release notes, `cargo dist` or an equivalent pipeline, `docs/ROADMAP.md` (WebView2, Vulkan/OpenGL ES via ANGLE, ARM binary translation, Play Services microG-style stubs, gamepad, multi-window), final README pass.

## ENGINEERING RULES

- **Research as you go.** Before each layer, read the relevant spec or AOSP source and cite it in that layer's doc. When an Android behaviour is ambiguous, check the AOSP implementation rather than guessing.
- **Test-first where feasible.** Unit tests per crate, golden-file tests for parsers, integration tests per milestone, and an e2e test that builds an installer from a fixture APK and runs it silently in CI on `windows-latest`.
- **Fixtures.** Use small APKs you can legally redistribute (hand-built, or open-source apps with compatible licences, with licences noted in `tests/fixtures/LICENSES.md`). Never commit proprietary APKs.
- **Errors are data.** Every unsupported API produces a structured `Unsupported { api, reason, tracking_doc }` that is logged, surfaced in the crash report, and tallied by a `droine build --report` run that statically scans the DEX for calls into missing framework APIs, so users learn *at build time* what will not work.
- **No silent fallbacks.** Don't swallow exceptions or stub out APIs with fake success unless the stub is listed in `COMPATIBILITY.md` as `Stub`.
- **Keep each commit small and focused.** Prefer many reviewable commits over one giant one.
- **Licences.** Track third-party licences in `NOTICE` (OpenJDK GPLv2+CE, AOSP Apache-2.0, fonts OFL, Rust crates via `cargo-about`/`cargo-deny`). Run `cargo deny check` in CI.
- If something in this plan turns out to be infeasible, **stop, write the finding into `docs/DESIGN.md` (with evidence), pick the best alternative, and continue**; do not silently change scope.

## FIRST ACTIONS

1. Confirm the toolchain (`rustc --version`, Java/`jlink` availability) and `git status`.
2. Do the M0 research pass: skim AOSP layout (`art/`, `libcore/`, `frameworks/base/`, `bionic/`), the DEX format spec, the AXML/`resources.arsc` format (`frameworks/base/libs/androidfw/include/androidfw/ResourceTypes.h`), and the ATL architecture. Write `docs/AOSP-MAP.md`.
3. Create the workspace, make the first commit (`chore: initialise droine workspace`), then proceed through M1 and onward, committing to `main` after each part with a descriptive message.
4. At the end of each milestone, print a short status: what works, what does not, next step.

Begin now.

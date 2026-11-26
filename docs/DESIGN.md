# Design decisions

Sources: the project brief, public specifications cited in each layer document, and measurements in
this repository. AOSP and ATL sources were **not** downloaded or read during this work; statements
about them come from general knowledge and need checking before anyone relies on details.

## Decisions taken from the brief

| | Decision | Where |
|---|---|---|
| A | Translate DEX to JVM classes at build time, run on a jlinked OpenJDK | L1, L2 |
| B | `View` system in Java; display lists to a Rust renderer | L3, L5 |
| C | Replaced by request: ARM64 is interpreted (see deviation 9) | L4 |
| D | No Google services, no attestation bypass | COMPATIBILITY |
| E | Stub plus compressed, hashed payload; per-user install | L6 |
| F | Per-app data directory; permission prompts, never silent grants | L3 |

Execution sits behind `droine_runtime::ExecutionBackend`.

## Deviations, with reasons

1. **One JVM local per register and category.** Dalvik constants are untyped. Instead of guessing,
   inference tracks the set of categories a register may hold and each category has its own local;
   liveness removes the unused copies. This avoided type-splitting heuristics altogether.
2. **`--runtime shared` needs an installed runtime.** Droine makes no network requests, so a small
   installer cannot fetch one. `bundled` installers place the runtime in the shared, versioned
   folder and later apps reuse it, which still de-duplicates.
3. **The runtime version includes a content hash** so a new framework never runs under an app that
   was built and checked against another.
4. **CPU rendering only**, in full frames. A frame with few views is cheap; no damage tracking yet.
5. **Unsafe code in the installer stub UI.** The brief allows it in two crates only, but a Win32
   window needs it and linking `droine-platform` would add megabytes. It is confined to `ui.rs`.
   `droine-native` needs it throughout, since guest pointers are host pointers.
6. **Fixtures come from aapt2 and D8** against Robolectric's `android-all` (Apache-2.0), which
   avoids accepting the Android SDK licence on a contributor's behalf.
7. **Framework resources are not shipped.** `framework-res` would add tens of megabytes; a few
   colours, themes and list layouts are provided instead.
8. **Fuzzing uses proptest** on stable Rust. `cargo-fuzz` needs nightly and is not set up.

9. **ARM64 is in, x86_64 is not.** The brief put ARM out of scope; the project owner later asked for it.
   An interpreter keeps guest registers explicit, which removes the calling-convention thunks and TLS
   problems that native x86_64 execution has, and works for far more apps. Hot code is translated
   to x86-64 by a block JIT (`droine-native/src/jit`) that keeps the same explicit guest state and
   calls the interpreter for instructions it does not translate (SIMD, floating point, atomics), so
   both always agree; random-instruction tests compare them. `DROINE_JIT=0` turns it off. Native
   methods are rewritten at translation time to call `NativeBridge`.

## Milestone status

| M | State |
|---|---|
| M0 bootstrap, M1 APK | Done, except `cargo-fuzz` targets and signature verification |
| M2 DEX | Done; not compared with `dexdump`; inputs with several DEX files in one 041 container unsupported |
| M3, M4 translator | Done for observed code; see L1 known gaps |
| M5 runtime | Done |
| M6 framework core | Mostly done; manifest receivers and real system services missing |
| M7 window and rendering | Done for the CPU path; no `SurfaceView`/`TextureView` |
| M8 views | Partial: classic widgets; androidx untested |
| M9 services, storage, network | Started services, dynamic receivers and JVM HTTP only |
| M10 native | arm64-v8a works through a block JIT and the interpreter; x86_64 and graphics libraries missing |
| M11 installer | Done; signing and registry entry untested |
| M12 hardening | Partial: e2e, golden image, doctor, crash reports |
| M13 release | Not done |

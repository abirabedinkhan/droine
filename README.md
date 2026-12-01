# Droine

**Run Android apps on Windows without an emulator, a VM or a system image.**

![status](https://img.shields.io/badge/status-early%20prototype-orange) ![licence](https://img.shields.io/badge/licence-Apache--2.0-blue)

`droine build my_app.apk` translates an app's DEX code to JVM classes and produces a normal Windows
installer. The installed app opens in its own window, on a small bundled OpenJDK and an original
implementation of the `android.*` API.

```
 my_app.apk
     |  L0 droine-apk         zip, binary XML, resources.arsc
     |  L1 droine-translate   DEX -> verified JVM classes
     |  L6 droine-installer   payload + stub = my_app_installer.exe
     v
 +--------------------------------------------------------------+
 | app classes (translated)        | base.apk resources         |
 +---------------------------------+----------------------------+
 | L3 framework (Java, android.*)                               |
 +--------------------------------------------------------------+
 | L2 droine-runtime (OpenJDK 21)  | L4 droine-native (ARM64)   |
 +---------------------------------+----------------------------+
 | L5 droine-platform (winit, tiny-skia, cosmic-text)           |
 +--------------------------------------------------------------+
```

> **Security:** Droine is not a sandbox. A translated app runs with your full user rights. Only
> build and run apps you trust. See [docs/SECURITY.md](docs/SECURITY.md).

## Quick start (Windows x64, Rust stable, MSVC build tools)

```
cargo xtask dist                       # downloads a pinned JDK, builds everything into .tools/home
.tools\home\droine doctor
.tools\home\droine run   tests\fixtures\demo.apk
.tools\home\droine build tests\fixtures\demo.apk -o out
out\demo_installer.exe                 # or /S for silent
```

`cargo install --path crates/droine-cli` also works; set `DROINE_HOME` to the `.tools/home` folder.

### Settings

`droine config` writes `%LOCALAPPDATA%\Droine\config.toml` if it does not exist and shows what it
decides. Installed apps read the same file.

- `[video] hardware_acceleration`: decode video with the graphics card where Windows can
  (default `true`). `droine run --hwaccel on|off` overrides it for one run.
- `[storage]`: Android's shared storage (`/sdcard`, shared by all apps) is `root`. `DCIM`,
  `Pictures`, `Download`, `Movies`, `Music` and `Documents` open the matching Windows folders
  (DCIM and Pictures both open Pictures); `""` keeps a folder inside `root`.

`droine run --config <file>` uses another settings file.

## Status

| Area | State |
|---|---|
| APK, AXML, resources.arsc | Working; signatures detected, not verified |
| DEX 035-041, all opcodes | Working; R8 itself translates and self-compiles to identical output |
| Lifecycle, intents, handlers, preferences, assets, resources, themes | Working subset |
| Classic views, layouts, menus, dialogs, lists, drawables, animation | Working subset |
| Installer, upgrade, uninstall, shared runtime | Working |
| androidx / Material / Compose apps | Not yet: about 1100 missing APIs in a typical androidx app |
| SQLite, WebView, media, notifications, content providers, fragments | Missing |
| arm64-v8a native libraries | Interpreted: integer, FP, NEON, JNI, libc, threads. About 140 million instructions/s, so heavy code is slow |
| armeabi-v7a and armeabi native libraries | Translated to x86-64: integer, VFP, JNI, libc, threads; no NEON yet |
| x86 libraries; games, OpenGL ES, Vulkan | Not supported |
| Google Play Services, Play Integrity, FCM, DRM | Not supported, and no bypass is attempted |

`droine build --report r.json` lists every API an app uses that Droine lacks, before you run it.
Details: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md), [docs/ROADMAP.md](docs/ROADMAP.md).

## Documentation

[Overview](docs/OVERVIEW.md), [design](docs/DESIGN.md), [AOSP map](docs/AOSP-MAP.md),
[testing](docs/TESTING.md), [contributing](CONTRIBUTING.md).

## Licence and legal

Apache-2.0, see [LICENSE](LICENSE). Third-party notices are in [NOTICE](NOTICE). Droine contains no
code from Android Translation Layer or WSA. Only translate apps you own or have the right to use.
Android is a trademark of Google LLC; Droine is not affiliated with Google.

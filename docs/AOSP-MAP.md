# Android layers and their Droine replacements

| Android (AOSP path) | Role | Droine | State |
|---|---|---|---|
| `frameworks/base/libs/androidfw` (`ResourceTypes.h`) | AXML, resource tables | L0 `droine-apk` | Implemented |
| `frameworks/base/services/.../pm`, `adb install` | Installation | L6 `droine-installer` | Per-user installer |
| `art/libdexfile` | DEX format | L1 `dex`, `insn` | Implemented |
| `art/dex2oat`, `art/compiler` | Ahead-of-time code | L1 `method` | DEX to JVM classes |
| `art/runtime` | Execution, GC | L2 OpenJDK 21 | Implemented |
| `libcore/` | Core Java | OpenJDK modules | Differences not audited |
| `frameworks/base/core/java/android` | App API | L3 `framework/` | Subset |
| `frameworks/base/core/jni`, Binder, `system_server` | System services | In-process Java | Few services |
| `frameworks/base/libs/hwui`, Skia | 2D rendering | L5 `render` (tiny-skia) | CPU subset |
| `frameworks/minikin`, HarfBuzz | Text | L5 `text` (cosmic-text) | Implemented |
| `frameworks/native` SurfaceFlinger, InputFlinger | Windows, input | L5 `window` (winit) | One window per app |
| `frameworks/av` AudioFlinger | Media | none | Missing |
| `bionic/` linker, libc | Native code | L4 `droine-native` | Not implemented |
| Zygote, ActivityManager | Processes, tasks | `ActivityStack` in L3 | One task, one process |

Compare: WSA ran real Android in a VM and ended in March 2025. Android Translation Layer keeps ART
and reimplements the framework on GTK. Droine keeps neither ART nor libcore; the cost is that
libcore-specific behaviour and native code do not come for free.

# Compatibility

`droine build --report` is authoritative for a given app. Statuses: Implemented, Partial, Stub
(accepts calls, has no effect), Missing.

| API | Status | Notes |
|---|---|---|
| `java.*`, `javax.*` | Implemented | OpenJDK 21, modules in L2; calls into these are not checked by the report |
| `android.app.Activity`, `Application` | Partial | Full lifecycle, results, recreate, one task. `setRequestedOrientation`, transitions: Stub |
| `android.app.Dialog`, `AlertDialog` | Partial | Buttons, lists, views; `setIcon`: Stub |
| `android.app.ActionBar`, menus | Partial | Titles, actions, overflow, navigation tabs; list navigation shows nothing; `Toolbar` missing |
| `android.app.Service` | Partial | Started and bound, in process |
| Fragments, `PendingIntent`, notifications, alarms, jobs | Missing | |
| `android.content.Intent`, `Bundle`, `Parcel`, `Uri` | Implemented | Parcel follows AOSP's layout for primitives, strings and arrays; not verified byte for byte |
| `BroadcastReceiver` | Partial | Dynamic only |
| `ContentProvider`, `ContentResolver` | Missing | |
| `SharedPreferences` | Implemented | Android XML format; `apply` writes synchronously |
| `Resources`, themes, styles, plurals | Partial | English plural rule; locale fixed to `en`; few framework resources |
| `PackageManager` | Partial | Knows only the app itself |
| Permissions | Implemented | Prompt per permission; headless runs deny |
| System services | Partial | inflater, window, clipboard, input method (Stub); others log an error and return null |
| `android.os.Handler`, `Looper`, `AsyncTask`, `HandlerThread` | Implemented | |
| `android.os.Messenger` | Implemented | In-process only: its binder carries the Handler |
| `MediaCodec` | Partial | Decoders of Windows: H.264, HEVC, VP9, AV1; AAC, Opus, FLAC, MP3, ALAC (Vorbis missing); no encoders |
| `android.media.session` | Partial | `MediaSession` and `MediaController` within the app; there is no system media service, so no other app or lock screen sees the session |
| `android.system.Os` | Partial | Files, links, environment, `kill`; Android paths are mapped; without Windows developer mode a symbolic link is a hard link (files) or a copy (folders) |
| `android.view.SurfaceControl` | Partial | Layers with buffers, reparented under a `SurfaceView`, fill it in layer order; position, crop and hardware buffers are ignored |
| `android.graphics.Canvas`, `Paint`, `Path`, `Matrix` | Partial | Linear gradients; blend modes except for text; colour filters for one colour; no caps/joins |
| `Bitmap`, `BitmapFactory` | Partial | Decode PNG, JPEG, WebP, GIF, BMP; bounds from the header, `inSampleSize` decodes small; resources scaled to the screen density; no encode |
| Drawables | Partial | shape (rings too), vector, selector, layer-list, ripple (static), bitmap; inset, clip, rotate, frame animation, shapes; no nine-patch |
| `View`, `ViewGroup` | Partial | Single pointer; `getOverlay()` drawables and views are drawn over the content; `LayoutTransition` keeps its settings and tells its listeners, but changes are not animated; `alpha` is not applied except when fully transparent; elevation, camera distance, accessibility, RTL, hardware layers: Stub |
| Widgets | Partial | TextView, EditText, Button, ImageView, CheckBox, RadioButton, Switch, ToggleButton, ProgressBar, SeekBar, Spinner, ListView, ScrollView, Linear/Relative/FrameLayout |
| Spans, `Html` | Partial | Text only, styling dropped |
| IME | Partial | Committed text; no composition preview |
| Animators, `ViewPropertyAnimator`, `Choreographer` | Partial | 60 Hz timer; no AnimatorSet |
| `android.icu.text` `NumberFormat`, `DecimalFormat`, `DateFormat`, `SimpleDateFormat` | Partial | Carried out by `java.text`: relative date styles format as plain ones; ICU time zones, calendars and skeleton patterns: Missing |
| `android.database.sqlite` | Partial | Bundled SQLite, one connection per database, cursors read in full |
| `android.hardware.Camera`, `camera2`, `ImageReader`, `CamcorderProfile` | Partial | The computer's camera, as a phone's front camera and (camera2) a back one that share the device; YUV, JPEG and surface outputs at up to 1080p and 30 frames a second; fixed focus, automatic exposure; no flash, zoom, face detection, reprocessing or extensions |
| WebView, media, sensors, location | Missing | |
| `com.google.android.gms` | Missing | The stub package from the brief is not written |
| JNI, NDK libc/libm/libdl/liblog, AAsset | Partial | arm64-v8a, armeabi-v7a and armeabi; the build report lists missing native functions |
| OpenGL ES, EGL, Vulkan, OpenSL ES, AAudio, NDK media, ANativeWindow, bitmaps | Missing | |
| armeabi-v7a, armeabi libraries | Partial | Used when an app ships no arm64-v8a: A32, Thumb-2 and VFP translated to x86-64; NEON missing; ELF TLS missing |
| x86, x86_64, MIPS libraries | Missing | Build stops if no ARM library is present |

Generated `...Manager` methods, tracing and traffic statistics log once and answer with an empty result;
generated builder options are ignored (all Stub). Other classes and members not listed exist as generated stubs: they link, log, and throw `UnsupportedError`.
Void `on...` callbacks of open classes do nothing (Stub). Telephony reports a clearly virtual SIM with the
Android emulator's test operator 310/260 and no number or identifiers. Connectivity presents the host's
network as Wi-Fi. There are no accounts. Google Play services are reported as not installed; Droine does
not imitate Google's signature and does not forge Play Integrity or SafetyNet results. Members missing
from implemented classes log once and answer with a default (Stub). `AlarmManager` drops PendingIntent alarms
with a warning; network callbacks and content observers never fire (Stub). Native sockets use the
host's network; `getaddrinfo` accepts numeric services, http and https only. Per-domain network security
configuration is not read: an app that ships one may use cleartext (Stub). Window insets are always empty.
Notifications are built and logged, not shown. Overscroll is not
drawn. `android.transition` changes scenes with a fade; other transitions and delayed changes
take effect at once (Stub). Custom fonts fall back to Roboto. `DROINE_OFFLINE` blocks native sockets only. View opacity applies to
each drawing operation rather than to the view as a whole.

## Apps

imo 2026.10.1031 (450 307 methods, 49 native libraries) was run at the owner's request: every method
translates, its C++ libraries load, and it starts, reaches `SignupActivity3`, draws it and reacts to taps.
It stayed open for 150 seconds in a window. The help screen opens but shows its network error page, as web
pages are not rendered. The language list
scrolls and shows press feedback; the country, code and Verify button react to typing. Submitting a number reached imo's server in a run by the owner,
and the code screen that follows was then run without a
network: the code field takes input and its method panel opens. Whether a code is sent is imo's decision; its
server can ask for a Play Integrity token, which Droine does not provide; Firebase registration is rejected.

Clash of Clans 19.32.4 was run at the owner's request: every class translates and the game's
libraries load. Its protection layer runs a chain of self-checks at start — it reads
`/proc/self/maps`, opens libc by path and compares its exports with the code in memory, reads
`TracerPid` and `ptrace_scope` — which Droine now satisfies. It then `fork`s a watchdog child that
exchanges a challenge with it over pipes, attaches to the process and each of its threads with
`ptrace` and stays as its debugger; Droine's forked children (see L4-NATIVE.md) satisfy this.
`JNI_OnLoad` then runs the main protection body: it finds the app through
`ActivityThread.getSystemContext`, registers its own native methods (`RegisterNatives`), and
decrypts and runs its virtualized core. It stops at an integrity gate: a routine verifies two
32-bit words (`0x1de04f2a`, `0x664b0937`) that the protection computes from its own decrypted
image, and `brk #1` (abort) when they do not match. Under Droine the second word matches but the
first is `0x8de44f4b` instead of `0x1de04f2a`, so one byte of the self-decrypted image hashes
differently — a self-check of the decrypted code, the next layer after the `fork`/`ptrace` wall.
`DROINE_HOOK_TRACE=1` logs every native call and `RegisterNatives`; `DROINE_FORK_TRACE=1` logs a
forked child's calls; `DROINE_DUMP=<dir>` writes each loaded library's live memory there when
native code traps, so the decrypted code can be disassembled.

YouTube 21.47 and Instagram 458 were run offline after the owner asked: YouTube loads its native code and fails
while building its main screen (media routing, then video surfaces are missing). Instagram unpacks and loads
its libraries and runs its native start-up code, then fails in dextricks, which patches ART internals. Methods above
the JVM's 64 KiB limit are interpreted, except constructors, invoke-custom and synchronized blocks. Code that apps load at run time
is not translated: such class loaders find nothing.

Built, not run (third-party code was not executed on the development machine):

| App (F-Droid) | Methods | Untranslated | Missing APIs |
|---|---|---|---|
| org.billthefarmer.crossword | 130 | 0 | 4 |
| org.billthefarmer.scope | 164 | 0 | 20 |
| org.billthefarmer.currency | 2088 | 0 | 46 |
| org.billthefarmer.notes | 1996 | 0 | 55 |
| org.secuso.privacyfriendlydicer (androidx) | 12157 | 0 | 1116 |

Built and run: `tests/fixtures/demo.apk` (this repository).

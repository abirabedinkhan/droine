# Changelog

## Unreleased
- Methods above the JVM's 64 KiB limit run in an interpreter; Instagram translates without untranslated methods.
- The log shows dialogs, toasts and the sizes of socket traffic, without content or addresses.
- Libraries load from the app's own data directory; more bionic functions; block functions report bad pointers.
- YouTube reaches its main activity's construction and Instagram unpacks its native libraries; neither starts yet.
- Fixed: wild native pointers end the JVM; JNI FindClass runs initialisers; duplicate synthesised constructors; components in `<queries>`; `droine run` shows crash reports of earlier runs.
- android.system.Os, Apache HTTP (4.0.1), run-time class loaders that find nothing, funopen, built-in interpolators and fades, Path.approximate, more AOSP utilities.
- Fixed: a shape the renderer cannot draw no longer ends the app.
- Fixed: `RelativeLayout` rows in lists were given unlimited height.
- Fixed: touch delegates (AOSP's) no longer end the app.
- Fixed: native event loops miss connections closed by the server and spin; epoll honours edge-triggered and one-shot modes and forgets closed descriptors.
- Scenes and transitions change content; dialogs honour gravity, dimming, outside presses, callbacks and animations; PopupWindow; outline clipping; accessibility node descriptions; `DROINE_OFFLINE` for native code.
- Fixed: missing `Gravity`, `Rect` and `RectF` members (now AOSP's), `computeScroll`, doubled edit lines.
- AOSP animators, animated activity changes, ripples, state list animators, view opacity, layers, blend modes, colour filters and even-odd fills.
- Fixed: resources read through Class.getResource, start/end layout rules, attributes known only by id, exact positions in text watchers, pressed state of nested views.
- Translation uses a quarter of the CPU threads (`DROINE_THREADS` overrides), and `droine run` reuses it until the app or Droine changes.
- Native TCP/UDP sockets and name lookup; Android cipher names; bitmap canvas; more drawables; view animations; notification objects; window insets; velocity tracking. imo stays open on its sign-up screen, and its help and language screens open.
- Fixed: `WindowManager` and `XmlResourceParser` are interfaces, as apps expect.
- Workspace, shared error types, CI and pinned tool downloads.
- L0: APK container, AXML, resources.arsc, signature detection, icon lookup.
- L1: DEX 035-041 parser with checksum verification and a disassembler.
- L1: full DEX-to-JVM translator and framework API scan.
- L3: original android.* framework; L6: installer builder and stub; CLI build/run/doctor.
- Manifest-backed PackageManager, content providers at start-up, virtual SIM, network callbacks, headless fragments, AOSP spans; imo shows its sign-up screen.
- SQLite (bundled) behind android.database.sqlite; POSIX rename; generated managers log and answer empty.
- Framework completed from AOSP at build time; system-service answers; native zlib, epoll, pipes.
- L4: AArch64 interpreter, ELF loader, bionic replacement and JNI bridge; arm64-v8a apps build and run.
- L3: option menus, action bar, PopupMenu, PreferenceManager.

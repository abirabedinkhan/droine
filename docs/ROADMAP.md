# Roadmap

0. For imo, in order: SQLite, remaining start-up services, androidx views, native sockets, WebView,
   SurfaceView and OpenGL ES, audio. Calls need camera and audio as well.
1. androidx breadth: spans, `AnimatorSet`, fragments, the window-insets and accessibility types that
   androidx references; then RecyclerView and ConstraintLayout fixtures.
2. View alpha through layers, blend modes, damage tracking, `wgpu` backend.
3. SQLite (bundled), ContentProvider, notifications as Windows toasts, AlarmManager.
4. WebView on WebView2; audio through `cpal` and `symphonia`.
5. L4: recompiler for speed; EGL/OpenGL ES through ANGLE with ANativeWindow and SurfaceView; zlib,
   sockets; armeabi-v7a (A32/Thumb-2); then Vulkan.
6. OS-level sandbox (AppContainer) for the host process.
7. APK signature v2/v3 verification; `cargo-fuzz` in CI; release pipeline.
8. microG-style stubs, gamepad, multiple windows: undecided.

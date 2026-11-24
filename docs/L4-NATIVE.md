# L4: `droine-native`

**Purpose.** Run an app's `arm64-v8a` libraries on x86-64 Windows.
**Replaces in AOSP.** `bionic/linker`, bionic libc, libm, libdl, liblog, ART's JNI entry points.
**Inputs/Outputs.** Shared objects and Java calls in; results, callbacks and log lines out.

**Data structures.** `cpu::Cpu` (registers of one guest thread), `elf::Module`, the hook table in
`libc`, per-thread state in `rt`.

**Algorithm.**
- *Memory.* Guest pointers are host pointers. Segments live in ordinary non-executable memory.
- *Execution.* Fetch, decode, execute. Addresses from `HOOK_BASE` up denote host functions, which read
  arguments from guest registers. AAPCS64 variadics and `va_list` are decoded explicitly.
- *Atomics.* Exclusives become compare-and-swap; LSE atomics map to host atomics. 128-bit pairs use a
  lock. Ordinary accesses rely on x86 being at least as strongly ordered as ARM.
- *Loader.* RELA, RELR and Android packed relocations, GNU and SysV hashes, TLS descriptors,
  initialisers, dependencies from the app's `lib` folder. Imports nobody provides are bound to a hook
  that raises an error naming the symbol when called.
- *Threads.* Each guest thread is a host thread with its own guest stack. Mutexes, conditions,
  semaphores and futexes share one parking table.
- *Java to native.* The translator turns each `native` method into a call to `NativeBridge`, which
  finds the function (RegisterNatives, then short and long mangled names) and passes primitives as
  raw bits. `System.loadLibrary` is redirected the same way. No machine code is generated.
- *Native to Java.* The guest's `JNIEnv` table holds hook addresses. Integer-only functions are
  forwarded by index; float results, float fields and `...`/`va_list` calls are handled separately,
  using signatures remembered from `GetMethodID`.

**Public API.** `check_abis`, `missing_symbols`, `elf::load`, `rt::cpu`, `Cpu::call`,
`bridge::register`.

**Error model.** `Trap`: unknown instruction, null access, missing function, abort, exit. It surfaces
in Java as `InternalError`; on a native thread it is logged and ends the process. A wild pointer
crashes the process, as on Android.

**Testing.** `tests/native/kernels.rs` compiled natively and for AArch64 (opt-level 0 and 3) must give
identical results; the native fixture app covers JNI end to end.

**Known gaps.**
- About 140 million instructions/s on the development machine, tens of times slower than native.
- Only code produced by rustc/LLVM has been run; no NDK C++ library with exceptions yet.
- Not implemented: SVE, crypto and half-precision arithmetic, FPCR rounding modes, exception flags.
  NaN signs may differ. FRECPE/FRSQRTE are approximate. Exclusives do not detect ABA.
- `longjmp` across a host callback, static TLS (TPREL), fixed and shared mappings, signals, sockets.
- Time zone is UTC and locale C.UTF-8. libc++ is expected to be shipped by the app.
- Several functions accept calls without effect: signals, scheduling, affinity, `mprotect`,
  `getenv`/`setenv`, exit handlers, stream buffering, `fcntl`, `chmod`.
- No EGL, OpenGL ES, Vulkan, audio or media libraries, so games do not run.
- armeabi-v7a, x86 and x86_64 libraries.

**References.** Arm ARM (DDI 0487), AAPCS64 (IHI 0055), ELF for AArch64 (IHI 0056), JNI specification.

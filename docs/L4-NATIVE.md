# L4: `droine-native`

**Purpose.** Run an app's `arm64-v8a` libraries on x86-64 Windows, and its `armeabi-v7a` or
`armeabi` libraries when it ships no `arm64-v8a` ones (see *32-bit ARM* below).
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
- `longjmp` across a host callback, static TLS (TPREL), fixed and shared mappings, sockets.
  Signals that the guest raises for itself are delivered (see *Signals* below); faults and signals
  from other processes are not.
- Time zone is UTC and locale C.UTF-8. libc++ is expected to be shipped by the app.
- Several functions accept calls without effect: signal masks and alternate stacks, scheduling, affinity, `mprotect`,
  `getenv`/`setenv`, exit handlers, stream buffering, `fcntl`, `chmod`.
- Native EGL, OpenGL ES and Vulkan are implemented by forwarding to the PC's driver (see *Native OpenGL ES* and *Native Vulkan* below).
- x86, x86_64 and MIPS libraries.
- Linux programs. Libraries run inside the app's process, sharing its memory, so there is no
  `exec` or pseudo-terminal (`/dev/ptmx`): they fail, and the first attempt is logged once.
  Apps that are terminals for a Linux userland (Termux) open but cannot start their shell.
- `fork` (see *Forked children* below) gives a child that runs the same code, not a program.
- Paths: `/sdcard` and `/data/data/<package>` (also `/data/user/0/<package>`), and the app's install
  at `/data/app/<package>-1` (its `base.apk` and the extracted `lib/arm64`), are mapped to their
  Windows folders. These are the Android-shaped paths the app reads from itself — `ApplicationInfo`'s
  `sourceDir`, `nativeLibraryDir` and `dataDir`, `getPackageCodePath`, `/proc/self/maps` and
  `dl_iterate_phdr` — so native code never sees a `/C:/...` host path for its own files; opening one
  still reaches the real file. The framework's own file access keeps using the Windows paths.
- `/proc` about the process is synthesised when `open`/`fopen` it: `self/maps` and `smaps` list the
  loaded libraries (from their program headers, at their `/data/app/<package>-1/lib/arm64` or
  `/system/lib64` device paths) and the thread stack, `self/status` reports a
  `TracerPid` of 0, and `self/cmdline`, `self/comm` and `sys/kernel/yama/ptrace_scope` answer.
  The host's libc functions are exposed as a shared object at `/apex/.../bionic/libc.so`: its stubs
  are a real ELF image in guest memory with a dynamic symbol table, so `dladdr`, `/proc/self/maps`
  and reads of the file all place a function in libc. Protection libraries check these.

## Native Vulkan (`vk`)

An app that renders through its own `libvulkan.so` is served by `vk.rs`, which forwards to the
system Vulkan driver (`vulkan-1.dll`). Guest pointers are host pointers, and Vulkan's struct ABI is
identical on AArch64 and x86-64 (both LP64, the spec's fixed field offsets, no platform-dependent
types), so a call and every struct it points at pass straight to the driver with no translation.
Functions resolve by name through `vkGetInstanceProcAddr`; arguments come from the guest registers
as for GL. Resolution goes through a dynamic forwarder range in the hook dispatch
(`libc::forward_symbol`), so every entry point works without a hand-written table, reached as a
direct import, through `vkGetInstanceProcAddr`/`vkGetDeviceProcAddr`, or through `dlsym`.

The window-system layer is implemented here, not forwarded, because the Windows driver has no
Android surface: `vkCreateAndroidSurfaceKHR` wraps an `ANativeWindow`, the swapchain's images are
ordinary device images, and `vkQueuePresentKHR` copies the presented image back (a one-off
command-buffer copy to a host-visible buffer) and posts it to the app's `Surface`, as the GL path
does. The present path is guarded: if a driver helper is missing the frame is dropped rather than
crashing. Core, compute and off-screen rendering are exercised against the driver by the `probe`
tests; the present path is best-effort. Not covered: `VkAllocationCallbacks`/debug callbacks into
guest code, and buffer/image memory sharing with EGL (`AHardwareBuffer`).

## Native OpenGL ES (`gl`)

An app whose own libraries draw through `libEGL.so` and `libGLESv2.so`/`libGLESv3.so` (rather than
through Java) is served by `gl.rs`. Because guest pointers are host pointers, a GL call is
forwarded straight to the PC's OpenGL driver: the arguments are read from the guest registers
(`x0..x7`, then the guest stack; floats from `v0..`), placed in the host's calling convention, and
passed to the driver function, resolved once by name through WGL. Pointers — vertex data, pixels,
shader source, the strings `glGetString` returns — need no translation. A `WGL` context of the
driver's OpenGL ES profile backs each `EGLContext`; an `EGLSurface` is a framebuffer object sized
to the window, as on the Java GL path (`dev.droine.host.Gl`); `eglSwapBuffers` reads the
framebuffer and posts it to the app's `Surface` the way `ANativeWindow_unlockAndPost` does. The
integer entry points are forwarded generically; the float-argument ones
(`glUniform*f`, `glClearColor`, `glVertexAttrib*f`, …) carry an argument-shape string so their
floats land in the right host registers. `eglGetProcAddress` resolves any entry point Droine
provides. Framebuffer 0 stands for the current surface's framebuffer in `glBindFramebuffer` and
in binding queries. Native and Java EGL share a thread's context, as they are one EGL on Android:
when Java's `EGL14` makes a context current, `dev.droine.host.Gl` tells `gl::java_current`, so
native `eglGetCurrentContext`/`eglGetCurrentSurface`/`eglQuerySurface` see it, native
`eglMakeCurrent` with the same context and surface succeeds, and native code draws into the Java
surface's framebuffer (Instagram's camera wraps the current Java context this way). External
textures (`GL_TEXTURE_EXTERNAL_OES`, `samplerExternalOES`) are plain 2D textures, as on the Java
side, so `SurfaceTexture` frames reach native shaders. Covered: EGL 1.4/1.5 for window and pbuffer
surfaces, and the OpenGL ES 2 and 3 core functions; not covered: EGLImage/`AHardwareBuffer`
sharing, binding a Java surface other than the current one from native code, and GL calls whose
floats fall outside the shapes `gl::forward_shaped` lists.

## Signals

`sigaction`, `signal` and `rt_sigaction` record the handler per signal. A `brk #1` (the way
protection code traps on purpose) and `raise` deliver to the handler as Linux does: a `siginfo_t`
at the new stack pointer and the `ucontext_t` 128 bytes above it (registers, `sp`, `pc`, `pstate`),
the handler called with `(signal, siginfo, ucontext)` and returning to a real
`mov x8, #139; svc #0` in guest memory. Unwinders find a signal frame by reading those two
instructions at the return address, so they have to exist; `rt_sigreturn` (139) puts back what the
handler left in the `ucontext_t` (and the vector registers as they were). With no handler, a `brk`
still ends the app. Faults (SIGSEGV and the like), signal masks and other processes' signals are
not delivered.

Java can adopt a descriptor that native code made (`ParcelFileDescriptor.adoptFd`); reads and
writes of the resulting streams go to the native descriptor table, so a pipe between native code
and a Java thread works.

Debug switches for the interpreter (`DROINE_JIT=0`; it is slow enough that timing checks may
fail): `DROINE_WATCH=<offset>` and `DROINE_WATCH_PTR=<offset>+<delta>` log stores to a word of
the library (or behind a pointer stored there), `DROINE_WATCH_ALLOC=<size>+<delta>` the same for
heap blocks, `DROINE_TRACE_PC=<offset>,...` logs the registers at those addresses (with
`DROINE_TRACE_MEM`, `DROINE_TRACE_ABS`, `DROINE_TRACE_DUMP` for memory), `DROINE_SET` and
`DROINE_POKE` change a register or a word.

## Forked children (`fork`)

A forked child is a host thread of the same process that runs concurrently with its parent in
the interpreter, which sees memory through a private copy-on-write overlay (`fork.rs`): the
parent's stack and TLS block are copied to the child thread's own, with every word pointing into
them moved along; loaded libraries are copied into the overlay at the fork, so the parent's later
changes to code and globals stay out of the child's view; other memory is read live until the
child writes a page, which is then copied; memory the child allocates is its own. Host functions
reach the overlay through `rt::read`, `rt::write` and `rt::bytes`. The child's frees and
unmappings have no effect. Descriptors are shared as after a real fork: a close takes effect when
neither side holds the descriptor, so a pipe end stays open while the other process holds it.

`getpid`, `getppid`, `waitpid`/`wait4`, `kill` and `/proc/<pid>/...` know children. `ptrace` lets a
child attach to its parent and to the parent's threads (listed in `/proc/<pid>/task`, read with
`getdents64`), and a parent to its children: attaching reports one SIGSTOP to `waitpid`, the tracee
then runs on and never stops again, `PEEK`/`POKE` read and write its memory, and the tracee's
`/proc` status names its tracer in `TracerPid`. `DROINE_FORK_TRACE=1` logs every host function and
system call a child makes. A child of a 32-bit library is not supported.

## 32-bit ARM (`a32`)

**Choice.** `choose_abi` takes `arm64-v8a`, else `armeabi-v7a`, else `armeabi`. A process runs
libraries of one width, as on Android; loading the other kind fails with a message saying so.

**Memory.** Guest pointers are host pointers here too, so everything a 32-bit guest can address
lies below 4 GiB: `a32::mem` reserves regions there (from the top down, leaving low addresses to
the JVM's compressed heap), with a page allocator and a size-class heap. Once a 32-bit library
is loaded, `rt::malloc` and `rt::map` allocate from it as well, so host functions shared with
64-bit guests hand out addresses 32-bit code can hold. Host functions are reached through a
reserved, never-committed range of hook addresses; the kernel's user helpers at `0xffff0fa0` and
up (used by ARMv5 code) are served too.

**Execution.** `a32::cpu` and `a32::thumb` interpret ARMv7-A user code: A32, 16-bit Thumb and
Thumb-2, IT blocks, multiplies and divides, parallel and saturating arithmetic, exclusives, and
VFPv3 (`a32::vfp`). `a32::jit` translates blocks into x86-64 like the AArch64 JIT: state stays in
`Cpu32`, blocks are keyed by address and instruction set and chain directly, and any instruction
without a translation runs in the interpreter, after which the block ends if that instruction
branched or opened an IT block. IT blocks always run in the interpreter. `DROINE_JIT=0` turns
translation off. On the development machine a 64-bit arithmetic loop runs about 65 million
iterations/s as Thumb-2 and 85 million as A32, against 4 and 5 million interpreted.

**Loader.** `a32::elf`: REL and RELA, Android packed and RELR relocations, `DT_INIT` and init
arrays; dependencies from the app's `lib` folder.

**System libraries.** `a32::libc` follows bionic's ILP32 ABI with soft-float calls (`armeabi-v7a`
passes floating-point arguments in core registers). Functions whose arguments are only integers
and pointers run Droine's 64-bit implementations (`via`); those that depend on `long`, structure
layouts (`stat`, `timespec`, `iovec`, pthread types), variable arguments, doubles or callbacks
are written for 32 bits, as are the ARM EABI helpers (`__aeabi_*`).

**JNI.** References and member ids of the JVM are 64-bit values, so 32-bit code holds handles:
local ones live in a per-thread table released when the native method returns (and by
`PopLocalFrame`), global and weak ones in a process table, and member ids are interned. Calls
are translated to their 64-bit form and served by `jni::call`; strings and array elements the
JVM hands out are copied below 4 GiB and copied back on release.

**Known gaps (32-bit).** NEON (Advanced SIMD), half-precision conversions, ELF TLS relocations,
C++ exception unwinding (`__aeabi_unwind_cpp_pr*`), `GetDirectBufferAddress` of buffers the JVM
allocated above 4 GiB, and system calls through `svc` other than the few listed in `syscall`.

**References.** Arm ARM (DDI 0487), AAPCS64 (IHI 0055), ELF for AArch64 (IHI 0056), JNI specification.

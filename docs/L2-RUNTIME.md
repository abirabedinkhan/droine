# L2: `droine-runtime`

**Purpose.** Host the JVM in the app's process.
**Replaces in AOSP.** ART startup, Zygote.
**Inputs/Outputs.** App directory in; a running process and exit code out (0 normal, 1 app failure,
2 host failure).

**Data structures.** `LaunchSpec`, `AppMeta` (passed on as `droine.*` system properties).

**Algorithm.** Thread 0 owns the window. A 16 MiB-stack thread called `main` loads
`jre/bin/server/jvm.dll`, creates the VM, registers natives and calls `dev.droine.host.Main`. Options:
serial GC, at most 25 % of RAM, UTF-8, headless AWT.

Runtime image: Temurin 21.0.13.1+2, pinned by SHA-256 in `xtask`, jlinked with `java.base,
java.logging, java.xml, java.net.http, java.sql, java.naming, java.management, jdk.crypto.ec,
jdk.unsupported, jdk.zipfs`; 37 MB on disk.

**Public API.** `ExecutionBackend`, `JvmBackend`, `ArtBackend` (reports Unsupported).

**Error model.** Missing runtime files are named. Uncaught app exceptions write a crash report and
halt with code 1.

**Testing.** The end-to-end script.

**Known gaps.** No single-instance check; native crashes of the JVM write HotSpot's own log.

**References.** JNI specification, Invocation API; `jlink` manual.

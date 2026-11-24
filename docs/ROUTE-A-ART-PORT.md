# Route A: ART on Windows

Status: not attempted. This is a list of known questions, not research results.

- Upstream builds host ART for Linux and macOS; its runtime relies on POSIX signals for implicit null
  and suspend checks, `mmap` with low-4-GiB placement for compressed references, and futexes.
- Generated x86_64 code and JNI use the System V calling convention; Windows uses another.
- libcore's native half expects bionic, ICU and BoringSSL builds that do not target MSVC.

A spike would need: building `dalvikvm` with clang for Windows in interpreter-only mode, vectored
exception handling in place of `sigaction`, and a libcore native port. `ArtBackend` in
`droine-runtime` reports `Unsupported` until then.

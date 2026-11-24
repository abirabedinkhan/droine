# L4: `droine-native`

**Purpose.** Run an app's `.so` files. **Not implemented**: the crate only detects them, explains why
the build stops, and reads ELF headers.
**Replaces in AOSP.** `bionic/linker`, bionic libc.
**Inputs/Outputs.** ABI list in; an `Unsupported` error out.
**Data structures.** `Elf`.

**Algorithm (planned).** Map `PT_LOAD` segments, apply `R_X86_64_{RELATIVE, GLOB_DAT, JUMP_SLOT, 64,
DTPMOD64, DTPOFF64, TPOFF64}`, set up TLS, run `DT_INIT_ARRAY`. Two ABI problems dominate:

- *Calls.* System V passes integers in rdi, rsi, rdx, rcx, r8, r9 and floats in xmm0-7, counted
  separately, and preserves rbx, rbp, r12-r15. Win64 uses rcx, rdx, r8, r9 / xmm0-3 counted together
  with 32 bytes of shadow space, and also preserves rdi, rsi, xmm6-15. Every shim export and every
  JNI function needs a thunk generated from its signature; variadics need `al` and a rebuilt
  `va_list`.
- *TLS.* Android code reads the thread pointer through `fs`, which Windows does not give to user
  code. `WRFSBASE` may be usable but is reset by context switches on some versions; rewriting the
  access sequences at load time is the fallback.

**Public API.** `check_abis`, `parse_elf`.
**Error model.** ARM-only: "app ships only arm64-v8a; ARM binary translation is out of scope for v1".
**Testing.** Unit tests for the message and the header parser.
**Known gaps.** Everything above.
**References.** System V AMD64 psABI; Microsoft x64 calling convention; `bionic/linker`.

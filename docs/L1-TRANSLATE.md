# L1: `droine-translate`

**Purpose.** Turn DEX into JVM classes that pass the HotSpot verifier.
**Replaces in AOSP.** `art/libdexfile`, `dex2oat`.
**Inputs/Outputs.** DEX bytes in; class files (version 52, or 55 with nest attributes) and a list of
problems out. `pack` writes them as a jar, which is the on-disk layout.

**Data structures.** `Dex` (owned, fully parsed), `Insn`, `Hierarchy`. In `method`: `Reg` is a set of
valid categories {int, float, long, double, reference} plus a reference type; `Live` is a bit set of
(register, category).

**Algorithm.**
1. Decode reachable code; find block leaders and exception handlers.
2. Forward inference to a fixpoint. Merging intersects categories. Reference types merge to a known
   common app superclass, else `Object`; a null constant merges with anything. Handlers merge the state
   *before* each throwing instruction.
3. Backward liveness per category.
4. Emission. `step` is the same function used by the dry runs, so effects and code cannot disagree.
   Uses whose required type the verifier could not prove get a `checkcast`.
   `new-instance` emits nothing; the `<init>` call emits `new; dup; args; invokespecial` and stores
   all aliases. Constructors keep `this` in local 0 through a hidden extra register.
   Each (handler, type) gets a landing pad at the end of the method.
5. Frames are full frames at branch targets, listing live and valid locals only.
6. If a 16-bit branch overflows, the method is emitted again with `goto_w`.

Array data travels as Latin-1 strings to `dev.droine.rt.ArrayData`. `invoke-custom` becomes
`invokedynamic` with the original bootstrap method.

**Public API.** `Dex::parse`, `insn::{decode, disasm}`, `translate`, `pack`, `api::ApiIndex`.

**Error model.** A method that fails becomes `throw` of an error naming it, and an `Unsupported` is
reported. A class that exceeds JVM limits is dropped and reported.

**Testing.** `tests/translate/Torture.java` is compiled by D8, translated and run with
`-Xverify:all`; output must equal the original. Manually: R8 8.13.25 (8.9 MB of DEX, 66 752 methods)
translates in 0.64 s on 12 threads, 13 336 of 13 337 classes verify (the other fails in its own
initialiser), and the translated R8 compiles itself to byte-identical DEX.

R8 output may call a superclass constructor on a new object; the skipped constructors are synthesised
with a `dev.droine.rt.Skip` marker. Protected members become public, as ART checks them more loosely.

**Known gaps.** `try`
ranges spanning a `super()` call; `int[]`/`float[]` merged to an unknown array; methods over 64 KiB;
calls to static or private members of JDK interfaces outside a built-in list; unpaired surrogates in
strings; parameter annotations and records' component lists. Nest attributes are untested.

**References.** <https://source.android.com/docs/core/runtime/dex-format>,
<https://source.android.com/docs/core/runtime/dalvik-bytecode>, JVMS 21 chapters 4 and 6.

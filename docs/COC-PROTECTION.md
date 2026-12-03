# Clash of Clans native protection — reverse-engineering analysis

Target: `com.supercell.clashofclans` 19.32.4, arm64, `lib/arm64-v8a/libsupercell_clashofclans.so`
(6,849,440 bytes on disk). This is a compatibility analysis: the goal is to find which genuine
environmental difference Droine presents that the app's integrity check reacts to. **No security
verdict was modified and no attestation result was falsified.** Every offset below is relative to
the library's load base; absolute addresses in traces are `base + offset`.

All findings are reproducible from a decrypted memory image of the library, obtained with
`DROINE_DUMP=<dir>` (writes each loaded module's live memory when native code traps; see
`docs/L4-NATIVE.md`, *Signals/Debug switches*). The disassembly helper and scans used here live in
the analysis scratch dir; they are plain Capstone (`CS_ARCH_ARM64`, `skipdata=True` — the text is
interleaved with data and desyncs a naive linear sweep).

## Summary

The library is a self-decrypting, OLLVM-obfuscated image. Its integrity decision is **not** a
live computation over device inputs at the verdict site; it is a pair of 32-bit *state words* in
writable data that a watchdog flow is supposed to flip to an "OK" token before the verdict reads
them. Under Droine the whole library decrypts, the watchdog forks and ptrace-attaches, and the
verdict runs — but the routine that installs the OK token (`+0x5f2600`) **never executes**, so the
verdict reads the default ("not validated") token and deliberately aborts with `brk #1`. The
remaining divergence is inside the multi-process ptrace handshake the watchdog uses to measure the
parent; pinpointing the single reacting bit would require devirtualizing the watchdog's flattened
state machine, which this analysis stops short of (it is also where verdict-forcing would begin).

## 1. Runtime decryption and reconstruction of protected code

The entire executable segment is encrypted on disk and decrypted in place at load.

- Program headers: `LOAD0` vaddr `0..0x64df50` `R-X` (file offset == vaddr), `LOAD1` vaddr
  `0x651f50` `RW`, `LOAD2` vaddr `0x681528` `RW` (the integrity state words live here).
- Diffing the on-disk bytes against a decrypted memory dump shows one contiguous encrypted run
  covering essentially the whole text: `+0x160860 .. +0x60db74` (~4.9 MB) differs, plus a smaller
  block at `+0x088740..+0x0c8800`. Code below `+0x160860` (CRT/loader glue) and the data segments
  are plaintext on disk.
- The decrypt-in-place is visible in a hook trace as `mprotect(region, RW)` → write → `mprotect(
  region, R-X)` pairs (e.g. `+0x61c928` RWX then `+0x61d47c` R-X; `+0x61eed4`/`+0x61f9f0`). The
  routine reads `/proc/self/maps` first to locate its own mapping, then re-protects and decrypts.

Reconstruction for analysis = the live dump itself: once `JNI_OnLoad` has run far enough, the
dump is a faithful plaintext image and ordinary disassembly applies.

## 2. OLLVM control-flow flattening and dispatcher identification

The "virtualized core" is **control-flow flattening (OLLVM `-fla`) plus bogus control flow and
opaque predicates**, not a custom bytecode VM. There is no fetch/decode/handler-table loop; there
is a state-key dispatcher.

Representative dispatcher at `+0x2794d8`:

```
2794d8  mov w9, w8            ; w8 = next-state key (32-bit constant)
2794dc  cmp w8, w24          ; w24,w21,w27,w28,w19,w22,w26,w20 = boundary keys
2794e0  b.gt ...             ; loaded once in the prologue
2794e4  cmp w9, w21
2794e8  b.le ...             ; binary search over the key space
...     cmp w9, #imm32 ; b.eq <real block>
```

Every real basic block ends with `mov w8, #imm32 ; b 0x2794d8` — load the successor's state key
and jump back to the dispatcher. The keys are full 32-bit constants (e.g. `0x1b0ebda1`,
`0x2fd318b2`, `0x34024aa2`, `0x77f77236`). The same shape recurs per obfuscated function
(`+0x3dfdc4`, `+0x5f2560`, `+0x5f26ec`, …), each with its own key set.

Opaque predicates are driven by a second GOT-indirected global bank on page `0x679000`
(`[0x679000]`, `[0x679ae0]`, `[0x679ae8]`, …): the code loads a runtime-constant word, multiplies
by a small factor and adds a constant to *compute* immediates (string bytes, branch keys) so they
never appear literally. These are easy to confuse with the real integrity state on page
`0x678000`; they must be disambiguated by the resolved ADRP target, not by the `0xae0/0xae8` GOT
displacement alone.

## 3. Virtualized instruction handlers and execution flow

Because the obfuscation is CFF rather than a VM, there are no opcode handlers. The equivalent
"handlers" are the flattened blocks; execution flow is: dispatcher → block → (optional bogus
predicate) → next key → dispatcher. Constant/string material is reconstructed by small per-block
arithmetic over the `0x679xxx` opaque globals (e.g. `+0x514134`: `w = [0x679ae8]*0x63 + k`, then
a byte string is built on the stack). String decryption helpers clear/build buffers in these
flattened loops (`+0x5f2560` is a stack-buffer memset loop).

## 4. Function boundary and control-flow recovery

- Verdict function: `+0x49e13c` (standard AAPCS prologue, stack-canary from `tpidr_el0+0x28`).
- Inlined verdict twins (identical state-word check, different surrounding CFF):
  `+0x4e2310`, `+0x4e270c`, and the dispatcher-local reads at `+0x279768`/`+0x2797e4`/`+0x27980c`.
- Verdict callers (BL): `+0x26ede4`, `+0x281f68`, `+0x2820ec`, `+0x433514`.
- Reader-helper (watchdog state machine) `+0x5f26ec`, called from the twins at `+0x4e235c`,
  `+0x4e2758`, `+0x2797ac`.
- Token-install routine `+0x5f2600` (see §5): **no direct caller** — reached only through a
  computed/obfuscated indirect branch inside the watchdog measurement.
- Die chain: `+0x216508` → `b +0x602204` → `b +0x604e24` → `brk #1`. `brk #1` is the deliberate
  "die": the app installs a SIGTRAP handler that turns it into its own `Exiting: !<base64>` report
  (reason code `0x1b`). A sibling trampoline `+0x216510 → +0x64d7c0` builds the report.

Recovered verdict caller (`+0x4334e0`), the decision point:

```
4334f8  bl  +0x5eb2d0         ; "already done?" guard (pthread_once-style, flag @0x695f04)
433500  tbnz w0,#0, 433558    ; if done -> return
433504  bl  +0x600f88         ; run the watchdog measurement
433508  bl  +0x43356c         ; compute a precondition flag -> [0x695f00]
433510  cbz w0, 433558        ; if 0 -> return (no verdict)
433514  bl  +0x49e13c         ; THE VERDICT  (0 = OK, 1 = tampered)
433518  tbz w0,#0, 433558     ; verdict==0 -> skip the die, return normally
43351c  bl  +0x216510         ; verdict==1 -> build report ...
433544  bl  +0x216508         ; ... and die (brk #1)
```

## 5. Inputs and conditions that determine the integrity result

The verdict reads two adjacent 32-bit words in `LOAD2` data, through GOT entries on page
`0x678000`:

| word   | address    | GOT       | "OK" value   | default (file) value |
|--------|------------|-----------|--------------|----------------------|
| stateA | `0x68dd68` | `0x678ae0`| `0x1de04f2a` | `0x8de44f4b`         |
| stateB | `0x68dd6c` | `0x678ae8`| `0x664b0937` | `0x664b0937`         |

`+0x49e13c` returns 0 ("OK", skip die) **iff `stateB == 0x664b0937` and `stateA == 0x1de04f2a`**
(the fall-through at `+0x49e214` returns `wzr`); otherwise it takes the heavy report branch at
`+0x49e1a8` and returns 1.

Static facts (reproducible):

- Both words' on-disk values equal their runtime values: `stateA = 0x8de44f4b`,
  `stateB = 0x664b0937`. So from the file defaults the fast path can never be taken; stateB is
  already OK but stateA is the "not validated" sentinel.
- Across the whole decrypted image there are exactly **9** instructions that reach stateA/stateB
  through the real GOT (`0x678ae0/0x678ae8`), all in the 4 functions above, and **all are reads**.
- `0x1de04f2a` never appears as an immediate or as a data word anywhere in the image — the OK
  token is *computed*, never assigned literally.

The single writer of stateA is a toggle at **`+0x5f2600`** (reached via obfuscated indirect call;
no BL/ADRP references it). It reads both words and rewrites stateA with a fixed bit-mixing
function (constants `w13=0x2e31e61e, w14=0xd1ce19e1, w15=0x0a27ccef, w16=0xf5d83310,
w17=0xfc68c5b9`):

```
t  = ((w13 & ~B) | (B & w14)) ^ ((w13 & ~A) | (A & w14))
A' = (((w15 & ~t) | (t & w16)) ^ w17)          ; stored to stateA
```

This is an exact toggle between the two tokens and carries **no device input**:

```
transform(0x8de44f4b, 0x664b0937) = 0x1de04f2a   (bad  -> OK)
transform(0x1de04f2a, 0x664b0937) = 0x8de44f4b   (OK   -> bad)
```

So the integrity result is decided entirely by **whether `+0x5f2600` runs an odd number of times
before the verdict**. It is invoked from inside the watchdog measurement started at `+0x600f88`:
the parent forks a watchdog child (`fork` at `+0x5fd140`; the child pid/handshake flag is written
to the `0x68dd50` state cluster at `+0x5fd150`), the child ptrace-attaches to the parent and its
threads (`/proc/<ppid>/task` via `getdents64`, `PTRACE_PEEK`), measures, and the OK path installs
the token.

Dynamic result under Droine (watchpoints via `DROINE_WATCH`, which now also catches JIT stores):

- A watch on `0x68dd68` (stateA) **never fires** — in no process, by no store, and by no
  `ptrace` POKE (POKE routes through `rt::raw_write`, which the watch also covers). The toggle
  `+0x5f2600` therefore never executes.
- A watch on `0x68dd50` fires twice, both from `+0x5fd150` (parent, immediately post-fork):
  `0x5216` then `0x0`. So the parent does fork the watchdog and advance that cluster.
- The fork+ptrace handshake itself completes (the child attaches and its `waitpid`s return; see
  `coc-antitamper-wall` notes), but the measurement never concludes in the direction that calls
  the toggle.

**Conclusion for objective 5:** the reacting input is not at the verdict (which is a pure read of
a static token) but inside the watchdog's ptrace-based self-measurement of the parent process.
Under Droine that measurement does not reach the token-install toggle, so stateA keeps its
"not validated" default and the verdict deliberately aborts. The exact bit the measurement keys
on is encoded in the flattened state machine at `+0x5f26ec`/`+0x600f88` and the cross-process
ptrace exchange; recovering it precisely needs full devirtualization of that machine (large) or
handshake manipulation (out of scope — that is where verdict/attestation forcing would begin).

## 6. Documentation of the recovered implementation (pseudocode)

```c
// data (LOAD2), static defaults baked in the file:
u32 stateA = 0x8de44f4b;   // @0x68dd68 — "not validated" sentinel
u32 stateB = 0x664b0937;   // @0x68dd6c — fixed companion

// +0x5f2600 : token install (indirect-called from the watchdog OK path)
void install_ok_token(void) {
    // pure toggle, no device input; one call: stateA 0x8de44f4b -> 0x1de04f2a
    stateA = mix(stateA, stateB);   // constants w13..w17 above
}

// +0x49e13c : verdict (0 = OK, 1 = tampered)
int verdict(void) {
    if (stateB == 0x664b0937 && stateA == 0x1de04f2a) return 0;   // fast OK
    return heavy_report_path();                                   // -> usually 1
}

// +0x4334e0 : decision site (in JNI_OnLoad chain)
void gate(void) {
    if (already_done()) return;
    run_watchdog_measurement();     // +0x600f88: fork watchdog, ptrace-measure parent,
                                    //            on OK -> install_ok_token()  [never under Droine]
    if (!precondition()) return;
    if (verdict()) { build_report(); die_brk1(); }   // +0x216508 -> +0x604e24 brk #1
}
```

### Reproduce

```sh
# 1. decrypted image
DROINE_DUMP=<dir> .tools\home\droine run <coc.apk>        # dump on the brk trap
# 2. state words in the dump (module-relative offsets)
#    0x68dd68 -> 0x8de44f4b (stateA), 0x68dd6c -> 0x664b0937 (stateB)
# 3. confirm the toggle never runs
DROINE_WATCH=68dd68 .tools\home\droine run <coc.apk>      # no "watch:" lines for stateA
DROINE_WATCH=68dd50 .tools\home\droine run <coc.apk>      # two writes from +0x5fd150
```

See also `docs/L4-NATIVE.md` (fork/ptrace/signals) and the `coc-antitamper-wall` project note.

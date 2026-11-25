# L5: `droine-platform`

**Purpose.** Window, input, pixels, text, clipboard, prompts.
**Replaces in AOSP.** SurfaceFlinger, InputFlinger, hwui, minikin.
**Inputs/Outputs.** Display lists and JNI calls in; events and pixels out.

**Data structures.** `Host` (shared state), `Renderer`, `TextEngine`, `Wake`.

**Algorithm.** Events are byte arrays taken by a blocking `nextEvent`; frames replace each other, so a
slow window drops frames instead of queueing them. Display list, little-endian:

| Op | Operands |
|---|---|
| 1, 2 | save, restore |
| 3 | concat a b c d e f |
| 4 | clipRect l t r b |
| 5, 6, 7 | rect / round rect (rx ry) / oval, then paint |
| 9, 15 | path then paint, non-zero / even-odd fill |
| 13, 17 | clipPath, non-zero / even-odd |
| 10 | text x y size flags argb length utf8 |
| 11 | image id src dst alpha tint mode |
| 12 | clear argb |
| 14 | scale opacity until restore |
| 16 | save a layer: alpha mode |

Paint: argb, style, Porter-Duff mode, stroke width, shader (0, or 1 with x0 y0 x1 y1 n (argb, position)*). Masks are
built only if a draw crosses the clip. Roboto is embedded; system fonts are the fallback.

**Public API.** `install`, `quit`, `window::{run, run_headless}`, `bridge::register`.
**Error model.** A malformed list stops the frame and logs a warning.
**Testing.** Clip, garbage input, text advances; headless scripts (`DROINE_HEADLESS`).
**Known gaps.** Bold is synthetic, italic ignored; text ignores rotation; no vsync, multi-touch,
insets or IME composition; Linux builds exist for CI only.
**References.** winit, tiny-skia, cosmic-text and softbuffer documentation.

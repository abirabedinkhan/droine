# L3: `framework/`

**Purpose.** The Java API apps call, written from scratch.
**Replaces in AOSP.** `frameworks/base/core/java`.
**Inputs/Outputs.** Calls from translated code; native calls to L5.

**Data structures.** `ActivityStack` (the task), `Screen` (window layers), `Resources.Theme`
(attribute map plus framework defaults), display-list `Canvas`.

**Algorithm.** The main looper is an ordinary Java monitor queue. `Screen` coalesces invalidations to
one frame per 16 ms and lays out only after `requestLayout`. Touch follows Android's rules: hit test
from the top, capture until up, `onInterceptTouchEvent` cancels the child. Styled attributes resolve
in the order set, style, default style, theme. `LinearLayout`, `RelativeLayout` and `FrameLayout`
follow documented measure behaviour; baselines are not aligned.

**Public API.** See COMPATIBILITY.md. `dev.droine.*` and "Host hook" methods are internal.

**Error model.** `dev.droine.rt.UnsupportedError` with the API name. Unknown system services are
logged and return null, as on a device without the feature.

**Testing.** The demo fixture through the end-to-end script, with a golden screenshot.

**Known gaps.** See COMPATIBILITY.md. Window resizes never recreate activities.

**References.** developer.android.com API reference; resource ids in `R.java` come from AOSP.

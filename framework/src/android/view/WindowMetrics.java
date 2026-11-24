package android.view;

import android.graphics.Rect;

public final class WindowMetrics {
    private final Rect bounds;
    private WindowInsets insets;
    WindowMetrics(Rect r) { bounds = r; }
    public WindowMetrics(Rect r, WindowInsets i) { bounds = r; insets = i; }
    public Rect getBounds() { return new Rect(bounds); }
    /** There are no system bars. */
    public WindowInsets getWindowInsets() { return insets != null ? insets : new WindowInsets.Builder().build(); }
    public float getDensity() { return android.content.res.Resources.getSystem().getDisplayMetrics().density; }
}

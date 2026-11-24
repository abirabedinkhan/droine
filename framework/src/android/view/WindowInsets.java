package android.view;

import android.graphics.Insets;
import android.graphics.Rect;

/** Always empty: there are no system bars, cutouts or on-screen keyboard. */
public final class WindowInsets {
    public static final WindowInsets CONSUMED = new WindowInsets();
    WindowInsets() {}
    public WindowInsets(WindowInsets o) {}
    public Insets getInsets(int types) { return Insets.NONE; }
    public Insets getInsetsIgnoringVisibility(int types) { return Insets.NONE; }
    public boolean isVisible(int types) { return false; }
    public Insets getSystemWindowInsets() { return Insets.NONE; }
    public Insets getStableInsets() { return Insets.NONE; }
    public Insets getSystemGestureInsets() { return Insets.NONE; }
    public Insets getMandatorySystemGestureInsets() { return Insets.NONE; }
    public Insets getTappableElementInsets() { return Insets.NONE; }
    public boolean hasInsets() { return false; }
    public boolean isConsumed() { return true; }
    public DisplayCutout getDisplayCutout() { return null; }
    public WindowInsets consumeSystemWindowInsets() { return this; }
    public WindowInsets consumeStableInsets() { return this; }
    public WindowInsets consumeDisplayCutout() { return this; }
    public WindowInsets replaceSystemWindowInsets(int l, int t, int r, int b) { return this; }
    public WindowInsets replaceSystemWindowInsets(Rect r) { return this; }
    public WindowInsets inset(int l, int t, int r, int b) { return this; }
    public WindowInsets inset(Insets i) { return this; }

    public static final class Type {
        private Type() {}
        public static int statusBars() { return 1; }
        public static int navigationBars() { return 2; }
        public static int captionBar() { return 4; }
        public static int ime() { return 8; }
        public static int systemGestures() { return 16; }
        public static int mandatorySystemGestures() { return 32; }
        public static int tappableElement() { return 64; }
        public static int displayCutout() { return 128; }
        public static int systemBars() { return 7; }
    }
    public static final class Builder {
        public Builder() {}
        public Builder(WindowInsets o) {}
        public Builder setInsets(int t, Insets i) { return this; }
        public Builder setSystemWindowInsets(Insets i) { return this; }
        public WindowInsets build() { return CONSUMED; }
    }
}

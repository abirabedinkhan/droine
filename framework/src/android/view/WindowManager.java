package android.view;

import android.os.IBinder;

public interface WindowManager extends ViewManager {
    public static class BadTokenException extends RuntimeException { public BadTokenException() {} public BadTokenException(String m) { super(m); } }
    public static class InvalidDisplayException extends RuntimeException { public InvalidDisplayException() {} public InvalidDisplayException(String m) { super(m); } }
    public static class LayoutParams extends ViewGroup.LayoutParams {
        public static final int FLAG_FULLSCREEN = 1024, FLAG_KEEP_SCREEN_ON = 128, SOFT_INPUT_ADJUST_RESIZE = 16, SOFT_INPUT_STATE_HIDDEN = 2, FLAG_DIM_BEHIND = 2, FLAG_NOT_FOCUSABLE = 8, FLAG_NOT_TOUCHABLE = 16, FLAG_LAYOUT_NO_LIMITS = 512, FLAG_SECURE = 8192, FLAG_NOT_TOUCH_MODAL = 32, FLAG_WATCH_OUTSIDE_TOUCH = 1 << 18;
        public int flags, gravity, softInputMode, x, y, type = 2, format = -1, windowAnimations, layoutInDisplayCutoutMode, rotationAnimation, systemUiVisibility, screenOrientation = -1, preferredDisplayModeId;
        public float dimAmount = .5f, alpha = 1, screenBrightness = -1, buttonBrightness = -1, horizontalMargin, verticalMargin, horizontalWeight, verticalWeight, preferredRefreshRate;
        public IBinder token;
        public String packageName;
        private CharSequence title = "";
        public LayoutParams() { super(-2, -2); }
        public LayoutParams(int type) { this(); this.type = type; }
        public LayoutParams(int type, int flags) { this(type); this.flags = flags; }
        public LayoutParams(int type, int flags, int format) { this(type, flags); this.format = format; }
        public LayoutParams(int w, int h, int type, int flags, int format) { super(w, h); this.type = type; this.flags = flags; this.format = format; }
        public LayoutParams(int w, int h, int x, int y, int type, int flags, int format) { this(w, h, type, flags, format); this.x = x; this.y = y; }
        public final void setTitle(CharSequence t) { title = t; }
        public final CharSequence getTitle() { return title; }
        public final int copyFrom(LayoutParams o) { width = o.width; height = o.height; flags = o.flags; gravity = o.gravity; softInputMode = o.softInputMode; x = o.x; y = o.y; type = o.type; dimAmount = o.dimAmount; alpha = o.alpha; windowAnimations = o.windowAnimations; format = o.format; horizontalMargin = o.horizontalMargin; verticalMargin = o.verticalMargin; return -1; }
    }
    Display getDefaultDisplay();
    void removeViewImmediate(View v);
    default WindowMetrics getCurrentWindowMetrics() {
        Display d = getDefaultDisplay();
        return new WindowMetrics(new android.graphics.Rect(0, 0, d.getWidth(), d.getHeight()));
    }
    default WindowMetrics getMaximumWindowMetrics() { return getCurrentWindowMetrics(); }
}

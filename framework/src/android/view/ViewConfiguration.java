package android.view;

import android.content.Context;

/** Standard interaction constants. */
public class ViewConfiguration {
    private final float d;
    public ViewConfiguration() { d = 1; }
    private ViewConfiguration(float d) { this.d = d; }
    public static ViewConfiguration get(Context c) { return new ViewConfiguration(c.getResources().getDisplayMetrics().density); }
    private int px(float dp) { return Math.round(dp * d); }
    public int getScaledTouchSlop() { return px(8); }
    public int getScaledPagingTouchSlop() { return px(16); }
    public int getScaledDoubleTapSlop() { return px(100); }
    public int getScaledHoverSlop() { return px(4); }
    public int getScaledWindowTouchSlop() { return px(16); }
    public int getScaledEdgeSlop() { return px(12); }
    public int getScaledMinimumFlingVelocity() { return px(50); }
    public int getScaledMaximumFlingVelocity() { return px(8000); }
    public int getScaledOverscrollDistance() { return 0; }
    public int getScaledOverflingDistance() { return px(6); }
    public int getScaledScrollBarSize() { return px(4); }
    public int getScaledFadingEdgeLength() { return px(12); }
    public int getScaledMinimumScalingSpan() { return px(170); }
    public int getScaledMaximumDrawingCacheSize() { return 4 << 20; }
    public float getScaledVerticalScrollFactor() { return 64 * d; }
    public float getScaledHorizontalScrollFactor() { return 64 * d; }
    public boolean hasPermanentMenuKey() { return false; }
    public boolean shouldShowMenuShortcutsWhenKeyboardPresent() { return false; }
    public static int getTouchSlop() { return 8; }
    public static int getWindowTouchSlop() { return 16; }
    public static int getEdgeSlop() { return 12; }
    public static int getMinimumFlingVelocity() { return 50; }
    public static int getMaximumFlingVelocity() { return 8000; }
    public static int getPressedStateDuration() { return 64; }
    public static int getLongPressTimeout() { return 500; }
    public static int getTapTimeout() { return 100; }
    public static int getJumpTapTimeout() { return 500; }
    public static int getDoubleTapTimeout() { return 300; }
    public static int getKeyRepeatTimeout() { return 500; }
    public static int getKeyRepeatDelay() { return 50; }
    public static int getScrollBarFadeDuration() { return 250; }
    public static int getScrollDefaultDelay() { return 300; }
    public static int getScrollBarSize() { return 4; }
    public static int getFadingEdgeLength() { return 12; }
    public static float getScrollFriction() { return 0.015f; }
}

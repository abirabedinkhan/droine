package android.view;

/** How an app controls the system bars, which a PC window does not have. */
public interface WindowInsetsController {
    int APPEARANCE_OPAQUE_STATUS_BARS = 1, APPEARANCE_OPAQUE_NAVIGATION_BARS = 2, APPEARANCE_LOW_PROFILE_BARS = 4, APPEARANCE_LIGHT_STATUS_BARS = 8, APPEARANCE_LIGHT_NAVIGATION_BARS = 16;
    int BEHAVIOR_SHOW_BARS_BY_TOUCH = 0, BEHAVIOR_DEFAULT = 1, BEHAVIOR_SHOW_BARS_BY_SWIPE = 1, BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 2;
    interface OnControllableInsetsChangedListener { void onControllableInsetsChanged(WindowInsetsController c, int types); }
    void show(int types);
    void hide(int types);
    void controlWindowInsetsAnimation(int types, long ms, android.view.animation.Interpolator i, android.os.CancellationSignal s, WindowInsetsAnimationControlListener l);
    void setSystemBarsAppearance(int a, int mask);
    int getSystemBarsAppearance();
    void setSystemBarsBehavior(int b);
    int getSystemBarsBehavior();
    void addOnControllableInsetsChangedListener(OnControllableInsetsChangedListener l);
    void removeOnControllableInsetsChangedListener(OnControllableInsetsChangedListener l);
    /** Host hook: only remembers the settings. */
    final class None implements WindowInsetsController {
        private int appearance, behavior = BEHAVIOR_DEFAULT;
        public void show(int types) {}
        public void hide(int types) {}
        public void controlWindowInsetsAnimation(int types, long ms, android.view.animation.Interpolator i, android.os.CancellationSignal s, WindowInsetsAnimationControlListener l) {}
        public void setSystemBarsAppearance(int a, int mask) { appearance = appearance & ~mask | a & mask; }
        public int getSystemBarsAppearance() { return appearance; }
        public void setSystemBarsBehavior(int b) { behavior = b; }
        public int getSystemBarsBehavior() { return behavior; }
        public void addOnControllableInsetsChangedListener(OnControllableInsetsChangedListener l) {}
        public void removeOnControllableInsetsChangedListener(OnControllableInsetsChangedListener l) {}
        public void setCaptionInsetsHeight(int h) {}
        public void setAnimationsDisabled(boolean b) {}
        public int getRequestedVisibleTypes() { return -1; }
    }
}

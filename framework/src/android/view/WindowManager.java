package android.view;

public class WindowManager {
    public static class LayoutParams extends ViewGroup.LayoutParams {
        public static final int FLAG_FULLSCREEN = 1024, FLAG_KEEP_SCREEN_ON = 128, SOFT_INPUT_ADJUST_RESIZE = 16, SOFT_INPUT_STATE_HIDDEN = 2;
        public int flags, gravity, softInputMode;
        public float dimAmount = .5f, alpha = 1, screenBrightness = -1;
        public LayoutParams() { super(-2, -2); }
    }
    public Display getDefaultDisplay() { return new Display(); }
}

package android.window;

/** The starting window of an activity. Droine shows none, so choices are only kept. */
public interface SplashScreen {
    interface OnExitAnimationListener { void onSplashScreenExit(SplashScreenView v); }
    void setOnExitAnimationListener(OnExitAnimationListener l);
    void clearOnExitAnimationListener();
    void setSplashScreenTheme(int themeId);

    /** @hide */
    final class Impl implements SplashScreen {
        private int theme;
        @Override public void setOnExitAnimationListener(OnExitAnimationListener l) {}
        @Override public void clearOnExitAnimationListener() {}
        @Override public void setSplashScreenTheme(int t) { theme = t; }
        public int theme() { return theme; }
    }
}

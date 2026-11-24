package android.view;

/** The only window manager. */
public final class WindowManagerImpl implements WindowManager {
    public Display getDefaultDisplay() { return new Display(); }
    /** Extra windows are shown centred above the activity. */
    public void addView(View v, ViewGroup.LayoutParams p) { v.setLayoutParams(p); dev.droine.host.Screen.get().addOverlay(v); }
    public void updateViewLayout(View v, ViewGroup.LayoutParams p) { v.setLayoutParams(p); }
    public void removeView(View v) { dev.droine.host.Screen.get().remove(v); }
    public void removeViewImmediate(View v) { removeView(v); }
}

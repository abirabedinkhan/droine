package android.view.inputmethod;

import android.os.IBinder;
import android.view.View;

/** The hardware keyboard is always available, so showing and hiding are no-ops. */
public final class InputMethodManager {
    public static final int SHOW_IMPLICIT = 1, HIDE_NOT_ALWAYS = 2, HIDE_IMPLICIT_ONLY = 1, SHOW_FORCED = 2;
    public boolean showSoftInput(View v, int f) { return true; }
    public boolean hideSoftInputFromWindow(IBinder b, int f) { return true; }
    public void toggleSoftInput(int a, int b) {}
    public boolean isActive() { return true; }
}

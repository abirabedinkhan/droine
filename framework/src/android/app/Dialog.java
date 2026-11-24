package android.app;

import android.content.Context;
import android.content.DialogInterface;
import android.view.*;
import dev.droine.host.Screen;

public class Dialog implements DialogInterface {
    private final Context ctx;
    private final Window window;
    private boolean showing, cancelable = true, created;
    private OnCancelListener onCancel;
    private OnDismissListener onDismiss;
    private OnShowListener onShow;
    public Dialog(Context c) { this(c, 0); }
    public Dialog(Context c, int theme) {
        ctx = new ContextThemeWrapper(c, theme);
        window = new Window(ctx);
    }
    protected void onCreate(android.os.Bundle b) {}
    protected void onStart() {}
    protected void onStop() {}
    public final Context getContext() { return ctx; }
    public Window getWindow() { return window; }
    public LayoutInflater getLayoutInflater() { return LayoutInflater.from(ctx); }
    public void setContentView(int id) { window.setContentView(id); }
    public void setContentView(View v) { window.setContentView(v); }
    public void setContentView(View v, ViewGroup.LayoutParams p) { window.setContentView(v, p); }
    public <T extends View> T findViewById(int id) { return window.getDecorView().findViewById(id); }
    public void setTitle(CharSequence t) {}
    public void setTitle(int id) {}
    public final boolean requestWindowFeature(int f) { return true; }
    public void setCancelable(boolean c) { cancelable = c; }
    public void setCanceledOnTouchOutside(boolean c) {}
    public void setOnCancelListener(OnCancelListener l) { onCancel = l; }
    public void setOnDismissListener(OnDismissListener l) { onDismiss = l; }
    public void setOnShowListener(OnShowListener l) { onShow = l; }
    public boolean isShowing() { return showing; }
    public void onBackPressed() { if (cancelable) cancel(); }
    public void show() {
        if (showing) return;
        if (!created) { created = true; onCreate(null); }
        showing = true;
        onStart();
        Screen.get().addDialog(this, window.getDecorView());
        if (onShow != null) onShow.onShow(this);
    }
    public void hide() { dismiss(); }
    public void cancel() { if (onCancel != null) onCancel.onCancel(this); dismiss(); }
    public void dismiss() {
        if (!showing) return;
        showing = false;
        Screen.get().remove(window.getDecorView());
        onStop();
        if (onDismiss != null) onDismiss.onDismiss(this);
    }
    public boolean dispatchKeyEvent(KeyEvent e) { return window.superDispatchKeyEvent(e); }
    public boolean dispatchTouchEvent(MotionEvent e) { return window.superDispatchTouchEvent(e) || onTouchEvent(e); }
    public boolean onTouchEvent(MotionEvent e) { return false; }
    public boolean onKeyDown(int c, KeyEvent e) { return false; }
    public boolean onKeyUp(int c, KeyEvent e) { return false; }
    public void addContentView(View v, ViewGroup.LayoutParams p) { window.addContentView(v, p); }
    private android.app.Activity owner;
    public final void setOwnerActivity(android.app.Activity a) { owner = a; }
    public final android.app.Activity getOwnerActivity() { return owner; }
    public android.os.Bundle onSaveInstanceState() { return new android.os.Bundle(); }
    public void onRestoreInstanceState(android.os.Bundle b) {}
    public void onAttachedToWindow() {}
    public void onDetachedFromWindow() {}
    public void onWindowFocusChanged(boolean f) {}
}

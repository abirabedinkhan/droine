package android.app;

import android.content.Context;
import android.content.DialogInterface;
import android.view.*;
import dev.droine.host.Screen;

public class Dialog implements DialogInterface, Window.Callback {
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
        window.initDialog(theme != 0);
        window.setCallback(this);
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
    private boolean outside = true;
    public void setCanceledOnTouchOutside(boolean c) { if (c) cancelable = true; outside = c; }
    /** Host hook: a press outside the window. */
    public void pressedOutside() { if (cancelable && outside && showing) cancel(); }
    /** Host hook: the back key. */
    public boolean key(KeyEvent e) {
        Window.Callback c = window.getCallback();
        if (onKey != null && onKey.onKey(this, e.getKeyCode(), e)) return true;
        return (c == null ? this : c).dispatchKeyEvent(e);
    }
    private OnKeyListener onKey;
    public void setOnKeyListener(OnKeyListener l) { onKey = l; }
    public void setOnCancelListener(OnCancelListener l) { onCancel = l; }
    public void setOnDismissListener(OnDismissListener l) { onDismiss = l; }
    public void setOnShowListener(OnShowListener l) { onShow = l; }
    public boolean isShowing() { return showing; }
    public void onBackPressed() { if (cancelable) cancel(); }
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean hidden, cancelled;
    public void create() { if (!created) { created = true; onCreate(null); } }
    public void show() {
        if (showing) { if (hidden) { hidden = false; Screen.get().addDialog(this, window.getDecorView()); } return; }
        cancelled = false;
        create();
        onStart();
        showing = true;
        android.util.Log.i("droine", "dialog shown " + getClass().getName());
        Screen.get().addDialog(this, window.getDecorView());
        onAttachedToWindow();
        if (onShow != null) onShow.onShow(this);
    }
    public void hide() { if (showing && !hidden) { hidden = true; Screen.get().removeDialog(this, window.getDecorView()); } }
    public void cancel() { if (!cancelled) { cancelled = true; if (onCancel != null) onCancel.onCancel(this); } dismiss(); }
    public void dismiss() {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) dismissNow();
        else MAIN.post(this::dismissNow);
    }
    private void dismissNow() {
        if (!showing) return;
        showing = hidden = false;
        android.util.Log.i("droine", "dialog closed " + getClass().getName());
        Screen.get().removeDialog(this, window.getDecorView());
        onStop();
        onDetachedFromWindow();
        if (onDismiss != null) onDismiss.onDismiss(this);
    }
    public boolean dispatchKeyEvent(KeyEvent e) { return window.superDispatchKeyEvent(e) || (e.getAction() == KeyEvent.ACTION_DOWN ? onKeyDown(e.getKeyCode(), e) : onKeyUp(e.getKeyCode(), e)); }
    public boolean dispatchTouchEvent(MotionEvent e) { return window.superDispatchTouchEvent(e) || onTouchEvent(e); }
    public boolean onTouchEvent(MotionEvent e) { return false; }
    public boolean onKeyDown(int c, KeyEvent e) { return false; }
    private final android.window.OnBackInvokedDispatcher.Impl back = new android.window.OnBackInvokedDispatcher.Impl();
    public android.window.OnBackInvokedDispatcher getOnBackInvokedDispatcher() { return back; }
    public boolean onKeyUp(int c, KeyEvent e) { if (c != KeyEvent.KEYCODE_BACK) return false; if (!back.dispatch()) onBackPressed(); return true; }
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

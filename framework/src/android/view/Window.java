package android.view;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.widget.FrameLayout;

public class Window {
    public static final int FEATURE_NO_TITLE = 1, FEATURE_ACTION_BAR = 8, ID_ANDROID_CONTENT = android.R.id.content;
    public interface Callback { boolean dispatchTouchEvent(MotionEvent e); boolean dispatchKeyEvent(KeyEvent e); }
    private final Context ctx;
    private final FrameLayout content;
    private final WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
    private Callback cb;
    /** Used by ActivityStack to tell the first start from a restart. */
    public boolean wasShown;
    private static final int[] BG = {android.R.attr.windowBackground, android.R.attr.colorBackground};
    public Window(Context c) {
        ctx = c;
        content = new FrameLayout(c);
        content.setId(ID_ANDROID_CONTENT);
        TypedArray a = c.obtainStyledAttributes(BG);
        Drawable d = a.getDrawable(0);
        content.setBackground(d != null ? d : a.getDrawable(1));
    }
    public Context getContext() { return ctx; }
    public View getDecorView() { return content; }
    public void setCallback(Callback c) { cb = c; }
    public Callback getCallback() { return cb; }
    public WindowManager.LayoutParams getAttributes() { return lp; }
    public void setAttributes(WindowManager.LayoutParams p) {}
    public void setLayout(int w, int h) { lp.width = w; lp.height = h; content.requestLayout(); }
    public void setGravity(int g) {}
    public void setFlags(int f, int m) {}
    public void addFlags(int f) {}
    public void clearFlags(int f) {}
    public void setSoftInputMode(int m) {}
    public void setStatusBarColor(int c) {}
    public void setNavigationBarColor(int c) {}
    public boolean requestFeature(int f) { return true; }
    public void setTitle(CharSequence t) {}
    public void setBackgroundDrawable(Drawable d) { content.setBackground(d); }
    public void setBackgroundDrawableResource(int id) { setBackgroundDrawable(ctx.getDrawable(id)); }
    public LayoutInflater getLayoutInflater() { return LayoutInflater.from(ctx); }
    public <T extends View> T findViewById(int id) { return content.findViewById(id); }
    public void setContentView(int id) { content.removeAllViews(); LayoutInflater.from(ctx).inflate(id, content); }
    public void setContentView(View v) { setContentView(v, new ViewGroup.LayoutParams(-1, -1)); }
    public void setContentView(View v, ViewGroup.LayoutParams p) { content.removeAllViews(); content.addView(v, p); }
    public void addContentView(View v, ViewGroup.LayoutParams p) { content.addView(v, p); }
    public boolean superDispatchTouchEvent(MotionEvent e) { return content.dispatchTouchEvent(e); }
    public boolean superDispatchKeyEvent(KeyEvent e) { return content.dispatchKeyEvent(e); }
}

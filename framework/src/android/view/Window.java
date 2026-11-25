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
    private View decor;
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
    public View getDecorView() { return decor == null ? content : decor; }
    /** Host hook: places a bar above the content. Must happen before the window is shown. */
    public void setBar(View bar, int height) {
        android.widget.LinearLayout l = new android.widget.LinearLayout(ctx);
        l.setOrientation(android.widget.LinearLayout.VERTICAL);
        l.setBackground(content.getBackground());
        content.setBackground(null);
        l.addView(bar, new android.widget.LinearLayout.LayoutParams(-1, height));
        l.addView(content, new android.widget.LinearLayout.LayoutParams(-1, 0, 1));
        decor = l;
    }
    public void setCallback(Callback c) { cb = c; }
    public Callback getCallback() { return cb; }
    public WindowManager.LayoutParams getAttributes() { return lp; }
    public void setAttributes(WindowManager.LayoutParams p) {
        if (p != lp) lp.copyFrom(p);
        changed();
    }
    private void changed() { dev.droine.host.Screen.get().requestLayout(); }
    /** Host hook: a dialog's window as its theme describes it. */
    public void initDialog(boolean themed) {
        TypedArray a = ctx.obtainStyledAttributes(new int[] {android.R.attr.windowIsFloating, android.R.attr.backgroundDimEnabled, android.R.attr.backgroundDimAmount, android.R.attr.windowAnimationStyle});
        floating = !themed || a.getBoolean(0, true);
        lp.width = lp.height = floating ? -2 : -1;
        lp.gravity = Gravity.CENTER;
        if (!themed || a.getBoolean(1, floating)) lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        lp.dimAmount = a.getFloat(2, .5f);
        lp.windowAnimations = a.getResourceId(3, 0);
    }
    private boolean floating;
    public void setLayout(int w, int h) { lp.width = w; lp.height = h; content.requestLayout(); }
    public void setGravity(int g) { lp.gravity = g; changed(); }
    public void setFlags(int f, int m) { lp.flags = lp.flags & ~m | f & m; changed(); }
    public void addFlags(int f) { setFlags(f, f); }
    public void clearFlags(int f) { setFlags(0, f); }
    public void setWindowAnimations(int res) { lp.windowAnimations = res; }
    public void setSoftInputMode(int m) {}
    public void setStatusBarColor(int c) {}
    public void setNavigationBarColor(int c) {}
    public boolean requestFeature(int f) { return true; }
    public void setTitle(CharSequence t) {}
    public void setBackgroundDrawable(Drawable d) { getDecorView().setBackground(d); }
    public void setBackgroundDrawableResource(int id) { setBackgroundDrawable(ctx.getDrawable(id)); }
    public LayoutInflater getLayoutInflater() { return LayoutInflater.from(ctx); }
    public <T extends View> T findViewById(int id) { return getDecorView().findViewById(id); }
    public void setContentView(int id) { content.removeAllViews(); LayoutInflater.from(ctx).inflate(id, content); }
    public void setContentView(View v) { setContentView(v, new ViewGroup.LayoutParams(-1, -1)); }
    public void setContentView(View v, ViewGroup.LayoutParams p) { content.removeAllViews(); content.addView(v, p); }
    public void addContentView(View v, ViewGroup.LayoutParams p) { content.addView(v, p); }
    public boolean superDispatchTouchEvent(MotionEvent e) { return getDecorView().dispatchTouchEvent(e); }
    public boolean superDispatchKeyEvent(KeyEvent e) { return getDecorView().dispatchKeyEvent(e); }
    private int status = 0xff000000, navigation = 0xff000000;
    private WindowManager.LayoutParams live() { return lp; }
    public View peekDecorView() { return getDecorView(); }
    public View getCurrentFocus() { return getDecorView().findFocus(); }
    public WindowManager getWindowManager() { return new WindowManagerImpl(); }
    public int getStatusBarColor() { return status; }
    public int getNavigationBarColor() { return navigation; }
    public boolean hasFeature(int f) { return false; }
    public Window getContainer() { return null; }
    public boolean isActive() { return true; }
    public boolean isFloating() { return floating; }
    public int getVolumeControlStream() { return -1; }
    public void setDimAmount(float d) { lp.dimAmount = d; }
    private final WindowInsetsController insets = new WindowInsetsController.None();
    public WindowInsetsController getInsetsController() { return insets; }
}

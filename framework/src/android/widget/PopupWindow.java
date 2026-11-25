package android.widget;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import dev.droine.host.Screen;

/** A window placed at a point or next to a view. */
public class PopupWindow {
    public interface OnDismissListener { void onDismiss(); }
    public static final int INPUT_METHOD_FROM_FOCUSABLE = 0, INPUT_METHOD_NEEDED = 1, INPUT_METHOD_NOT_NEEDED = 2;
    private Context ctx;
    private View content, anchor;
    private FrameLayout frame;
    private Drawable bg;
    private int w, h, x, y, gravity, dx, dy, style = -1, soft, inputMode;
    private boolean focusable, outside, touchable = true, showing, clipping = true, above;
    private float elevation;
    private OnDismissListener onDismiss;
    private View.OnTouchListener intercept;
    public PopupWindow() { this((View) null, 0, 0); }
    public PopupWindow(Context c) { this(c, null); }
    public PopupWindow(Context c, AttributeSet a) { this(c, a, 0); }
    public PopupWindow(Context c, AttributeSet a, int d) { this(c, a, d, 0); }
    public PopupWindow(Context c, AttributeSet a, int d, int r) { ctx = c; }
    public PopupWindow(View v) { this(v, 0, 0); }
    public PopupWindow(int w, int h) { this(null, w, h); }
    public PopupWindow(View v, int w, int h) { this(v, w, h, false); }
    public PopupWindow(View v, int w, int h, boolean f) { if (v != null) { ctx = v.getContext(); setContentView(v); } this.w = w; this.h = h; focusable = f; }
    public View getContentView() { return content; }
    public void setContentView(View v) { if (showing) return; content = v; if (ctx == null && v != null) ctx = v.getContext(); }
    public Drawable getBackground() { return bg; }
    public void setBackgroundDrawable(Drawable d) { bg = d; if (frame != null) frame.setBackground(d); }
    public int getWidth() { return w; }
    public void setWidth(int n) { w = n; }
    public int getHeight() { return h; }
    public void setHeight(int n) { h = n; }
    public boolean isFocusable() { return focusable; }
    public void setFocusable(boolean b) { focusable = b; }
    public boolean isTouchable() { return touchable; }
    public void setTouchable(boolean b) { touchable = b; }
    public boolean isOutsideTouchable() { return outside; }
    public void setOutsideTouchable(boolean b) { outside = b; }
    public boolean isShowing() { return showing; }
    public boolean isAboveAnchor() { return above; }
    public boolean isClippingEnabled() { return clipping; }
    public void setClippingEnabled(boolean b) { clipping = b; }
    public int getAnimationStyle() { return style; }
    public void setAnimationStyle(int s) { style = s; }
    public float getElevation() { return elevation; }
    public void setElevation(float f) { elevation = f; }
    public int getSoftInputMode() { return soft; }
    public void setSoftInputMode(int m) { soft = m; }
    public int getInputMethodMode() { return inputMode; }
    public void setInputMethodMode(int m) { inputMode = m; }
    public void setOnDismissListener(OnDismissListener l) { onDismiss = l; }
    protected final OnDismissListener getOnDismissListener() { return onDismiss; }
    public void setTouchInterceptor(View.OnTouchListener l) { intercept = l; }
    public void setWindowLayoutMode(int a, int b) { w = a; h = b; }
    public void setOverlapAnchor(boolean b) {}
    public void setAttachedInDecor(boolean b) {}
    public void setIsLaidOutInScreen(boolean b) {}
    public void showAtLocation(View parent, int g, int px, int py) { anchor = null; gravity = g; dx = px; dy = py; open(); }
    public void showAsDropDown(View a) { showAsDropDown(a, 0, 0); }
    public void showAsDropDown(View a, int px, int py) { showAsDropDown(a, px, py, Gravity.TOP | Gravity.START); }
    public void showAsDropDown(View a, int px, int py, int g) { anchor = a; gravity = g; dx = px; dy = py; if (ctx == null) ctx = a.getContext(); open(); }
    private void open() {
        if (showing || content == null) return;
        showing = true;
        if (content.getParent() instanceof ViewGroup g) g.removeView(content);
        ViewGroup.LayoutParams p = content.getLayoutParams();
        frame = new FrameLayout(ctx);
        frame.setBackground(bg);
        frame.addView(content, new FrameLayout.LayoutParams(p == null ? -1 : p.width, p == null || h == -2 ? -2 : p.height));
        Screen.get().addPopup(this, frame, style > 0 ? style : 0, ctx);
    }
    public void dismiss() {
        if (!showing) return;
        showing = false;
        Screen.get().remove(frame);
        frame.removeAllViews();
        frame = null;
        if (onDismiss != null) onDismiss.onDismiss();
    }
    public void update() { if (showing) frame.requestLayout(); }
    public void update(int nw, int nh) { w = nw; h = nh; update(); }
    public void update(int px, int py, int nw, int nh) { update(px, py, nw, nh, false); }
    public void update(int px, int py, int nw, int nh, boolean force) { anchor = null; gravity = Gravity.TOP | Gravity.LEFT; dx = px; dy = py; if (nw != -1) w = nw; if (nh != -1) h = nh; update(); }
    public void update(View a, int nw, int nh) { update(a, dx, dy, nw, nh); }
    public void update(View a, int px, int py, int nw, int nh) { anchor = a; dx = px; dy = py; if (nw != -1) w = nw; if (nh != -1) h = nh; update(); }
    public int getMaxAvailableHeight(View a) { return getMaxAvailableHeight(a, 0); }
    public int getMaxAvailableHeight(View a, int py) {
        int[] at = new int[2];
        a.getLocationInWindow(at);
        int screen = a.getResources().getDisplayMetrics().heightPixels;
        return Math.max(at[1] - py, screen - at[1] - a.getHeight() - py);
    }
    /** Host hook: measures and positions the window. */
    public void place(int sw, int sh) {
        if (frame == null) return;
        frame.measure(spec(w, sw), spec(h, sh));
        int mw = frame.getMeasuredWidth(), mh = frame.getMeasuredHeight();
        if (anchor == null) {
            Rect o = new Rect();
            Gravity.apply(gravity == 0 ? Gravity.TOP | Gravity.LEFT : gravity, mw, mh, new Rect(0, 0, sw, sh), dx, dy, o);
            x = o.left;
            y = o.top;
        } else {
            int[] at = new int[2];
            anchor.getLocationInWindow(at);
            x = at[0] + dx;
            if ((gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT) x += anchor.getWidth() - mw;
            y = at[1] + anchor.getHeight() + dy;
            above = y + mh > sh && at[1] - mh + dy >= 0;
            if (above) y = at[1] - mh + dy;
        }
        if (clipping) {
            x = Math.max(0, Math.min(x, sw - mw));
            y = Math.max(0, Math.min(y, sh - mh));
        }
        frame.layout(0, 0, mw, mh);
    }
    private static int spec(int n, int size) {
        return n == -1 ? View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY) : n > 0 ? View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY) : View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.AT_MOST);
    }
    public int left() { return x; }
    public int top() { return y; }
    /** Host hook. */
    public void pressedOutside() {
        if (intercept != null) {
            MotionEvent e = MotionEvent.obtain(0, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_OUTSIDE, 0, 0, 0);
            if (intercept.onTouch(frame, e)) return;
        }
        if (outside || focusable && bg != null) dismiss();
    }
    /** Host hook. */
    public void touch(MotionEvent e) { if (frame != null && (intercept == null || !intercept.onTouch(frame, e))) frame.dispatchTouchEvent(e); }
}

package android.view;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.AttributeSet;
import dev.droine.host.Screen;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

public class View implements Drawable.Callback, KeyEvent.Callback {
    public static final int AUTOFILL_TYPE_NONE = 0, AUTOFILL_TYPE_TEXT = 1, AUTOFILL_TYPE_TOGGLE = 2, AUTOFILL_TYPE_LIST = 3, AUTOFILL_TYPE_DATE = 4;
    public static final int VISIBLE = 0, INVISIBLE = 4, GONE = 8, NO_ID = -1, LAYOUT_DIRECTION_LTR = 0, LAYOUT_DIRECTION_RTL = 1, OVER_SCROLL_NEVER = 2, LAYER_TYPE_NONE = 0, LAYER_TYPE_SOFTWARE = 1, LAYER_TYPE_HARDWARE = 2,
        TEXT_ALIGNMENT_CENTER = 4, TEXT_ALIGNMENT_INHERIT = 0, TEXT_ALIGNMENT_GRAVITY = 1, TEXT_ALIGNMENT_TEXT_START = 2, TEXT_ALIGNMENT_TEXT_END = 3, TEXT_ALIGNMENT_VIEW_START = 5, TEXT_ALIGNMENT_VIEW_END = 6, FOCUS_UP = 33, FOCUS_DOWN = 130, FOCUS_LEFT = 17, FOCUS_RIGHT = 66, IMPORTANT_FOR_ACCESSIBILITY_NO = 2, SYSTEM_UI_FLAG_FULLSCREEN = 4, SYSTEM_UI_FLAG_VISIBLE = 0;
    public interface OnClickListener { void onClick(View v); }
    public interface OnLongClickListener { boolean onLongClick(View v); }
    public interface OnTouchListener { boolean onTouch(View v, MotionEvent e); }
    public interface OnKeyListener { boolean onKey(View v, int c, KeyEvent e); }
    public interface OnFocusChangeListener { void onFocusChange(View v, boolean f); }
    public interface OnLayoutChangeListener { void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob); }
    public interface OnAttachStateChangeListener { void onViewAttachedToWindow(View v); void onViewDetachedFromWindow(View v); }
    public static class MeasureSpec {
        public static final int UNSPECIFIED = 0, EXACTLY = 1 << 30, AT_MOST = 2 << 30;
        public static int makeMeasureSpec(int size, int mode) { return size & 0x3fffffff | mode; }
        public static int getMode(int s) { return s & 0xc0000000; }
        public static int getSize(int s) { return s & 0x3fffffff; }
    }
    private static final int[] ATTRS = {android.R.attr.id, android.R.attr.background, android.R.attr.padding, android.R.attr.paddingLeft, android.R.attr.paddingTop, android.R.attr.paddingRight, android.R.attr.paddingBottom,
        android.R.attr.visibility, android.R.attr.onClick, android.R.attr.enabled, android.R.attr.clickable, android.R.attr.focusable, android.R.attr.minWidth, android.R.attr.minHeight, android.R.attr.alpha, android.R.attr.tag,
        android.R.attr.contentDescription, android.R.attr.paddingStart, android.R.attr.paddingEnd, android.R.attr.backgroundTint, android.R.attr.longClickable, android.R.attr.rotation, android.R.attr.scaleX, android.R.attr.scaleY,
        android.R.attr.translationX, android.R.attr.translationY, android.R.attr.paddingHorizontal, android.R.attr.paddingVertical, android.R.attr.textAlignment};
    private static final AtomicInteger IDS = new AtomicInteger(1);
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    protected final Context mContext;
    ViewGroup parent;
    private int id = NO_ID, visibility, left, top, right, bottom, mw, mh, minW, minH, oldW = -1, oldH = -1, sx, sy;
    int pl, pt, pr, pb;
    private Drawable bg;
    private boolean enabled = true, clickable, longClickable, focusable, focusTouch, pressed, selected, activated, forced = true, layoutDue, laidOut, longFired, attached, willNotDraw;
    private float alpha = 1, tx, ty, scx = 1, scy = 1, rot, pivotX = Float.NaN, pivotY = Float.NaN, elevation;
    private Object tag;
    private java.util.Map<Integer, Object> tags;
    private CharSequence desc;
    private OnClickListener click;
    private OnLongClickListener longClick;
    private OnTouchListener touch;
    private OnKeyListener key;
    private OnFocusChangeListener focus;
    private java.util.List<OnLayoutChangeListener> layoutListeners;
    private java.util.List<OnAttachStateChangeListener> attachListeners;
    private ViewTreeObserver observer;
    ViewGroup.LayoutParams lp;
    private int lastW = Integer.MIN_VALUE, lastH = Integer.MIN_VALUE;
    private final Runnable longPress = () -> { if (pressed && performLongClick()) longFired = true; };
    private float downX, downY;

    public View(Context c) { mContext = c; }
    public View(Context c, AttributeSet a) { this(c, a, 0); }
    public View(Context c, AttributeSet a, int def) { this(c, a, def, 0); }
    public View(Context c, AttributeSet set, int def, int res) {
        mContext = c;
        TypedArray a = c.obtainStyledAttributes(set, ATTRS, def, res);
        id = a.getResourceId(0, NO_ID);
        int p = a.getDimensionPixelSize(2, -1), ph = a.getDimensionPixelSize(26, p), pv = a.getDimensionPixelSize(27, p);
        if (a.hasValue(1)) setBackground(a.getDrawable(1));
        if (a.hasValue(19) && bg != null) bg.setTintList(a.getColorStateList(19));
        int l = a.getDimensionPixelSize(17, a.getDimensionPixelSize(3, ph)), r = a.getDimensionPixelSize(18, a.getDimensionPixelSize(5, ph));
        int t = a.getDimensionPixelSize(4, pv), b = a.getDimensionPixelSize(6, pv);
        // Not setPadding: as on Android, subclasses' overrides are not called before they are built.
        internalSetPadding(l < 0 ? pl : l, t < 0 ? pt : t, r < 0 ? pr : r, b < 0 ? pb : b);
        visibility = new int[] {VISIBLE, INVISIBLE, GONE}[a.getInt(7, 0) & 3];
        enabled = a.getBoolean(9, true);
        clickable = a.getBoolean(10, false);
        longClickable = a.getBoolean(20, false);
        focusable = a.getBoolean(11, false);
        minW = a.getDimensionPixelSize(12, 0);
        minH = a.getDimensionPixelSize(13, 0);
        alpha = a.getFloat(14, 1);
        tag = a.getString(15);
        desc = a.getText(16);
        rot = a.getFloat(21, 0);
        scx = a.getFloat(22, 1);
        scy = a.getFloat(23, 1);
        tx = a.getDimension(24, 0);
        ty = a.getDimension(25, 0);
        textAlign = a.getInt(28, 0);
        String m = a.getString(8);
        if (m != null) setOnClickListener(v -> call(m));
    }
    private void call(String m) {
        Context c = mContext;
        while (c != null) {
            try {
                Method f = c.getClass().getMethod(m, View.class);
                f.invoke(c, this);
                return;
            } catch (NoSuchMethodException e) {
                c = c instanceof ContextWrapper w ? w.getBaseContext() : null;
            } catch (InvocationTargetException e) {
                throw new IllegalStateException("Could not execute method for android:onClick", e.getCause());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("Could not find method " + m + "(View) in a parent or ancestor Context for android:onClick");
    }
    public static int generateViewId() { return IDS.getAndIncrement(); }
    public static View inflate(Context c, int res, ViewGroup root) { return LayoutInflater.from(c).inflate(res, root); }
    public final Context getContext() { return mContext; }
    public Resources getResources() { return mContext.getResources(); }
    protected final float dp(float v) { return v * getResources().getDisplayMetrics().density; }
    public int getId() { return id; }
    public void setId(int i) { id = i; }
    public Object getTag() { return tag; }
    public void setTag(Object o) { tag = o; }
    public Object getTag(int k) { return tags == null ? null : tags.get(k); }
    public void setTag(int k, Object o) { if (tags == null) tags = new java.util.HashMap<>(); tags.put(k, o); }
    @SuppressWarnings("unchecked") public final <T extends View> T findViewById(int i) { return i == NO_ID ? null : (T) find(i); }
    public final <T extends View> T requireViewById(int i) { T v = findViewById(i); if (v == null) throw new IllegalArgumentException("ID does not reference a View inside this View"); return v; }
    @SuppressWarnings("unchecked") protected <T extends View> T findViewTraversal(int i) { return (T) find(i); }
    protected View find(int i) { return id == i ? this : null; }
    @SuppressWarnings("unchecked") public final <T extends View> T findViewWithTag(Object t) { return (T) findTag(t); }
    protected View findTag(Object t) { return t != null && t.equals(tag) ? this : null; }
    public CharSequence getContentDescription() { return desc; }
    public void setContentDescription(CharSequence c) { desc = c; }
    public final ViewParent getParent() { return parent; }
    public View getRootView() { View v = this; while (v.parent != null) v = v.parent; return v; }
    public ViewGroup.LayoutParams getLayoutParams() { return lp; }
    public void setLayoutParams(ViewGroup.LayoutParams p) {
        if (p == null) throw new NullPointerException("Layout parameters cannot be null");
        lp = p;
        p.resolveLayoutDirection(getLayoutDirection());
        requestLayout();
    }
    public ViewTreeObserver getViewTreeObserver() {
        View r = attached ? getRootView() : this;
        if (r.observer == null) r.observer = new ViewTreeObserver();
        return r.observer;
    }
    private static final IBinder TOKEN = new android.os.Binder();
    /** Pages and popups load only in views that have one. */
    public IBinder getWindowToken() { return attached ? TOKEN : null; }
    public Handler getHandler() { return HANDLER; }
    public boolean post(Runnable r) { return HANDLER.post(r); }
    public boolean postDelayed(Runnable r, long ms) { return HANDLER.postDelayed(r, ms); }
    public boolean removeCallbacks(Runnable r) { HANDLER.removeCallbacks(r); return true; }
    public void postOnAnimation(Runnable r) { Choreographer.getInstance().postFrameCallback(n -> r.run()); }

    // Drawing state.
    public void invalidate() { Screen.get().invalidate(); }
    // As on Android these do not go through invalidate(): views override it to invalidate their
    // drawables, whose invalidateSelf would come back here.
    public void invalidate(Rect r) { Screen.get().invalidate(); }
    public void invalidate(int l, int t, int r, int b) { Screen.get().invalidate(); }
    public void postInvalidate() { HANDLER.post(this::invalidate); }
    public void postInvalidateDelayed(long ms) { HANDLER.postDelayed(this::invalidate, ms); }
    public void postInvalidateOnAnimation() { postInvalidate(); }
    public void invalidateDrawable(Drawable d) { Screen.get().invalidate(); }
    public void scheduleDrawable(Drawable d, Runnable r, long when) { HANDLER.postAtTime(r, when); }
    public void unscheduleDrawable(Drawable d, Runnable r) { HANDLER.removeCallbacks(r); }
    protected boolean verifyDrawable(Drawable d) { return d == bg || d == foreground; }
    public void requestLayout() {
        forced = true;
        Screen.get().duringLayout(this);
        // A parent that already waits for layout is not told again: containers react by asking others.
        if (parent != null && !parent.isLayoutRequested()) parent.requestLayout();
        else Screen.get().requestLayout();
    }
    public void forceLayout() { forced = true; }
    /** True if neither the view nor one around it is gone. */
    public boolean hostPlaced() {
        for (View v = this; v != null; v = v.parent) if (v.visibility == GONE) return false;
        return true;
    }
    /** Marks the view and all around it, whatever they were told before. */
    public void hostForceUp() {
        for (View v = this; v != null; v = v.parent) v.forced = true;
    }
    public boolean isLayoutRequested() { return forced; }
    public boolean isInLayout() { return Screen.get().inLayout(); }
    public void setWillNotDraw(boolean b) { willNotDraw = b; }
    public void setLayerType(int t, Paint p) {}
    public boolean isInEditMode() { return false; }
    public boolean isHardwareAccelerated() { return false; }
    public Drawable getBackground() { return bg; }
    /** As on Android, setBackground goes through setBackgroundDrawable, which apps override. */
    public void setBackground(Drawable d) { setBackgroundDrawable(d); }
    public void setBackgroundDrawable(Drawable d) {
        bg = d;
        if (d != null) {
            d.setCallback(this);
            d.setState(getDrawableState());
            Rect r = new Rect();
            if (d.getPadding(r)) setPadding(r.left, r.top, r.right, r.bottom);
        }
        invalidate();
    }
    public void setBackgroundColor(int c) { if (bg instanceof ColorDrawable d) d.setColor(c); else setBackground(new ColorDrawable(c)); }
    public void setBackgroundResource(int r) { setBackground(r == 0 ? null : mContext.getDrawable(r)); }
    public void setBackgroundTintList(ColorStateList c) { if (bg != null) { bg.setTintList(c); invalidate(); } }
    public void setForeground(Drawable d) {
        if (foreground != null) foreground.setCallback(null);
        foreground = d;
        if (d != null) { d.setCallback(this); d.setState(getDrawableState()); }
        invalidate();
    }
    public float getAlpha() { return alpha; }
    public void setAlpha(float a) { alpha = a; invalidate(); }
    public float getTranslationX() { return tx; }
    public void setTranslationX(float v) { tx = v; invalidate(); }
    public float getTranslationY() { return ty; }
    public void setTranslationY(float v) { ty = v; invalidate(); }
    public float getScaleX() { return scx; }
    public void setScaleX(float v) { scx = v; invalidate(); }
    public float getScaleY() { return scy; }
    public void setScaleY(float v) { scy = v; invalidate(); }
    public float getRotation() { return rot; }
    public void setRotation(float v) { rot = v; invalidate(); }
    public void setPivotX(float v) { pivotX = v; }
    public void setPivotY(float v) { pivotY = v; }
    public float getElevation() { return elevation; }
    public void setElevation(float e) { elevation = e; }
    /** Effects are not drawn yet; see RenderEffect. */
    public void setRenderEffect(android.graphics.RenderEffect e) {}
    public void setTranslationZ(float z) {}
    public float getX() { return left + tx; }
    public float getY() { return top + ty; }
    public void setX(float x) { setTranslationX(x - left); }
    public void setY(float y) { setTranslationY(y - top); }
    public ViewPropertyAnimator animate() { return new ViewPropertyAnimator(this); }
    public int getVisibility() { return visibility; }
    public void setVisibility(int v) { if (v == visibility) return; int old = visibility; visibility = v; if (old == GONE || v == GONE) requestLayout(); else invalidate(); }
    public boolean isShown() { for (View v = this; v != null; v = v.parent) if (v.visibility != VISIBLE) return false; return true; }
    public void setPadding(int l, int t, int r, int b) { internalSetPadding(l, t, r, b); }
    private void internalSetPadding(int l, int t, int r, int b) { pl = l; pt = t; pr = r; pb = b; requestLayout(); }
    public void setPaddingRelative(int l, int t, int r, int b) { setPadding(l, t, r, b); }
    public int getPaddingLeft() { return pl; }
    public int getPaddingTop() { return pt; }
    public int getPaddingRight() { return pr; }
    public int getPaddingBottom() { return pb; }
    public int getPaddingStart() { return pl; }
    public int getPaddingEnd() { return pr; }
    public int getLayoutDirection() { return 0; }
    public void setMinimumWidth(int w) { minW = w; requestLayout(); }
    public void setMinimumHeight(int h) { minH = h; requestLayout(); }
    public int getMinimumWidth() { return minW; }
    public int getMinimumHeight() { return minH; }

    // Geometry.
    public final int getLeft() { return left; }
    public final int getTop() { return top; }
    public final int getRight() { return right; }
    public final int getBottom() { return bottom; }
    public final int getWidth() { return right - left; }
    public final int getHeight() { return bottom - top; }
    public final int getMeasuredWidth() { return mw & 0xffffff; }
    public final int getMeasuredHeight() { return mh & 0xffffff; }
    public final int getScrollX() { return sx; }
    public final int getScrollY() { return sy; }
    public void scrollTo(int x, int y) { if (x != sx || y != sy) { int ox = sx, oy = sy; sx = x; sy = y; onScrollChanged(x, y, ox, oy); invalidate(); } }
    public void scrollBy(int x, int y) { scrollTo(sx + x, sy + y); }
    protected void onScrollChanged(int x, int y, int ox, int oy) { if (attached) getViewTreeObserver().scrolled = true; }
    public void offsetTopAndBottom(int d) { top += d; bottom += d; invalidate(); }
    public void offsetLeftAndRight(int d) { left += d; right += d; invalidate(); }
    public void getLocationInWindow(int[] o) {
        float x = 0, y = 0;
        for (View v = this; v != null; v = v.parent) { x += v.left + v.tx; y += v.top + v.ty; if (v.parent != null) { x -= v.parent.getScrollX(); y -= v.parent.getScrollY(); } }
        o[0] = (int) x;
        o[1] = (int) y;
    }
    public void getLocationOnScreen(int[] o) { getLocationInWindow(o); }
    public boolean getGlobalVisibleRect(Rect r) { int[] p = new int[2]; getLocationInWindow(p); r.set(p[0], p[1], p[0] + getWidth(), p[1] + getHeight()); return isShown(); }
    public void getDrawingRect(Rect r) { r.set(sx, sy, sx + getWidth(), sy + getHeight()); }
    public void getHitRect(Rect r) { r.set(left, top, right, bottom); }

    // Layout.
    public final void measure(int w, int h) {
        boolean fits = MeasureSpec.getMode(w) == MeasureSpec.EXACTLY && MeasureSpec.getMode(h) == MeasureSpec.EXACTLY && getMeasuredWidth() == MeasureSpec.getSize(w) && getMeasuredHeight() == MeasureSpec.getSize(h);
        boolean first = lastW == Integer.MIN_VALUE;
        if (!forced && !first && (w == lastW && h == lastH || fits)) { lastW = w; lastH = h; return; }
        if (lp != null && forced) lp.resolveLayoutDirection(getLayoutDirection());
        onMeasure(w, h);
        layoutDue = true;
        lastW = w;
        lastH = h;
    }
    protected void onMeasure(int w, int h) { setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), w), getDefaultSize(getSuggestedMinimumHeight(), h)); }
    protected final void setMeasuredDimension(int w, int h) { mw = w; mh = h; }
    protected int getSuggestedMinimumWidth() { return bg == null ? minW : Math.max(minW, bg.getMinimumWidth()); }
    protected int getSuggestedMinimumHeight() { return bg == null ? minH : Math.max(minH, bg.getMinimumHeight()); }
    public static int getDefaultSize(int size, int spec) { return MeasureSpec.getMode(spec) == MeasureSpec.UNSPECIFIED ? size : MeasureSpec.getSize(spec); }
    public static int resolveSize(int size, int spec) {
        return switch (MeasureSpec.getMode(spec)) { case MeasureSpec.EXACTLY -> MeasureSpec.getSize(spec); case MeasureSpec.AT_MOST -> Math.min(size, MeasureSpec.getSize(spec)); default -> size; };
    }
    public static int resolveSizeAndState(int size, int spec, int state) {
        int n = MeasureSpec.getSize(spec), mode = MeasureSpec.getMode(spec);
        int r = mode == MeasureSpec.EXACTLY ? n : mode == MeasureSpec.AT_MOST && n < size ? n | 0x1000000 : size;
        return r | state & 0xff000000;
    }
    public void layout(int l, int t, int r, int b) {
        int ol = left, ot = top, or = right, ob = bottom;
        boolean changed = l != left || t != top || r != right || b != bottom;
        left = l; top = t; right = r; bottom = b;
        int w = r - l, h = b - t;
        if (w != oldW || h != oldH) { int pw = Math.max(0, oldW), ph = Math.max(0, oldH); oldW = w; oldH = h; onSizeChanged(w, h, pw, ph); }
        boolean due = changed || layoutDue;
        if (due) {
            onLayout(changed, l, t, r, b);
            layoutDue = false;
        }
        forced = false;
        laidOut = true;
        if (overlay != null) overlay.group.layout(0, 0, w, h);
        if (due && layoutListeners != null) for (OnLayoutChangeListener x : new java.util.ArrayList<>(layoutListeners)) x.onLayoutChange(this, l, t, r, b, ol, ot, or, ob);
    }
    protected void onLayout(boolean c, int l, int t, int r, int b) {}
    protected void onSizeChanged(int w, int h, int ow, int oh) {}
    protected void onFinishInflate() {}
    public void addOnLayoutChangeListener(OnLayoutChangeListener l) { if (layoutListeners == null) layoutListeners = new java.util.ArrayList<>(); layoutListeners.add(l); }
    public void removeOnLayoutChangeListener(OnLayoutChangeListener l) { if (layoutListeners != null) layoutListeners.remove(l); }
    public boolean isLaidOut() { return laidOut; }

    // Attachment.
    public boolean isAttachedToWindow() { return attached; }
    protected void onAttachedToWindow() {}
    protected void onDetachedFromWindow() {}
    public void addOnAttachStateChangeListener(OnAttachStateChangeListener l) { if (attachListeners == null) attachListeners = new java.util.ArrayList<>(); attachListeners.add(l); }
    public void removeOnAttachStateChangeListener(OnAttachStateChangeListener l) { if (attachListeners != null) attachListeners.remove(l); }
    /** Host hook. */
    public void dispatchAttachedToWindow() { if (attached) return; attached = true; if (observer != null) { ViewTreeObserver o = observer, w = getViewTreeObserver(); if (w != o) { w.merge(o); observer = null; } else w.hostAttach(true); } onAttachedToWindow(); if (attachListeners != null) for (var l : new java.util.ArrayList<>(attachListeners)) l.onViewAttachedToWindow(this); if (overlay != null) overlay.group.dispatchAttachedToWindow(); }
    /** Host hook. */
    public void dispatchDetachedFromWindow() {
        if (!attached || detaching) return;
        // Views still count as attached while they are told.
        detaching = true;
        HANDLER.removeCallbacks(longPress);
        if (pressed) setPressed(false);
        if (overlay != null) overlay.group.dispatchDetachedFromWindow();
        onDetachedFromWindow();
        if (attachListeners != null) for (var l : new java.util.ArrayList<>(attachListeners)) l.onViewDetachedFromWindow(this);
        detaching = attached = false;
    }
    private boolean detaching;

    // Drawing.
    public void draw(Canvas c) {
        if (bg != null) {
            bg.setBounds(sx, sy, sx + getWidth(), sy + getHeight());
            bg.draw(c);
        }
        onDraw(c);
        dispatchDraw(c);
        onDrawForeground(c);
        if (overlay != null && !overlay.isEmpty()) overlay.group.drawOver(c);
    }
    ViewOverlay overlay;
    public ViewOverlay getOverlay() {
        if (overlay != null) return overlay;
        overlay = newOverlay();
        if (attached) overlay.group.dispatchAttachedToWindow();
        overlay.group.layout(0, 0, getWidth(), getHeight());
        return overlay;
    }
    ViewOverlay newOverlay() { return new ViewOverlay(this); }
    protected void onDraw(Canvas c) {}
    protected void dispatchDraw(Canvas c) {}
    public void onDrawForeground(Canvas c) {
        if (foreground == null) return;
        foreground.setBounds(sx, sy, sx + getWidth(), sy + getHeight());
        foreground.draw(c);
    }
    /** Position, transform and clip set up by the parent. Alpha below 0.004 hides the view. */
    /** Host hook: draws a window with its animation. */
    public void drawWindow(Canvas c) {
        android.view.animation.Transformation t = stepAnimation();
        int n = c.save();
        if (t != null) c.concat(t.getMatrix());
        c.opacity(t == null ? alpha : alpha * t.getAlpha());
        draw(c);
        c.restoreToCount(n);
    }
    void drawIn(Canvas c, boolean clip) {
        if (visibility != VISIBLE) return;
        android.view.animation.Transformation anim = stepAnimation();
        float own = alpha;
        if (anim != null) alpha *= anim.getAlpha();
        if (alpha >= .004f) drawIn(c, clip, anim);
        alpha = own;
    }
    /** Views reported for unbalanced saves (Android undoes them silently). */
    private static final int[] LEAKS = {0};
    private void drawIn(Canvas c, boolean clip, android.view.animation.Transformation anim) {
        // As Android: whatever a view leaves saved is undone here, so it cannot move its siblings.
        int n = c.save();
        c.translate(left + tx, top + ty);
        if (anim != null) c.concat(anim.getMatrix());
        c.opacity(alpha);
        if (scx != 1 || scy != 1 || rot != 0) {
            float px = Float.isNaN(pivotX) ? getWidth() / 2f : pivotX, py = Float.isNaN(pivotY) ? getHeight() / 2f : pivotY;
            c.translate(px, py);
            c.rotate(rot);
            c.scale(scx, scy);
            c.translate(-px, -py);
        }
        if (!clip || !c.quickReject(0, 0, getWidth(), getHeight())) {
            if (clip) c.clipRect(0, 0, getWidth(), getHeight());
            clipToOutline(c);
            if (clipBounds != null) c.clipRect(clipBounds);
            computeScroll();
            c.translate(-sx, -sy);
            draw(c);
        }
        if (c.getSaveCount() > n + 1 && LEAKS[0]++ < 10) android.util.Log.w("droine", getClass().getName() + " left " + (c.getSaveCount() - n - 1) + " canvas saves unrestored");
        c.restoreToCount(n);
    }

    // State.
    public int[] getDrawableState() {
        int[] s = new int[8];
        int n = 0;
        if (enabled) s[n++] = android.R.attr.state_enabled;
        if (pressed) s[n++] = android.R.attr.state_pressed;
        if (selected) s[n++] = android.R.attr.state_selected;
        if (activated) s[n++] = android.R.attr.state_activated;
        if (isFocused()) s[n++] = android.R.attr.state_focused;
        for (int x : extraState()) s[n++] = x;
        return Arrays.copyOf(s, n);
    }
    /** Extra states contributed by widgets. */
    protected int[] extraState() { return new int[0]; }
    protected void drawableStateChanged() { if (bg != null && bg.isStateful()) bg.setState(getDrawableState());
        if (foreground != null && foreground.isStateful()) foreground.setState(getDrawableState());
        if (stateAnimator != null) stateAnimator.setState(getDrawableState());
        invalidate();
    }
    private android.animation.StateListAnimator stateAnimator;
    public android.animation.StateListAnimator getStateListAnimator() { return stateAnimator; }
    public void setStateListAnimator(android.animation.StateListAnimator a) {
        if (stateAnimator != null) stateAnimator.setTarget(null);
        stateAnimator = a;
        if (a != null) { a.setTarget(this); a.setState(getDrawableState()); }
    }
    public void drawableHotspotChanged(float x, float y) {
        if (bg != null) bg.setHotspot(x, y);
        if (foreground != null) foreground.setHotspot(x, y);
        dispatchDrawableHotspotChanged(x, y);
    }
    public void dispatchDrawableHotspotChanged(float x, float y) {}
    public void refreshDrawableState() { drawableStateChanged(); }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean b) { enabled = b; refreshDrawableState(); }
    public boolean isPressed() { return pressed; }
    public void setPressed(boolean b) { if (pressed != b) { pressed = b; refreshDrawableState(); } dispatchSetPressed(b); }
    protected void dispatchSetPressed(boolean b) {}
    protected void dispatchSetSelected(boolean b) {}
    protected void dispatchSetActivated(boolean b) {}
    public boolean isSelected() { return selected; }
    public void setSelected(boolean b) { if (selected != b) { selected = b; refreshDrawableState(); dispatchSetSelected(b); } }
    public boolean isActivated() { return activated; }
    public void setActivated(boolean b) { if (activated != b) { activated = b; refreshDrawableState(); dispatchSetActivated(b); } }
    public boolean isClickable() { return clickable; }
    public void setClickable(boolean b) { clickable = b; }
    public boolean isLongClickable() { return longClickable; }
    public void setLongClickable(boolean b) { longClickable = b; }
    public final boolean isFocusable() { return focusable; }
    public void setFocusable(boolean b) { focusable = b; }
    public void setFocusable(int f) { focusable = f == 1; }
    public final boolean isFocusableInTouchMode() { return focusTouch; }
    public void setFocusableInTouchMode(boolean b) { focusTouch = b; if (b) focusable = true; }
    public boolean isFocused() { return Screen.get().focused() == this; }
    public boolean hasFocus() { return findFocus() != null; }
    public View findFocus() { return isFocused() ? this : null; }
    public final boolean requestFocus() { if (!focusable || !enabled) return false; Screen.get().focus(this); return true; }
    public void clearFocus() { if (isFocused()) Screen.get().focus(null); }
    /** Host hook. */
    public final void focusChanged(boolean f) { onFocusChanged(f, 0, null); refreshDrawableState(); if (focus != null) focus.onFocusChange(this, f); }
    protected void onFocusChanged(boolean f, int dir, Rect prev) {}
    public void setOnFocusChangeListener(OnFocusChangeListener l) { focus = l; }
    public void setOnClickListener(OnClickListener l) { clickable = true; click = l; }
    public boolean hasOnClickListeners() { return click != null; }
    public void setOnLongClickListener(OnLongClickListener l) { longClickable = true; longClick = l; }
    public void setOnTouchListener(OnTouchListener l) { touch = l; }
    public void setOnKeyListener(OnKeyListener l) { key = l; }
    public boolean performClick() { if (click == null) return false; click.onClick(this); return true; }
    public boolean callOnClick() { return performClick(); }
    public boolean performLongClick() { return longClick != null && longClick.onLongClick(this); }
    public boolean performHapticFeedback(int k) { return false; }
    public void playSoundEffect(int k) {}
    public void setSystemUiVisibility(int v) {}
    public void setOverScrollMode(int m) {}
    public void setVerticalScrollBarEnabled(boolean b) {}
    public void setHorizontalScrollBarEnabled(boolean b) {}
    public void setImportantForAccessibility(int m) {}
    /** 0 inherits from the parent; 1 follows the gravity (TextView); 2-6 start, end, centre, view start, view end. */
    private int textAlign;
    public void setTextAlignment(int a) { if (textAlign != a) { textAlign = a; requestLayout(); invalidate(); } }
    public void setFitsSystemWindows(boolean b) {}
    /** Directional focus search is not implemented; there is never a next view. */
    public View focusSearch(int dir) { return null; }
    public void bringToFront() { if (parent != null) parent.bringChildToFront(this); }
    public boolean canScrollVertically(int d) {
        int at = computeVerticalScrollOffset(), room = computeVerticalScrollRange() - computeVerticalScrollExtent();
        return room != 0 && (d < 0 ? at > 0 : at < room - 1);
    }
    public boolean canScrollHorizontally(int d) {
        int at = computeHorizontalScrollOffset(), room = computeHorizontalScrollRange() - computeHorizontalScrollExtent();
        return room != 0 && (d < 0 ? at > 0 : at < room - 1);
    }
    protected int computeVerticalScrollRange() { return getHeight(); }
    protected int computeVerticalScrollOffset() { return getScrollY(); }
    protected int computeVerticalScrollExtent() { return getHeight(); }
    protected int computeHorizontalScrollRange() { return getWidth(); }
    protected int computeHorizontalScrollOffset() { return getScrollX(); }
    protected int computeHorizontalScrollExtent() { return getWidth(); }

    // Input.
    public boolean dispatchTouchEvent(MotionEvent e) { return touch != null && enabled && touch.onTouch(this, e) || onTouchEvent(e); }
    public boolean dispatchGenericMotionEvent(MotionEvent e) { return onGenericMotionEvent(e); }
    public boolean onGenericMotionEvent(MotionEvent e) { return false; }
    public boolean onTouchEvent(MotionEvent e) {
        if (delegate != null && delegate.onTouchEvent(e)) return true;
        boolean can = clickable || longClickable;
        if (!enabled) return can;
        if (!can) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = e.getX();
                downY = e.getY();
                longFired = false;
                drawableHotspotChanged(e.getX(), e.getY());
                setPressed(true);
                if (longClickable) HANDLER.postDelayed(longPress, 500);
            }
            case MotionEvent.ACTION_MOVE -> {
                if (e.getX() < 0 || e.getY() < 0 || e.getX() >= getWidth() || e.getY() >= getHeight()) { setPressed(false); HANDLER.removeCallbacks(longPress); }
                else if (Math.hypot(e.getX() - downX, e.getY() - downY) > dp(8)) HANDLER.removeCallbacks(longPress);
            }
            case MotionEvent.ACTION_UP -> {
                HANDLER.removeCallbacks(longPress);
                boolean was = pressed;
                setPressed(false);
                if (focusTouch) requestFocus();
                if (was && !longFired) performClick();
            }
            default -> { HANDLER.removeCallbacks(longPress); setPressed(false); }
        }
        return true;
    }
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (key != null && enabled && key.onKey(this, e.getKeyCode(), e)) return true;
        return e.getAction() == KeyEvent.ACTION_DOWN ? onKeyDown(e.getKeyCode(), e) : onKeyUp(e.getKeyCode(), e);
    }
    public boolean onKeyDown(int c, KeyEvent e) { return false; }
    public boolean onKeyUp(int c, KeyEvent e) {
        if (clickable && enabled && (c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_SPACE || c == KeyEvent.KEYCODE_DPAD_CENTER)) return performClick();
        return false;
    }
    public boolean onKeyLongPress(int c, KeyEvent e) { return false; }
    public boolean onKeyMultiple(int c, int n, KeyEvent e) { return false; }
    public static final android.util.Property<View, Float> ALPHA = new android.util.FloatProperty<View>("alpha") {
        @Override public void setValue(View v, float x) { v.setAlpha(x); }
        @Override public Float get(View v) { return v.getAlpha(); }
    };
    public static final android.util.Property<View, Float> TRANSLATION_X = new android.util.FloatProperty<View>("translationX") {
        @Override public void setValue(View v, float x) { v.setTranslationX(x); }
        @Override public Float get(View v) { return v.getTranslationX(); }
    };
    public static final android.util.Property<View, Float> TRANSLATION_Y = new android.util.FloatProperty<View>("translationY") {
        @Override public void setValue(View v, float x) { v.setTranslationY(x); }
        @Override public Float get(View v) { return v.getTranslationY(); }
    };
    public static final android.util.Property<View, Float> SCALE_X = new android.util.FloatProperty<View>("scaleX") {
        @Override public void setValue(View v, float x) { v.setScaleX(x); }
        @Override public Float get(View v) { return v.getScaleX(); }
    };
    public static final android.util.Property<View, Float> SCALE_Y = new android.util.FloatProperty<View>("scaleY") {
        @Override public void setValue(View v, float x) { v.setScaleY(x); }
        @Override public Float get(View v) { return v.getScaleY(); }
    };
    public static final android.util.Property<View, Float> ROTATION = new android.util.FloatProperty<View>("rotation") {
        @Override public void setValue(View v, float x) { v.setRotation(x); }
        @Override public Float get(View v) { return v.getRotation(); }
    };
    public static final android.util.Property<View, Float> X = new android.util.FloatProperty<View>("x") {
        @Override public void setValue(View v, float x) { v.setX(x); }
        @Override public Float get(View v) { return v.getX(); }
    };
    public static final android.util.Property<View, Float> Y = new android.util.FloatProperty<View>("y") {
        @Override public void setValue(View v, float x) { v.setY(x); }
        @Override public Float get(View v) { return v.getY(); }
    };

    protected static final int[] EMPTY_STATE_SET = {}, ENABLED_STATE_SET = {android.R.attr.state_enabled}, FOCUSED_STATE_SET = {android.R.attr.state_focused}, SELECTED_STATE_SET = {android.R.attr.state_selected}, PRESSED_ENABLED_STATE_SET = {android.R.attr.state_pressed, android.R.attr.state_enabled};
    public static class BaseSavedState extends AbsSavedState {
        public BaseSavedState(android.os.Parcelable p) { super(p); }
        public BaseSavedState(android.os.Parcel p) { super(p); }
        public BaseSavedState(android.os.Parcel p, ClassLoader l) { super(p); }
    }
    public interface OnApplyWindowInsetsListener { WindowInsets onApplyWindowInsets(View v, WindowInsets i); }
    public interface OnSystemUiVisibilityChangeListener { void onSystemUiVisibilityChange(int v); }
    public interface OnScrollChangeListener { void onScrollChange(View v, int x, int y, int ox, int oy); }
    public interface OnHoverListener { boolean onHover(View v, MotionEvent e); }
    public interface OnGenericMotionListener { boolean onGenericMotion(View v, MotionEvent e); }
    public interface OnDragListener { boolean onDrag(View v, DragEvent e); }
    private String transitionName;
    private Rect clipBounds;
    private float rotX, rotY, z;
    private Drawable foreground;
    private int nextLeft = NO_ID, nextUp = NO_ID, nextRight = NO_ID, nextDown = NO_ID;
    public static int combineMeasuredStates(int a, int b) { return a | b; }
    public final int getMeasuredWidthAndState() { return mw; }
    public final int getMeasuredHeightAndState() { return mh; }
    public final int getMeasuredState() { return mw & 0xff000000 | mh >> 16 & 0xff00; }
    public int getBaseline() { return -1; }
    protected int[] onCreateDrawableState(int extra) { int[] s = getDrawableState(); return Arrays.copyOf(s, s.length + extra); }
    protected static int[] mergeDrawableStates(int[] base, int[] add) { int i = base.length; while (i > 0 && base[i - 1] == 0) i--; System.arraycopy(add, 0, base, i, Math.min(add.length, base.length - i)); return base; }
    public WindowInsets dispatchApplyWindowInsets(WindowInsets i) { return i; }
    public WindowInsets onApplyWindowInsets(WindowInsets i) { return i; }
    protected android.os.Parcelable onSaveInstanceState() { return AbsSavedState.EMPTY_STATE; }
    protected void onRestoreInstanceState(android.os.Parcelable p) {}
    public void saveHierarchyState(android.util.SparseArray<android.os.Parcelable> c) { dispatchSaveInstanceState(c); }
    protected void dispatchSaveInstanceState(android.util.SparseArray<android.os.Parcelable> c) { if (id != NO_ID) { android.os.Parcelable p = onSaveInstanceState(); if (p != null) c.put(id, p); } }
    public void restoreHierarchyState(android.util.SparseArray<android.os.Parcelable> c) { dispatchRestoreInstanceState(c); }
    protected void dispatchRestoreInstanceState(android.util.SparseArray<android.os.Parcelable> c) { if (id != NO_ID) { android.os.Parcelable p = c.get(id); if (p != null) onRestoreInstanceState(p); } }
    public final boolean requestFocus(int dir) { return requestFocus(); }
    public boolean requestFocus(int dir, Rect r) { return requestFocus(); }
    public final boolean requestFocusFromTouch() { return requestFocus(); }
    public boolean hasFocusable() { return focusable && visibility == VISIBLE; }
    public boolean hasWindowFocus() { return attached; }
    public boolean isInTouchMode() { return true; }
    public boolean isOpaque() { return false; }
    public boolean hasOverlappingRendering() { return true; }
    public int getWindowVisibility() { return attached && getRootView().windowVisibility == VISIBLE ? VISIBLE : GONE; }
    /** Kept by the root: whether its window is shown. */
    private int windowVisibility = VISIBLE;
    public void dispatchWindowVisibilityChanged(int v) {
        if (parent == null) windowVisibility = v;
        onWindowVisibilityChanged(v);
    }
    protected void onWindowVisibilityChanged(int v) {}
    public int getSystemUiVisibility() { return 0; }
    public int getWindowSystemUiVisibility() { return 0; }
    public long getDrawingTime() { return android.os.SystemClock.uptimeMillis(); }
    public Matrix getMatrix() { Matrix m = new Matrix(); float px = getPivotX(), py = getPivotY(); m.setTranslate(tx + px, ty + py); m.preRotate(rot); m.preScale(scx, scy); m.preTranslate(-px, -py); return m; }
    public float getPivotX() { return Float.isNaN(pivotX) ? getWidth() / 2f : pivotX; }
    public float getPivotY() { return Float.isNaN(pivotY) ? getHeight() / 2f : pivotY; }
    public void resetPivot() { pivotX = pivotY = Float.NaN; invalidate(); }
    public boolean isPivotSet() { return !Float.isNaN(pivotX); }
    public float getRotationX() { return rotX; }
    public void setRotationX(float v) { rotX = v; }
    public float getRotationY() { return rotY; }
    public void setRotationY(float v) { rotY = v; }
    /** Kept for 3D rotations, which are not drawn. As on Android the default is 8 inches (1280 at 160 dpi). */
    public float getCameraDistance() { return Float.isNaN(cameraDistance) ? 8f * getResources().getDisplayMetrics().densityDpi : cameraDistance; }
    public void setCameraDistance(float d) { cameraDistance = Math.abs(d); }
    private float cameraDistance = Float.NaN;
    public float getZ() { return elevation + z; }
    public void setZ(float v) { z = v - elevation; }
    public float getTranslationZ() { return z; }
    public final void setLeft(int v) { left = v; invalidate(); }
    public final void setTop(int v) { top = v; invalidate(); }
    public final void setRight(int v) { right = v; invalidate(); }
    public final void setBottom(int v) { bottom = v; invalidate(); }
    public void setScrollX(int v) { scrollTo(v, sy); }
    public void setScrollY(int v) { scrollTo(sx, v); }
    public Rect getClipBounds() { return clipBounds; }
    public void setClipBounds(Rect r) { clipBounds = r; }
    public Drawable getForeground() { return foreground; }
    public String getTransitionName() { return transitionName; }
    public final void setTransitionName(String n) { transitionName = n; }
    public int getLayerType() { return LAYER_TYPE_NONE; }
    public int getNextFocusDownId() { return nextDown; }
    public void setNextFocusDownId(int i) { nextDown = i; }
    public boolean getLocalVisibleRect(Rect r) { r.set(0, 0, getWidth(), getHeight()); return isShown() && !r.isEmpty(); }
    public boolean getGlobalVisibleRect(Rect r, Point o) { boolean b = getGlobalVisibleRect(r); if (o != null) o.set(r.left, r.top); return b; }
    public void getWindowVisibleDisplayFrame(Rect r) { var m = getResources().getDisplayMetrics(); r.set(0, 0, m.widthPixels, m.heightPixels); }
    public IBinder getApplicationWindowToken() { return getWindowToken(); }
    public Display getDisplay() { return new Display(); }
    public ColorStateList getBackgroundTintList() { return null; }
    public OnFocusChangeListener getOnFocusChangeListener() { return focus; }
    public void postOnAnimationDelayed(Runnable r, long ms) { postDelayed(r, ms); }
    public void jumpDrawablesToCurrentState() {}
    public boolean performClickInternal() { return performClick(); }
    public void requestApplyInsets() {}
    public void requestFitSystemWindows() {}
    public boolean requestRectangleOnScreen(Rect r) { return false; }
    public boolean requestRectangleOnScreen(Rect r, boolean now) { return false; }
    public void setOnApplyWindowInsetsListener(OnApplyWindowInsetsListener l) {}
    public boolean isDirty() { return false; }
    public final boolean isHorizontalScrollBarEnabled() { return false; }
    public boolean isVerticalScrollBarEnabled() { return false; }
    private android.view.animation.Animation animation;
    private android.view.animation.Transformation transformation;
    public android.view.animation.Animation getAnimation() { return animation; }
    public void setAnimation(android.view.animation.Animation a) {
        animation = a;
        if (a != null) a.reset();
    }
    public void startAnimation(android.view.animation.Animation a) {
        a.setStartTime(android.view.animation.Animation.START_ON_FIRST_FRAME);
        setAnimation(a);
        invalidate();
    }
    public void clearAnimation() {
        android.view.animation.Animation a = animation;
        animation = null;
        if (a != null) a.detach();
        invalidate();
    }
    /** Advances the animation; null without one. */
    private android.view.animation.Transformation stepAnimation() {
        android.view.animation.Animation a = animation;
        if (a == null) return null;
        if (!a.isInitialized()) {
            View p = parent instanceof View v ? v : this;
            a.initialize(getWidth(), getHeight(), p.getWidth(), p.getHeight());
            a.setListenerHandler(HANDLER);
        }
        if (transformation == null) transformation = new android.view.animation.Transformation();
        boolean more = a.getTransformation(android.view.animation.AnimationUtils.currentAnimationTimeMillis(), transformation);
        if (more) postInvalidateDelayed(16);
        else if (!a.getFillAfter()) { animation = null; HANDLER.post(() -> { onAnimationEnd(); invalidate(); }); }
        return transformation;
    }
    protected void onAnimationEnd() {}
    public void startNestedScroll() {}
    public boolean performContextClick() { return false; }
    public int getTextAlignment() {
        for (View v = this; v != null; v = v.getParent() instanceof View p ? p : null) if (v.textAlign != 0) return v.textAlign;
        return TEXT_ALIGNMENT_GRAVITY;
    }
    public int getTextDirection() { return 1; }
    public void setLayoutDirection(int d) {}
    public boolean isLayoutDirectionResolved() { return true; }
    public boolean canResolveLayoutDirection() { return true; }
    public int getImportantForAccessibility() { return 0; }
    public int getOverScrollMode() { return OVER_SCROLL_NEVER; }
    public boolean getFitsSystemWindows() { return false; }
    private boolean clipOutline;
    private ViewOutlineProvider outlines = ViewOutlineProvider.BACKGROUND;
    public final boolean getClipToOutline() { return clipOutline; }
    public void setClipToOutline(boolean b) { clipOutline = b; invalidate(); }
    public ViewOutlineProvider getOutlineProvider() { return outlines; }
    public void setOutlineProvider(ViewOutlineProvider p) { outlines = p; invalidateOutline(); }
    public void invalidateOutline() { if (clipOutline) invalidate(); }
    private void clipToOutline(Canvas c) {
        if (!clipOutline || outlines == null) return;
        if (bg != null) bg.setBounds(0, 0, getWidth(), getHeight());
        android.graphics.Outline o = new android.graphics.Outline();
        outlines.getOutline(this, o);
        o.clip(c);
    }
    public void computeScroll() {}
    public boolean willNotDraw() { return false; }
    public boolean getClipBounds(Rect r) { if (clipBounds == null) return false; r.set(clipBounds); return true; }
    private TouchDelegate delegate;
    public void setTouchDelegate(TouchDelegate d) { delegate = d; }
    public TouchDelegate getTouchDelegate() { return delegate; }
    private boolean keepOn;
    public void setKeepScreenOn(boolean b) { keepOn = b; }
    public boolean getKeepScreenOn() { return keepOn; }
    public void getHotspotBounds(Rect r) { if (bg != null) bg.getHotspotBounds(r); else r.set(0, 0, getWidth(), getHeight()); }
    private int foregroundGravity = Gravity.FILL;
    public int getForegroundGravity() { return foregroundGravity; }
    public void setForegroundGravity(int g) { foregroundGravity = g; }
    public void setForegroundTintList(ColorStateList c) { if (foreground != null) foreground.setTintList(c); invalidate(); }
    public void setBackgroundTintMode(android.graphics.PorterDuff.Mode m) {}
    public final void setLeftTopRightBottom(int l, int t, int r, int b) { left = l; top = t; right = r; bottom = b; invalidate(); }
    public boolean performLongClick(float x, float y) { return performLongClick(); }
    public boolean hasTransientState() { return transients > 0; }
    private int transients;
    public void setHasTransientState(boolean b) { transients = Math.max(0, transients + (b ? 1 : -1)); }
    public int getScrollBarSize() { return (int) dp(4); }
    public void cancelLongPress() { HANDLER.removeCallbacks(longPress); }
    private boolean nested;
    public void setNestedScrollingEnabled(boolean b) { nested = b; }
    public boolean isNestedScrollingEnabled() { return nested; }
    private CharSequence state;
    public void setStateDescription(CharSequence c) { state = c; }
    public CharSequence getStateDescription() { return state; }
    private int labelFor = NO_ID;
    public int getLabelFor() { return labelFor; }
    public void setLabelFor(int id) { labelFor = id; }
    private WindowInsetsController insets;
    public WindowInsetsController getWindowInsetsController() {
        if (insets == null && isAttachedToWindow()) insets = new WindowInsetsController.None();
        return insets;
    }
    private android.view.autofill.AutofillId autofill;
    private static int autofillIds = 1 << 30;
    public android.view.autofill.AutofillId getAutofillId() { if (autofill == null) autofill = new android.view.autofill.AutofillId(autofillIds++); return autofill; }
    public void setAutofillId(android.view.autofill.AutofillId a) { autofill = a; }
    /** Positions only; scaled and rotated parents are not considered. */
    public void transformMatrixToGlobal(android.graphics.Matrix m) { int[] p = new int[2]; getLocationOnScreen(p); m.preTranslate(p[0], p[1]); }
    public void transformMatrixToLocal(android.graphics.Matrix m) { int[] p = new int[2]; getLocationOnScreen(p); m.postTranslate(-p[0], -p[1]); }
}

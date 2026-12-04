package android.view;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.util.AttributeSet;
import java.util.ArrayList;
import java.util.List;

public abstract class ViewGroup extends View implements ViewParent, ViewManager {
    public static final int FOCUS_BEFORE_DESCENDANTS = 0x20000, FOCUS_AFTER_DESCENDANTS = 0x40000, FOCUS_BLOCK_DESCENDANTS = 0x60000;
    public interface OnHierarchyChangeListener { void onChildViewAdded(View p, View c); void onChildViewRemoved(View p, View c); }
    private static final int[] LP = {android.R.attr.layout_width, android.R.attr.layout_height, android.R.attr.layout_margin, android.R.attr.layout_marginLeft, android.R.attr.layout_marginTop, android.R.attr.layout_marginRight,
        android.R.attr.layout_marginBottom, android.R.attr.layout_marginStart, android.R.attr.layout_marginEnd, android.R.attr.layout_marginHorizontal, android.R.attr.layout_marginVertical};
    public static class LayoutParams {
        public static final int MATCH_PARENT = -1, FILL_PARENT = -1, WRAP_CONTENT = -2;
        public int width, height;
        /** Subclasses turn start and end into left and right here. */
        public void resolveLayoutDirection(int d) {}
        public LayoutParams(int w, int h) { width = w; height = h; }
        public LayoutParams(LayoutParams p) { width = p.width; height = p.height; }
        public LayoutParams(Context c, AttributeSet s) {
            TypedArray a = c.obtainStyledAttributes(s, LP);
            width = a.getLayoutDimension(0, "layout_width");
            height = a.getLayoutDimension(1, "layout_height");
        }
    }
    public static class MarginLayoutParams extends LayoutParams {
        public int leftMargin, topMargin, rightMargin, bottomMargin;
        public MarginLayoutParams(int w, int h) { super(w, h); }
        public MarginLayoutParams(LayoutParams p) { super(p); if (p instanceof MarginLayoutParams m) setMargins(m.leftMargin, m.topMargin, m.rightMargin, m.bottomMargin); }
        public MarginLayoutParams(MarginLayoutParams p) { this((LayoutParams) p); }
        public MarginLayoutParams(Context c, AttributeSet s) {
            super(c, s);
            TypedArray a = c.obtainStyledAttributes(s, LP);
            int m = a.getDimensionPixelSize(2, 0), h = a.getDimensionPixelSize(9, m), v = a.getDimensionPixelSize(10, m);
            setMargins(a.getDimensionPixelSize(7, a.getDimensionPixelSize(3, h)), a.getDimensionPixelSize(4, v), a.getDimensionPixelSize(8, a.getDimensionPixelSize(5, h)), a.getDimensionPixelSize(6, v));
        }
        public void setMargins(int l, int t, int r, int b) { leftMargin = l; topMargin = t; rightMargin = r; bottomMargin = b; }
        public void setMarginStart(int m) { leftMargin = m; }
        public void setMarginEnd(int m) { rightMargin = m; }
        public int getLayoutDirection() { return 0; }
        public void setLayoutDirection(int d) {}
        public boolean isMarginRelative() { return false; }
        public int getMarginStart() { return leftMargin; }
        public int getMarginEnd() { return rightMargin; }
    }
    private final List<View> kids = new ArrayList<>();
    private View target;
    private boolean disallow, clip = true;
    private OnHierarchyChangeListener hierarchy;
    public ViewGroup(Context c) { super(c); }
    public ViewGroup(Context c, AttributeSet a) { this(c, a, 0); }
    public ViewGroup(Context c, AttributeSet a, int d) { this(c, a, d, 0); }
    public ViewGroup(Context c, AttributeSet a, int d, int r) {
        super(c, a, d, r);
        android.content.res.TypedArray t = c.obtainStyledAttributes(a, new int[] {android.R.attr.animateLayoutChanges}, d, r);
        if (t.getBoolean(0, false)) transition = new android.animation.LayoutTransition();
        t.recycle();
    }
    private android.animation.LayoutTransition transition;
    public void setLayoutTransition(android.animation.LayoutTransition t) { transition = t; }
    public android.animation.LayoutTransition getLayoutTransition() { return transition; }
    @Override protected abstract void onLayout(boolean c, int l, int t, int r, int b);
    public int getChildCount() { return kids.size(); }
    public View getChildAt(int i) { return i >= 0 && i < kids.size() ? kids.get(i) : null; }
    public int indexOfChild(View v) { return kids.indexOf(v); }
    protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-2, -2); }
    public LayoutParams generateLayoutParams(AttributeSet a) { return new LayoutParams(getContext(), a); }
    protected LayoutParams generateLayoutParams(LayoutParams p) { return p; }
    protected boolean checkLayoutParams(LayoutParams p) { return p != null; }
    public void addView(View v) { addView(v, -1); }
    public void addView(View v, int i) { addView(v, i, v.getLayoutParams() != null ? v.getLayoutParams() : generateDefaultLayoutParams()); }
    public void addView(View v, int w, int h) { LayoutParams p = generateDefaultLayoutParams(); p.width = w; p.height = h; addView(v, -1, p); }
    public void addView(View v, LayoutParams p) { addView(v, -1, p); }
    public void addView(View v, int i, LayoutParams p) {
        if (v != null) v.requestLayout();
        insert(v, i, p, true);
        requestLayout();
    }
    /** Apps override the public methods to call the InLayout ones, so those must not call back. */
    private void insert(View v, int i, LayoutParams p, boolean tell) {
        if (v == null) throw new IllegalArgumentException("Cannot add a null child view to a ViewGroup");
        if (v.parent != null) throw new IllegalStateException("The specified child already has a parent. You must call removeView() on the child's parent first.");
        v.parent = this;
        LayoutParams own = checkLayoutParams(p) ? p : generateLayoutParams(p);
        if (tell) v.setLayoutParams(own);
        else { v.lp = own; own.resolveLayoutDirection(v.getLayoutDirection()); }
        kids.add(i < 0 ? kids.size() : i, v);
        if (isAttachedToWindow()) v.dispatchAttachedToWindow();
        onViewAdded(v);
        if (hierarchy != null) hierarchy.onChildViewAdded(this, v);
        if (transition != null) transition.addChild(this, v);
    }
    public void onViewAdded(View v) {}
    public void onViewRemoved(View v) {}
    @Override public ViewGroupOverlay getOverlay() { return (ViewGroupOverlay) super.getOverlay(); }
    @Override ViewOverlay newOverlay() { return new ViewGroupOverlay(this); }
    public void setOnHierarchyChangeListener(OnHierarchyChangeListener l) { hierarchy = l; }
    public void updateViewLayout(View v, LayoutParams p) { v.setLayoutParams(p); }
    public void removeView(View v) { int i = kids.indexOf(v); if (i >= 0) { take(i); requestLayout(); } }
    public void removeViewAt(int i) { take(i); requestLayout(); }
    private void take(int i) {
        View v = kids.remove(i);
        cancelTouch(v);
        if (v.hasFocus()) dev.droine.host.Screen.get().focus(null);
        v.dispatchDetachedFromWindow();
        v.parent = null;
        onViewRemoved(v);
        if (hierarchy != null) hierarchy.onChildViewRemoved(this, v);
        if (transition != null) transition.removeChild(this, v);
    }
    public void removeAllViews() { removeAllViewsInLayout(); requestLayout(); }
    public void removeViews(int s, int n) { removeViewsInLayout(s, n); requestLayout(); }
    public void removeAllViewsInLayout() { while (!kids.isEmpty()) take(kids.size() - 1); }
    public void bringChildToFront(View v) { if (kids.remove(v)) { kids.add(v); requestLayout(); } }
    @Override public void forceLayout() { super.forceLayout(); kids.forEach(View::forceLayout); }
    @Override protected View find(int i) { View r = super.find(i); for (int k = 0; r == null && k < kids.size(); k++) r = kids.get(k).find(i); return r; }
    @Override protected View findTag(Object t) { View r = super.findTag(t); for (int k = 0; r == null && k < kids.size(); k++) r = kids.get(k).findTag(t); return r; }
    @Override public View findFocus() { View r = super.findFocus(); for (int k = 0; r == null && k < kids.size(); k++) r = kids.get(k).findFocus(); return r; }
    public View getFocusedChild() { for (View v : kids) if (v.hasFocus()) return v; return null; }
    public void setDescendantFocusability(int f) {}
    public void setClipChildren(boolean b) { clip = b; }
    public void setClipToPadding(boolean b) {}
    public void setMotionEventSplittingEnabled(boolean b) {}
    @Override public void dispatchAttachedToWindow() { super.dispatchAttachedToWindow(); for (View v : new ArrayList<>(kids)) v.dispatchAttachedToWindow(); }
    @Override public void dispatchWindowVisibilityChanged(int v) { super.dispatchWindowVisibilityChanged(v); for (View k : new ArrayList<>(kids)) k.dispatchWindowVisibilityChanged(v); if (overlay != null) overlay.group.dispatchWindowVisibilityChanged(v); }
    @Override public void dispatchDetachedFromWindow() { for (View v : new ArrayList<>(kids)) v.dispatchDetachedFromWindow(); super.dispatchDetachedFromWindow(); }
    @Override protected void dispatchDraw(Canvas c) { for (int i = 0; i < kids.size(); i++) drawChild(c, kids.get(ordered ? Math.max(0, Math.min(kids.size() - 1, getChildDrawingOrder(kids.size(), i))) : i), 0); }
    protected boolean drawChild(Canvas c, View v, long t) { v.drawIn(c, clip); return false; }

    // Measuring.
    public static int getChildMeasureSpec(int spec, int pad, int dim) {
        int mode = MeasureSpec.getMode(spec), size = Math.max(0, MeasureSpec.getSize(spec) - pad);
        if (dim >= 0) return MeasureSpec.makeMeasureSpec(dim, MeasureSpec.EXACTLY);
        if (mode == MeasureSpec.UNSPECIFIED) return MeasureSpec.makeMeasureSpec(size, MeasureSpec.UNSPECIFIED);
        return MeasureSpec.makeMeasureSpec(size, dim == LayoutParams.MATCH_PARENT ? mode : MeasureSpec.AT_MOST);
    }
    protected void measureChild(View v, int w, int h) {
        LayoutParams p = v.getLayoutParams();
        v.measure(getChildMeasureSpec(w, pl + pr, p.width), getChildMeasureSpec(h, pt + pb, p.height));
    }
    protected void measureChildren(int w, int h) { for (View v : kids) if (v.getVisibility() != GONE) measureChild(v, w, h); }
    protected void measureChildWithMargins(View v, int w, int uw, int h, int uh) {
        MarginLayoutParams p = (MarginLayoutParams) v.getLayoutParams();
        v.measure(getChildMeasureSpec(w, pl + pr + p.leftMargin + p.rightMargin + uw, p.width), getChildMeasureSpec(h, pt + pb + p.topMargin + p.bottomMargin + uh, p.height));
    }

    // Input.
    public boolean onInterceptTouchEvent(MotionEvent e) { return false; }
    public void requestDisallowInterceptTouchEvent(boolean b) { disallow = b; if (parent != null) parent.requestDisallowInterceptTouchEvent(b); }
    private boolean hit(View v, float x, float y) {
        float cx = x + getScrollX() - v.getX(), cy = y + getScrollY() - v.getY();
        return v.getVisibility() == VISIBLE && cx >= 0 && cy >= 0 && cx < v.getWidth() && cy < v.getHeight();
    }
    private boolean send(View v, MotionEvent e) {
        float dx = getScrollX() - v.getX(), dy = getScrollY() - v.getY();
        e.offsetLocation(dx, dy);
        boolean r = v.dispatchTouchEvent(e);
        e.offsetLocation(-dx, -dy);
        return r;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { target = null; disallow = false; }
        boolean steal = (a == MotionEvent.ACTION_DOWN || target != null) && !disallow && onInterceptTouchEvent(e);
        if (a == MotionEvent.ACTION_DOWN && !steal) {
            for (int i = kids.size() - 1; i >= 0; i--) {
                View v = kids.get(i);
                if (hit(v, e.getX(), e.getY()) && send(v, e)) { target = v; return true; }
            }
        } else if (target != null) {
            View t = target;
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL || steal) target = null;
            if (!steal) return send(t, e);
            dev.droine.host.Screen.note(getClass().getName() + " took the gesture from " + t.getClass().getName());
            e.setAction(MotionEvent.ACTION_CANCEL);
            send(t, e);
            e.setAction(a);
            return true;
        }
        return super.dispatchTouchEvent(e);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        for (int i = kids.size() - 1; i >= 0; i--) {
            View v = kids.get(i);
            if (!hit(v, e.getX(), e.getY())) continue;
            float dx = getScrollX() - v.getX(), dy = getScrollY() - v.getY();
            e.offsetLocation(dx, dy);
            boolean r = v.dispatchGenericMotionEvent(e);
            e.offsetLocation(-dx, -dy);
            if (r) return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        View f = getFocusedChild();
        return f != null && f.dispatchKeyEvent(e) || super.dispatchKeyEvent(e);
    }
    protected boolean addViewInLayout(View v, int i, LayoutParams p) { return addViewInLayout(v, i, p, false); }
    protected boolean addViewInLayout(View v, int i, LayoutParams p, boolean noLayout) { insert(v, i, p, false); if (!noLayout) v.forceLayout(); return true; }
    protected void attachViewToParent(View v, int i, LayoutParams p) { v.parent = this; v.lp = p; kids.add(i < 0 ? kids.size() : i, v); invalidate(); }
    protected void detachViewFromParent(View v) { int i = kids.indexOf(v); if (i >= 0) detachViewFromParent(i); }
    /** A press continues if the view comes back, as it does when a list is laid out again. */
    protected void detachViewFromParent(int i) { View v = kids.remove(i); v.parent = null; }
    private void cancelTouch(View v) {
        if (target != v) return;
        target = null;
        dev.droine.host.Screen.note("cancel: " + v.getClass().getName() + " removed from " + getClass().getName());
        MotionEvent e = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        v.dispatchTouchEvent(e);
    }
    protected void removeDetachedView(View v, boolean anim) { cancelTouch(v); if (v.hasFocus()) dev.droine.host.Screen.get().focus(null); v.parent = null; v.dispatchDetachedFromWindow(); onViewRemoved(v); }
    protected void cleanupLayoutState(View v) {}
    public void removeViewInLayout(View v) { int i = kids.indexOf(v); if (i >= 0) take(i); }
    public void removeViewsInLayout(int s, int n) { for (int i = 0; i < n; i++) take(s); }
    public final void offsetDescendantRectToMyCoords(View v, android.graphics.Rect r) { offset(v, r, 1); }
    public final void offsetRectIntoDescendantCoords(View v, android.graphics.Rect r) { offset(v, r, -1); }
    private void offset(View v, android.graphics.Rect r, int k) {
        for (View x = v; x != this && x != null; x = x.parent) { r.offset(k * x.getLeft(), k * x.getTop()); if (x.parent != null && x.parent != this) r.offset(-k * x.parent.getScrollX(), -k * x.parent.getScrollY()); }
    }
    public void requestChildFocus(View c, View f) {}
    public void clearChildFocus(View c) {}
    public boolean requestChildRectangleOnScreen(View c, android.graphics.Rect r, boolean now) { return false; }
    public View focusSearch(View f, int dir) { return null; }
    public boolean getClipChildren() { return clip; }
    public boolean getClipToPadding() { return true; }
    public int getDescendantFocusability() { return FOCUS_BEFORE_DESCENDANTS; }
    public boolean shouldDelayChildPressedState() { return true; }
    public boolean isTransitionGroup() { return false; }
    public boolean hasFocusable() { if (super.hasFocusable()) return true; for (View v : kids) if (v.hasFocusable()) return true; return false; }
    public void childDrawableStateChanged(View v) {}
    public void childHasTransientStateChanged(View v, boolean b) {}
    public ViewParent invalidateChildInParent(int[] l, android.graphics.Rect r) { invalidate(); return getParent(); }
    public void onDescendantInvalidated(View c, View t) { invalidate(); }
    public boolean onStartNestedScroll(View c, View t, int a) { return false; }
    public void onNestedScrollAccepted(View c, View t, int a) {}
    public void onStopNestedScroll(View t) {}
    public int getNestedScrollAxes() { return 0; }
    public void suppressLayout(boolean b) {}
    @Override protected void dispatchSaveInstanceState(android.util.SparseArray<android.os.Parcelable> c) { super.dispatchSaveInstanceState(c); for (View v : kids) v.dispatchSaveInstanceState(c); }
    @Override protected void dispatchRestoreInstanceState(android.util.SparseArray<android.os.Parcelable> c) { super.dispatchRestoreInstanceState(c); for (View v : kids) v.dispatchRestoreInstanceState(c); }
    protected void dispatchFreezeSelfOnly(android.util.SparseArray<android.os.Parcelable> c) { super.dispatchSaveInstanceState(c); }
    protected void dispatchThawSelfOnly(android.util.SparseArray<android.os.Parcelable> c) { super.dispatchRestoreInstanceState(c); }
    /** Children that are not clickable themselves show the group's press. */
    @Override protected void dispatchSetPressed(boolean b) { for (View v : new ArrayList<>(kids)) if (!b || !v.isClickable() && !v.isLongClickable()) v.setPressed(b); }
    @Override protected void dispatchSetSelected(boolean b) { for (View v : new ArrayList<>(kids)) v.setSelected(b); }
    @Override protected void dispatchSetActivated(boolean b) { for (View v : new ArrayList<>(kids)) v.setActivated(b); }
    @Override public void dispatchDrawableHotspotChanged(float x, float y) { for (View v : new ArrayList<>(kids)) if (!v.isClickable() && !v.isLongClickable()) v.drawableHotspotChanged(x - v.getLeft(), y - v.getTop()); }
    public void offsetChildrenTopAndBottom(int d) { for (View v : kids) v.offsetTopAndBottom(d); invalidate(); }
    private boolean ordered;
    protected void setChildrenDrawingOrderEnabled(boolean b) { ordered = b; }
    protected boolean isChildrenDrawingOrderEnabled() { return ordered; }
    protected int getChildDrawingOrder(int n, int i) { return i; }
    public final int getChildDrawingOrder(int i) { return getChildDrawingOrder(kids.size(), i); }
    protected void detachViewsFromParent(int a, int n) { for (int i = 0; i < n; i++) kids.remove(a).parent = null; invalidate(); }
    protected void detachAllViewsFromParent() { for (View v : kids) v.parent = null; kids.clear(); invalidate(); }
    private android.view.animation.LayoutAnimationController layoutAnimation;
    public void setLayoutAnimation(android.view.animation.LayoutAnimationController c) { layoutAnimation = c; }
    public android.view.animation.LayoutAnimationController getLayoutAnimation() { return layoutAnimation; }
    public boolean getChildVisibleRect(View v, Rect r, android.graphics.Point p) {
        r.offset(v.getLeft() - getScrollX(), v.getTop() - getScrollY());
        if (p != null) p.set(p.x + v.getLeft() - getScrollX(), p.y + v.getTop() - getScrollY());
        boolean in = r.intersect(0, 0, getWidth(), getHeight());
        return in && (!(getParent() instanceof ViewGroup g) || g.getChildVisibleRect(this, r, p));
    }
}

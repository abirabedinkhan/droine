package android.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

public class HorizontalScrollView extends FrameLayout {
    private float lastX, startX, velocity;
    private boolean dragging, fill;
    private long lastT;
    public HorizontalScrollView(Context c) { super(c); }
    public HorizontalScrollView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public HorizontalScrollView(Context c, AttributeSet a) { this(c, a, 0); }
    public HorizontalScrollView(Context c, AttributeSet a, int d) { super(c, a, d); fill = c.obtainStyledAttributes(a, new int[] {android.R.attr.fillViewport}).getBoolean(0, false); }
    public void setFillViewport(boolean f) { fill = f; requestLayout(); }
    public void setSmoothScrollingEnabled(boolean b) {}
    @Override protected void measureChildWithMargins(View v, int w, int uw, int h, int uh) {
        MarginLayoutParams p = (MarginLayoutParams) v.getLayoutParams();
        v.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), getChildMeasureSpec(h, getPaddingTop() + getPaddingBottom() + p.topMargin + p.bottomMargin, p.height));
    }
    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        View v = getChildAt(0);
        int room = getMeasuredWidth() - getPaddingLeft() - getPaddingRight();
        if (fill && v != null && v.getMeasuredWidth() < room) v.measure(MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(v.getMeasuredHeight(), MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) { super.onLayout(c, l, t, r, b); scrollTo(getScrollX(), 0); }
    private int range() { View v = getChildAt(0); return v == null ? 0 : Math.max(0, v.getMeasuredWidth() - (getWidth() - getPaddingLeft() - getPaddingRight())); }
    @Override public void scrollTo(int x, int y) { super.scrollTo(Math.max(0, Math.min(range(), x)), y); }
    public void smoothScrollTo(int x, int y) { scrollTo(x, y); }
    public void smoothScrollBy(int x, int y) { scrollBy(x, y); }
    public boolean fullScroll(int dir) { scrollTo(dir == FOCUS_RIGHT ? range() : 0, 0); return true; }
    @Override public boolean canScrollHorizontally(int d) { return d < 0 ? getScrollX() > 0 : getScrollX() < range(); }
    public boolean isFillViewport() { return fill; }
    public int getMaxScrollAmount() { return getWidth() / 2; }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) begin(e);
        else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(e.getX() - startX) > dp(8) && range() > 0) { dragging = true; lastX = e.getX(); return true; }
        return false;
    }
    private void begin(MotionEvent e) { startX = lastX = e.getX(); lastT = e.getEventTime(); velocity = 0; dragging = false; }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> begin(e);
            case MotionEvent.ACTION_MOVE -> {
                if (!dragging && Math.abs(e.getX() - startX) > dp(8)) dragging = true;
                if (dragging) {
                    float dx = lastX - e.getX();
                    velocity = .6f * velocity + .4f * dx / Math.max(1, e.getEventTime() - lastT) * 16;
                    scrollBy(Math.round(dx), 0);
                }
                lastX = e.getX();
                lastT = e.getEventTime();
            }
            case MotionEvent.ACTION_UP -> { if (dragging) fling(); dragging = false; }
            default -> dragging = false;
        }
        return true;
    }
    private void fling() {
        if (Math.abs(velocity) < 1 || dragging) return;
        int x = getScrollX();
        scrollBy(Math.round(velocity), 0);
        velocity *= .95f;
        if (getScrollX() != x) Choreographer.getInstance().postFrameCallback(n -> fling());
    }
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL || range() == 0) return false;
        velocity = 0;
        scrollBy(Math.round(e.getAxisValue(MotionEvent.AXIS_HSCROLL) * dp(64)), 0);
        return e.getAxisValue(MotionEvent.AXIS_HSCROLL) != 0;
    }
}

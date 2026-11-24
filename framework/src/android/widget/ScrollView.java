package android.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

public class ScrollView extends FrameLayout {
    private float lastY, startY, velocity;
    private boolean dragging, fill;
    private long lastT;
    public ScrollView(Context c) { super(c); }
    public ScrollView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public ScrollView(Context c, AttributeSet a) { this(c, a, 0); }
    public ScrollView(Context c, AttributeSet a, int d) { super(c, a, d); fill = c.obtainStyledAttributes(a, new int[] {android.R.attr.fillViewport}).getBoolean(0, false); }
    public void setFillViewport(boolean f) { fill = f; requestLayout(); }
    public void setSmoothScrollingEnabled(boolean b) {}
    @Override protected void measureChildWithMargins(View v, int w, int uw, int h, int uh) {
        MarginLayoutParams p = (MarginLayoutParams) v.getLayoutParams();
        v.measure(getChildMeasureSpec(w, getPaddingLeft() + getPaddingRight() + p.leftMargin + p.rightMargin, p.width), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }
    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        View v = getChildAt(0);
        int room = getMeasuredHeight() - getPaddingTop() - getPaddingBottom();
        if (fill && v != null && v.getMeasuredHeight() < room) v.measure(MeasureSpec.makeMeasureSpec(v.getMeasuredWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) { super.onLayout(c, l, t, r, b); scrollTo(0, getScrollY()); }
    private int range() { View v = getChildAt(0); return v == null ? 0 : Math.max(0, v.getMeasuredHeight() - (getHeight() - getPaddingTop() - getPaddingBottom())); }
    @Override public void scrollTo(int x, int y) { super.scrollTo(x, Math.max(0, Math.min(range(), y))); }
    public void smoothScrollTo(int x, int y) { scrollTo(x, y); }
    public void smoothScrollBy(int x, int y) { scrollBy(x, y); }
    public boolean fullScroll(int dir) { scrollTo(0, dir == FOCUS_DOWN ? range() : 0); return true; }
    @Override public boolean canScrollVertically(int d) { return d < 0 ? getScrollY() > 0 : getScrollY() < range(); }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) begin(e);
        else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(e.getY() - startY) > dp(8) && range() > 0) { dragging = true; lastY = e.getY(); return true; }
        return false;
    }
    private void begin(MotionEvent e) { startY = lastY = e.getY(); lastT = e.getEventTime(); velocity = 0; dragging = false; }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> begin(e);
            case MotionEvent.ACTION_MOVE -> {
                if (!dragging && Math.abs(e.getY() - startY) > dp(8)) dragging = true;
                if (dragging) {
                    float dy = lastY - e.getY();
                    velocity = .6f * velocity + .4f * dy / Math.max(1, e.getEventTime() - lastT) * 16;
                    scrollBy(0, Math.round(dy));
                }
                lastY = e.getY();
                lastT = e.getEventTime();
            }
            case MotionEvent.ACTION_UP -> { if (dragging) fling(); dragging = false; }
            default -> dragging = false;
        }
        return true;
    }
    private void fling() {
        if (Math.abs(velocity) < 1 || dragging) return;
        int y = getScrollY();
        scrollBy(0, Math.round(velocity));
        velocity *= .95f;
        if (getScrollY() != y) Choreographer.getInstance().postFrameCallback(n -> fling());
    }
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL || range() == 0) return false;
        velocity = 0;
        scrollBy(0, Math.round(-e.getAxisValue(MotionEvent.AXIS_VSCROLL) * dp(64)));
        return true;
    }
}

package android.widget;

import android.content.Context;
import android.database.DataSetObserver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/** Virtualised vertical list: only visible rows exist, and rows are recycled by view type. */
public class ListView extends AdapterView<ListAdapter> {
    public static final int CHOICE_MODE_NONE = 0, CHOICE_MODE_SINGLE = 1, CHOICE_MODE_MULTIPLE = 2;
    private ListAdapter adapter;
    private int first, offset, choice, dividerH = 1, down = -1;
    private final java.util.Set<Integer> checked = new java.util.TreeSet<>();
    private final List<List<View>> scrap = new ArrayList<>();
    private float startY, lastY, velocity;
    private boolean dragging, longFired;
    private View empty;
    private long lastT;
    private final Runnable longPress = () -> {
        View v = down < 0 ? null : getChildAt(down - first);
        if (v != null && itemLong != null && itemLong.onItemLongClick(this, v, down, adapter.getItemId(down))) { longFired = true; v.setPressed(false); }
    };
    private final DataSetObserver observer = new DataSetObserver() {
        @Override public void onChanged() { showEmpty(); requestLayout(); }
        @Override public void onInvalidated() { onChanged(); }
    };
    public ListView(Context c) { this(c, null); }
    public ListView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public ListView(Context c, AttributeSet a) { this(c, a, 0); }
    public ListView(Context c, AttributeSet a, int d) { super(c, a, d); dividerH = (int) Math.max(1, dp(1)); dividerH = c.obtainStyledAttributes(a, new int[] {android.R.attr.dividerHeight}).getDimensionPixelSize(0, dividerH); }
    @Override public ListAdapter getAdapter() { return adapter; }
    @Override public void setAdapter(ListAdapter a) {
        if (adapter != null) adapter.unregisterDataSetObserver(observer);
        removeAllViews();
        scrap.clear();
        adapter = a;
        first = offset = 0;
        checked.clear();
        if (a != null) { a.registerDataSetObserver(observer); for (int i = 0; i < a.getViewTypeCount(); i++) scrap.add(new ArrayList<>()); }
        showEmpty();
        requestLayout();
    }
    private void showEmpty() { if (empty == null) return; boolean e = adapter == null || adapter.isEmpty(); empty.setVisibility(e ? VISIBLE : GONE); setVisibility(e ? GONE : VISIBLE); }
    public void setEmptyView(View v) { empty = v; showEmpty(); }
    public void setDividerHeight(int h) { dividerH = h; requestLayout(); }
    public void setDivider(android.graphics.drawable.Drawable d) { if (d == null) setDividerHeight(0); }
    public void setChoiceMode(int m) { choice = m; }
    public void setItemChecked(int i, boolean c) { if (choice == CHOICE_MODE_SINGLE) checked.clear(); if (c) checked.add(i); else checked.remove(i); requestLayout(); }
    public boolean isItemChecked(int i) { return checked.contains(i); }
    public int getCheckedItemPosition() { return checked.isEmpty() ? -1 : checked.iterator().next(); }
    public int getCheckedItemCount() { return checked.size(); }
    @Override public void setSelection(int i) { first = Math.max(0, i); offset = 0; requestLayout(); }
    public void smoothScrollToPosition(int i) { setSelection(i); }
    public int getFirstVisiblePosition() { return first; }
    public int getLastVisiblePosition() { return first + getChildCount() - 1; }
    private View obtain(int i) {
        int type = adapter.getItemViewType(i);
        List<View> s = type >= 0 ? scrap.get(type) : new ArrayList<>();
        View old = s.isEmpty() ? null : s.remove(s.size() - 1), v = adapter.getView(i, old, this);
        if (v.getLayoutParams() == null) v.setLayoutParams(new LayoutParams(-1, -2));
        if (v instanceof Checkable c && choice != 0) c.setChecked(checked.contains(i));
        v.setTag(android.R.id.list, type);
        return v;
    }
    private void size(View v, int w) {
        LayoutParams p = v.getLayoutParams();
        v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), p.height >= 0 ? MeasureSpec.makeMeasureSpec(p.height, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, 0));
    }
    private void recycle(int i) {
        View v = getChildAt(i);
        removeViewAt(i);
        int t = (Integer) v.getTag(android.R.id.list);
        if (t >= 0) scrap.get(t).add(v);
    }
    @Override protected void onMeasure(int w, int h) {
        int width = resolveSize(Math.max(getSuggestedMinimumWidth(), MeasureSpec.getMode(w) == 0 ? (int) dp(240) : MeasureSpec.getSize(w)), w);
        int height = MeasureSpec.getSize(h);
        if (MeasureSpec.getMode(h) != MeasureSpec.EXACTLY) {
            int limit = MeasureSpec.getMode(h) == 0 ? (int) dp(48) : height, sum = getPaddingTop() + getPaddingBottom(), n = adapter == null ? 0 : adapter.getCount();
            for (int i = 0; i < n && sum < limit; i++) {
                View v = adapter.getView(i, null, this);
                if (v.getLayoutParams() == null) v.setLayoutParams(new LayoutParams(-1, -2));
                size(v, width - getPaddingLeft() - getPaddingRight());
                sum += v.getMeasuredHeight() + (i > 0 ? dividerH : 0);
            }
            height = Math.min(sum, limit);
        }
        setMeasuredDimension(width, height);
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        while (getChildCount() > 0) recycle(getChildCount() - 1);
        fill();
    }
    /** Creates, drops and positions rows for the current first row and offset. */
    private void fill() {
        if (adapter == null || getHeight() == 0) return;
        int n = adapter.getCount(), w = getWidth() - getPaddingLeft() - getPaddingRight(), end = getHeight() - getPaddingBottom();
        if (n == 0) { first = offset = 0; return; }
        if (first >= n) { first = n - 1; offset = 0; while (getChildCount() > 0) recycle(0); }
        // Scrolled above the first row: bring in rows above.
        while (offset < 0 && first > 0) { View v = obtain(first - 1); addView(v, 0); size(v, w); first--; offset += v.getMeasuredHeight() + dividerH; }
        if (offset < 0 && first == 0) { offset = 0; velocity = 0; }
        int y = getPaddingTop() - offset, i = 0;
        while (first + i < n && y < end || i == 0) {
            View v = getChildAt(i);
            if (v == null) { v = obtain(first + i); addView(v); }
            size(v, w);
            int h = v.getMeasuredHeight();
            if (y + h + dividerH <= getPaddingTop() && first + 1 < n) { recycle(0); first++; offset -= h + dividerH; y = getPaddingTop() - offset; continue; }
            v.layout(getPaddingLeft(), y, getPaddingLeft() + w, y + h);
            y += h + dividerH;
            i++;
            if (first + i >= n) break;
        }
        while (getChildCount() > i) recycle(getChildCount() - 1);
        y -= dividerH;
        // Do not scroll past the last row.
        if (first + i >= n && y < end && (first > 0 || offset > 0)) {
            int d = end - y;
            if (first == 0) d = Math.min(d, offset);
            offset -= d;
            velocity = 0;
            if (offset < 0) { fill(); return; }
            y = getPaddingTop() - offset;
            for (int k = 0; k < getChildCount(); k++) { View v = getChildAt(k); v.layout(v.getLeft(), y, v.getRight(), y + v.getMeasuredHeight()); y += v.getMeasuredHeight() + dividerH; }
        }
        invalidate();
    }
    private boolean scroll(int d) { int f = first, o = offset; offset += d; fill(); return f != first || o != offset; }
    @Override public boolean canScrollVertically(int d) { return d < 0 ? first > 0 || offset > 0 : adapter != null && getChildCount() > 0 && (getLastVisiblePosition() < adapter.getCount() - 1 || getChildAt(getChildCount() - 1).getBottom() > getHeight() - getPaddingBottom()); }
    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (dividerH <= 0) return;
        Paint p = new Paint();
        p.setColor(0x1f808a8e);
        for (int i = 0; i < getChildCount() - 1; i++) c.drawRect(getPaddingLeft(), getChildAt(i).getBottom(), getWidth() - getPaddingRight(), getChildAt(i).getBottom() + dividerH, p);
    }
    private int rowAt(float y) { for (int i = 0; i < getChildCount(); i++) if (y >= getChildAt(i).getTop() && y < getChildAt(i).getBottom()) return first + i; return -1; }
    private void press(boolean b) { View v = down < 0 ? null : getChildAt(down - first); if (v != null) { v.setPressed(b); if (v.getBackground() == null || v.getTag(android.R.id.background) != null) { v.setTag(android.R.id.background, true); v.setBackgroundColor(b ? 0x22808a8e : 0); } } }
    private void begin(MotionEvent e) { startY = lastY = e.getY(); lastT = e.getEventTime(); velocity = 0; dragging = longFired = false; down = -1; }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) begin(e);
        else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(e.getY() - startY) > dp(8)) { lastY = e.getY(); return dragging = true; }
        return false;
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> { begin(e); down = rowAt(e.getY()); press(true); if (itemLong != null) postDelayed(longPress, 500); }
            case MotionEvent.ACTION_MOVE -> {
                if (!dragging && Math.abs(e.getY() - startY) > dp(8)) { dragging = true; removeCallbacks(longPress); press(false); down = -1; }
                if (dragging) {
                    float dy = lastY - e.getY();
                    velocity = .6f * velocity + .4f * dy / Math.max(1, e.getEventTime() - lastT) * 16;
                    scroll(Math.round(dy));
                }
                lastY = e.getY();
                lastT = e.getEventTime();
            }
            case MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress);
                press(false);
                if (dragging) fling();
                else if (down >= 0 && !longFired && down < adapter.getCount() && adapter.isEnabled(down)) click(down);
                dragging = false;
                down = -1;
            }
            default -> { removeCallbacks(longPress); press(false); dragging = false; down = -1; }
        }
        return true;
    }
    private void click(int i) {
        if (choice != 0) setItemChecked(i, choice == CHOICE_MODE_SINGLE || !checked.contains(i));
        View v = getChildAt(i - first);
        if (itemClick != null) itemClick.onItemClick(this, v, i, adapter.getItemId(i));
    }
    public boolean performItemClick(View v, int i, long id) { click(i); return true; }
    private void fling() {
        if (Math.abs(velocity) < 1) return;
        if (scroll(Math.round(velocity))) Choreographer.getInstance().postFrameCallback(n -> { if (!dragging) fling(); });
        velocity *= .95f;
    }
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL) return false;
        velocity = 0;
        return scroll(Math.round(-e.getAxisValue(MotionEvent.AXIS_VSCROLL) * dp(64)));
    }
}

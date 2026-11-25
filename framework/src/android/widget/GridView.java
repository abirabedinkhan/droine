package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.database.DataSetObserver;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/** A scrolling grid with rows of one height; only visible cells exist. */
public class GridView extends AbsListView {
    public static final int NO_STRETCH = 0, STRETCH_SPACING = 1, STRETCH_COLUMN_WIDTH = 2, STRETCH_SPACING_UNIFORM = 3, AUTO_FIT = -1;
    private static final int[] A = {android.R.attr.horizontalSpacing, android.R.attr.verticalSpacing, android.R.attr.columnWidth, android.R.attr.numColumns, android.R.attr.stretchMode};
    private ListAdapter adapter;
    private int gapX, gapY, cell, want = 1, columns = 1, stretch = STRETCH_COLUMN_WIDTH, rowH, scroll, first;
    private final java.util.HashMap<Integer, java.util.ArrayDeque<View>> scrap = new java.util.HashMap<>();
    private float startY, lastY, velocity;
    private long lastT;
    private boolean dragging;
    private final DataSetObserver observer = new DataSetObserver() {
        @Override public void onChanged() { showEmpty(); requestLayout(); }
        @Override public void onInvalidated() { onChanged(); }
    };
    public GridView(Context c) { this(c, null); }
    public GridView(Context c, AttributeSet a) { this(c, a, 0); }
    public GridView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public GridView(Context c, AttributeSet a, int d) {
        super(c, a, d);
        TypedArray t = c.obtainStyledAttributes(a, A, d, 0);
        gapX = t.getDimensionPixelOffset(0, 0);
        gapY = t.getDimensionPixelOffset(1, 0);
        cell = t.getDimensionPixelOffset(2, 0);
        want = t.getInt(3, 1);
        stretch = t.getInt(4, STRETCH_COLUMN_WIDTH);
        t.recycle();
    }
    public void setNumColumns(int n) { want = n; requestLayout(); }
    public int getNumColumns() { return columns; }
    public void setColumnWidth(int w) { cell = w; requestLayout(); }
    public int getColumnWidth() { return cell; }
    public void setHorizontalSpacing(int g) { gapX = g; requestLayout(); }
    public int getHorizontalSpacing() { return gapX; }
    public void setVerticalSpacing(int g) { gapY = g; requestLayout(); }
    public int getVerticalSpacing() { return gapY; }
    public void setStretchMode(int m) { stretch = m; requestLayout(); }
    public int getStretchMode() { return stretch; }
    public void setGravity(int g) {}
    @Override public ListAdapter getAdapter() { return adapter; }
    @Override public void setAdapter(ListAdapter a) {
        if (adapter != null) adapter.unregisterDataSetObserver(observer);
        removeAllViewsInLayout();
        scrap.clear();
        adapter = a;
        scroll = first = rowH = 0;
        checked.clear();
        if (a != null) a.registerDataSetObserver(observer);
        showEmpty();
        requestLayout();
    }
    private int rows() { return adapter == null ? 0 : (adapter.getCount() + columns - 1) / columns; }
    private int range() { return Math.max(0, rows() * (rowH + gapY) - gapY - (getHeight() - getPaddingTop() - getPaddingBottom())); }
    private int cellWidth(int room) {
        columns = want > 0 ? want : Math.max(1, (room + gapX) / Math.max(1, (cell > 0 ? cell : (int) dp(64)) + gapX));
        return stretch == NO_STRETCH && cell > 0 ? cell : Math.max(0, (room - gapX * (columns - 1)) / columns);
    }
    private View obtain(int i, int w) {
        int type = adapter.getItemViewType(i);
        var s = scrap.get(type);
        View v = adapter.getView(i, s == null ? null : s.poll(), this);
        if (v.getLayoutParams() == null) v.setLayoutParams(generateDefaultLayoutParams());
        if (v instanceof Checkable c && choice != 0) c.setChecked(checked.contains(i));
        v.setTag(android.R.id.list, type);
        ViewGroup.LayoutParams p = v.getLayoutParams();
        v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), p.height >= 0 ? MeasureSpec.makeMeasureSpec(p.height, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return v;
    }
    private void drop(View v) { scrap.computeIfAbsent((Integer) v.getTag(android.R.id.list), k -> new java.util.ArrayDeque<>()).add(v); }
    @Override protected void onMeasure(int ws, int hs) {
        int w = resolveSize(MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED ? (int) dp(240) : MeasureSpec.getSize(ws), ws);
        int cw = cellWidth(w - getPaddingLeft() - getPaddingRight());
        if (adapter != null && adapter.getCount() > 0) { View v = obtain(0, cw); rowH = v.getMeasuredHeight(); drop(v); }
        int all = rows() * (rowH + gapY) - (rows() > 0 ? gapY : 0) + getPaddingTop() + getPaddingBottom();
        // Like Android: one row when nothing limits the height.
        setMeasuredDimension(w, MeasureSpec.getMode(hs) == MeasureSpec.UNSPECIFIED ? Math.min(all, rowH + getPaddingTop() + getPaddingBottom()) : resolveSize(all, hs));
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) { fill(); scrolled(); }
    private void fill() {
        while (getChildCount() > 0) { View v = getChildAt(getChildCount() - 1); removeViewInLayout(v); drop(v); }
        if (adapter == null || rowH <= 0) return;
        scroll = Math.max(0, Math.min(range(), scroll));
        int cw = cellWidth(getWidth() - getPaddingLeft() - getPaddingRight()), step = rowH + gapY, row = scroll / step;
        first = row * columns;
        for (int i = first; i < adapter.getCount(); i++) {
            int y = getPaddingTop() + i / columns * step - scroll, x = getPaddingLeft() + i % columns * (cw + gapX);
            if (y >= getHeight()) break;
            View v = obtain(i, cw);
            addViewInLayout(v, -1, v.getLayoutParams(), true);
            v.layout(x, y, x + cw, y + v.getMeasuredHeight());
        }
        invalidate();
    }
    @Override public void scrollListBy(int d) { move(d); }
    private boolean move(int d) {
        int old = scroll;
        scroll = Math.max(0, Math.min(range(), scroll + d));
        if (scroll == old) return false;
        fill();
        scrolled();
        return true;
    }
    @Override public int getFirstVisiblePosition() { return first; }
    @Override public void setSelection(int i) { setSelectionFromTop(i, 0); }
    @Override public void setSelectionFromTop(int i, int y) { scroll = i / Math.max(1, columns) * (rowH + gapY) - y; requestLayout(); }
    @Override public int pointToPosition(int x, int y) {
        for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); if (x >= v.getLeft() && x < v.getRight() && y >= v.getTop() && y < v.getBottom()) return first + i; }
        return INVALID_POSITION;
    }
    @Override public boolean canScrollVertically(int d) { return d < 0 ? scroll > 0 : scroll < range(); }
    private void begin(MotionEvent e) { startY = lastY = e.getY(); lastT = e.getEventTime(); velocity = 0; dragging = false; }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) begin(e);
        else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(e.getY() - startY) > dp(8) && range() > 0) { lastY = e.getY(); return dragging = true; }
        return false;
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> begin(e);
            case MotionEvent.ACTION_MOVE -> {
                if (!dragging && Math.abs(e.getY() - startY) > dp(8)) dragging = true;
                if (dragging) {
                    float dy = lastY - e.getY();
                    velocity = .6f * velocity + .4f * dy / Math.max(1, e.getEventTime() - lastT) * 16;
                    move(Math.round(dy));
                }
                lastY = e.getY();
                lastT = e.getEventTime();
            }
            case MotionEvent.ACTION_UP -> {
                int i = pointToPosition((int) e.getX(), (int) e.getY());
                if (dragging) fling();
                else if (i >= 0 && adapter.isEnabled(i)) performItemClick(getChildAt(i - first), i, adapter.getItemId(i));
                dragging = false;
            }
            default -> dragging = false;
        }
        return true;
    }
    private void fling() {
        if (Math.abs(velocity) < 1 || !move(Math.round(velocity))) return;
        velocity *= .95f;
        Choreographer.getInstance().postFrameCallback(n -> { if (!dragging) fling(); });
    }
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL) return false;
        velocity = 0;
        return move(Math.round(-e.getAxisValue(MotionEvent.AXIS_VSCROLL) * dp(64)));
    }
}

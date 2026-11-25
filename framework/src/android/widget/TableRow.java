package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/** Cells of one row of a table. */
public class TableRow extends LinearLayout {
    private static final int[] LPA = {android.R.attr.layout_column, android.R.attr.layout_span};
    private int[] widths;
    public static class LayoutParams extends LinearLayout.LayoutParams {
        public int column = -1, span = 1;
        public LayoutParams() { super(-1, -2); }
        public LayoutParams(int column) { this(); this.column = column; }
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, float weight) { super(w, h, weight); }
        public LayoutParams(ViewGroup.LayoutParams p) { super(p); }
        public LayoutParams(ViewGroup.MarginLayoutParams p) { super(p); }
        public LayoutParams(Context c, AttributeSet a) {
            super(c, a);
            TypedArray t = c.obtainStyledAttributes(a, LPA);
            column = t.getInt(0, -1);
            span = Math.max(1, t.getInt(1, 1));
            t.recycle();
        }
    }
    public TableRow(Context c) { super(c); }
    public TableRow(Context c, AttributeSet a) { super(c, a); }
    /** Column of every child, and the number of columns at the end. */
    private int[] places() {
        int[] at = new int[getChildCount() + 1];
        int next = 0;
        for (int i = 0; i < getChildCount(); i++) {
            LayoutParams p = (LayoutParams) getChildAt(i).getLayoutParams();
            if (getChildAt(i).getVisibility() == GONE) { at[i] = next; continue; }
            at[i] = p.column >= next ? p.column : next;
            next = at[i] + p.span;
        }
        at[at.length - 1] = next;
        return at;
    }
    int columns() { return places()[getChildCount()]; }
    /** Raises the column widths to what the cells want. */
    void widen(int[] to, int h) {
        int[] at = places();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            if (v.getVisibility() == GONE || p.span != 1) continue;
            int spec = p.width >= 0 ? MeasureSpec.makeMeasureSpec(p.width, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            v.measure(spec, p.height >= 0 ? MeasureSpec.makeMeasureSpec(p.height, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            to[at[i]] = Math.max(to[at[i]], v.getMeasuredWidth() + p.leftMargin + p.rightMargin);
        }
    }
    void setWidths(int[] w) { widths = w; }
    @Override protected void onMeasure(int w, int h) {
        if (widths == null) { super.onMeasure(w, h); return; }
        int[] at = places();
        int wide = 0, high = 0, padH = getPaddingTop() + getPaddingBottom();
        for (int c : widths) wide += c;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int cell = Math.max(0, width(at[i], p.span) - p.leftMargin - p.rightMargin);
            // Cells with a size of their own keep it.
            int ws = MeasureSpec.makeMeasureSpec(p.width >= 0 && p.gravity >= 0 ? Math.min(cell, p.width) : cell, MeasureSpec.EXACTLY);
            v.measure(ws, getChildMeasureSpec(h, padH + p.topMargin + p.bottomMargin, p.height));
            high = Math.max(high, v.getMeasuredHeight() + p.topMargin + p.bottomMargin);
        }
        setMeasuredDimension(resolveSize(wide + getPaddingLeft() + getPaddingRight(), w), resolveSize(Math.max(high + padH, getSuggestedMinimumHeight()), h));
    }
    private int width(int from, int span) {
        int s = 0;
        for (int i = from; i < from + span && i < widths.length; i++) s += widths[i];
        return s;
    }
    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
        if (widths == null) { super.onLayout(ch, l, t, r, b); return; }
        int[] at = places();
        int room = b - t - getPaddingTop() - getPaddingBottom();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int g = p.gravity >= 0 ? p.gravity : getGravity();
            int x = getPaddingLeft() + width(0, at[i]) + p.leftMargin + dev.droine.host.Place.h(g, width(at[i], p.span) - p.leftMargin - p.rightMargin, v.getMeasuredWidth());
            int y = getPaddingTop() + p.topMargin + dev.droine.host.Place.v(g, room - p.topMargin - p.bottomMargin, v.getMeasuredHeight());
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
        }
    }
    public int getVirtualChildCount() { return columns(); }
    public View getVirtualChildAt(int c) {
        int[] at = places();
        for (int i = 0; i < getChildCount(); i++) if (at[i] == c) return getChildAt(i);
        return null;
    }
    @Override protected LinearLayout.LayoutParams generateDefaultLayoutParams() { return new LayoutParams(); }
    @Override public LinearLayout.LayoutParams generateLayoutParams(AttributeSet a) { return new LayoutParams(getContext(), a); }
    @Override protected LinearLayout.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); }
    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }
}

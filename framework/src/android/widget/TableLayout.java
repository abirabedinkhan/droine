package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.util.SparseBooleanArray;
import android.view.View;
import android.view.ViewGroup;

/** Rows whose cells share column widths. */
public class TableLayout extends LinearLayout {
    private static final int[] A = {android.R.attr.stretchColumns, android.R.attr.shrinkColumns, android.R.attr.collapseColumns};
    private final SparseBooleanArray stretch = new SparseBooleanArray(), shrink = new SparseBooleanArray(), collapsed = new SparseBooleanArray();
    private boolean stretchAll, shrinkAll;
    public static class LayoutParams extends LinearLayout.LayoutParams {
        public LayoutParams() { super(-1, -2); }
        public LayoutParams(int w, int h) { super(-1, h); }
        public LayoutParams(int w, int h, float weight) { super(-1, h, weight); }
        public LayoutParams(Context c, AttributeSet a) { super(c, a); width = -1; }
        public LayoutParams(ViewGroup.LayoutParams p) { super(p); width = -1; }
        public LayoutParams(ViewGroup.MarginLayoutParams p) { super(p); width = -1; }
    }
    public TableLayout(Context c) { super(c); setOrientation(VERTICAL); }
    public TableLayout(Context c, AttributeSet a) {
        super(c, a);
        TypedArray t = c.obtainStyledAttributes(a, A);
        String s = t.getString(0), k = t.getString(1);
        if (s != null) { stretchAll = s.trim().equals("*"); parse(s, stretch); }
        if (k != null) { shrinkAll = k.trim().equals("*"); parse(k, shrink); }
        if (t.getString(2) != null) parse(t.getString(2), collapsed);
        t.recycle();
        setOrientation(VERTICAL);
    }
    private static void parse(String s, SparseBooleanArray to) {
        for (String n : s.split(",")) if (n.trim().matches("\\d{1,4}")) to.put(Integer.parseInt(n.trim()), true);
    }
    public void setStretchAllColumns(boolean b) { stretchAll = b; requestLayout(); }
    public boolean isStretchAllColumns() { return stretchAll; }
    public void setShrinkAllColumns(boolean b) { shrinkAll = b; requestLayout(); }
    public boolean isShrinkAllColumns() { return shrinkAll; }
    public void setColumnStretchable(int i, boolean b) { stretch.put(i, b); requestLayout(); }
    public boolean isColumnStretchable(int i) { return stretchAll || stretch.get(i); }
    public void setColumnShrinkable(int i, boolean b) { shrink.put(i, b); requestLayout(); }
    public boolean isColumnShrinkable(int i) { return shrinkAll || shrink.get(i); }
    public void setColumnCollapsed(int i, boolean b) { collapsed.put(i, b); requestLayout(); }
    public boolean isColumnCollapsed(int i) { return collapsed.get(i); }

    @Override protected void onMeasure(int w, int h) {
        int n = 0;
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) instanceof TableRow r && r.getVisibility() != GONE) n = Math.max(n, r.columns());
        int[] widths = new int[n];
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) instanceof TableRow r && r.getVisibility() != GONE) r.widen(widths, h);
        int total = 0, room = MeasureSpec.getSize(w) - getPaddingLeft() - getPaddingRight();
        for (int i = 0; i < n; i++) {
            if (collapsed.get(i)) widths[i] = 0;
            total += widths[i];
        }
        if (MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) {
            if (total > room) share(widths, room - total, shrink, shrinkAll);
            else if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY || stretchAll || stretch.size() > 0) share(widths, room - total, stretch, stretchAll);
        }
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) instanceof TableRow r) { r.setWidths(widths); r.forceLayout(); }
        super.onMeasure(w, h);
    }
    /** Spreads a surplus or a shortage over some of the columns. */
    private void share(int[] widths, int extra, SparseBooleanArray of, boolean all) {
        int k = 0;
        for (int i = 0; i < widths.length; i++) if ((all || of.get(i)) && !collapsed.get(i)) k++;
        for (int i = 0; i < widths.length && k > 0; i++) {
            if (!(all || of.get(i)) || collapsed.get(i)) continue;
            int part = extra / k--;
            extra -= part;
            widths[i] = Math.max(0, widths[i] + part);
        }
    }
    @Override protected LinearLayout.LayoutParams generateDefaultLayoutParams() { return new LayoutParams(); }
    @Override public LinearLayout.LayoutParams generateLayoutParams(AttributeSet a) { return new LayoutParams(getContext(), a); }
    @Override protected LinearLayout.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); }
    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }
}

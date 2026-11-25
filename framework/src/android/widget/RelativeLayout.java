package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

public class RelativeLayout extends ViewGroup {
    public static final int TRUE = -1, LEFT_OF = 0, RIGHT_OF = 1, ABOVE = 2, BELOW = 3, ALIGN_BASELINE = 4, ALIGN_LEFT = 5, ALIGN_TOP = 6, ALIGN_RIGHT = 7, ALIGN_BOTTOM = 8, ALIGN_PARENT_LEFT = 9, ALIGN_PARENT_TOP = 10, ALIGN_PARENT_RIGHT = 11,
        ALIGN_PARENT_BOTTOM = 12, CENTER_IN_PARENT = 13, CENTER_HORIZONTAL = 14, CENTER_VERTICAL = 15, START_OF = 16, END_OF = 17, ALIGN_START = 18, ALIGN_END = 19, ALIGN_PARENT_START = 20, ALIGN_PARENT_END = 21;
    private static final int[] A = {android.R.attr.layout_toLeftOf, android.R.attr.layout_toRightOf, android.R.attr.layout_above, android.R.attr.layout_below, android.R.attr.layout_alignBaseline, android.R.attr.layout_alignLeft, android.R.attr.layout_alignTop,
        android.R.attr.layout_alignRight, android.R.attr.layout_alignBottom, android.R.attr.layout_alignParentLeft, android.R.attr.layout_alignParentTop, android.R.attr.layout_alignParentRight, android.R.attr.layout_alignParentBottom, android.R.attr.layout_centerInParent,
        android.R.attr.layout_centerHorizontal, android.R.attr.layout_centerVertical, android.R.attr.layout_toStartOf, android.R.attr.layout_toEndOf, android.R.attr.layout_alignStart, android.R.attr.layout_alignEnd, android.R.attr.layout_alignParentStart, android.R.attr.layout_alignParentEnd};
    public static class LayoutParams extends MarginLayoutParams {
        final int[] rules = new int[22];
        int l, t, r, b;
        public boolean alignWithParent;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(ViewGroup.LayoutParams p) { super(p); }
        public LayoutParams(ViewGroup.MarginLayoutParams p) { super(p); }
        public LayoutParams(LayoutParams p) { super((ViewGroup.MarginLayoutParams) p); System.arraycopy(p.rules, 0, rules, 0, 22); alignWithParent = p.alignWithParent; }
        public int[] getRules() { return rules; }
        public LayoutParams(Context c, AttributeSet a) {
            super(c, a);
            TypedArray x = c.obtainStyledAttributes(a, A);
            for (int i = 0; i < 22; i++) rules[i] = i >= 9 && i <= 15 || i >= 20 ? x.getBoolean(i, false) ? TRUE : 0 : x.getResourceId(i, 0);
            TypedArray y = c.obtainStyledAttributes(a, new int[] {android.R.attr.layout_alignWithParentIfMissing});
            alignWithParent = y.getBoolean(0, false);
            y.recycle();
            x.recycle();
        }
        public void addRule(int v) { rules[v] = TRUE; }
        public void addRule(int v, int s) { rules[v] = s; }
        public void removeRule(int v) { rules[v] = 0; }
        public int getRule(int v) { return rules[v]; }
        int rule(int a, int b) { return rules[a] != 0 ? rules[a] : rules[b]; }
    }
    public RelativeLayout(Context c) { super(c); }
    public RelativeLayout(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public RelativeLayout(Context c, AttributeSet a) { super(c, a); }
    public RelativeLayout(Context c, AttributeSet a, int d) { super(c, a, d); }
    @Override protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-2, -2); }
    @Override public LayoutParams generateLayoutParams(AttributeSet a) { return new LayoutParams(getContext(), a); }
    @Override protected LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); }
    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }

    private View child(int id) {
        if (id > 0) for (int i = 0; i < getChildCount(); i++) if (getChildAt(i).getId() == id) return getChildAt(i);
        return null;
    }
    /** What a rule refers to. The place of a hidden view is taken by what the same rule of it refers to. */
    private LayoutParams ref(LayoutParams p, int rule, int alt, java.util.Set<View> done, int w, int h, int ws, int hs) {
        View v = child(p.rule(rule, alt));
        for (int n = getChildCount(); v != null && v.getVisibility() == GONE; n--) v = n <= 0 ? null : child(((LayoutParams) v.getLayoutParams()).rule(rule, alt));
        if (v == null) return null;
        place(v, done, w, h, ws, hs);
        return (LayoutParams) v.getLayoutParams();
    }
    private static final int NONE = Integer.MIN_VALUE;
    /** Resolves one child, its dependencies first. */
    private void place(View v, java.util.Set<View> done, int w, int h, int ws, int hs) {
        if (!done.add(v)) return;
        LayoutParams p = (LayoutParams) v.getLayoutParams(), o;
        int l = NONE, r = NONE, t = NONE, b = NONE;
        int pl = getPaddingLeft() + p.leftMargin, pr = w - getPaddingRight() - p.rightMargin, pt = getPaddingTop() + p.topMargin, pb = h - getPaddingBottom() - p.bottomMargin;
        boolean miss = p.alignWithParent;
        if (p.rule(ALIGN_PARENT_LEFT, ALIGN_PARENT_START) != 0) l = pl;
        else if ((o = ref(p, ALIGN_LEFT, ALIGN_START, done, w, h, ws, hs)) != null) l = o.l + p.leftMargin;
        else if ((o = ref(p, RIGHT_OF, END_OF, done, w, h, ws, hs)) != null) l = o.r + o.rightMargin + p.leftMargin;
        else if (miss && (p.rule(RIGHT_OF, END_OF) != 0 || p.rule(ALIGN_LEFT, ALIGN_START) != 0)) l = pl;
        if (p.rule(ALIGN_PARENT_RIGHT, ALIGN_PARENT_END) != 0) r = pr;
        else if ((o = ref(p, ALIGN_RIGHT, ALIGN_END, done, w, h, ws, hs)) != null) r = o.r - p.rightMargin;
        else if ((o = ref(p, LEFT_OF, START_OF, done, w, h, ws, hs)) != null) r = o.l - o.leftMargin - p.rightMargin;
        else if (miss && (p.rule(LEFT_OF, START_OF) != 0 || p.rule(ALIGN_RIGHT, ALIGN_END) != 0)) r = pr;
        if (p.rules[ALIGN_PARENT_TOP] != 0) t = pt;
        else if ((o = ref(p, ALIGN_TOP, ALIGN_TOP, done, w, h, ws, hs)) != null) t = o.t + p.topMargin;
        else if ((o = ref(p, BELOW, BELOW, done, w, h, ws, hs)) != null) t = o.b + o.bottomMargin + p.topMargin;
        else if ((o = ref(p, ALIGN_BASELINE, ALIGN_BASELINE, done, w, h, ws, hs)) != null) t = o.t + p.topMargin;
        else if (miss && (p.rules[BELOW] != 0 || p.rules[ALIGN_TOP] != 0)) t = pt;
        if (p.rules[ALIGN_PARENT_BOTTOM] != 0) b = pb;
        else if ((o = ref(p, ALIGN_BOTTOM, ALIGN_BOTTOM, done, w, h, ws, hs)) != null) b = o.b - p.bottomMargin;
        else if ((o = ref(p, ABOVE, ABOVE, done, w, h, ws, hs)) != null) b = o.t - o.topMargin - p.bottomMargin;
        else if (miss && (p.rules[ABOVE] != 0 || p.rules[ALIGN_BOTTOM] != 0)) b = pb;
        v.measure(spec(l, r, p.width, w, p.leftMargin + getPaddingLeft(), p.rightMargin + getPaddingRight()), spec(t, b, p.height, h, p.topMargin + getPaddingTop(), p.bottomMargin + getPaddingBottom()));
        int mw = v.getMeasuredWidth(), mh = v.getMeasuredHeight();
        boolean ch = p.rules[CENTER_HORIZONTAL] != 0 || p.rules[CENTER_IN_PARENT] != 0, cv = p.rules[CENTER_VERTICAL] != 0 || p.rules[CENTER_IN_PARENT] != 0;
        p.l = l != NONE ? l : r != NONE ? r - mw : ch ? (w - mw) / 2 : getPaddingLeft() + p.leftMargin;
        p.t = t != NONE ? t : b != NONE ? b - mh : cv ? (h - mh) / 2 : getPaddingTop() + p.topMargin;
        p.r = p.l + mw;
        p.b = p.t + mh;
    }
    /** Stands for a side without limit. */
    private static final int FREE = 1 << 20;
    private static int spec(int a, int b, int dim, int size, int before, int after) {
        if (a != NONE && b != NONE && dim < 0 && size != FREE) return MeasureSpec.makeMeasureSpec(Math.max(0, b - a), MeasureSpec.EXACTLY);
        if (dim >= 0) return MeasureSpec.makeMeasureSpec(dim, MeasureSpec.EXACTLY);
        // Without a limit a child takes its natural size; the second pass stretches it.
        if (size == FREE) return MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int room = Math.max(0, (b != NONE ? b : size - after) - (a != NONE ? a : before));
        return MeasureSpec.makeMeasureSpec(room, dim == -1 ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST);
    }
    private void pass(int w, int h, int ws, int hs) {
        java.util.Set<View> done = new java.util.HashSet<>();
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i).getVisibility() != GONE) place(getChildAt(i), done, w, h, ws, hs);
    }
    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getMode(ws) == 0 ? FREE : MeasureSpec.getSize(ws), h = MeasureSpec.getMode(hs) == 0 ? FREE : MeasureSpec.getSize(hs);
        pass(w, h, ws, hs);
        int mw = 0, mh = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            // Edges tied to the far side of the parent do not add to a wrapped size.
            boolean far = p.rule(ALIGN_PARENT_RIGHT, ALIGN_PARENT_END) != 0 || p.rules[CENTER_HORIZONTAL] != 0 || p.rules[CENTER_IN_PARENT] != 0 || w == FREE && p.r > FREE / 4;
            boolean low = p.rules[ALIGN_PARENT_BOTTOM] != 0 || p.rules[CENTER_VERTICAL] != 0 || p.rules[CENTER_IN_PARENT] != 0 || h == FREE && p.b > FREE / 4;
            mw = Math.max(mw, (far ? v.getMeasuredWidth() + p.leftMargin + getPaddingLeft() : p.r) + p.rightMargin + getPaddingRight());
            mh = Math.max(mh, (low ? v.getMeasuredHeight() + p.topMargin + getPaddingTop() : p.b) + p.bottomMargin + getPaddingBottom());
        }
        int rw = resolveSize(Math.max(mw, getSuggestedMinimumWidth()), ws), rh = resolveSize(Math.max(mh, getSuggestedMinimumHeight()), hs);
        if (rw != w || rh != h) pass(rw, rh, ws, hs);
        setMeasuredDimension(rw, rh);
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            if (v.getVisibility() != GONE) v.layout(p.l, p.t, p.r, p.b);
        }
    }
}

package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

public class LinearLayout extends ViewGroup {
    public static final int HORIZONTAL = 0, VERTICAL = 1, SHOW_DIVIDER_NONE = 0, SHOW_DIVIDER_MIDDLE = 2;
    private static final int[] A = {android.R.attr.orientation, android.R.attr.gravity, android.R.attr.weightSum, android.R.attr.divider, android.R.attr.showDividers};
    private static final int[] LPA = {android.R.attr.layout_gravity, android.R.attr.layout_weight};
    public static class LayoutParams extends MarginLayoutParams {
        public float weight;
        public int gravity = -1;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, float weight) { super(w, h); this.weight = weight; }
        public LayoutParams(ViewGroup.LayoutParams p) { super(p); if (p instanceof LayoutParams l) { weight = l.weight; gravity = l.gravity; } }
        public LayoutParams(Context c, AttributeSet a) {
            super(c, a);
            TypedArray t = c.obtainStyledAttributes(a, LPA);
            gravity = t.getInt(0, -1);
            weight = t.getFloat(1, 0);
        }
    }
    private int orientation, gravity = Gravity.TOP | Gravity.LEFT, dividers;
    private float weightSum;
    private Drawable divider;
    public LinearLayout(Context c) { super(c); }
    public LinearLayout(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public LinearLayout(Context c, AttributeSet a) { this(c, a, 0); }
    public LinearLayout(Context c, AttributeSet a, int d) {
        super(c, a, d);
        TypedArray t = c.obtainStyledAttributes(a, A, d, 0);
        orientation = t.getInt(0, 0);
        gravity = t.getInt(1, gravity);
        weightSum = t.getFloat(2, 0);
        divider = t.getDrawable(3);
        dividers = t.getInt(4, 0);
    }
    public void setOrientation(int o) { orientation = o; requestLayout(); }
    public int getOrientation() { return orientation; }
    public void setGravity(int g) { gravity = g; requestLayout(); }
    public int getGravity() { return gravity; }
    public void setWeightSum(float w) { weightSum = w; }
    public void setBaselineAligned(boolean b) {}
    public void setDividerDrawable(Drawable d) { divider = d; requestLayout(); }
    public void setShowDividers(int d) { dividers = d; requestLayout(); }
    @Override protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(orientation == VERTICAL ? -1 : -2, -2); }
    @Override public LayoutParams generateLayoutParams(AttributeSet a) { return new LayoutParams(getContext(), a); }
    @Override protected LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); }
    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }
    private int gap() { return divider == null || (dividers & SHOW_DIVIDER_MIDDLE) == 0 ? 0 : Math.max(0, orientation == VERTICAL ? divider.getIntrinsicHeight() : divider.getIntrinsicWidth()); }

    private static int cross(View v, LayoutParams p, boolean vert) { return vert ? v.getMeasuredWidth() + p.leftMargin + p.rightMargin : v.getMeasuredHeight() + p.topMargin + p.bottomMargin; }
    @Override protected void onMeasure(int w, int h) {
        boolean vert = orientation == VERTICAL;
        int main = vert ? h : w, cross = vert ? w : h;
        int mode = MeasureSpec.getMode(main);
        int used = vert ? getPaddingTop() + getPaddingBottom() : getPaddingLeft() + getPaddingRight(), base = used;
        int gap = gap(), shown = 0, maxCross = 0, altCross = 0;
        boolean allFill = true;
        float total = 0;
        boolean stretch = false;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            if (shown++ > 0) used += gap;
            int margins = vert ? p.topMargin + p.bottomMargin : p.leftMargin + p.rightMargin;
            int dim = vert ? p.height : p.width;
            total += p.weight;
            if (p.weight > 0 && dim == 0 && mode == MeasureSpec.EXACTLY) { used += margins; stretch = true; continue; }
            int keep = dim;
            if (p.weight > 0 && dim == 0) { if (vert) p.height = -2; else p.width = -2; }
            // With weights pending, siblings are measured against the full size, as AOSP does.
            int taken = total == 0 ? used - base : 0;
            measureChildWithMargins(v, w, vert ? 0 : taken, h, vert ? taken : 0);
            if (vert) p.height = keep; else p.width = keep;
            used += margins + (vert ? v.getMeasuredHeight() : v.getMeasuredWidth());
            maxCross = Math.max(maxCross, cross(v, p, vert));
            boolean fill = (vert ? p.width : p.height) == -1;
            allFill &= fill;
            altCross = Math.max(altCross, fill ? cross(v, p, vert) - (vert ? v.getMeasuredWidth() : v.getMeasuredHeight()) : cross(v, p, vert));
        }
        int size = resolveSize(Math.max(used, vert ? getSuggestedMinimumHeight() : getSuggestedMinimumWidth()), main);
        int left = size - used;
        if (total > 0 && (stretch || left != 0) && mode != MeasureSpec.UNSPECIFIED) {
            float sum = weightSum > 0 ? weightSum : total;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                LayoutParams p = (LayoutParams) v.getLayoutParams();
                if (v.getVisibility() == GONE || p.weight <= 0) continue;
                int share = Math.round(left * p.weight / sum);
                left -= share;
                sum -= p.weight;
                int dim = vert ? p.height : p.width;
                int len = Math.max(0, share + (dim == 0 && mode == MeasureSpec.EXACTLY ? 0 : vert ? v.getMeasuredHeight() : v.getMeasuredWidth()));
                int cs = vert ? getChildMeasureSpec(cross, getPaddingLeft() + getPaddingRight() + p.leftMargin + p.rightMargin, p.width) : getChildMeasureSpec(cross, getPaddingTop() + getPaddingBottom() + p.topMargin + p.bottomMargin, p.height);
                int ms = MeasureSpec.makeMeasureSpec(len, MeasureSpec.EXACTLY);
                v.measure(vert ? cs : ms, vert ? ms : cs);
                maxCross = Math.max(maxCross, cross(v, p, vert));
                boolean fill = (vert ? p.width : p.height) == -1;
                allFill &= fill;
                altCross = Math.max(altCross, fill ? cross(v, p, vert) - (vert ? v.getMeasuredWidth() : v.getMeasuredHeight()) : cross(v, p, vert));
            }
        }
        // Children that fill a wrapped axis do not widen it, unless there is nothing else.
        if (!allFill && MeasureSpec.getMode(cross) != MeasureSpec.EXACTLY) maxCross = altCross;
        maxCross += vert ? getPaddingLeft() + getPaddingRight() : getPaddingTop() + getPaddingBottom();
        int c = resolveSize(Math.max(maxCross, vert ? getSuggestedMinimumWidth() : getSuggestedMinimumHeight()), cross);
        setMeasuredDimension(vert ? c : size, vert ? size : c);
        if (MeasureSpec.getMode(cross) == MeasureSpec.EXACTLY) return;
        // match_parent on the cross axis of a wrap_content parent.
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            if (v.getVisibility() == GONE || (vert ? p.width : p.height) != -1) continue;
            int cs = MeasureSpec.makeMeasureSpec(Math.max(0, c - (vert ? getPaddingLeft() + getPaddingRight() + p.leftMargin + p.rightMargin : getPaddingTop() + getPaddingBottom() + p.topMargin + p.bottomMargin)), MeasureSpec.EXACTLY);
            int ms = MeasureSpec.makeMeasureSpec(vert ? v.getMeasuredHeight() : v.getMeasuredWidth(), MeasureSpec.EXACTLY);
            v.measure(vert ? cs : ms, vert ? ms : cs);
        }
    }

    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
        boolean vert = orientation == VERTICAL;
        int gap = gap(), total = 0, shown = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            total += (shown++ > 0 ? gap : 0) + (vert ? v.getMeasuredHeight() + p.topMargin + p.bottomMargin : v.getMeasuredWidth() + p.leftMargin + p.rightMargin);
        }
        int rw = r - l - getPaddingLeft() - getPaddingRight(), rh = b - t - getPaddingTop() - getPaddingBottom();
        int pos = vert ? getPaddingTop() + dev.droine.host.Place.v(gravity, rh, total) : getPaddingLeft() + dev.droine.host.Place.h(gravity, rw, total);
        shown = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            if (shown++ > 0) pos += gap;
            int w = v.getMeasuredWidth(), h = v.getMeasuredHeight(), x, y;
            int g = p.gravity >= 0 ? p.gravity : gravity;
            if (vert) {
                x = getPaddingLeft() + p.leftMargin + dev.droine.host.Place.h(g, rw - p.leftMargin - p.rightMargin, w);
                y = pos + p.topMargin;
                pos = y + h + p.bottomMargin;
            } else {
                x = pos + p.leftMargin;
                y = getPaddingTop() + p.topMargin + dev.droine.host.Place.v(g, rh - p.topMargin - p.bottomMargin, h);
                pos = x + w + p.rightMargin;
            }
            v.layout(x, y, x + w, y + h);
        }
    }
    @Override protected void onDraw(Canvas c) {
        int gap = gap();
        if (gap == 0) return;
        View prev = null;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            if (prev != null) {
                if (orientation == VERTICAL) divider.setBounds(getPaddingLeft(), v.getTop() - gap, getWidth() - getPaddingRight(), v.getTop());
                else divider.setBounds(v.getLeft() - gap, getPaddingTop(), v.getLeft(), getHeight() - getPaddingBottom());
                divider.draw(c);
            }
            prev = v;
        }
    }
    public void setHorizontalGravity(int g) { setGravity(getGravity() & ~Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK | g & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK); }
    public void setVerticalGravity(int g) { setGravity(getGravity() & ~Gravity.VERTICAL_GRAVITY_MASK | g & Gravity.VERTICAL_GRAVITY_MASK); }
}

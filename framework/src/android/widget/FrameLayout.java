package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

public class FrameLayout extends ViewGroup {
    private static final int[] LG = {android.R.attr.layout_gravity};
    public static class LayoutParams extends MarginLayoutParams {
        public int gravity = -1;
        public LayoutParams(int w, int h) { super(w, h); }
        public LayoutParams(int w, int h, int g) { super(w, h); gravity = g; }
        public LayoutParams(ViewGroup.LayoutParams p) { super(p); if (p instanceof LayoutParams f) gravity = f.gravity; }
        public LayoutParams(Context c, AttributeSet a) { super(c, a); gravity = c.obtainStyledAttributes(a, LG).getInt(0, -1); }
    }
    /** As AOSP names it: subclasses such as ViewAnimator set it directly. */
    boolean mMeasureAllChildren;
    /** Gone children count towards the size too, as for ViewAnimator's pages. */
    public void setMeasureAllChildren(boolean b) { mMeasureAllChildren = b; }
    public boolean getMeasureAllChildren() { return mMeasureAllChildren; }
    @Deprecated public boolean getConsiderGoneChildrenWhenMeasuring() { return mMeasureAllChildren; }
    public FrameLayout(Context c) { super(c); }
    public FrameLayout(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public FrameLayout(Context c, AttributeSet a) { this(c, a, 0); }
    public FrameLayout(Context c, AttributeSet a, int d) {
        super(c, a, d);
        TypedArray t = c.obtainStyledAttributes(a, new int[] {android.R.attr.measureAllChildren}, d, 0);
        mMeasureAllChildren = t.getBoolean(0, false);
        t.recycle();
    }
    @Override protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-1, -1); }
    @Override public LayoutParams generateLayoutParams(AttributeSet a) { return new LayoutParams(getContext(), a); }
    @Override protected LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); }
    @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }
    @Override protected void onMeasure(int w, int h) {
        int mw = 0, mh = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE && !mMeasureAllChildren) continue;
            measureChildWithMargins(v, w, 0, h, 0);
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            mw = Math.max(mw, v.getMeasuredWidth() + p.leftMargin + p.rightMargin);
            mh = Math.max(mh, v.getMeasuredHeight() + p.topMargin + p.bottomMargin);
        }
        mw = Math.max(mw + getPaddingLeft() + getPaddingRight(), getSuggestedMinimumWidth());
        mh = Math.max(mh + getPaddingTop() + getPaddingBottom(), getSuggestedMinimumHeight());
        setMeasuredDimension(resolveSize(mw, w), resolveSize(mh, h));
        // Children that match a wrap_content parent need its final size.
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            boolean fw = p.width == -1 && MeasureSpec.getMode(w) != MeasureSpec.EXACTLY, fh = p.height == -1 && MeasureSpec.getMode(h) != MeasureSpec.EXACTLY;
            if (v.getVisibility() == GONE || !fw && !fh) continue;
            measureChildWithMargins(v, fw ? MeasureSpec.makeMeasureSpec(getMeasuredWidth(), MeasureSpec.EXACTLY) : w, 0, fh ? MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY) : h, 0);
        }
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        int rw = r - l - getPaddingLeft() - getPaddingRight(), rh = b - t - getPaddingTop() - getPaddingBottom();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int g = p.gravity == -1 ? Gravity.TOP | Gravity.LEFT : p.gravity, w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
            int x = getPaddingLeft() + p.leftMargin + dev.droine.host.Place.h(g, rw - p.leftMargin - p.rightMargin, w), y = getPaddingTop() + p.topMargin + dev.droine.host.Place.v(g, rh - p.topMargin - p.bottomMargin, h);
            v.layout(x, y, x + w, y + h);
        }
    }
}

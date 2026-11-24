package android.graphics.drawable;

import android.graphics.*;

public class InsetDrawable extends DrawableWrapper {
    private final int l, t, r, b;
    public InsetDrawable(Drawable d, int i) { this(d, i, i, i, i); }
    public InsetDrawable(Drawable d, float f) { this(d, 0); }
    public InsetDrawable(Drawable d, int l, int t, int r, int b) { super(d); this.l = l; this.t = t; this.r = r; this.b = b; }
    @Override protected void onBoundsChange(Rect x) { if (getDrawable() != null) getDrawable().setBounds(x.left + l, x.top + t, x.right - r, x.bottom - b); }
    @Override public int getIntrinsicWidth() { int w = super.getIntrinsicWidth(); return w < 0 ? w : w + l + r; }
    @Override public int getIntrinsicHeight() { int h = super.getIntrinsicHeight(); return h < 0 ? h : h + t + b; }
    @Override public boolean getPadding(Rect x) { super.getPadding(x); x.left += l; x.top += t; x.right += r; x.bottom += b; return (l | t | r | b) != 0; }
}

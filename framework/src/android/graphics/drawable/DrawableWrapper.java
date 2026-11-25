package android.graphics.drawable;

import android.content.res.ColorStateList;
import android.graphics.*;

public abstract class DrawableWrapper extends Drawable implements Drawable.Callback {
    private Drawable d;
    public DrawableWrapper(Drawable x) { setDrawable(x); }
    public void setDrawable(Drawable x) { d = x; if (x != null) { x.setCallback(this); x.setBounds(getBounds()); } }
    public Drawable getDrawable() { return d; }
    public void invalidateDrawable(Drawable x) { invalidateSelf(); }
    public void scheduleDrawable(Drawable x, Runnable r, long w) { scheduleSelf(r, w); }
    public void unscheduleDrawable(Drawable x, Runnable r) { unscheduleSelf(r); }
    @Override public void getOutline(Outline o) { if (d != null) d.getOutline(o); else o.setEmpty(); }
    @Override public void draw(Canvas c) { if (d != null) d.draw(c); }
    @Override protected void onBoundsChange(Rect r) { if (d != null) d.setBounds(r); }
    @Override public void setAlpha(int a) { if (d != null) d.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { if (d != null) d.setColorFilter(f); }
    @Override public void setTintList(ColorStateList c) { if (d != null) d.setTintList(c); }
    @Override public boolean isStateful() { return d != null && d.isStateful(); }
    @Override protected boolean onStateChange(int[] s) { return d != null && d.setState(s); }
    @Override protected boolean onLevelChange(int l) { return d != null && d.setLevel(l); }
    @Override public int getIntrinsicWidth() { return d == null ? -1 : d.getIntrinsicWidth(); }
    @Override public int getIntrinsicHeight() { return d == null ? -1 : d.getIntrinsicHeight(); }
    @Override public boolean getPadding(Rect r) { return d != null && d.getPadding(r); }
}

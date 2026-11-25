package android.graphics.drawable;

import android.graphics.*;

public class ColorDrawable extends Drawable {
    private final Paint p = new Paint();
    public ColorDrawable() { p.setColor(0); }
    public ColorDrawable(int c) { p.setColor(c); }
    public int getColor() { return p.getColor(); }
    public void setColor(int c) { p.setColor(c); invalidateSelf(); }
    @Override public void draw(Canvas c) { if (p.getAlpha() != 0) c.drawRect(getBounds(), p); }
    @Override public void setAlpha(int a) { p.setAlpha(a); invalidateSelf(); }
    @Override public void setTintList(android.content.res.ColorStateList c) { if (c != null) p.setColor(c.getDefaultColor()); }
    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); invalidateSelf(); }
    @Override public int getAlpha() { return p.getAlpha(); }
    @Override Drawable copy() { ColorDrawable d = new ColorDrawable(p.getColor()); d.p.setColorFilter(p.getColorFilter()); return d; }
}

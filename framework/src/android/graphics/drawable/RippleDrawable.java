package android.graphics.drawable;

import android.content.res.ColorStateList;
import android.graphics.*;

/** A pressed-state overlay instead of an animated ripple. */
public class RippleDrawable extends LayerDrawable {
    public static final int RADIUS_AUTO = -1;
    private ColorStateList color;
    private final Drawable mask;
    public RippleDrawable(ColorStateList c, Drawable content, Drawable mask) { super(content == null ? new Drawable[0] : new Drawable[] {content}); color = c; this.mask = mask; }
    public void setColor(ColorStateList c) { color = c; invalidateSelf(); }
    public void setRadius(int r) {}
    public int getRadius() { return RADIUS_AUTO; }
    @Override public boolean isStateful() { return true; }
    @Override protected boolean onStateChange(int[] s) { super.onStateChange(s); return true; }
    @Override public void draw(Canvas c) {
        super.draw(c);
        for (int s : getState()) if (s == android.R.attr.state_pressed && color != null) {
            Paint p = new Paint();
            int k = color.getColorForState(getState(), color.getDefaultColor());
            p.setColor(k & 0xffffff | Math.min(k >>> 24, 60) << 24);
            c.drawRect(getBounds(), p);
        }
    }
}

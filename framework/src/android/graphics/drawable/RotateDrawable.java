package android.graphics.drawable;

import android.graphics.Canvas;

public class RotateDrawable extends DrawableWrapper {
    private float from, to = 360;
    public RotateDrawable() { super(null); }
    public void setFromDegrees(float f) { from = f; }
    public void setToDegrees(float f) { to = f; }
    @Override protected boolean onLevelChange(int l) { super.onLevelChange(l); invalidateSelf(); return true; }
    @Override public void draw(Canvas c) { c.save(); c.rotate(from + (to - from) * getLevel() / 10000f, getBounds().exactCenterX(), getBounds().exactCenterY()); super.draw(c); c.restore(); }
}

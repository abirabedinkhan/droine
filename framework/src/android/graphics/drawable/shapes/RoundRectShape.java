package android.graphics.drawable.shapes;

import android.graphics.*;

public class RoundRectShape extends RectShape {
    private final float[] outer;
    public RoundRectShape(float[] outer, RectF inset, float[] inner) { this.outer = outer; }
    @Override public void draw(Canvas c, Paint p) { if (outer == null) { super.draw(c, p); return; } Path q = new Path(); q.addRoundRect(rect(), outer, Path.Direction.CW); c.drawPath(q, p); }
}

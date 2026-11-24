package android.graphics.drawable.shapes;

import android.graphics.*;

public class PathShape extends Shape {
    private final Path p;
    private final float w, h;
    public PathShape(Path p, float w, float h) { this.p = p; this.w = w; this.h = h; }
    @Override public void draw(Canvas c, Paint q) { c.save(); c.scale(getWidth() / w, getHeight() / h); c.drawPath(p, q); c.restore(); }
}

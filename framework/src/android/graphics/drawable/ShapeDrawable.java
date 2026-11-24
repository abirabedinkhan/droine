package android.graphics.drawable;

import android.graphics.*;
import android.graphics.drawable.shapes.Shape;

public class ShapeDrawable extends Drawable {
    private Shape shape;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int w = -1, h = -1;
    private Rect pad;
    public ShapeDrawable() {}
    public ShapeDrawable(Shape s) { shape = s; }
    public Shape getShape() { return shape; }
    public void setShape(Shape s) { shape = s; onBoundsChange(getBounds()); }
    public Paint getPaint() { return paint; }
    public void setIntrinsicWidth(int n) { w = n; }
    public void setIntrinsicHeight(int n) { h = n; }
    public void setPadding(int l, int t, int r, int b) { pad = new Rect(l, t, r, b); }
    public void setPadding(Rect r) { pad = r; }
    @Override public int getIntrinsicWidth() { return w; }
    @Override public int getIntrinsicHeight() { return h; }
    @Override public boolean getPadding(Rect r) { if (pad == null) return super.getPadding(r); r.set(pad); return true; }
    @Override protected void onBoundsChange(Rect r) { if (shape != null) shape.resize(r.width(), r.height()); }
    @Override public void setAlpha(int a) { paint.setAlpha(a); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter f) {}
    protected void onDraw(Shape s, Canvas c, Paint p) { s.draw(c, p); }
    @Override public void draw(Canvas c) {
        Rect r = getBounds();
        if (shape == null) { c.drawRect(r, paint); return; }
        c.save();
        c.translate(r.left, r.top);
        onDraw(shape, c, paint);
        c.restore();
    }
}

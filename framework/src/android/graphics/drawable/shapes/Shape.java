package android.graphics.drawable.shapes;

import android.graphics.*;

public abstract class Shape implements Cloneable {
    private float w, h;
    public final float getWidth() { return w; }
    public final float getHeight() { return h; }
    public abstract void draw(Canvas c, Paint p);
    public final void resize(float a, float b) { if (w != a || h != b) { w = Math.max(0, a); h = Math.max(0, b); onResize(w, h); } }
    protected void onResize(float a, float b) {}
    public boolean hasAlpha() { return true; }
    public void getOutline(Outline o) {}
    @Override public Shape clone() throws CloneNotSupportedException { return (Shape) super.clone(); }
}

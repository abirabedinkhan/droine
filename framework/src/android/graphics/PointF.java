package android.graphics;

public class PointF {
    public float x, y;
    public PointF() {}
    public PointF(float x, float y) { set(x, y); }
    public final void set(float x, float y) { this.x = x; this.y = y; }
    public final float length() { return (float) Math.hypot(x, y); }
    public PointF(Point p) { set(p.x, p.y); }
    public PointF(PointF p) { set(p.x, p.y); }
    public final void set(PointF p) { set(p.x, p.y); }
    public final void negate() { x = -x; y = -y; }
    public final void offset(float dx, float dy) { x += dx; y += dy; }
    public final boolean equals(float x, float y) { return this.x == x && this.y == y; }
    @Override public boolean equals(Object o) { return o instanceof PointF p && Float.compare(p.x, x) == 0 && Float.compare(p.y, y) == 0; }
    @Override public int hashCode() { return 31 * Float.hashCode(x) + Float.hashCode(y); }
    @Override public String toString() { return "PointF(" + x + ", " + y + ")"; }
    public static float length(float x, float y) { return (float) Math.hypot(x, y); }
}

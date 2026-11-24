package android.graphics;

public class RectF {
    public float left, top, right, bottom;
    public RectF() {}
    public RectF(float l, float t, float r, float b) { set(l, t, r, b); }
    public RectF(RectF o) { if (o != null) set(o); }
    public RectF(Rect o) { set(o.left, o.top, o.right, o.bottom); }
    public void set(float l, float t, float r, float b) { left = l; top = t; right = r; bottom = b; }
    public void set(RectF o) { set(o.left, o.top, o.right, o.bottom); }
    public void set(Rect o) { set(o.left, o.top, o.right, o.bottom); }
    public final float width() { return right - left; }
    public final float height() { return bottom - top; }
    public final float centerX() { return (left + right) * .5f; }
    public final float centerY() { return (top + bottom) * .5f; }
    public final boolean isEmpty() { return left >= right || top >= bottom; }
    public boolean contains(float x, float y) { return x >= left && x < right && y >= top && y < bottom; }
    public void offset(float x, float y) { left += x; right += x; top += y; bottom += y; }
    public void inset(float x, float y) { left += x; right -= x; top += y; bottom -= y; }
    public static boolean intersects(RectF a, RectF b) { return a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom; }
    public boolean intersect(RectF r) { if (!intersects(this, r)) return false; set(Math.max(left, r.left), Math.max(top, r.top), Math.min(right, r.right), Math.min(bottom, r.bottom)); return true; }
    public boolean contains(RectF r) { return left <= r.left && top <= r.top && right >= r.right && bottom >= r.bottom; }
    public boolean intersect(float l, float t, float r, float b) { return intersect(new RectF(l, t, r, b)); }
    public void offsetTo(float x, float y) { right += x - left; bottom += y - top; left = x; top = y; }
    public void round(Rect r) { r.set(Math.round(left), Math.round(top), Math.round(right), Math.round(bottom)); }
    public void roundOut(Rect r) { r.set((int) Math.floor(left), (int) Math.floor(top), (int) Math.ceil(right), (int) Math.ceil(bottom)); }
    public void setEmpty() { set(0, 0, 0, 0); }
    public void sort() { if (left > right) { float t = left; left = right; right = t; } if (top > bottom) { float t = top; top = bottom; bottom = t; } }
    public void union(float x, float y) { union(new RectF(x, y, x, y)); }
    public void union(RectF r) { set(Math.min(left, r.left), Math.min(top, r.top), Math.max(right, r.right), Math.max(bottom, r.bottom)); }
    @Override public boolean equals(Object o) { return o instanceof RectF r && r.left == left && r.top == top && r.right == right && r.bottom == bottom; }
    @Override public int hashCode() { return java.util.Objects.hash(left, top, right, bottom); }
}

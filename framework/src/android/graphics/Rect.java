package android.graphics;

public final class Rect {
    public int left, top, right, bottom;
    public Rect() {}
    public Rect(int l, int t, int r, int b) { set(l, t, r, b); }
    public Rect(Rect o) { if (o != null) set(o); }
    public void set(int l, int t, int r, int b) { left = l; top = t; right = r; bottom = b; }
    public void set(Rect o) { set(o.left, o.top, o.right, o.bottom); }
    public int width() { return right - left; }
    public int height() { return bottom - top; }
    public int centerX() { return (left + right) >> 1; }
    public int centerY() { return (top + bottom) >> 1; }
    public float exactCenterX() { return (left + right) * .5f; }
    public float exactCenterY() { return (top + bottom) * .5f; }
    public boolean isEmpty() { return left >= right || top >= bottom; }
    public void setEmpty() { set(0, 0, 0, 0); }
    public boolean contains(int x, int y) { return x >= left && x < right && y >= top && y < bottom; }
    public boolean contains(Rect r) { return left <= r.left && top <= r.top && right >= r.right && bottom >= r.bottom; }
    public void offset(int x, int y) { left += x; right += x; top += y; bottom += y; }
    public void offsetTo(int x, int y) { right += x - left; bottom += y - top; left = x; top = y; }
    public void inset(int x, int y) { left += x; right -= x; top += y; bottom -= y; }
    public boolean intersect(Rect r) { if (!intersects(this, r)) return false; set(Math.max(left, r.left), Math.max(top, r.top), Math.min(right, r.right), Math.min(bottom, r.bottom)); return true; }
    public boolean intersects(int l, int t, int r, int b) { return left < r && l < right && top < b && t < bottom; }
    public static boolean intersects(Rect a, Rect b) { return a.intersects(b.left, b.top, b.right, b.bottom); }
    public void union(Rect r) { if (isEmpty()) set(r); else set(Math.min(left, r.left), Math.min(top, r.top), Math.max(right, r.right), Math.max(bottom, r.bottom)); }
    @Override public boolean equals(Object o) { return o instanceof Rect r && r.left == left && r.top == top && r.right == right && r.bottom == bottom; }
    @Override public int hashCode() { return ((left * 31 + top) * 31 + right) * 31 + bottom; }
    @Override public String toString() { return "Rect(" + left + ", " + top + " - " + right + ", " + bottom + ")"; }
    public boolean intersect(int l, int t, int r, int b) { return intersect(new Rect(l, t, r, b)); }
}

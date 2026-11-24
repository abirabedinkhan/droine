package android.graphics;

public class Point {
    public int x, y;
    public Point() {}
    public Point(int x, int y) { set(x, y); }
    public void set(int x, int y) { this.x = x; this.y = y; }
    @Override public boolean equals(Object o) { return o instanceof Point p && p.x == x && p.y == y; }
    @Override public int hashCode() { return 31 * x + y; }
}

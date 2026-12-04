package android.hardware.camera2.params;

import android.graphics.Point;
import android.graphics.Rect;
import android.util.Size;

/** A part of the picture to meter or focus on, with a weight. */
public final class MeteringRectangle {
    public static final int METERING_WEIGHT_MIN = 0, METERING_WEIGHT_MAX = 1000, METERING_WEIGHT_DONT_CARE = 0;
    private final int x, y, w, h, weight;
    public MeteringRectangle(int x, int y, int w, int h, int weight) {
        if (x < 0 || y < 0 || w < 0 || h < 0 || weight < METERING_WEIGHT_MIN || weight > METERING_WEIGHT_MAX) throw new IllegalArgumentException("negative or out of range value");
        this.x = x; this.y = y; this.w = w; this.h = h; this.weight = weight;
    }
    public MeteringRectangle(Point p, Size s, int weight) { this(p.x, p.y, s.getWidth(), s.getHeight(), weight); }
    public MeteringRectangle(Rect r, int weight) { this(r.left, r.top, r.width(), r.height(), weight); }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public int getMeteringWeight() { return weight; }
    public Point getUpperLeftPoint() { return new Point(x, y); }
    public Size getSize() { return new Size(w, h); }
    public Rect getRect() { return new Rect(x, y, x + w, y + h); }
    public boolean equals(MeteringRectangle o) { return o != null && o.x == x && o.y == y && o.w == w && o.h == h && o.weight == weight; }
    @Override public boolean equals(Object o) { return o instanceof MeteringRectangle m && equals(m); }
    @Override public int hashCode() { return java.util.Objects.hash(x, y, w, h, weight); }
    @Override public String toString() { return String.format("(x:%d, y:%d, w:%d, h:%d, wt:%d)", x, y, w, h, weight); }
}

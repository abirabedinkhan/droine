package android.graphics;

public class RadialGradient extends Shader {
    final float x, y, r;
    final int[] colors;
    final float[] pos;
    final TileMode tile;
    public RadialGradient(float x, float y, float r, int[] c, float[] p, TileMode t) {
        if (r <= 0) throw new IllegalArgumentException("radius must be > 0");
        this.x = x; this.y = y; this.r = r;
        colors = c.clone();
        pos = spread(p, c.length);
        tile = t;
    }
    public RadialGradient(float x, float y, float r, int a, int b, TileMode t) { this(x, y, r, new int[] {a, b}, null, t); }
    public RadialGradient(float x, float y, float r, long[] c, float[] p, TileMode t) { this(x, y, r, argb(c), p, t); }
    public RadialGradient(float x, float y, float r, long a, long b, TileMode t) { this(x, y, r, new long[] {a, b}, null, t); }
    /** The start circle is taken as a point. */
    public RadialGradient(float sx, float sy, float sr, float x, float y, float r, long[] c, float[] p, TileMode t) { this(x, y, r, argb(c), p, t); }
}

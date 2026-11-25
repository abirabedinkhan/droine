package android.graphics;

public class LinearGradient extends Shader {
    final float x0, y0, x1, y1;
    final int[] colors;
    final float[] pos;
    final TileMode tile;
    public LinearGradient(float x0, float y0, float x1, float y1, int[] c, float[] p, TileMode t) {
        this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1;
        colors = c.clone();
        pos = spread(p, c.length);
        tile = t;
    }
    public LinearGradient(float x0, float y0, float x1, float y1, int a, int b, TileMode t) { this(x0, y0, x1, y1, new int[] {a, b}, null, t); }
    public LinearGradient(float x0, float y0, float x1, float y1, long[] c, float[] p, TileMode t) { this(x0, y0, x1, y1, argb(c), p, t); }
    public LinearGradient(float x0, float y0, float x1, float y1, long a, long b, TileMode t) { this(x0, y0, x1, y1, new long[] {a, b}, null, t); }
}

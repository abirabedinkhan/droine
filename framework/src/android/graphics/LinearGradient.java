package android.graphics;

public class LinearGradient extends Shader {
    final float x0, y0, x1, y1;
    final int[] colors;
    final float[] pos;
    public LinearGradient(float x0, float y0, float x1, float y1, int[] c, float[] p, TileMode t) {
        this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1;
        colors = c;
        pos = p != null ? p : new float[c.length];
        if (p == null) for (int i = 0; i < c.length; i++) pos[i] = i / (float) Math.max(1, c.length - 1);
    }
    public LinearGradient(float x0, float y0, float x1, float y1, int a, int b, TileMode t) { this(x0, y0, x1, y1, new int[] {a, b}, null, t); }
}

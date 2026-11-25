package android.graphics;

public class SweepGradient extends Shader {
    final float x, y;
    final int[] colors;
    final float[] pos;
    public SweepGradient(float x, float y, int[] c, float[] p) {
        this.x = x; this.y = y;
        colors = c.clone();
        pos = spread(p, c.length);
    }
    public SweepGradient(float x, float y, int a, int b) { this(x, y, new int[] {a, b}, null); }
    public SweepGradient(float x, float y, long[] c, float[] p) { this(x, y, argb(c), p); }
    public SweepGradient(float x, float y, long a, long b) { this(x, y, new long[] {a, b}, null); }
}

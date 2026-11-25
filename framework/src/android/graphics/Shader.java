package android.graphics;

public class Shader {
    public enum TileMode { CLAMP, REPEAT, MIRROR, DECAL }
    private Matrix local;
    public void setLocalMatrix(Matrix m) { local = m == null ? null : new Matrix(m); }
    public boolean getLocalMatrix(Matrix m) {
        if (local == null) return false;
        m.set(local);
        return true;
    }
    final Matrix local() { return local == null ? new Matrix() : local; }
    /** Evenly spread positions if an app gives none. */
    static float[] spread(float[] p, int n) {
        if (p != null) return p.clone();
        float[] o = new float[n];
        for (int i = 0; i < n; i++) o[i] = i / (float) Math.max(1, n - 1);
        return o;
    }
    static int[] argb(long[] c) {
        int[] o = new int[c.length];
        for (int i = 0; i < o.length; i++) o[i] = Color.toArgb(c[i]);
        return o;
    }
}

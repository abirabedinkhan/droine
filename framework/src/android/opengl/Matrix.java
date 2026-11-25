package android.opengl;

/** Column-major 4 by 4 matrices. */
public class Matrix {
    public static void multiplyMM(float[] r, int ro, float[] a, int ao, float[] b, int bo) {
        float[] t = new float[16];
        for (int c = 0; c < 4; c++) for (int w = 0; w < 4; w++) for (int k = 0; k < 4; k++) t[c * 4 + w] += a[ao + k * 4 + w] * b[bo + c * 4 + k];
        System.arraycopy(t, 0, r, ro, 16);
    }
    public static void multiplyMV(float[] r, int ro, float[] m, int mo, float[] v, int vo) {
        float[] t = new float[4];
        for (int w = 0; w < 4; w++) for (int k = 0; k < 4; k++) t[w] += m[mo + k * 4 + w] * v[vo + k];
        System.arraycopy(t, 0, r, ro, 4);
    }
    public static void transposeM(float[] r, int ro, float[] m, int mo) {
        float[] t = new float[16];
        for (int i = 0; i < 4; i++) for (int k = 0; k < 4; k++) t[k * 4 + i] = m[mo + i * 4 + k];
        System.arraycopy(t, 0, r, ro, 16);
    }
    /** Gauss-Jordan with pivoting. */
    public static boolean invertM(float[] r, int ro, float[] m, int mo) {
        double[][] a = new double[4][8];
        for (int i = 0; i < 4; i++) { for (int k = 0; k < 4; k++) a[i][k] = m[mo + k * 4 + i]; a[i][4 + i] = 1; }
        for (int c = 0; c < 4; c++) {
            int p = c;
            for (int i = c + 1; i < 4; i++) if (Math.abs(a[i][c]) > Math.abs(a[p][c])) p = i;
            if (a[p][c] == 0) return false;
            double[] x = a[p];
            a[p] = a[c];
            a[c] = x;
            double d = x[c];
            for (int k = 0; k < 8; k++) x[k] /= d;
            for (int i = 0; i < 4; i++) if (i != c) { double f = a[i][c]; for (int k = 0; k < 8; k++) a[i][k] -= f * x[k]; }
        }
        for (int i = 0; i < 4; i++) for (int k = 0; k < 4; k++) r[ro + k * 4 + i] = (float) a[i][4 + k];
        return true;
    }
    public static void setIdentityM(float[] m, int o) { for (int i = 0; i < 16; i++) m[o + i] = i % 5 == 0 ? 1 : 0; }
    public static void orthoM(float[] m, int o, float l, float r, float b, float t, float n, float f) {
        if (l == r || b == t || n == f) throw new IllegalArgumentException();
        setIdentityM(m, o);
        m[o] = 2 / (r - l);
        m[o + 5] = 2 / (t - b);
        m[o + 10] = -2 / (f - n);
        m[o + 12] = -(r + l) / (r - l);
        m[o + 13] = -(t + b) / (t - b);
        m[o + 14] = -(f + n) / (f - n);
    }
    public static void frustumM(float[] m, int o, float l, float r, float b, float t, float n, float f) {
        java.util.Arrays.fill(m, o, o + 16, 0);
        m[o] = 2 * n / (r - l);
        m[o + 5] = 2 * n / (t - b);
        m[o + 8] = (r + l) / (r - l);
        m[o + 9] = (t + b) / (t - b);
        m[o + 10] = -(f + n) / (f - n);
        m[o + 11] = -1;
        m[o + 14] = -2 * f * n / (f - n);
    }
    public static void perspectiveM(float[] m, int o, float fovy, float aspect, float n, float f) {
        float t = (float) Math.tan(Math.toRadians(fovy) / 2) * n;
        frustumM(m, o, -t * aspect, t * aspect, -t, t, n, f);
    }
    public static float length(float x, float y, float z) { return (float) Math.sqrt(x * x + y * y + z * z); }
    public static void scaleM(float[] m, int o, float x, float y, float z) { for (int i = 0; i < 4; i++) { m[o + i] *= x; m[o + 4 + i] *= y; m[o + 8 + i] *= z; } }
    public static void scaleM(float[] r, int ro, float[] m, int o, float x, float y, float z) { System.arraycopy(m, o, r, ro, 16); scaleM(r, ro, x, y, z); }
    public static void translateM(float[] m, int o, float x, float y, float z) { for (int i = 0; i < 4; i++) m[o + 12 + i] += m[o + i] * x + m[o + 4 + i] * y + m[o + 8 + i] * z; }
    public static void translateM(float[] r, int ro, float[] m, int o, float x, float y, float z) { System.arraycopy(m, o, r, ro, 16); translateM(r, ro, x, y, z); }
    public static void setRotateM(float[] m, int o, float a, float x, float y, float z) {
        double r = Math.toRadians(a);
        float s = (float) Math.sin(r), c = (float) Math.cos(r), l = length(x, y, z), k = 1 - c;
        x /= l;
        y /= l;
        z /= l;
        setIdentityM(m, o);
        m[o] = x * x * k + c;
        m[o + 1] = x * y * k + z * s;
        m[o + 2] = x * z * k - y * s;
        m[o + 4] = x * y * k - z * s;
        m[o + 5] = y * y * k + c;
        m[o + 6] = y * z * k + x * s;
        m[o + 8] = x * z * k + y * s;
        m[o + 9] = y * z * k - x * s;
        m[o + 10] = z * z * k + c;
    }
    public static void rotateM(float[] m, int o, float a, float x, float y, float z) { rotateM(m, o, m, o, a, x, y, z); }
    public static void rotateM(float[] r, int ro, float[] m, int o, float a, float x, float y, float z) {
        float[] t = new float[16];
        setRotateM(t, 0, a, x, y, z);
        multiplyMM(r, ro, m, o, t, 0);
    }
    public static void setRotateEulerM(float[] m, int o, float x, float y, float z) {
        setRotateM(m, o, x, 1, 0, 0);
        rotateM(m, o, y, 0, 1, 0);
        rotateM(m, o, z, 0, 0, 1);
    }
    public static void setLookAtM(float[] m, int o, float ex, float ey, float ez, float cx, float cy, float cz, float ux, float uy, float uz) {
        float fx = cx - ex, fy = cy - ey, fz = cz - ez, l = 1 / length(fx, fy, fz);
        fx *= l;
        fy *= l;
        fz *= l;
        float sx = fy * uz - fz * uy, sy = fz * ux - fx * uz, sz = fx * uy - fy * ux, k = 1 / length(sx, sy, sz);
        sx *= k;
        sy *= k;
        sz *= k;
        float vx = sy * fz - sz * fy, vy = sz * fx - sx * fz, vz = sx * fy - sy * fx;
        float[] t = {sx, vx, -fx, 0, sy, vy, -fy, 0, sz, vz, -fz, 0, 0, 0, 0, 1};
        System.arraycopy(t, 0, m, o, 16);
        translateM(m, o, -ex, -ey, -ez);
    }
}

package android.graphics;

/** Affine matrix [a c e; b d f]; perspective is not supported. */
public class Matrix {
    float a = 1, b, c, d = 1, e, f;
    public Matrix() {}
    public Matrix(Matrix m) { set(m); }
    public void set(Matrix m) { if (m == null) { reset(); return; } a = m.a; b = m.b; c = m.c; d = m.d; e = m.e; f = m.f; }
    private void set(float a, float b, float c, float d, float e, float f) { this.a = a; this.b = b; this.c = c; this.d = d; this.e = e; this.f = f; }
    public void reset() { set(1, 0, 0, 1, 0, 0); }
    public boolean isIdentity() { return a == 1 && b == 0 && c == 0 && d == 1 && e == 0 && f == 0; }
    public boolean preConcat(Matrix m) {
        set(a * m.a + c * m.b, b * m.a + d * m.b, a * m.c + c * m.d, b * m.c + d * m.d, a * m.e + c * m.f + e, b * m.e + d * m.f + f);
        return true;
    }
    public boolean postConcat(Matrix m) { Matrix r = new Matrix(m); r.preConcat(this); set(r); return true; }
    public boolean setConcat(Matrix x, Matrix y) { Matrix r = new Matrix(x); r.preConcat(y); set(r); return true; }
    static Matrix of(float a, float b, float c, float d, float e, float f) { Matrix m = new Matrix(); m.set(a, b, c, d, e, f); return m; }
    static Matrix rot(float deg) { double r = Math.toRadians(deg); float s = (float) Math.sin(r), k = (float) Math.cos(r); return of(k, s, -s, k, 0, 0); }
    public void setTranslate(float x, float y) { set(1, 0, 0, 1, x, y); }
    public void setScale(float x, float y) { set(x, 0, 0, y, 0, 0); }
    public void setScale(float x, float y, float px, float py) { set(x, 0, 0, y, px - x * px, py - y * py); }
    public void setRotate(float r) { set(rot(r)); }
    public void setRotate(float r, float px, float py) { setTranslate(px, py); preConcat(rot(r)); preTranslate(-px, -py); }
    public boolean preTranslate(float x, float y) { return preConcat(of(1, 0, 0, 1, x, y)); }
    public boolean preScale(float x, float y) { return preConcat(of(x, 0, 0, y, 0, 0)); }
    public boolean preRotate(float r) { return preConcat(rot(r)); }
    public boolean postTranslate(float x, float y) { return postConcat(of(1, 0, 0, 1, x, y)); }
    public boolean postScale(float x, float y) { return postConcat(of(x, 0, 0, y, 0, 0)); }
    public boolean postScale(float x, float y, float px, float py) { return postConcat(of(x, 0, 0, y, px - x * px, py - y * py)); }
    public boolean postRotate(float r) { return postConcat(rot(r)); }
    public boolean postRotate(float r, float px, float py) { Matrix m = new Matrix(); m.setRotate(r, px, py); return postConcat(m); }
    public void mapPoints(float[] p) { for (int i = 0; i + 1 < p.length; i += 2) { float x = p[i], y = p[i + 1]; p[i] = a * x + c * y + e; p[i + 1] = b * x + d * y + f; } }
    public boolean invert(Matrix o) {
        float k = a * d - b * c;
        if (k == 0) return false;
        o.set(d / k, -b / k, -c / k, a / k, (c * f - d * e) / k, (b * e - a * f) / k);
        return true;
    }
    public void getValues(float[] v) { v[0] = a; v[1] = c; v[2] = e; v[3] = b; v[4] = d; v[5] = f; v[6] = v[7] = 0; v[8] = 1; }
    public void setValues(float[] v) { set(v[0], v[3], v[1], v[4], v[2], v[5]); }
    public enum ScaleToFit { FILL, START, CENTER, END }
    public void mapPoints(float[] o, float[] s) { System.arraycopy(s, 0, o, 0, s.length); mapPoints(o); }
    public void mapVectors(float[] p) { for (int i = 0; i + 1 < p.length; i += 2) { float x = p[i], y = p[i + 1]; p[i] = a * x + c * y; p[i + 1] = b * x + d * y; } }
    public boolean mapRect(RectF r) { return mapRect(r, r); }
    public boolean mapRect(RectF o, RectF s) {
        float[] p = {s.left, s.top, s.right, s.top, s.right, s.bottom, s.left, s.bottom};
        mapPoints(p);
        o.set(Math.min(Math.min(p[0], p[2]), Math.min(p[4], p[6])), Math.min(Math.min(p[1], p[3]), Math.min(p[5], p[7])), Math.max(Math.max(p[0], p[2]), Math.max(p[4], p[6])), Math.max(Math.max(p[1], p[3]), Math.max(p[5], p[7])));
        return rectStaysRect();
    }
    public boolean rectStaysRect() { return b == 0 && c == 0 || a == 0 && d == 0; }
    public float mapRadius(float r) { return r * (float) Math.sqrt(Math.abs(a * d - b * c)); }
    public boolean preRotate(float r, float px, float py) { return preTranslate(px, py) && preRotate(r) && preTranslate(-px, -py); }
    public boolean preScale(float x, float y, float px, float py) { return preTranslate(px, py) && preScale(x, y) && preTranslate(-px, -py); }
    public boolean preSkew(float x, float y) { return preConcat(of(1, y, x, 1, 0, 0)); }
    public boolean setRectToRect(RectF s, RectF o, ScaleToFit f) {
        if (s.isEmpty()) { reset(); return false; }
        float kx = o.width() / s.width(), ky = o.height() / s.height();
        if (f != ScaleToFit.FILL) kx = ky = Math.min(kx, ky);
        float k = f == ScaleToFit.CENTER ? .5f : f == ScaleToFit.END ? 1 : 0;
        set(kx, 0, 0, ky, o.left - s.left * kx + (o.width() - s.width() * kx) * k, o.top - s.top * ky + (o.height() - s.height() * ky) * k);
        return true;
    }
    public void mapPoints(float[] o, int oi, float[] s, int si, int n) {
        float[] t = new float[n * 2];
        System.arraycopy(s, si, t, 0, n * 2);
        mapPoints(t);
        System.arraycopy(t, 0, o, oi, n * 2);
    }
    public void mapVectors(float[] o, float[] s) { System.arraycopy(s, 0, o, 0, s.length); mapVectors(o); }
    public boolean isAffine() { return true; }
    public boolean postSkew(float x, float y) { return postConcat(of(1, y, x, 1, 0, 0)); }
    public void setSkew(float x, float y) { set(1, y, x, 1, 0, 0); }
}

package android.graphics;

public class ColorMatrixColorFilter extends ColorFilter {
    private final ColorMatrix m = new ColorMatrix();
    public ColorMatrixColorFilter(ColorMatrix m) { this.m.set(m); }
    public ColorMatrixColorFilter(float[] v) {
        if (v.length < 20) throw new ArrayIndexOutOfBoundsException();
        m.set(v);
    }
    public void getColorMatrix(ColorMatrix o) { o.set(m); }
    public void setColorMatrix(ColorMatrix o) { if (o == null) m.reset(); else m.set(o); }
    public void setColorMatrixArray(float[] v) { if (v == null) m.reset(); else m.set(v); }
    float[] matrix() { return m.getArray(); }
}

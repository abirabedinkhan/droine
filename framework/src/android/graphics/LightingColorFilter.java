package android.graphics;

public class LightingColorFilter extends ColorFilter {
    private int mul, add;
    public LightingColorFilter(int mul, int add) { this.mul = mul; this.add = add; }
    public int getColorMultiply() { return mul; }
    public int getColorAdd() { return add; }
    public void setColorMultiply(int c) { mul = c; }
    public void setColorAdd(int c) { add = c; }
    float[] matrix() {
        float[] m = new float[20];
        for (int i = 0; i < 3; i++) {
            m[i * 6] = (mul >>> 16 - 8 * i & 255) / 255f;
            m[i * 5 + 4] = add >>> 16 - 8 * i & 255;
        }
        m[18] = 1;
        return m;
    }
}

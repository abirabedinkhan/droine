package android.graphics;

public class BitmapShader extends Shader {
    public static final int FILTER_MODE_DEFAULT = 0, FILTER_MODE_NEAREST = 1, FILTER_MODE_LINEAR = 2;
    final Bitmap bitmap;
    final TileMode tx, ty;
    private int filter;
    public BitmapShader(Bitmap b, TileMode x, TileMode y) {
        if (b == null) throw new IllegalArgumentException("Bitmap must be non-null");
        bitmap = b;
        tx = x;
        ty = y;
    }
    public int getFilterMode() { return filter; }
    public void setFilterMode(int f) { filter = f; }
}

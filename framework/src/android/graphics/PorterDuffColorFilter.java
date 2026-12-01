package android.graphics;

/** One colour blended over everything drawn. */
public class PorterDuffColorFilter extends ColorFilter {
    private final int color;
    private final PorterDuff.Mode mode;
    public PorterDuffColorFilter(int c, PorterDuff.Mode m) { color = c; mode = m; }
    public int getColor() { return color; }
    public PorterDuff.Mode getMode() { return mode; }
    @Override PorterDuffColorFilter tint() { return this; }
    /** True if only the shape of the content remains. */
    boolean covers() { return mode == PorterDuff.Mode.SRC_IN || mode == PorterDuff.Mode.SRC_ATOP && color >>> 24 == 255; }
    /** Host hook: the result for one colour. */
    public int apply(int d) {
        int da = d >>> 24, sa = color >>> 24;
        switch (mode) {
            case SRC: return color;
            case CLEAR: return 0;
            case DST: return d;
            case SRC_IN: return color & 0xffffff | (sa * da / 255) << 24;
            case MULTIPLY: {
                int o = da << 24;
                for (int s = 0; s < 24; s += 8) o |= ((d >>> s & 255) * (color >>> s & 255) / 255) << s;
                return o;
            }
            default: {
                int o = da << 24;
                for (int s = 0; s < 24; s += 8) o |= ((color >>> s & 255) * sa + (d >>> s & 255) * (255 - sa)) / 255 << s;
                return o;
            }
        }
    }
}

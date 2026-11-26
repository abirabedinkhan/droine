package android.graphics;

public class Color {
    public static final int BLACK = 0xff000000, DKGRAY = 0xff444444, GRAY = 0xff888888, LTGRAY = 0xffcccccc, WHITE = -1, RED = 0xffff0000, GREEN = 0xff00ff00, BLUE = 0xff0000ff,
        YELLOW = 0xffffff00, CYAN = 0xff00ffff, MAGENTA = 0xffff00ff, TRANSPARENT = 0;
    public static int alpha(int c) { return c >>> 24; }
    public static int red(int c) { return c >> 16 & 255; }
    public static int green(int c) { return c >> 8 & 255; }
    public static int blue(int c) { return c & 255; }
    public static int rgb(int r, int g, int b) { return argb(255, r, g, b); }
    public static int argb(int a, int r, int g, int b) { return a << 24 | r << 16 | g << 8 | b; }
    public static int rgb(float r, float g, float b) { return rgb((int) (r * 255 + .5f), (int) (g * 255 + .5f), (int) (b * 255 + .5f)); }
    public static float luminance(int c) { return (0.2126f * red(c) + 0.7152f * green(c) + 0.0722f * blue(c)) / 255; }
    public static int parseColor(String s) {
        if (s.startsWith("#")) {
            long v = Long.parseLong(s.substring(1), 16);
            if (s.length() == 7) v |= 0xff000000L;
            else if (s.length() != 9) throw new IllegalArgumentException("Unknown color");
            return (int) v;
        }
        return switch (s.toLowerCase()) {
            case "black" -> BLACK; case "white" -> WHITE; case "red" -> RED; case "green" -> GREEN; case "blue" -> BLUE; case "yellow" -> YELLOW;
            case "cyan", "aqua" -> CYAN; case "magenta", "fuchsia" -> MAGENTA; case "gray", "grey" -> GRAY; case "lightgray" -> LTGRAY; case "darkgray" -> DKGRAY;
            default -> throw new IllegalArgumentException("Unknown color");
        };
    }
    public static int HSVToColor(float[] h) { return HSVToColor(255, h); }
    public static int HSVToColor(int a, float[] h) {
        float c = h[2] * h[1], k = ((h[0] % 360) + 360) % 360 / 60, x = c * (1 - Math.abs(k % 2 - 1)), m = h[2] - c;
        float r = k < 1 || k >= 5 ? c : k < 2 || k >= 4 ? x : 0, g = k < 1 ? x : k < 3 ? c : k < 4 ? x : 0, b = k < 2 ? 0 : k < 3 ? x : k < 5 ? c : x;
        return argb(a, Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255));
    }
    public static void colorToHSV(int c, float[] o) {
        float r = red(c) / 255f, g = green(c) / 255f, b = blue(c) / 255f, mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn;
        o[0] = d == 0 ? 0 : 60 * (mx == r ? ((g - b) / d + 6) % 6 : mx == g ? (b - r) / d + 2 : (r - g) / d + 4);
        o[1] = mx == 0 ? 0 : d / mx;
        o[2] = mx;
    }
    /** Colours of other spaces than sRGB are not converted. */
    /** sRGB colours are packed as ARGB in the high half; others hold half-float components (converted as if sRGB). */
    public static int toArgb(long c) {
        if ((c & 0x3f) == 0) return (int) (c >>> 32);
        float r = Float.float16ToFloat((short) (c >>> 48)), g = Float.float16ToFloat((short) (c >>> 32)), b = Float.float16ToFloat((short) (c >>> 16));
        float a = ((c >>> 6) & 0x3ff) / 1023f;
        java.util.function.DoubleUnaryOperator k = v -> Math.round(Math.max(0, Math.min(1, v)) * 255);
        return (int) k.applyAsDouble(a) << 24 | (int) k.applyAsDouble(r) << 16 | (int) k.applyAsDouble(g) << 8 | (int) k.applyAsDouble(b);
    }
    /** The colour as a long in the sRGB form. */
    public static long pack(int argb) { return (argb & 0xffffffffL) << 32; }
}

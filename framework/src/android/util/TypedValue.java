package android.util;

public class TypedValue {
    public static final int TYPE_NULL = 0, TYPE_REFERENCE = 1, TYPE_ATTRIBUTE = 2, TYPE_STRING = 3, TYPE_FLOAT = 4, TYPE_DIMENSION = 5, TYPE_FRACTION = 6,
        TYPE_FIRST_INT = 16, TYPE_INT_DEC = 16, TYPE_INT_HEX = 17, TYPE_INT_BOOLEAN = 18, TYPE_FIRST_COLOR_INT = 28, TYPE_INT_COLOR_ARGB8 = 28, TYPE_LAST_COLOR_INT = 31, TYPE_LAST_INT = 31;
    public static final int COMPLEX_UNIT_PX = 0, COMPLEX_UNIT_DIP = 1, COMPLEX_UNIT_SP = 2, COMPLEX_UNIT_PT = 3, COMPLEX_UNIT_IN = 4, COMPLEX_UNIT_MM = 5;
    private static final float[] RADIX = {1f / 256, 1f / (1 << 15), 1f / (1 << 23), 1f / (1L << 31)};
    public int type, data, resourceId, density, assetCookie;
    public CharSequence string;
    public TypedValue() {}
    public TypedValue(int type, int data, String s) { this.type = type; this.data = data; this.string = s; }
    public void setTo(TypedValue v) { type = v.type; data = v.data; string = v.string; resourceId = v.resourceId; density = v.density; }
    public float getFloat() { return Float.intBitsToFloat(data); }
    public boolean isColorType() { return type >= TYPE_FIRST_COLOR_INT && type <= TYPE_LAST_COLOR_INT; }
    public static float complexToFloat(int c) { return (c & 0xffffff00) * RADIX[c >> 4 & 3]; }
    public static float applyDimension(int unit, float v, DisplayMetrics m) {
        return switch (unit) {
            case COMPLEX_UNIT_DIP -> v * m.density;
            case COMPLEX_UNIT_SP -> v * m.scaledDensity;
            case COMPLEX_UNIT_PT -> v * m.xdpi / 72;
            case COMPLEX_UNIT_IN -> v * m.xdpi;
            case COMPLEX_UNIT_MM -> v * m.xdpi / 25.4f;
            default -> v;
        };
    }
    public static float complexToDimension(int c, DisplayMetrics m) { return applyDimension(c & 15, complexToFloat(c), m); }
    public static int complexToDimensionPixelOffset(int c, DisplayMetrics m) { return (int) complexToDimension(c, m); }
    public static int complexToDimensionPixelSize(int c, DisplayMetrics m) {
        float f = complexToDimension(c, m);
        int r = Math.round(f);
        return r != 0 ? r : f == 0 ? 0 : f > 0 ? 1 : -1;
    }
    public float getDimension(DisplayMetrics m) { return complexToDimension(data, m); }
    public CharSequence coerceToString() {
        return switch (type) {
            case TYPE_STRING -> string;
            case TYPE_FLOAT -> Float.toString(getFloat());
            case TYPE_INT_BOOLEAN -> data != 0 ? "true" : "false";
            case TYPE_INT_DEC -> Integer.toString(data);
            case TYPE_INT_HEX -> "0x" + Integer.toHexString(data);
            case TYPE_NULL -> null;
            case TYPE_ATTRIBUTE -> "?" + data;
            default -> isColorType() ? String.format("#%08x", data) : "@" + data;
        };
    }
}

package android.graphics;

/** Modes without a Porter-Duff equivalent are drawn on top. */
public enum BlendMode {
    CLEAR(0, PorterDuff.Mode.CLEAR), SRC(1, PorterDuff.Mode.SRC), DST(2, PorterDuff.Mode.DST), SRC_OVER(3, PorterDuff.Mode.SRC_OVER), DST_OVER(4, PorterDuff.Mode.DST_OVER),
    SRC_IN(5, PorterDuff.Mode.SRC_IN), DST_IN(6, PorterDuff.Mode.DST_IN), SRC_OUT(7, PorterDuff.Mode.SRC_OUT), DST_OUT(8, PorterDuff.Mode.DST_OUT), SRC_ATOP(9, PorterDuff.Mode.SRC_ATOP),
    DST_ATOP(10, PorterDuff.Mode.DST_ATOP), XOR(11, PorterDuff.Mode.XOR), PLUS(12, PorterDuff.Mode.ADD), MODULATE(13, PorterDuff.Mode.MULTIPLY), SCREEN(14, PorterDuff.Mode.SCREEN), OVERLAY(15, PorterDuff.Mode.OVERLAY),
    DARKEN(16, PorterDuff.Mode.DARKEN), LIGHTEN(17, PorterDuff.Mode.LIGHTEN), COLOR_DODGE(18, null), COLOR_BURN(19, null), HARD_LIGHT(20, null), SOFT_LIGHT(21, null), DIFFERENCE(22, null), EXCLUSION(23, null),
    MULTIPLY(24, PorterDuff.Mode.MULTIPLY), HUE(25, null), SATURATION(26, null), COLOR(27, null), LUMINOSITY(28, null);
    private final int value;
    private final PorterDuff.Mode mode;
    private final Xfermode xfer;
    BlendMode(int v, PorterDuff.Mode m) { value = v; mode = m; xfer = new PorterDuffXfermode(m == null ? PorterDuff.Mode.SRC_OVER : m); }
    public Xfermode getXfermode() { return xfer; }
    public static BlendMode fromValue(int v) { return v >= 0 && v < values().length ? values()[v] : null; }
    public static int toValue(BlendMode m) { return m.value; }
    public static PorterDuff.Mode blendModeToPorterDuffMode(BlendMode m) { return m == null ? null : m.mode; }
}

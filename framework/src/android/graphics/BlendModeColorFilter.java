package android.graphics;

/** One colour blended over everything drawn, by blend mode (Compose tints icons with it). Drawn as
 *  the PorterDuff mode of the same name. */
public final class BlendModeColorFilter extends ColorFilter {
    private final BlendMode blend;
    private final PorterDuffColorFilter as;
    public BlendModeColorFilter(int color, BlendMode mode) { as = new PorterDuffColorFilter(color, porterDuff(mode)); blend = mode; }
    public int getColor() { return as.getColor(); }
    @Override PorterDuffColorFilter tint() { return as; }
    public BlendMode getMode() { return blend; }
    private static PorterDuff.Mode porterDuff(BlendMode m) {
        if (m == null) return PorterDuff.Mode.SRC_IN;
        if (m == BlendMode.MODULATE) return PorterDuff.Mode.MULTIPLY;
        try {
            return PorterDuff.Mode.valueOf(m.name());
        } catch (IllegalArgumentException e) {
            return PorterDuff.Mode.SRC_OVER;
        }
    }
    @Override public boolean equals(Object o) { return o instanceof BlendModeColorFilter f && f.getColor() == getColor() && f.blend == blend; }
    @Override public int hashCode() { return getColor() * 31 + (blend == null ? 0 : blend.hashCode()); }
}

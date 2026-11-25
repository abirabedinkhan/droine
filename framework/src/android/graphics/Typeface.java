package android.graphics;

public class Typeface {
    public static final int NORMAL = 0, BOLD = 1, ITALIC = 2, BOLD_ITALIC = 3;
    public static final Typeface DEFAULT = new Typeface(0), DEFAULT_BOLD = new Typeface(1), SANS_SERIF = DEFAULT, SERIF = DEFAULT, MONOSPACE = new Typeface(4);
    final int flags;
    private Typeface(int f) { flags = f; }
    public static Typeface create(String family, int style) { return new Typeface(style & 3 | ("monospace".equals(family) ? 4 : 0)); }
    public static Typeface create(Typeface t, int style) { return new Typeface(style & 3 | (t == null ? 0 : t.flags & 4)); }
    public static Typeface create(Typeface t, int weight, boolean italic) { return create(t, weight >= 600 ? BOLD : 0); }
    public static Typeface defaultFromStyle(int style) { return new Typeface(style & 3); }
    public int getWeight() { return isBold() ? 700 : 400; }
    private static Typeface of(android.graphics.fonts.FontStyle s) { return new Typeface((s.getWeight() >= 600 ? BOLD : 0) | (s.getSlant() == 1 ? ITALIC : 0)); }
    private static Typeface of(android.graphics.fonts.Font.Builder b) {
        try { return of(b.build().getStyle()); } catch (java.io.IOException e) { throw new RuntimeException("Font asset not found", e); }
    }
    public static Typeface createFromAsset(android.content.res.AssetManager a, String path) { return of(new android.graphics.fonts.Font.Builder(a, path)); }
    public static Typeface createFromFile(java.io.File f) { return of(new android.graphics.fonts.Font.Builder(f)); }
    public static Typeface createFromFile(String f) { return createFromFile(new java.io.File(f)); }
    public static final class CustomFallbackBuilder {
        private android.graphics.fonts.FontStyle style;
        private final android.graphics.fonts.FontFamily family;
        public CustomFallbackBuilder(android.graphics.fonts.FontFamily f) { family = f; }
        public static int getMaxCustomFallbackCount() { return 64; }
        public CustomFallbackBuilder setSystemFallback(String n) { return this; }
        public CustomFallbackBuilder setStyle(android.graphics.fonts.FontStyle s) { style = s; return this; }
        public CustomFallbackBuilder addCustomFallback(android.graphics.fonts.FontFamily f) { return this; }
        public Typeface build() { return of(style != null ? style : family.getFont(0).getStyle()); }
    }
    public static final class Builder {
        private final android.graphics.fonts.Font.Builder b;
        private Typeface other;
        public Builder(java.io.File f) { b = new android.graphics.fonts.Font.Builder(f); }
        public Builder(String f) { this(new java.io.File(f)); }
        public Builder(android.content.res.AssetManager a, String p) { b = new android.graphics.fonts.Font.Builder(a, p); }
        public Builder setWeight(int w) { b.setWeight(w); return this; }
        public Builder setItalic(boolean i) { b.setSlant(i ? 1 : 0); return this; }
        public Builder setTtcIndex(int i) { return this; }
        public Builder setFontVariationSettings(String s) { return this; }
        public Builder setFallback(String n) { other = Typeface.create(n, NORMAL); return this; }
        public Typeface build() { try { return of(b.build().getStyle()); } catch (java.io.IOException e) { return other; } }
    }
    public int getStyle() { return flags & 3; }
    public boolean isBold() { return (flags & 1) != 0; }
    public boolean isItalic() { return (flags & 2) != 0; }
}

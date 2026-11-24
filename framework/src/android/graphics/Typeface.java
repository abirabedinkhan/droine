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
    public int getStyle() { return flags & 3; }
    public boolean isBold() { return (flags & 1) != 0; }
    public boolean isItalic() { return (flags & 2) != 0; }
}

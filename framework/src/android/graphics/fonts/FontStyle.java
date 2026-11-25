package android.graphics.fonts;

public final class FontStyle {
    public static final int FONT_WEIGHT_UNSPECIFIED = -1, FONT_WEIGHT_MIN = 1, FONT_WEIGHT_THIN = 100, FONT_WEIGHT_EXTRA_LIGHT = 200, FONT_WEIGHT_LIGHT = 300, FONT_WEIGHT_NORMAL = 400, FONT_WEIGHT_MEDIUM = 500, FONT_WEIGHT_SEMI_BOLD = 600, FONT_WEIGHT_BOLD = 700, FONT_WEIGHT_EXTRA_BOLD = 800, FONT_WEIGHT_BLACK = 900, FONT_WEIGHT_MAX = 1000;
    public static final int FONT_SLANT_UPRIGHT = 0, FONT_SLANT_ITALIC = 1;
    private final int weight, slant;
    public FontStyle() { this(400, 0); }
    public FontStyle(int w, int s) {
        if (w < 1 || w > 1000) throw new IllegalArgumentException("Invalid font weight: " + w);
        weight = w;
        slant = s;
    }
    public int getWeight() { return weight; }
    public int getSlant() { return slant; }
    public boolean equals(Object o) { return o instanceof FontStyle f && f.weight == weight && f.slant == slant; }
    public int hashCode() { return weight * 2 + slant; }
    public String toString() { return "FontStyle { weight=" + weight + ", slant=" + slant + "}"; }
}

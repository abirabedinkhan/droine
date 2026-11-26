package android.graphics.fonts;

import java.util.ArrayList;
import java.util.List;

/** One axis of a variable font, such as 'wght' 700. Droine keeps them; text uses the system's font. */
public final class FontVariationAxis {
    private final String tag;
    private final float value;
    public FontVariationAxis(String tag, float value) {
        if (tag == null || tag.length() != 4 || !tag.chars().allMatch(ch -> ch >= 0x20 && ch <= 0x7e))
            throw new IllegalArgumentException("Illegal tag pattern: " + tag);
        this.tag = tag;
        this.value = value;
    }
    public String getTag() { return tag; }
    public int getOpenTypeTagValue() { return tag.charAt(0) << 24 | tag.charAt(1) << 16 | tag.charAt(2) << 8 | tag.charAt(3); }
    public float getStyleValue() { return value; }
    @Override public String toString() { return "'" + tag + "' " + value; }
    @Override public boolean equals(Object o) { return o instanceof FontVariationAxis a && a.tag.equals(tag) && Float.compare(a.value, value) == 0; }
    @Override public int hashCode() { return tag.hashCode() * 31 + Float.hashCode(value); }

    /** Parses "'wght' 700, 'wdth' 100"; null for an empty string. */
    public static FontVariationAxis[] fromFontVariationSettings(String s) {
        if (s == null || s.isBlank()) return null;
        List<FontVariationAxis> l = new ArrayList<>();
        for (String part : s.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            if (p.length() < 6 || (p.charAt(0) != '\'' && p.charAt(0) != '"') || p.charAt(5) != p.charAt(0))
                throw new IllegalArgumentException("Invalid format of font variation settings: " + s);
            try {
                l.add(new FontVariationAxis(p.substring(1, 5), Float.parseFloat(p.substring(6).trim())));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Failed to parse float string: " + e.getMessage());
            }
        }
        return l.toArray(new FontVariationAxis[0]);
    }
    public static String toFontVariationSettings(FontVariationAxis[] a) {
        if (a == null) return "";
        StringBuilder b = new StringBuilder();
        for (FontVariationAxis x : a) {
            if (b.length() > 0) b.append(',');
            b.append('\'').append(x.tag).append("' ").append(x.value);
        }
        return b.toString();
    }
    public static String toFontVariationSettings(List<FontVariationAxis> a) { return toFontVariationSettings(a == null ? null : a.toArray(new FontVariationAxis[0])); }
}

package android.graphics.fonts;

import java.util.ArrayList;
import java.util.List;

public final class FontFamily {
    private final List<Font> fonts;
    private FontFamily(List<Font> f) { fonts = f; }
    public int getSize() { return fonts.size(); }
    public Font getFont(int i) { return fonts.get(i); }
    public static final class Builder {
        private final List<Font> fonts = new ArrayList<>();
        public Builder(Font f) { fonts.add(java.util.Objects.requireNonNull(f)); }
        public Builder addFont(Font f) {
            for (Font o : fonts) if (o.getStyle().equals(f.getStyle())) throw new IllegalArgumentException(f + " has already been added");
            fonts.add(f);
            return this;
        }
        public FontFamily build() { return new FontFamily(List.copyOf(fonts)); }
    }
}

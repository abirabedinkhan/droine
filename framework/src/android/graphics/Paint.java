package android.graphics;

import dev.droine.host.Native;

public class Paint {
    public static final int ANTI_ALIAS_FLAG = 1, FILTER_BITMAP_FLAG = 2, DITHER_FLAG = 4, SUBPIXEL_TEXT_FLAG = 128;
    public enum Style { FILL, STROKE, FILL_AND_STROKE }
    public enum Align { LEFT, CENTER, RIGHT }
    public enum Cap { BUTT, ROUND, SQUARE }
    public enum Join { MITER, ROUND, BEVEL }
    public static class FontMetrics { public float top, ascent, descent, bottom, leading; }
    public static class FontMetricsInt { public int top, ascent, descent, bottom, leading; }
    private int color = 0xff000000, flags;
    private Style style = Style.FILL;
    private Align align = Align.LEFT;
    private float width, size = 12;
    private Typeface face = Typeface.DEFAULT;
    private Shader shader;
    private boolean fakeBold;
    public Paint() {}
    public Paint(int f) { flags = f; }
    public Paint(Paint p) { set(p); }
    public void set(Paint p) { color = p.color; flags = p.flags; style = p.style; align = p.align; width = p.width; size = p.size; face = p.face; shader = p.shader; fakeBold = p.fakeBold; filter = p.filter; xfer = p.xfer; }
    public void reset() { set(new Paint()); }
    public int getFlags() { return flags; }
    public void setFlags(int f) { flags = f; }
    public void setAntiAlias(boolean b) {}
    public boolean isAntiAlias() { return true; }
    public void setDither(boolean b) {}
    public void setFilterBitmap(boolean b) {}
    public int getColor() { return color; }
    public void setColor(int c) { color = c; }
    public void setColor(long c) { color = Color.toArgb(c); }
    public long getColorLong() { return Color.pack(color); }
    public int getAlpha() { return color >>> 24; }
    public void setAlpha(int a) { color = color & 0xffffff | a << 24; }
    public void setARGB(int a, int r, int g, int b) { color = Color.argb(a, r, g, b); }
    public Style getStyle() { return style; }
    public void setStyle(Style s) { style = s; }
    public float getStrokeWidth() { return width; }
    public void setStrokeWidth(float w) { width = w; }
    public void setStrokeCap(Cap c) {}
    public void setStrokeJoin(Join j) {}
    public Shader getShader() { return shader; }
    public Shader setShader(Shader s) { return shader = s; }
    public ColorFilter setColorFilter(ColorFilter f) { return filter = f; }
    int filtered() {
        if (filter != null && filter.tint() != null) return filter.tint().apply(color);
        float[] m = filter == null ? null : filter.matrix();
        if (m == null) return color;
        float[] v = {color >>> 16 & 255, color >>> 8 & 255, color & 255, color >>> 24};
        int o = 0;
        for (int i = 0; i < 4; i++) {
            float s = m[i * 5 + 4];
            for (int k = 0; k < 4; k++) s += m[i * 5 + k] * v[k];
            o |= Math.max(0, Math.min(255, Math.round(s))) << (i == 3 ? 24 : 16 - 8 * i);
        }
        return o;
    }
    public Align getTextAlign() { return align; }
    public void setTextAlign(Align a) { align = a; }
    public float getTextSize() { return size; }
    public void setTextSize(float s) { size = s; }
    public Typeface getTypeface() { return face; }
    public Typeface setTypeface(Typeface t) { face = t == null ? Typeface.DEFAULT : t; return t; }
    public void setFakeBoldText(boolean b) { fakeBold = b; }
    public void setUnderlineText(boolean b) {}
    int fontFlags() { return face.flags | (fakeBold ? 1 : 0); }
    // Roboto's vertical metrics in em.
    public float ascent() { return -0.9277f * size; }
    public float descent() { return 0.2441f * size; }
    public float getFontSpacing() { return descent() - ascent(); }
    public float getFontMetrics(FontMetrics m) { if (m != null) { m.top = -1.0562f * size; m.ascent = ascent(); m.descent = descent(); m.bottom = 0.271f * size; m.leading = 0; } return getFontSpacing(); }
    public FontMetrics getFontMetrics() { FontMetrics m = new FontMetrics(); getFontMetrics(m); return m; }
    public FontMetricsInt getFontMetricsInt() { FontMetricsInt m = new FontMetricsInt(); m.top = (int) Math.floor(-1.0562f * size); m.ascent = Math.round(ascent()); m.descent = Math.round(descent()); m.bottom = (int) Math.ceil(0.271f * size); return m; }
    /** Cumulative advances: entry i is the x offset of character i. */
    public float[] advances(String s) { return s.isEmpty() ? new float[1] : Native.advances(s, size, fontFlags()); }
    public float measureText(String s) { float[] a = advances(s); return a[a.length - 1]; }
    public float measureText(CharSequence s, int b, int e) { return measureText(s.subSequence(b, e).toString()); }
    public float measureText(String s, int b, int e) { return measureText(s.substring(b, e)); }
    public void getTextBounds(String s, int b, int e, Rect r) { r.set(0, Math.round(-0.72f * size), (int) Math.ceil(measureText(s, b, e)), 0); }
    public int breakText(String s, boolean fwd, float max, float[] w) {
        float[] a = advances(s);
        int n = 0;
        while (n < s.length() && a[n + 1] <= max) n++;
        if (w != null) w[0] = a[n];
        return n;
    }
    private ColorFilter filter;
    public ColorFilter getColorFilter() { return filter; }
    public Cap getStrokeCap() { return Cap.BUTT; }
    public Join getStrokeJoin() { return Join.MITER; }
    public float getStrokeMiter() { return 4; }
    public float getTextScaleX() { return 1; }
    public float getTextSkewX() { return 0; }
    public float getLetterSpacing() { return 0; }
    private Xfermode xfer;
    private BlendMode blend;
    public void setBlendMode(BlendMode m) { blend = m; xfer = m == null ? null : m.getXfermode(); }
    public BlendMode getBlendMode() {
        if (blend != null && xfer == blend.getXfermode()) return blend;
        for (BlendMode m : BlendMode.values()) if (xfer instanceof PorterDuffXfermode p && BlendMode.blendModeToPorterDuffMode(m) == p.mode) return m;
        return null;
    }
    public Xfermode getXfermode() { return xfer; }
    public Xfermode setXfermode(Xfermode x) { return xfer = x; }
    /** Ordinal of the Porter-Duff mode. */
    byte mode() { return (byte) (xfer instanceof PorterDuffXfermode p ? p.mode : PorterDuff.Mode.SRC_OVER).ordinal(); }
    public PathEffect setPathEffect(PathEffect e) { return e; }
    public boolean isFilterBitmap() { return true; }
    public boolean isFakeBoldText() { return fakeBold; }
    public java.util.Locale getTextLocale() { return java.util.Locale.getDefault(); }
    public int getFontMetricsInt(FontMetricsInt m) { FontMetricsInt f = getFontMetricsInt(); if (m != null) { m.top = f.top; m.ascent = f.ascent; m.descent = f.descent; m.bottom = f.bottom; m.leading = 0; } return f.descent - f.ascent; }
    public void getTextBounds(CharSequence s, int b, int e, Rect r) { getTextBounds(s.toString(), b, e, r); }
    public boolean hasGlyph(String s) { return true; }
    public int getTextWidths(String s, float[] w) { float[] a = advances(s); for (int i = 0; i < s.length(); i++) w[i] = a[i + 1] - a[i]; return s.length(); }
    public float measureText(char[] c, int i, int n) { return measureText(new String(c, i, n)); }
}

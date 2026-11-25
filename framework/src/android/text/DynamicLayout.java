package android.text;

/** A layout that is broken again when its text has changed. */
public class DynamicLayout extends Layout {
    private final CharSequence display;
    private final TextUtils.TruncateAt cut;
    private final int cutWidth;
    private String broken;
    public DynamicLayout(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, boolean pad) { this(t, t, p, w, a, mul, add, pad); }
    public DynamicLayout(CharSequence t, CharSequence display, TextPaint p, int w, Alignment a, float mul, float add, boolean pad) { this(t, display, p, w, a, mul, add, pad, null, 0); }
    public DynamicLayout(CharSequence t, CharSequence display, TextPaint p, int w, Alignment a, float mul, float add, boolean pad, TextUtils.TruncateAt cut, int cutWidth) {
        super(display, p, w, a, mul, add);
        this.display = display;
        this.cut = cut;
        this.cutWidth = cut == null ? w : cutWidth;
    }
    private void reflow() {
        String s = display.toString();
        if (s.equals(broken)) return;
        broken = s;
        flow(Integer.MAX_VALUE, cut, cutWidth);
    }
    @Override public int getLineCount() { reflow(); return super.getLineCount(); }
    @Override public int getLineStart(int i) { reflow(); return super.getLineStart(i); }
    @Override public float getLineWidth(int i) { reflow(); return super.getLineWidth(i); }
    @Override public float getLineMax(int i) { reflow(); return super.getLineMax(i); }
    @Override public float getLineLeft(int i) { reflow(); return super.getLineLeft(i); }

    public static final class Builder {
        private final CharSequence text;
        private final TextPaint paint;
        private final int width;
        private CharSequence display;
        private Alignment align = Alignment.ALIGN_NORMAL;
        private float mul = 1, add;
        private TextUtils.TruncateAt cut;
        private int cutWidth;
        private Builder(CharSequence t, TextPaint p, int w) { text = display = t; paint = p; width = cutWidth = w; }
        public static Builder obtain(CharSequence t, TextPaint p, int w) { return new Builder(t, p, w); }
        public Builder setDisplayText(CharSequence t) { display = t; return this; }
        public Builder setAlignment(Alignment a) { align = a; return this; }
        public Builder setTextDirection(TextDirectionHeuristic d) { return this; }
        public Builder setLineSpacing(float a, float m) { add = a; mul = m; return this; }
        public Builder setIncludePad(boolean b) { return this; }
        public Builder setUseLineSpacingFromFallbacks(boolean b) { return this; }
        public Builder setEllipsizedWidth(int w) { cutWidth = w; return this; }
        public Builder setEllipsize(TextUtils.TruncateAt c) { cut = c; return this; }
        public Builder setBreakStrategy(int s) { return this; }
        public Builder setHyphenationFrequency(int f) { return this; }
        public Builder setJustificationMode(int m) { return this; }
        public DynamicLayout build() { return new DynamicLayout(text, display, paint, width, align, mul, add, true, cut, cutWidth); }
    }
}

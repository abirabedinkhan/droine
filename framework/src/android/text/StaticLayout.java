package android.text;

public class StaticLayout extends Layout {
    public StaticLayout(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, boolean pad) { this(t, 0, t.length(), p, w, a, mul, add, pad); }
    public StaticLayout(CharSequence t, int b, int e, TextPaint p, int w, Alignment a, float mul, float add, boolean pad) { this(t, b, e, p, w, a, mul, add, pad, null, 0); }
    public StaticLayout(CharSequence t, int b, int e, TextPaint p, int w, Alignment a, float mul, float add, boolean pad, TextUtils.TruncateAt cut, int cutWidth) { this(t, b, e, p, w, a, null, mul, add, pad, cut, cutWidth, Integer.MAX_VALUE); }
    public StaticLayout(CharSequence t, int b, int e, TextPaint p, int w, Alignment a, TextDirectionHeuristic d, float mul, float add, boolean pad, TextUtils.TruncateAt cut, int cutWidth, int max) {
        super(b == 0 && e == t.length() ? t : t.subSequence(b, e), p, w, a, mul, add);
        flow(max, cut, cut == null ? w : cutWidth);
    }
    /** Without lines yet. */
    StaticLayout(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, Void v) { super(t, p, w, a, mul, add); }
    public int getLineExtra(int i) { return 0; }
    public int getHeight(boolean cap) { return getHeight(); }

    public static final class Builder {
        private CharSequence text;
        private int start, end, width, cutWidth, max = Integer.MAX_VALUE;
        private TextPaint paint;
        private Alignment align = Alignment.ALIGN_NORMAL;
        private float mul = 1, add;
        private TextUtils.TruncateAt cut;
        private Builder() {}
        public static Builder obtain(CharSequence t, int b, int e, TextPaint p, int w) {
            Builder r = new Builder();
            r.paint = p;
            return r.setText(t, b, e).setWidth(w);
        }
        public Builder setText(CharSequence t) { return setText(t, 0, t.length()); }
        public Builder setText(CharSequence t, int b, int e) { text = t; start = b; end = e; return this; }
        public Builder setPaint(TextPaint p) { paint = p; return this; }
        public Builder setWidth(int w) { width = w; if (cut == null) cutWidth = w; return this; }
        public Builder setAlignment(Alignment a) { align = a; return this; }
        public Builder setTextDirection(TextDirectionHeuristic d) { return this; }
        public Builder setLineSpacing(float a, float m) { add = a; mul = m; return this; }
        public Builder setIncludePad(boolean b) { return this; }
        public Builder setUseLineSpacingFromFallbacks(boolean b) { return this; }
        public Builder setEllipsizedWidth(int w) { cutWidth = w; return this; }
        public Builder setEllipsize(TextUtils.TruncateAt c) { cut = c; return this; }
        public Builder setMaxLines(int n) { max = n; return this; }
        public Builder setBreakStrategy(int s) { return this; }
        public Builder setHyphenationFrequency(int f) { return this; }
        public Builder setIndents(int[] l, int[] r) { return this; }
        public Builder setJustificationMode(int m) { return this; }
        public StaticLayout build() { return new StaticLayout(text, start, end, paint, width, align, null, mul, add, true, cut, cutWidth, max); }
    }
}

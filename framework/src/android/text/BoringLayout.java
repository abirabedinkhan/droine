package android.text;

import android.graphics.Paint;

/** One line of plain text. */
public class BoringLayout extends Layout implements TextUtils.EllipsizeCallback {
    public static class Metrics extends Paint.FontMetricsInt { public int width; }
    public BoringLayout(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, Metrics m, boolean pad) { this(t, p, w, a, mul, add, m, pad, null, w); }
    public BoringLayout(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, Metrics m, boolean pad, TextUtils.TruncateAt cut, int cutWidth) {
        super(t, p, w, a, mul, add);
        if (cut != null) flow(1, cut, cutWidth);
        else lines(new int[] {0, t.length()}, new float[] {m == null ? Layout.advances(t, 0, t.length(), p)[t.length()] : m.width}, 0, 0, w);
    }
    public BoringLayout(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, Metrics m, boolean pad, TextUtils.TruncateAt cut, int cutWidth, boolean fallback) { this(t, p, w, a, mul, add, m, pad, cut, cutWidth); }
    public static BoringLayout make(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, Metrics m, boolean pad) { return new BoringLayout(t, p, w, a, mul, add, m, pad); }
    public static BoringLayout make(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, Metrics m, boolean pad, TextUtils.TruncateAt cut, int cutWidth) { return new BoringLayout(t, p, w, a, mul, add, m, pad, cut, cutWidth); }
    public static BoringLayout make(CharSequence t, TextPaint p, int w, Alignment a, Metrics m, boolean pad, TextUtils.TruncateAt cut, int cutWidth, boolean fallback) { return new BoringLayout(t, p, w, a, 1, 0, m, pad, cut, cutWidth); }
    public BoringLayout replaceOrMake(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, Metrics m, boolean pad) { return make(t, p, w, a, mul, add, m, pad); }
    public BoringLayout replaceOrMake(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, Metrics m, boolean pad, TextUtils.TruncateAt cut, int cutWidth) { return make(t, p, w, a, mul, add, m, pad, cut, cutWidth); }
    public BoringLayout replaceOrMake(CharSequence t, TextPaint p, int w, Alignment a, Metrics m, boolean pad, TextUtils.TruncateAt cut, int cutWidth, boolean fallback) { return make(t, p, w, a, m, pad, cut, cutWidth, fallback); }
    public static Metrics isBoring(CharSequence t, TextPaint p) { return isBoring(t, p, null); }
    public static Metrics isBoring(CharSequence t, TextPaint p, Metrics m) {
        if (t.toString().indexOf('\n') >= 0 || t.toString().indexOf('\t') >= 0) return null;
        if (t instanceof Spanned s && s.getSpans(0, s.length(), android.text.style.ParagraphStyle.class).length > 0) return null;
        if (m == null) m = new Metrics();
        m.ascent = Math.round(p.ascent());
        m.descent = Math.round(p.descent());
        m.top = m.ascent;
        m.bottom = m.descent;
        float[] a = Layout.advances(t, 0, t.length(), p);
        m.width = (int) Math.ceil(a[a.length - 1]);
        return m;
    }
    public static Metrics isBoring(CharSequence t, TextPaint p, TextDirectionHeuristic d, Metrics m) { return isBoring(t, p, m); }
    public static Metrics isBoring(CharSequence t, TextPaint p, TextDirectionHeuristic d, boolean fallback, Metrics m) { return isBoring(t, p, m); }
    public void ellipsized(int a, int b) {}
}

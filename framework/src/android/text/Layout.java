package android.text;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;

/** Lines of text with one line height, written from left to right. */
public abstract class Layout {
    public enum Alignment { ALIGN_NORMAL, ALIGN_OPPOSITE, ALIGN_CENTER, ALIGN_LEFT, ALIGN_RIGHT }
    public static class Directions {}
    public static final int DIR_LEFT_TO_RIGHT = 1, DIR_RIGHT_TO_LEFT = -1;
    public static final int BREAK_STRATEGY_SIMPLE = 0, BREAK_STRATEGY_HIGH_QUALITY = 1, BREAK_STRATEGY_BALANCED = 2;
    public static final int HYPHENATION_FREQUENCY_NONE = 0, HYPHENATION_FREQUENCY_NORMAL = 1, HYPHENATION_FREQUENCY_FULL = 2;
    public static final int JUSTIFICATION_MODE_NONE = 0, JUSTIFICATION_MODE_INTER_WORD = 1;
    private static final Directions LTR = new Directions();
    private CharSequence text;
    private TextPaint paint;
    private Alignment align;
    private int width;
    private float mul, add;
    /** Start of every line and the end of the last, and their widths. */
    private int[] starts = {0, 0};
    private float[] widths = {0};
    private int ellipsisStart, ellipsisCount, ellipsizedWidth;
    protected Layout(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add) {
        if (w < 0) throw new IllegalArgumentException("Layout: " + w + " < 0");
        text = t;
        paint = p;
        width = ellipsizedWidth = w;
        align = a;
        this.mul = mul;
        this.add = add;
    }
    /** Host hook: lines that the view already broke. */
    public static Layout of(CharSequence t, TextPaint p, int w, Alignment a, float mul, float add, int[] starts, float[] widths, int ellipsisStart, int ellipsisCount) {
        Layout l = new StaticLayout(t, p, w, a, mul, add, null);
        l.lines(starts, widths, ellipsisStart, ellipsisCount, w);
        return l;
    }
    final void lines(int[] s, float[] w, int start, int count, int ellipsized) { starts = s; widths = w; ellipsisStart = start; ellipsisCount = count; ellipsizedWidth = ellipsized; }
    /**
     * Running advances of t[b, e): a[i] is the width of its first i characters. Spans that change
     * metrics (size, typeface, scale) apply, as they do when the text is drawn.
     */
    static float[] advances(CharSequence t, int b, int e, TextPaint p) {
        if (!(t instanceof Spanned sp) || sp.nextSpanTransition(b, e, android.text.style.MetricAffectingSpan.class) >= e && sp.getSpans(b, e, android.text.style.MetricAffectingSpan.class).length == 0)
            return p.advances(t.subSequence(b, e).toString());
        float[] out = new float[e - b + 1];
        float x = 0;
        for (int at = b; at < e; ) {
            android.text.style.ReplacementSpan r = replacement(sp, at, e);
            int next = r != null ? Math.min(e, sp.getSpanEnd(r)) : sp.nextSpanTransition(at, e, android.text.style.MetricAffectingSpan.class);
            TextPaint tp = new TextPaint(p);
            for (android.text.style.MetricAffectingSpan m : sp.getSpans(at, next, android.text.style.MetricAffectingSpan.class)) if (!(m instanceof android.text.style.ReplacementSpan)) m.updateMeasureState(tp);
            if (r != null) {
                // One object as wide as the span says; offsets inside it sit at its start.
                float w = r.getSize(tp, t, at, next, null);
                for (int i = at - b + 1; i < next - b; i++) out[i] = x;
                x += w;
                out[next - b] = x;
            } else {
                float[] a = tp.advances(t.subSequence(at, next).toString());
                for (int i = 1; i < a.length; i++) out[at - b + i] = x + a[i];
                x += a[a.length - 1];
            }
            at = next;
        }
        return out;
    }
    /** The replacement span that covers the character at {@code at}, if one does. */
    static android.text.style.ReplacementSpan replacement(Spanned sp, int at, int e) {
        for (android.text.style.ReplacementSpan r : sp.getSpans(at, Math.min(e, at + 1), android.text.style.ReplacementSpan.class))
            if (sp.getSpanStart(r) <= at && sp.getSpanEnd(r) > at) return r;
        return null;
    }
    /** Breaks the text at the layout's width. */
    final void flow(int max, TextUtils.TruncateAt cut, int ellipsized) {
        String s = text.toString();
        java.util.ArrayList<Integer> at = new java.util.ArrayList<>();
        java.util.ArrayList<Float> ws = new java.util.ArrayList<>();
        int base = 0, elStart = 0, elCount = 0;
        outer:
        for (String para : s.split("\n", -1)) {
            float[] adv = advances(text, base, base + para.length(), paint);
            int b = 0, n = para.length();
            do {
                if (at.size() == max) {
                    // The rest does not fit.
                    if (cut == TextUtils.TruncateAt.END) {
                        int from = at.get(max - 1), to = Math.min(s.length(), base + b);
                        String last = s.substring(from, to);
                        float dots = paint.measureText("…");
                        int k = paint.breakText(last, true, Math.max(0, ellipsized - dots), null);
                        elStart = k;
                        elCount = s.length() - from - k;
                        ws.set(max - 1, paint.measureText(last.substring(0, k)) + dots);
                    }
                    at.add(cut == null ? base + b : s.length());
                    break outer;
                }
                int e = n;
                if (adv[n] - adv[b] > width) {
                    e = b;
                    while (e < n && adv[e + 1] - adv[b] <= width) e++;
                    int sp = e;
                    while (sp > b && !(sp < n && para.charAt(sp) == ' ') && para.charAt(sp - 1) != ' ' && para.charAt(sp - 1) != '-') sp--;
                    if (sp > b) { e = sp; while (e < n && para.charAt(e) == ' ') e++; }
                    if (e == b) e++;
                    if (e < n && Character.isLowSurrogate(para.charAt(e))) e++;
                }
                int trim = e;
                while (e < n && trim > b && para.charAt(trim - 1) == ' ') trim--;
                at.add(base + b);
                ws.add(adv[trim] - adv[b]);
                b = e;
            } while (b < n);
            base += n + 1;
        }
        if (at.size() == ws.size()) at.add(s.length());
        float[] w = new float[ws.size()];
        for (int i = 0; i < w.length; i++) w[i] = ws.get(i);
        // One line that is too long.
        if (max == 1 && cut != null && elCount == 0 && w.length == 1 && w[0] > ellipsized) {
            float dots = paint.measureText("…");
            elStart = paint.breakText(s, true, Math.max(0, ellipsized - dots), null);
            elCount = s.length() - elStart;
            w[0] = ellipsized;
        }
        lines(at.stream().mapToInt(Integer::intValue).toArray(), w, elStart, elCount, ellipsized);
    }
    private float height1() { return paint.getFontSpacing() * mul + add; }

    public final CharSequence getText() { return text; }
    public final TextPaint getPaint() { return paint; }
    public final int getWidth() { return width; }
    public int getEllipsizedWidth() { return ellipsizedWidth; }
    public final void increaseWidthTo(int w) { if (w < width) throw new RuntimeException("attempted to reduce Layout width"); width = w; }
    public int getHeight() { return getLineTop(getLineCount()); }
    public final Alignment getAlignment() { return align; }
    public final float getSpacingMultiplier() { return mul; }
    public final float getSpacingAdd() { return add; }
    public int getLineCount() { return widths.length; }
    public int getLineTop(int i) { return Math.round(i * height1()); }
    public int getLineDescent(int i) { return Math.round(paint.descent() + height1() - paint.getFontSpacing()); }
    public int getLineStart(int i) { return starts[i]; }
    public int getParagraphDirection(int i) { return DIR_LEFT_TO_RIGHT; }
    public boolean getLineContainsTab(int i) { return false; }
    public Directions getLineDirections(int i) { return LTR; }
    public int getTopPadding() { return 0; }
    public int getBottomPadding() { return 0; }
    public int getEllipsisStart(int i) { return i == getLineCount() - 1 ? ellipsisStart : 0; }
    public int getEllipsisCount(int i) { return i == getLineCount() - 1 ? ellipsisCount : 0; }
    public int getStartHyphenEdit(int i) { return 0; }
    public int getEndHyphenEdit(int i) { return 0; }
    public int getIndentAdjust(int i, Alignment a) { return 0; }
    public boolean isFallbackLineSpacingEnabled() { return false; }
    public int getLineBounds(int i, Rect r) {
        if (r != null) r.set(0, getLineTop(i), width, getLineBottom(i));
        return getLineBaseline(i);
    }
    public final int getLineEnd(int i) { return getLineStart(i + 1); }
    public int getLineVisibleEnd(int i) {
        int e = getLineEnd(i), s = getLineStart(i);
        if (i == getLineCount() - 1) return e;
        while (e > s && (text.charAt(e - 1) == '\n' || text.charAt(e - 1) == ' ')) e--;
        return e;
    }
    public final int getLineBottom(int i) { return getLineTop(i + 1); }
    public int getLineBottom(int i, boolean spacing) { return getLineTop(i + 1) - (spacing ? 0 : Math.round(height1() - paint.getFontSpacing())); }
    public final int getLineBaseline(int i) { return getLineTop(i + 1) - getLineDescent(i); }
    public final int getLineAscent(int i) { return getLineTop(i) - getLineBaseline(i); }
    public float getLineMax(int i) { return widths[i]; }
    public float getLineWidth(int i) { return widths[i]; }
    public float getLineLeft(int i) {
        float room = width - widths[i];
        return align == Alignment.ALIGN_CENTER ? room / 2 : align == Alignment.ALIGN_OPPOSITE || align == Alignment.ALIGN_RIGHT ? room : 0;
    }
    public float getLineRight(int i) { return getLineLeft(i) + widths[i]; }
    public int getLineForVertical(int y) { return Math.max(0, Math.min(getLineCount() - 1, (int) Math.floor(y / Math.max(1, height1())))); }
    public int getLineForOffset(int at) {
        int i = 0;
        while (i < getLineCount() - 1 && getLineStart(i + 1) <= at) i++;
        return i;
    }
    public boolean isRtlCharAt(int at) { return false; }
    public boolean isLevelBoundary(int at) { return false; }
    private String line(int i) { return text.subSequence(getLineStart(i), Math.min(text.length(), getLineEnd(i))).toString().replace("\n", ""); }
    public float getPrimaryHorizontal(int at) {
        int i = getLineForOffset(at);
        int ls = getLineStart(i);
        float[] a = advances(text, ls, ls + line(i).length(), paint);
        return getLineLeft(i) + a[Math.max(0, Math.min(a.length - 1, at - getLineStart(i)))];
    }
    public float getSecondaryHorizontal(int at) { return getPrimaryHorizontal(at); }
    public int getOffsetForHorizontal(int i, float x) {
        int ls = getLineStart(i);
        float[] a = advances(text, ls, ls + line(i).length(), paint);
        float left = getLineLeft(i);
        int best = 0;
        for (int k = 1; k < a.length; k++) if (Math.abs(a[k] + left - x) < Math.abs(a[best] + left - x)) best = k;
        // A wrapped line's end belongs to the next line.
        if (i < getLineCount() - 1 && best > 0 && best == getLineEnd(i) - getLineStart(i)) best--;
        return getLineStart(i) + best;
    }
    public int getOffsetToLeftOf(int at) { return Math.max(0, at - 1); }
    public int getOffsetToRightOf(int at) { return Math.min(text.length(), at + 1); }
    public final Alignment getParagraphAlignment(int i) { return align; }
    public final int getParagraphLeft(int i) { return 0; }
    public final int getParagraphRight(int i) { return width; }
    public void getCursorPath(int at, Path p, CharSequence t) {
        int i = getLineForOffset(at);
        float x = getPrimaryHorizontal(at);
        p.reset();
        p.moveTo(x, getLineTop(i));
        p.lineTo(x, getLineBottom(i));
    }
    public void getSelectionPath(int from, int to, Path p) {
        p.reset();
        if (from == to) return;
        if (from > to) { int t = from; from = to; to = t; }
        for (int i = getLineForOffset(from), last = getLineForOffset(to); i <= last; i++) {
            float a = i == getLineForOffset(from) ? getPrimaryHorizontal(from) : getLineLeft(i), b = i == last ? getPrimaryHorizontal(to) : getLineRight(i);
            p.addRect(new RectF(a, getLineTop(i), b, getLineBottom(i)), Path.Direction.CW);
        }
    }
    protected final boolean isSpanned() { return text instanceof Spanned; }
    public void draw(Canvas c) { draw(c, null, null, 0); }
    /** Android 14: highlights, then the selection, then the text. */
    public void draw(Canvas c, java.util.List<Path> highlights, java.util.List<Paint> paints, Path selection, Paint selectionPaint, int offset) {
        if (highlights != null && paints != null) for (int i = 0; i < Math.min(highlights.size(), paints.size()); i++) if (highlights.get(i) != null) c.drawPath(highlights.get(i), paints.get(i));
        draw(c, selection, selectionPaint, offset);
    }
    public void draw(Canvas c, Path highlight, Paint hp, int offset) {
        if (highlight != null && hp != null) c.drawPath(highlight, hp);
        for (int i = 0; i < getLineCount(); i++) {
            float y = getLineTop(i) - paint.ascent();
            if (!(text instanceof Spanned sp)) {
                String t = line(i);
                if (getEllipsisCount(i) > 0) t = t.substring(0, Math.min(t.length(), getEllipsisStart(i))) + "…";
                c.drawText(t, getLineLeft(i), y, paint);
                continue;
            }
            // Runs between span changes, each with the paint its character styles give.
            int b = getLineStart(i), e = Math.min(text.length(), getLineEnd(i));
            while (e > b && text.charAt(e - 1) == '\n') e--;
            boolean dots = getEllipsisCount(i) > 0;
            if (dots) e = Math.min(e, b + getEllipsisStart(i));
            TextPaint last = paint;
            float x = getLineLeft(i);
            for (int at = b; at < e; ) {
                android.text.style.ReplacementSpan r = replacement(sp, at, e);
                int next = r != null ? Math.min(e, sp.getSpanEnd(r)) : sp.nextSpanTransition(at, e, android.text.style.CharacterStyle.class);
                TextPaint tp = new TextPaint(paint);
                for (android.text.style.CharacterStyle cs : sp.getSpans(at, next, android.text.style.CharacterStyle.class)) {
                    if (cs instanceof android.text.style.ReplacementSpan) continue;
                    if (cs instanceof android.text.style.MetricAffectingSpan m) m.updateMeasureState(tp);
                    cs.updateDrawState(tp);
                }
                if (r != null) {
                    float w = r.getSize(tp, text, at, next, null);
                    r.draw(c, text, at, next, x, getLineTop(i), Math.round(y), getLineBottom(i), tp);
                    x += w;
                    at = next;
                    last = tp;
                    continue;
                }
                String run = text.subSequence(at, next).toString();
                if (tp.bgColor != 0) {
                    Paint bg = new Paint();
                    bg.setColor(tp.bgColor);
                    c.drawRect(x, getLineTop(i), x + tp.measureText(run), getLineBottom(i), bg);
                }
                c.drawText(run, x, y + tp.baselineShift, tp);
                x += tp.measureText(run);
                at = next;
                last = tp;
            }
            if (dots) c.drawText("\u2026", x, y + last.baselineShift, last);
        }
    }
    public static float getDesiredWidth(CharSequence t, TextPaint p) { return getDesiredWidth(t, 0, t.length(), p); }
    public static float getDesiredWidth(CharSequence t, int a, int b, TextPaint p) {
        float w = 0;
        int at = a;
        for (String s : t.subSequence(a, b).toString().split("\n", -1)) {
            float[] adv = advances(t, at, at + s.length(), p);
            w = Math.max(w, adv[adv.length - 1]);
            at += s.length() + 1;
        }
        return w;
    }
}

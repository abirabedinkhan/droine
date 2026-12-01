package android.widget;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

public class TextView extends View {
    public enum BufferType { NORMAL, SPANNABLE, EDITABLE }
    public interface OnEditorActionListener { boolean onEditorAction(TextView v, int id, KeyEvent e); }
    private static final int[] A = {android.R.attr.text, android.R.attr.textSize, android.R.attr.textColor, android.R.attr.textStyle, android.R.attr.gravity, android.R.attr.hint, android.R.attr.textColorHint, android.R.attr.maxLines, android.R.attr.lines,
        android.R.attr.singleLine, android.R.attr.textAllCaps, android.R.attr.inputType, android.R.attr.typeface, android.R.attr.lineSpacingExtra, android.R.attr.lineSpacingMultiplier, android.R.attr.textAppearance, android.R.attr.ellipsize,
        android.R.attr.drawableLeft, android.R.attr.drawableStart, android.R.attr.drawablePadding, android.R.attr.password, android.R.attr.minLines, android.R.attr.maxLength, android.R.attr.fontFamily, android.R.attr.imeOptions, android.R.attr.drawableTop};
    private static final int[] APPEARANCE = {android.R.attr.textSize, android.R.attr.textColor, android.R.attr.textStyle, android.R.attr.textAllCaps};
    /** A laid-out line: characters [b, e) of the shown text. */
    record Line(int b, int e, float width) {}
    final TextPaint paint = new TextPaint();
    CharSequence text = "";
    private CharSequence hint;
    private ColorStateList color, hintColor;
    private int gravity = Gravity.TOP | Gravity.LEFT, maxLines = Integer.MAX_VALUE, minLines = 1, inputType, drawPad, imeOptions;
    private boolean caps, single;
    private TextUtils.TruncateAt ellipsize;
    private float spAdd, spMul = 1;
    private Drawable left, top, right, bottom;
    private android.text.method.TransformationMethod transform;
    private android.text.method.MovementMethod movement;
    private InputFilter[] filters = {};
    private int maxWidth = Integer.MAX_VALUE, maxHeight = Integer.MAX_VALUE;
    List<Line> lines = List.of();
    private int lineWidth = -1;
    private final List<TextWatcher> watchers = new ArrayList<>();
    OnEditorActionListener editorAction;

    public TextView(Context c) { this(c, null); }
    public TextView(Context c, AttributeSet a) { this(c, a, android.R.attr.textViewStyle); }
    public TextView(Context c, AttributeSet a, int d) { this(c, a, d, 0); }
    public TextView(Context c, AttributeSet set, int d, int res) {
        super(c, set, d, res);
        paint.setTextSize(sp(14));
        TypedArray th = c.obtainStyledAttributes(new int[] {android.R.attr.textColorPrimary, android.R.attr.textColorHint});
        color = th.getColorStateList(0);
        hintColor = th.getColorStateList(1);
        TypedArray a = c.obtainStyledAttributes(set, A, d, res);
        int ap = a.getResourceId(15, 0);
        if (ap != 0) setTextAppearance(ap);
        if (a.hasValue(1)) paint.setTextSize(a.getDimension(1, 0));
        if (a.getColorStateList(2) != null) color = a.getColorStateList(2);
        int style = a.getInt(3, -1), face = a.getInt(12, 0);
        String fam = a.getString(23);
        if (style >= 0 || face == 3 || fam != null) paint.setTypeface(face == 3 || "monospace".equals(fam) ? Typeface.create("monospace", Math.max(0, style)) : Typeface.defaultFromStyle(fam != null && fam.contains("medium") && style <= 0 ? 1 : Math.max(0, style)));
        gravity = a.getInt(4, gravity);
        hint = a.getText(5);
        if (a.getColorStateList(6) != null) hintColor = a.getColorStateList(6);
        maxLines = a.getInt(7, maxLines);
        minLines = a.getInt(21, 1);
        if (a.hasValue(8)) minLines = maxLines = a.getInt(8, 1);
        single = a.getBoolean(9, false);
        caps = a.getBoolean(10, caps);
        inputType = a.getInt(11, a.getBoolean(20, false) ? 0x81 : 0);
        spAdd = a.getDimension(13, 0);
        spMul = a.getFloat(14, 1);
        int el = a.getInt(16, 0);
        if (el > 0 && el <= 4) ellipsize = TextUtils.TruncateAt.values()[el - 1];
        left = a.getDrawable(18) != null ? a.getDrawable(18) : a.getDrawable(17);
        top = a.getDrawable(25);
        drawPad = a.getDimensionPixelSize(19, 0);
        int maxLength = a.getInt(22, -1);
        if (maxLength >= 0) setFilters(new InputFilter[] {new InputFilter.LengthFilter(maxLength)});
        imeOptions = a.getInt(24, 0);
        if (inputType != 0 && (inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0 && this instanceof EditText) single = true;
        if (a.getText(0) != null) setText(a.getText(0));
    }
    private float sp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics()); }
    private void relayout() { lineWidth = -1; requestLayout(); invalidate(); }

    public CharSequence getText() { return text; }
    public final void setText(CharSequence t) { setText(t, BufferType.NORMAL); }
    public void setText(CharSequence t, BufferType b) {
        if (t == null) t = "";
        for (InputFilter f : filters) { CharSequence r = f.filter(t, 0, t.length(), new SpannableStringBuilder(""), 0, 0); if (r != null) t = r; }
        CharSequence old = text;
        int n = t.length();
        for (TextWatcher w : new ArrayList<>(watchers)) w.beforeTextChanged(old, 0, old.length(), n);
        text = store(t, b);
        relayout();
        onTextChanged(text, 0, old.length(), n);
        for (TextWatcher w : new ArrayList<>(watchers)) w.onTextChanged(text, 0, old.length(), n);
        if (!watchers.isEmpty()) sendAfter(text instanceof Editable e ? e : new SpannableStringBuilder(text));
    }
    public final void setText(int id) { setText(getContext().getText(id)); }
    public final void setText(char[] c, int off, int n) { setText(new String(c, off, n)); }
    public final void append(CharSequence t) { append(t, 0, t.length()); }
    public void append(CharSequence t, int a, int b) {
        if (text instanceof Editable e) e.append(t, a, b);
        else setText(TextUtils.concat(text, t.subSequence(a, b)), BufferType.EDITABLE);
    }
    /** The kind of text kept: editable, spannable, or an immutable copy. */
    CharSequence store(CharSequence t, BufferType b) {
        if (b == BufferType.EDITABLE) return editable(t);
        if (b == BufferType.SPANNABLE || movement != null) return new SpannableString(t);
        return t instanceof Spanned ? new SpannedString(t) : t.toString();
    }
    /** Text whose edits, by the user or the app, reach the watchers with their exact position. */
    final Editable editable(CharSequence t) {
        SpannableStringBuilder e = new SpannableStringBuilder(t);
        for (Changes c : e.getSpans(0, e.length(), Changes.class)) e.removeSpan(c);
        e.setFilters(filters);
        e.setSpan(new Changes(), 0, e.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        return e;
    }
    private final class Changes implements TextWatcher, SpanWatcher {
        public void beforeTextChanged(CharSequence s, int a, int n, int m) { if (s == text) for (TextWatcher w : new ArrayList<>(watchers)) w.beforeTextChanged(s, a, n, m); }
        public void onTextChanged(CharSequence s, int a, int n, int m) {
            if (s != text) return;
            relayout();
            TextView.this.onTextChanged(s, a, n, m);
            for (TextWatcher w : new ArrayList<>(watchers)) w.onTextChanged(s, a, n, m);
        }
        public void afterTextChanged(Editable e) { if (e == text) sendAfter(e); }
        public void onSpanAdded(Spannable t, Object o, int a, int b) { if (t == text) invalidate(); }
        public void onSpanRemoved(Spannable t, Object o, int a, int b) { if (t == text) invalidate(); }
        public void onSpanChanged(Spannable t, Object o, int a, int b, int c, int d) { if (t == text) invalidate(); }
    }
    private void sendAfter(Editable e) { for (TextWatcher w : new ArrayList<>(watchers)) w.afterTextChanged(e); }
    protected void onTextChanged(CharSequence s, int b, int before, int n) {}
    public int length() { return text.length(); }
    public void addTextChangedListener(TextWatcher w) { watchers.add(w); }
    public void removeTextChangedListener(TextWatcher w) { watchers.remove(w); }
    public CharSequence getHint() { return hint; }
    public final void setHint(CharSequence h) { hint = h; relayout(); }
    public final void setHint(int id) { setHint(getContext().getText(id)); }
    public TextPaint getPaint() { return paint; }
    public float getTextSize() { return paint.getTextSize(); }
    public void setTextSize(float s) { setTextSize(TypedValue.COMPLEX_UNIT_SP, s); }
    public void setTextSize(int unit, float s) { paint.setTextSize(TypedValue.applyDimension(unit, s, getResources().getDisplayMetrics())); relayout(); }
    public void setTextColor(int c) { color = ColorStateList.valueOf(c); invalidate(); }
    public void setTextColor(ColorStateList c) { color = c; invalidate(); }
    public final ColorStateList getTextColors() { return color; }
    public final int getCurrentTextColor() { return color.getColorForState(getDrawableState(), color.getDefaultColor()); }
    public final void setHintTextColor(int c) { hintColor = ColorStateList.valueOf(c); invalidate(); }
    public Typeface getTypeface() { return paint.getTypeface(); }
    public void setTypeface(Typeface t) { paint.setTypeface(t); relayout(); }
    public void setTypeface(Typeface t, int style) { setTypeface(Typeface.create(t, style)); }
    public void setTextAppearance(int res) {
        TypedArray a = getContext().obtainStyledAttributes(res, APPEARANCE);
        if (a.hasValue(0)) paint.setTextSize(a.getDimension(0, 0));
        if (a.getColorStateList(1) != null) color = a.getColorStateList(1);
        if (a.hasValue(2)) paint.setTypeface(Typeface.defaultFromStyle(a.getInt(2, 0)));
        caps = a.getBoolean(3, caps);
        relayout();
    }
    public void setTextAppearance(Context c, int res) { setTextAppearance(res); }
    public int getGravity() { return gravity; }
    /** The gravity with its horizontal part as textAlignment says. */
    private int textGravity() {
        int h = switch (getTextAlignment()) {
            case TEXT_ALIGNMENT_TEXT_START, TEXT_ALIGNMENT_VIEW_START -> Gravity.LEFT;
            case TEXT_ALIGNMENT_TEXT_END, TEXT_ALIGNMENT_VIEW_END -> Gravity.RIGHT;
            case TEXT_ALIGNMENT_CENTER -> Gravity.CENTER_HORIZONTAL;
            default -> -1;
        };
        return h < 0 ? gravity : gravity & ~Gravity.HORIZONTAL_GRAVITY_MASK | h;
    }
    public void setGravity(int g) { gravity = g; invalidate(); }
    public void setMaxLines(int n) { maxLines = n; relayout(); }
    public int getMaxLines() { return maxLines; }
    public void setMinLines(int n) { minLines = n; relayout(); }
    public void setLines(int n) { minLines = maxLines = n; relayout(); }
    public void setSingleLine() { setSingleLine(true); }
    public void setSingleLine(boolean b) { single = b; relayout(); }
    public boolean isSingleLine() { return single; }
    public void setAllCaps(boolean b) { caps = b; relayout(); }
    public void setEllipsize(TextUtils.TruncateAt t) { ellipsize = t; relayout(); }
    public void setLineSpacing(float add, float mul) { spAdd = add; spMul = mul; relayout(); }
    public int getLineHeight() { return Math.round(paint.getFontSpacing() * spMul + spAdd); }
    public int getLineCount() { return lines.size(); }
    public int getInputType() { return inputType; }
    public void setInputType(int t) { inputType = t; relayout(); }
    public void setImeOptions(int o) { imeOptions = o; }
    public int getImeOptions() { return imeOptions; }
    public void setMinWidth(int w) { setMinimumWidth(w); }
    public void setMinHeight(int h) { setMinimumHeight(h); }
    public void setOnEditorActionListener(OnEditorActionListener l) { editorAction = l; }
    public void setCompoundDrawablePadding(int p) { drawPad = p; relayout(); }
    public void setCompoundDrawablesWithIntrinsicBounds(Drawable l, Drawable t, Drawable r, Drawable b) { left = l; top = t; right = r; bottom = b; relayout(); }
    public void setCompoundDrawablesWithIntrinsicBounds(int l, int t, int r, int b) { left = l == 0 ? null : getContext().getDrawable(l); top = t == 0 ? null : getContext().getDrawable(t); relayout(); }
    public void setTextIsSelectable(boolean b) {}
    public void setError(CharSequence e) { throw new dev.droine.rt.UnsupportedError("TextView.setError", "not implemented"); }
    public final void setMovementMethod(android.text.method.MovementMethod m) { movement = m; }
    public final android.text.method.MovementMethod getMovementMethod() { return movement; }
    public void setIncludeFontPadding(boolean b) {}
    public void setPaintFlags(int f) { paint.setFlags(f); }
    public int getPaintFlags() { return paint.getFlags(); }
    boolean isPassword() { int v = inputType & 0xff0, k = inputType & 15; return k == 1 && v == 0x80 || k == 2 && v == 0x10; }

    /** Text as displayed. */
    String shown() {
        if (transform != null) { CharSequence t = transform.getTransformation(text, this); if (t != null && t.length() == text.length()) return single ? t.toString().replace('\n', ' ') : t.toString(); }
        String s = text.toString();
        if (isPassword()) s = "•".repeat(s.length());
        if (single) s = s.replace('\n', ' ');
        return caps ? s.toUpperCase() : s;
    }
    int extraLeft() { return left == null ? 0 : left.getIntrinsicWidth() + drawPad; }
    int extraTop() { return top == null ? 0 : top.getIntrinsicHeight() + drawPad; }
    private List<Line> breakLines(String s, int width) {
        List<Line> out = new ArrayList<>();
        int at = 0;
        for (String para : s.split("\n", -1)) {
            float[] adv = paint.advances(para);
            int b = 0, n = para.length();
            do {
                int e = n;
                if (!single && adv[n] - adv[b] > width) {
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
                out.add(new Line(at + b, at + e, adv[trim] - adv[b]));
                b = e;
            } while (b < n);
            at += n + 1;
        }
        return out;
    }
    private void ensure(int width) {
        if (lineWidth == width) return;
        lineWidth = width;
        String s = shown();
        lines = breakLines(s.isEmpty() && hint != null ? hint.toString() : s, width);
    }
    private int shownLines() { return single ? 1 : Math.max(minLines, Math.min(maxLines, lines.size())); }
    @Override protected void onMeasure(int ws, int hs) {
        int padW = getPaddingLeft() + getPaddingRight() + extraLeft(), padH = getPaddingTop() + getPaddingBottom() + extraTop();
        int avail = MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED ? 1 << 28 : Math.max(0, MeasureSpec.getSize(ws) - padW);
        ensure(avail);
        float w = 0;
        for (Line l : lines) w = Math.max(w, l.width);
        if (top != null) w = Math.max(w, top.getIntrinsicWidth());
        int mw = resolveSize(Math.max((int) Math.ceil(w) + padW, getSuggestedMinimumWidth()), ws);
        int mh = Math.max(Math.round(shownLines() * (paint.getFontSpacing() * spMul + spAdd)) + padH, left == null ? 0 : left.getIntrinsicHeight() + padH);
        setMeasuredDimension(Math.min(mw, Math.max(maxWidth, getSuggestedMinimumWidth())), resolveSize(Math.min(maxHeight, Math.max(mh, getSuggestedMinimumHeight())), hs));
    }
    float lineTop(int i) {
        float lh = paint.getFontSpacing() * spMul + spAdd, total = Math.min(Math.max(lines.size(), 1), single ? 1 : maxLines) * lh;
        int room = getHeight() - getPaddingTop() - getPaddingBottom() - extraTop();
        return getPaddingTop() + extraTop() + Math.max(0, dev.droine.host.Place.v(gravity, room, Math.round(total))) + i * lh;
    }
    float lineLeft(Line l) { int room = getWidth() - getPaddingLeft() - getPaddingRight() - extraLeft(); return getPaddingLeft() + extraLeft() + Math.max(0, dev.droine.host.Place.h(textGravity(), room, Math.round(l.width))); }
    @Override protected void onDraw(Canvas c) {
        int avail = getWidth() - getPaddingLeft() - getPaddingRight() - extraLeft();
        if (lineWidth < avail || lineWidth > avail) ensure(avail);
        String s = shown();
        boolean hinting = s.isEmpty() && hint != null;
        if (hinting) s = hint.toString();
        ColorStateList cl = hinting ? hintColor : color;
        int col = cl == null ? 0xff000000 : cl.getColorForState(getDrawableState(), cl.getDefaultColor());
        if (!isEnabled() && (cl == null || !cl.isStateful())) col = col & 0xffffff | (col >>> 24) / 2 << 24;
        paint.setColor(col);
        if (left != null) { int h = left.getIntrinsicHeight(), y = (getHeight() - h) / 2; left.setBounds(getPaddingLeft(), y, getPaddingLeft() + left.getIntrinsicWidth(), y + h); left.draw(c); }
        if (top != null) { int w = top.getIntrinsicWidth(), x = (getWidth() - w) / 2; top.setBounds(x, getPaddingTop(), x + w, getPaddingTop() + top.getIntrinsicHeight()); top.draw(c); }
        int n = Math.min(lines.size(), single ? 1 : maxLines);
        for (int i = 0; i < n; i++) {
            Line l = lines.get(i);
            String t = s.substring(Math.min(l.b, s.length()), Math.min(l.e, s.length()));
            boolean cut = i == n - 1 && n < lines.size();
            if (ellipsize == TextUtils.TruncateAt.END && (cut || l.width > avail)) {
                float dots = paint.measureText("…");
                int k = paint.breakText(t, true, Math.max(0, avail - dots), null);
                if (k < t.length() || cut) t = t.substring(0, k).stripTrailing() + "…";
            }
            c.drawText(t, lineLeft(l), lineTop(i) - paint.ascent(), paint);
        }
    }
    public Drawable[] getCompoundDrawables() { return new Drawable[] {left, top, right, bottom}; }
    public Drawable[] getCompoundDrawablesRelative() { return getCompoundDrawables(); }
    public void setCompoundDrawables(Drawable l, Drawable t, Drawable r, Drawable b) { setCompoundDrawablesWithIntrinsicBounds(l, t, r, b); }
    public void setCompoundDrawablesRelative(Drawable l, Drawable t, Drawable r, Drawable b) { setCompoundDrawablesWithIntrinsicBounds(l, t, r, b); }
    public void setCompoundDrawablesRelativeWithIntrinsicBounds(Drawable l, Drawable t, Drawable r, Drawable b) { setCompoundDrawablesWithIntrinsicBounds(l, t, r, b); }
    public void setCompoundDrawablesRelativeWithIntrinsicBounds(int l, int t, int r, int b) { setCompoundDrawablesWithIntrinsicBounds(l, t, r, b); }
    public int getCompoundDrawablePadding() { return drawPad; }
    public int getCompoundPaddingLeft() { return getPaddingLeft() + extraLeft(); }
    public int getCompoundPaddingRight() { return getPaddingRight(); }
    public int getCompoundPaddingTop() { return getPaddingTop() + extraTop(); }
    public int getCompoundPaddingBottom() { return getPaddingBottom(); }
    public int getCompoundPaddingStart() { return getCompoundPaddingLeft(); }
    public int getCompoundPaddingEnd() { return getCompoundPaddingRight(); }
    public int getTotalPaddingLeft() { return getCompoundPaddingLeft(); }
    public int getTotalPaddingRight() { return getCompoundPaddingRight(); }
    public int getTotalPaddingTop() { return getCompoundPaddingTop(); }
    public int getTotalPaddingBottom() { return getCompoundPaddingBottom(); }
    public int getExtendedPaddingTop() { return getCompoundPaddingTop(); }
    public int getExtendedPaddingBottom() { return getCompoundPaddingBottom(); }
    public Editable getEditableText() { return text instanceof Editable e ? e : null; }
    public TextUtils.TruncateAt getEllipsize() { return ellipsize; }
    public InputFilter[] getFilters() { return filters; }
    public void setFilters(InputFilter[] f) { if (f == null) throw new IllegalArgumentException(); filters = f; if (text instanceof Editable e) e.setFilters(f); }
    public boolean getIncludeFontPadding() { return true; }
    public float getLineSpacingExtra() { return spAdd; }
    public float getLineSpacingMultiplier() { return spMul; }
    public int getMaxWidth() { return maxWidth; }
    public void setMaxWidth(int w) { maxWidth = w; relayout(); }
    public int getMaxHeight() { return maxHeight; }
    public void setMaxHeight(int h) { maxHeight = h; relayout(); }
    public int getMinLines() { return minLines; }
    public int getMinWidth() { return getMinimumWidth(); }
    public void setWidth(int w) { maxWidth = w; setMinimumWidth(w); }
    public void setHeight(int h) { maxHeight = h; setMinimumHeight(h); }
    public void setMaxEms(int n) { setMaxWidth((int) (n * paint.getTextSize())); }
    public int getSelectionStart() { return -1; }
    public int getSelectionEnd() { return -1; }
    public boolean hasSelection() { return getSelectionStart() != getSelectionEnd(); }
    public final android.text.method.TransformationMethod getTransformationMethod() { return transform; }
    public final void setTransformationMethod(android.text.method.TransformationMethod m) { transform = m; relayout(); }
    public android.text.method.KeyListener getKeyListener() { return null; }
    public java.util.Locale getTextLocale() { return java.util.Locale.getDefault(); }
    public float getTextScaleX() { return 1; }
    public void setHintTextColor(ColorStateList c) { hintColor = c; invalidate(); }
    public final ColorStateList getHintTextColors() { return hintColor; }
    public final int getCurrentHintTextColor() { return hintColor == null ? 0 : hintColor.getDefaultColor(); }
    public void setLineHeight(int px) { spAdd = px - paint.getFontSpacing(); spMul = 1; relayout(); }
    public void setLineHeight(int unit, float v) { setLineHeight(Math.round(TypedValue.applyDimension(unit, v, getResources().getDisplayMetrics()))); }
    public void setRawInputType(int t) { inputType = t; relayout(); }
    public int getAutoSizeTextType() { return 0; }
    public int getBreakStrategy() { return 0; }
    public int getMarqueeRepeatLimit() { return 0; }
    public float getLetterSpacing() { return 0; }
    public boolean onPreDraw() { return true; }
    /** The lines of the last measurement. */
    public Layout getLayout() {
        if (lineWidth < 0) return null;
        String s = shown();
        if (s.isEmpty() && hint != null) s = hint.toString();
        int n = Math.min(lines.size(), single ? 1 : Math.max(1, maxLines));
        int[] starts = new int[n + 1];
        float[] widths = new float[n];
        for (int i = 0; i < n; i++) { starts[i] = lines.get(i).b(); widths[i] = lines.get(i).width(); }
        starts[n] = n < lines.size() ? lines.get(n).b() : s.length();
        int from = 0, count = 0;
        if (n > 0 && ellipsize == TextUtils.TruncateAt.END && (n < lines.size() || widths[n - 1] > lineWidth)) {
            String t = s.substring(starts[n - 1]);
            from = paint.breakText(t, true, Math.max(0, lineWidth - paint.measureText("…")), null);
            count = t.length() - from;
            widths[n - 1] = Math.min(widths[n - 1], lineWidth);
            starts[n] = s.length();
        }
        int h = textGravity() & Gravity.HORIZONTAL_GRAVITY_MASK;
        Layout.Alignment a = h == Gravity.CENTER_HORIZONTAL ? Layout.Alignment.ALIGN_CENTER : h == Gravity.RIGHT ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL;
        int room = (getWidth() > 0 ? getWidth() : getMeasuredWidth()) - getPaddingLeft() - getPaddingRight() - extraLeft();
        return Layout.of(s.contentEquals(text) ? text : s, paint, Math.max(0, room), a, spMul, spAdd, starts, widths, from, count);
    }
    @Override public int getBaseline() { return Math.round(getPaddingTop() + extraTop() - paint.ascent()); }
    public final ColorStateList getLinkTextColors() { return getTextColors(); }
    public int getMinHeight() { return getMinimumHeight(); }
    public void beginBatchEdit() {}
    public void endBatchEdit() {}
    public void clearComposingText() {}
    private CharSequence error;
    public CharSequence getError() { return error; }
    private int highlight = 0x6633b5e5;
    public int getHighlightColor() { return highlight; }
    private Editable.Factory factory = Editable.Factory.getInstance();
    public final void setEditableFactory(Editable.Factory f) { factory = f; }
    public int getTotalPaddingStart() { return getTotalPaddingLeft(); }
    public int getTotalPaddingEnd() { return getTotalPaddingRight(); }
    private CharSequence actionLabel;
    private int actionId;
    public void setImeActionLabel(CharSequence c, int id) { actionLabel = c; actionId = id; }
    public CharSequence getImeActionLabel() { return actionLabel; }
    public int getImeActionId() { return actionId; }
}

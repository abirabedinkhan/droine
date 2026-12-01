package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.Selection;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import dev.droine.host.Native;

public class EditText extends TextView {
    private boolean caretOn = true, line;
    private static boolean names(AttributeSet a) {
        for (int i = 0; a != null && i < a.getAttributeCount(); i++) if (a.getAttributeNameResource(i) == android.R.attr.background) return true;
        return false;
    }
    @Override public void setBackgroundDrawable(Drawable d) { line = false; super.setBackgroundDrawable(d); }
    private final int accent;
    private final Runnable blink = this::blink;
    public EditText(Context c) { this(c, null); }
    public EditText(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public EditText(Context c, AttributeSet a) { this(c, a, android.R.attr.editTextStyle); }
    public EditText(Context c, AttributeSet a, int d) {
        super(c, a, d);
        setFocusableInTouchMode(true);
        setClickable(true);
        accent = c.obtainStyledAttributes(new int[] {android.R.attr.colorAccent}).getColor(0, 0xff1f7a8c);
        // Themes without an edit background get a line, unless the app asked for none.
        line = getBackground() == null && d == android.R.attr.editTextStyle && !names(a);
        if (line) {
            setPadding((int) Math.max(getPaddingLeft(), dp(4)), (int) Math.max(getPaddingTop(), dp(10)), (int) Math.max(getPaddingRight(), dp(4)), (int) Math.max(getPaddingBottom(), dp(11)));
            setMinimumHeight((int) dp(45));
        }
        if (getTextSize() == dp(14)) setTextSize(18);
        if (!(text instanceof Editable)) { text = editable(text); Selection.setSelection((Editable) text, 0); }
    }
    @Override CharSequence store(CharSequence t, BufferType b) {
        int at = Math.min(t.length(), text instanceof Editable ? selB() : 0);
        Editable e = editable(t);
        Selection.setSelection(e, at);
        return e;
    }
    private int selA() { return Math.max(0, Selection.getSelectionStart(text)); }
    private int selB() { return Math.max(0, Selection.getSelectionEnd(text)); }
    private void sel(int a, int b) { Selection.setSelection(getText(), a, b); }
    @Override public Editable getText() { if (!(text instanceof Editable)) text = editable(text); return (Editable) text; }
    public int getSelectionStart() { return Math.min(selA(), selB()); }
    public int getSelectionEnd() { return Math.max(selA(), selB()); }
    @Override public boolean hasSelection() { return selA() != selB(); }
    public void setSelection(int i) { setSelection(i, i); }
    public void setSelection(int a, int b) { if (a < 0 || b > length()) throw new IndexOutOfBoundsException("setSelection (" + a + " ... " + b + ") ends beyond length " + length()); sel(a, b); invalidate(); }
    public void selectAll() { setSelection(0, length()); }

    /** Host hook: inserts typed or pasted text over the selection. */
    public void commitText(String s) {
        int a = getSelectionStart(), b = getSelectionEnd(), kind = getInputType() & 15;
        if (kind == 2) s = s.replaceAll((getInputType() & 0x2000) != 0 ? "[^0-9.\\-]" : "[^0-9\\-]", "");
        else if (kind == 3) s = s.replaceAll("[^0-9*#+() /N,;.\\-]", "");
        if (a == b && s.isEmpty()) return;
        Editable e = getText();
        // The cursor at the end of the replaced range moves behind the new text.
        Selection.setSelection(e, b);
        e.replace(a, b, s);
        caretOn = true;
        invalidate();
    }
    @Override public boolean onKeyDown(int c, KeyEvent e) {
        int a = getSelectionStart(), b = getSelectionEnd(), n = length();
        String t = text.toString();
        boolean sh = e.isShiftPressed();
        switch (c) {
            case KeyEvent.KEYCODE_DEL -> { if (a == b && a > 0) sel(t.offsetByCodePoints(a, -1), b); if (hasSelection()) commitText(""); }
            case KeyEvent.KEYCODE_FORWARD_DEL -> { if (a == b && a < n) sel(a, t.offsetByCodePoints(a, 1)); if (hasSelection()) commitText(""); }
            case KeyEvent.KEYCODE_DPAD_LEFT -> move(sh, selB() > 0 ? t.offsetByCodePoints(selB(), -1) : 0);
            case KeyEvent.KEYCODE_DPAD_RIGHT -> move(sh, selB() < n ? t.offsetByCodePoints(selB(), 1) : n);
            case KeyEvent.KEYCODE_MOVE_HOME -> move(sh, 0);
            case KeyEvent.KEYCODE_MOVE_END -> move(sh, n);
            case KeyEvent.KEYCODE_ENTER -> {
                if (editorAction != null && editorAction.onEditorAction(this, getImeOptions() & 255, e)) return true;
                if (!isSingleLine()) commitText("\n");
            }
            default -> {
                if (!e.isCtrlPressed()) return false;
                if (c == KeyEvent.KEYCODE_A) selectAll();
                else if (c == KeyEvent.KEYCODE_V) { String p = Native.getClipboard(); if (p != null) commitText(isSingleLine() ? p.replaceAll("[\r\n]+", " ") : p.replace("\r", "")); }
                else if ((c == KeyEvent.KEYCODE_C || c == KeyEvent.KEYCODE_X) && a != b && !isPassword()) { Native.setClipboard(t.substring(a, b)); if (c == KeyEvent.KEYCODE_X) commitText(""); }
                else return false;
            }
        }
        invalidate();
        return true;
    }
    @Override public boolean onKeyUp(int c, KeyEvent e) { return c != KeyEvent.KEYCODE_BACK && c != KeyEvent.KEYCODE_TAB; }
    private void move(boolean keep, int to) { sel(keep ? selA() : to, to); caretOn = true; }
    private void blink() { caretOn = !caretOn; invalidate(); if (isFocused() && isAttachedToWindow()) postDelayed(blink, 500); }
    @Override protected void onFocusChanged(boolean f, int d, android.graphics.Rect r) { removeCallbacks(blink); caretOn = true; if (f) postDelayed(blink, 500); }
    private int offsetAt(float x, float y) {
        if (lines.isEmpty() || length() == 0) return 0;
        int i = 0;
        while (i + 1 < lines.size() && y >= lineTop(i + 1)) i++;
        Line l = lines.get(i);
        String s = shown().substring(l.b(), Math.min(l.e(), length()));
        float[] adv = paint.advances(s);
        float rx = x - lineLeft(l);
        int k = 0;
        while (k < s.length() && (adv[k] + adv[k + 1]) / 2 < rx) k++;
        return l.b() + k;
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (isEnabled()) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { requestFocus(); move(false, offsetAt(e.getX() + getScrollX(), e.getY())); invalidate(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) { move(true, offsetAt(e.getX() + getScrollX(), e.getY())); invalidate(); }
        }
        return super.onTouchEvent(e);
    }
    private int lineOf(int off) { int i = 0; while (i + 1 < lines.size() && lines.get(i + 1).b() <= off) i++; return i; }
    private float xOf(Line l, int off) {
        if (length() == 0) return lineLeft(l);
        String s = shown().substring(l.b(), Math.min(l.e(), length()));
        return lineLeft(l) + paint.advances(s)[Math.max(0, Math.min(s.length(), off - l.b()))];
    }
    @Override protected void onDraw(Canvas c) {
        Paint p = new Paint();
        boolean f = isFocused();
        if (f && length() > 0 && selA() != selB()) {
            p.setColor(accent & 0xffffff | 0x55000000);
            for (int i = 0; i < lines.size(); i++) {
                Line l = lines.get(i);
                int a = Math.max(getSelectionStart(), l.b()), b = Math.min(getSelectionEnd(), l.e());
                if (a < b) c.drawRect(xOf(l, a), lineTop(i), xOf(l, b), lineTop(i) + getLineHeight(), p);
            }
        }
        super.onDraw(c);
        if (f && caretOn && !lines.isEmpty()) {
            int i = length() == 0 ? 0 : lineOf(selB());
            float x = xOf(lines.get(i), selB());
            p.setColor(accent);
            c.drawRect(x, lineTop(i), x + dp(2), lineTop(i) + getLineHeight(), p);
        }
        if (line) {
            p.setColor(f ? accent : 0xff8a9499);
            c.drawRect(dp(4), getHeight() - dp(f ? 9 : 8), getWidth() - dp(4), getHeight() - dp(7), p);
        }
    }
}

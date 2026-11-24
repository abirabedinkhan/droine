package android.text;

/** Editable text. Spans are not supported. */
public class SpannableStringBuilder implements Editable {
    private final StringBuilder s;
    Runnable changed;
    public SpannableStringBuilder() { this(""); }
    public SpannableStringBuilder(CharSequence c) { s = new StringBuilder(c); }
    public int length() { return s.length(); }
    public char charAt(int i) { return s.charAt(i); }
    public CharSequence subSequence(int b, int e) { return s.substring(b, e); }
    @Override public String toString() { return s.toString(); }
    public SpannableStringBuilder replace(int b, int e, CharSequence t) { s.replace(b, e, t.toString()); if (changed != null) changed.run(); return this; }
    public SpannableStringBuilder insert(int at, CharSequence t) { return replace(at, at, t); }
    public SpannableStringBuilder delete(int b, int e) { return replace(b, e, ""); }
    public SpannableStringBuilder append(CharSequence t) { return replace(length(), length(), t); }
    public SpannableStringBuilder append(CharSequence t, int b, int e) { return append(t.subSequence(b, e)); }
    public SpannableStringBuilder append(char c) { return append(String.valueOf(c)); }
    public void clear() { replace(0, length(), ""); }
    /** Host hook: called after every edit made through this object. */
    public void onChange(Runnable r) { changed = r; }
}

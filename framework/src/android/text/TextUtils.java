package android.text;

public class TextUtils {
    public interface EllipsizeCallback { void ellipsized(int start, int end); }
    public enum TruncateAt { START, MIDDLE, END, MARQUEE }
    public static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; }
    public static boolean equals(CharSequence a, CharSequence b) { return a == b || a != null && b != null && a.toString().equals(b.toString()); }
    public static String join(CharSequence d, Iterable<?> l) { StringBuilder s = new StringBuilder(); for (Object o : l) { if (s.length() > 0) s.append(d); s.append(o); } return s.toString(); }
    public static String join(CharSequence d, Object[] l) { return join(d, java.util.Arrays.asList(l)); }
    public static boolean isDigitsOnly(CharSequence s) { return s.chars().allMatch(Character::isDigit); }
    public static int getTrimmedLength(CharSequence s) { return s.toString().trim().length(); }
    public static String htmlEncode(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;"); }
    public static CharSequence concat(CharSequence... l) { SpannableStringBuilder b = new SpannableStringBuilder(); for (CharSequence c : l) if (c != null) b.append(c); return b; }
    public static CharSequence ellipsize(CharSequence s, TextPaint p, float w, TruncateAt t) {
        String x = s.toString();
        if (p.measureText(x) <= w) return s;
        int n = p.breakText(x, true, Math.max(0, w - p.measureText("\u2026")), null);
        return t == TruncateAt.START ? "\u2026" + x.substring(x.length() - n) : t == TruncateAt.MIDDLE ? x.substring(0, n / 2) + "\u2026" + x.substring(x.length() - (n - n / 2)) : x.substring(0, n) + "\u2026";
    }
    public static void getChars(CharSequence s, int b, int e, char[] d, int at) { for (int i = b; i < e; i++) d[at++] = s.charAt(i); }
    public static int indexOf(CharSequence s, char c) { return indexOf(s, c, 0, s.length()); }
    public static int indexOf(CharSequence s, char c, int b) { return indexOf(s, c, b, s.length()); }
    public static int indexOf(CharSequence s, char c, int b, int e) { for (int i = b; i < e; i++) if (s.charAt(i) == c) return i; return -1; }
    public static int indexOf(CharSequence s, CharSequence n) { return s.toString().indexOf(n.toString()); }
    public static int indexOf(CharSequence s, CharSequence n, int b) { return s.toString().indexOf(n.toString(), b); }
    public static int lastIndexOf(CharSequence s, char c) { return s.toString().lastIndexOf(c); }
    public static String[] split(String s, String r) { return s.isEmpty() ? new String[0] : s.split(r, -1); }
    public static String[] split(String s, java.util.regex.Pattern p) { return s.isEmpty() ? new String[0] : p.split(s, -1); }
    public static String substring(CharSequence s, int b, int e) { return s.subSequence(b, e).toString(); }
    public static int getLayoutDirectionFromLocale(java.util.Locale l) { return 0; }
    public static String emptyIfNull(String s) { return s == null ? "" : s; }
    public static String nullIfEmpty(String s) { return isEmpty(s) ? null : s; }
    public static int getOffsetBefore(CharSequence s, int i) { return i == 0 ? 0 : Character.offsetByCodePoints(s, i, -1); }
    public static int getOffsetAfter(CharSequence s, int i) { return i >= s.length() ? s.length() : Character.offsetByCodePoints(s, i, 1); }
    public static boolean regionMatches(CharSequence a, int x, CharSequence b, int y, int n) { return a.toString().regionMatches(x, b.toString(), y, n); }
    public static void copySpansFrom(Spanned s, int b, int e, Class<?> k, Spannable d, int at) { for (Object o : (Object[]) s.getSpans(b, e, (Class) (k == null ? Object.class : k))) { int st = Math.max(b, s.getSpanStart(o)), en = Math.min(e, s.getSpanEnd(o)); d.setSpan(o, st - b + at, en - b + at, s.getSpanFlags(o)); } }
}

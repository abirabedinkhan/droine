package android.text;

/** Converts HTML to plain text; formatting is dropped. */
public class Html {
    public static final int FROM_HTML_MODE_LEGACY = 0, FROM_HTML_MODE_COMPACT = 63;
    private record Plain(String s) implements Spanned {
        public int length() { return s.length(); }
        public char charAt(int i) { return s.charAt(i); }
        public CharSequence subSequence(int b, int e) { return s.substring(b, e); }
        @Override public String toString() { return s; }
    }
    public static Spanned fromHtml(String h) {
        String t = h.replaceAll("\\s+", " ").replaceAll("(?i)<br ?/?>", "\n").replaceAll("(?i)</(p|div|h\\d|li)>", "\n\n").replaceAll("<[^>]*>", "");
        t = t.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&");
        return new Plain(t.strip());
    }
    public static Spanned fromHtml(String h, int flags) { return fromHtml(h); }
    public static String escapeHtml(CharSequence s) { return TextUtils.htmlEncode(s.toString()); }
}

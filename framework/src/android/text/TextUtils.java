package android.text;

public class TextUtils {
    public enum TruncateAt { START, MIDDLE, END, MARQUEE }
    public static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; }
    public static boolean equals(CharSequence a, CharSequence b) { return a == b || a != null && b != null && a.toString().equals(b.toString()); }
    public static String join(CharSequence d, Iterable<?> l) { StringBuilder s = new StringBuilder(); for (Object o : l) { if (s.length() > 0) s.append(d); s.append(o); } return s.toString(); }
    public static String join(CharSequence d, Object[] l) { return join(d, java.util.Arrays.asList(l)); }
    public static boolean isDigitsOnly(CharSequence s) { return s.chars().allMatch(Character::isDigit); }
    public static int getTrimmedLength(CharSequence s) { return s.toString().trim().length(); }
    public static String htmlEncode(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;"); }
}

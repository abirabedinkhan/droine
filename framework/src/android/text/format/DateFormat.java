package android.text.format;

import android.content.Context;
import android.text.SpannableStringBuilder;
import java.text.SimpleDateFormat;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

/** Date patterns of the user's language, from Java's locale data. */
public class DateFormat {
    public static final char QUOTE = '\'', AM_PM = 'a', CAPITAL_AM_PM = 'A', DATE = 'd', DAY = 'E', HOUR = 'h', HOUR_OF_DAY = 'k', MINUTE = 'm', MONTH = 'M', STANDALONE_MONTH = 'L', SECONDS = 's', TIME_ZONE = 'z', YEAR = 'y';
    private static final ConcurrentHashMap<String, String> CACHE = new ConcurrentHashMap<>();
    private static final String ORDER = "GyQMwEdBhHjCmsvz";
    public static boolean is24HourFormat(Context c) { return is24HourLocale(Locale.getDefault()); }
    public static boolean is24HourFormat(Context c, int user) { return is24HourFormat(c); }
    public static boolean is24HourLocale(Locale l) {
        return java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, l) instanceof SimpleDateFormat f && f.toPattern().indexOf('H') >= 0;
    }
    public static String getBestDateTimePattern(Locale l, String skeleton) { return CACHE.computeIfAbsent(l.toLanguageTag() + " " + skeleton, k -> plain(best(l, skeleton))); }
    /** The pattern with only the letters that java.text.SimpleDateFormat knows. */
    static String plain(String p) {
        StringBuilder s = new StringBuilder(p.length());
        boolean quoted = false;
        for (char c : p.toCharArray()) {
            if (c == QUOTE) quoted = !quoted;
            else if (!quoted) c = switch (c) { case 'c', 'e' -> 'E'; case 'B', 'b' -> 'a'; case 'q', 'Q' -> 'M'; case 'v', 'V', 'O' -> 'z'; case 'x' -> 'X'; case 'g' -> 'D'; case 'n' -> 'S'; default -> c; };
            s.append(c);
        }
        return s.toString();
    }
    private static String best(Locale l, String skeleton) {
        int[] n = new int[128];
        for (char c : skeleton.toCharArray()) {
            c = switch (c) { case 'L' -> 'M'; case 'k' -> 'H'; case 'K' -> 'h'; case 'c', 'e' -> 'E'; case 'u', 'Y' -> 'y'; case 'Z' -> 'z'; case 'J' -> 'j'; default -> c; };
            if (c < 128) n[c]++;
        }
        // Java takes the fields in this order.
        StringBuilder s = new StringBuilder();
        for (char c : ORDER.toCharArray()) s.append(String.valueOf(c).repeat(Math.min(n[c], "dhHjCms".indexOf(c) >= 0 ? 2 : 4)));
        // Java matches skeletons only at its own field widths, where ICU on Android matches any
        // and then widens numeric fields to the widths asked for ("yyyyMMMdd": "MMM dd, yyyy").
        String asked = s.toString(), loose = asked.replaceAll("y+", "y").replaceAll("d+", "d").replaceAll("([hHjC])+", "$1").replaceAll("m+", "m").replaceAll("s+", "s");
        for (String k : new String[] {asked, loose}) {
            try {
                String p = DateTimeFormatterBuilder.getLocalizedDateTimePattern(k, IsoChronology.INSTANCE, l).replace(' ', ' ').replace('B', 'a');
                // Java adds the era to years ("y G"); Android shows it only when asked.
                return widen(p, n);
            } catch (RuntimeException e) {
                // Next, the loose form.
            }
        }
        // No such combination: the date and the time, each as asked for.
        String date = asked.replaceAll("[BhHjCmsvz]", ""), time = asked.replaceAll("[GyQMwEd]", "");
        if (!date.isEmpty() && !time.isEmpty()) return best(l, date) + " " + best(l, time);
        // Fields apart, each kept whole: "MMM d" rather than "M M M d".
        StringBuilder apart = new StringBuilder();
        for (int i = 0; i < asked.length(); i++) {
            char c = asked.charAt(i);
            if (i > 0 && c != asked.charAt(i - 1)) apart.append(' ');
            apart.append(c == 'j' ? 'H' : c);
        }
        return apart.toString();
    }
    /** Pattern letters outside quotes: the era goes unless asked for (Java adds it to years), and
     *  numeric fields take the widths asked for, as ICU adjusts them. */
    private static String widen(String p, int[] n) {
        StringBuilder o = new StringBuilder(p.length() + 4);
        boolean quoted = false;
        for (int i = 0; i < p.length(); ) {
            char c = p.charAt(i);
            if (c == QUOTE) { quoted = !quoted; o.append(c); i++; continue; }
            int j = i;
            while (j < p.length() && p.charAt(j) == c) j++;
            if (quoted || c >= 128 || !Character.isLetter(c)) { o.append(p, i, j); i = j; continue; }
            if (c == 'G' && n['G'] == 0) {
                // With the separator before it: "MMM d, y G" is "MMM d, y".
                while (o.length() > 0 && (o.charAt(o.length() - 1) == ' ' || o.charAt(o.length() - 1) == ',')) o.setLength(o.length() - 1);
                i = j;
                continue;
            }
            int width = j - i;
            if ("ydHhms".indexOf(c) >= 0 && n[c] > width) width = Math.min(n[c], c == 'y' ? 4 : 2);
            // Months keep the width asked for while text stays text and numbers numbers.
            if ((c == 'M' || c == 'L') && n['M'] > 0 && (width >= 3) == (n['M'] >= 3)) width = Math.min(n['M'], 5);
            o.append(String.valueOf(c).repeat(width));
            i = j;
        }
        return o.toString().trim();
    }
    private static java.text.DateFormat of(String p) { return new SimpleDateFormat(p, Locale.getDefault()); }
    public static java.text.DateFormat getTimeFormat(Context c) { return of(getTimeFormatString(c)); }
    public static String getTimeFormatString(Context c) { return getBestDateTimePattern(Locale.getDefault(), is24HourFormat(c) ? "Hm" : "hm"); }
    public static String getTimeFormatString(Context c, int user) { return getTimeFormatString(c); }
    public static java.text.DateFormat getDateFormat(Context c) { return java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT); }
    public static java.text.DateFormat getMediumDateFormat(Context c) { return java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM); }
    public static java.text.DateFormat getLongDateFormat(Context c) { return java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG); }
    public static char[] getDateFormatOrder(Context c) { return getDateFormatOrder(getBestDateTimePattern(Locale.getDefault(), "yyyyMMdd")); }
    public static char[] getDateFormatOrder(String p) {
        StringBuilder s = new StringBuilder();
        for (char c : p.replaceAll("'[^']*'", "").replace('L', 'M').toCharArray()) if ("dMy".indexOf(c) >= 0 && s.indexOf(String.valueOf(c)) < 0) s.append(c);
        return s.toString().toCharArray();
    }
    public static CharSequence format(CharSequence p, long t) { return format(p, new Date(t)); }
    public static CharSequence format(CharSequence p, Date d) {
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        return format(p, c);
    }
    public static CharSequence format(CharSequence p, Calendar c) {
        SpannableStringBuilder s = new SpannableStringBuilder(p);
        for (int i = 0; i < s.length(); ) {
            char k = s.charAt(i);
            if (k == QUOTE) { i += appendQuotedText(s, i); continue; }
            int n = 1;
            while (i + n < s.length() && s.charAt(i + n) == k) n++;
            String r = field(k, n, c);
            if (r == null) { i += n; continue; }
            s.replace(i, i + n, r);
            i += r.length();
        }
        return p instanceof android.text.Spanned ? new android.text.SpannedString(s) : s.toString();
    }
    /** Android's meaning of a pattern letter, null if it has none. */
    private static String field(char k, int n, Calendar c) {
        String q = switch (k) {
            case 'a', 'A' -> "a";
            case 'd' -> n == 1 ? "d" : "dd";
            case 'E', 'c' -> n < 4 ? "EEE" : "EEEE";
            case 'h', 'K' -> n == 1 ? "h" : "hh";
            case 'k', 'H' -> n == 1 ? "H" : "HH";
            case 'm' -> n == 1 ? "m" : "mm";
            case 's' -> n == 1 ? "s" : "ss";
            case 'L', 'M' -> String.valueOf(k).repeat(Math.min(n, 4));
            case 'y' -> n <= 2 ? "yy" : "yyyy";
            case 'z' -> n == 1 ? "Z" : "z";
            default -> null;
        };
        if (q == null) return null;
        if (k == 'A' || k == 'a') return new SimpleDateFormat(q, Locale.getDefault()).getDateFormatSymbols().getAmPmStrings()[c.get(Calendar.AM_PM)];
        SimpleDateFormat f = new SimpleDateFormat(q, Locale.getDefault());
        f.setTimeZone(c.getTimeZone());
        return f.format(c.getTime());
    }
    public static int appendQuotedText(SpannableStringBuilder s, int i) {
        if (i + 1 < s.length() && s.charAt(i + 1) == QUOTE) { s.delete(i, i + 1); return 1; }
        int n = 0;
        s.delete(i, i + 1);
        while (i + n < s.length()) {
            if (s.charAt(i + n) != QUOTE) { n++; continue; }
            s.delete(i + n, i + n + 1);
            if (i + n >= s.length() || s.charAt(i + n) != QUOTE) break;
            n++;
        }
        return n;
    }
    public static boolean hasSeconds(CharSequence p) { return hasDesignator(p, SECONDS); }
    public static boolean hasDesignator(CharSequence p, char k) { return p != null && p.toString().replaceAll("'[^']*'", "").indexOf(k) >= 0; }
}

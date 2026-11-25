package android.text.format;

import android.content.Context;
import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Date;
import java.util.Formatter;
import java.util.Locale;
import java.util.TimeZone;

/** Dates, times and ages for people. */
public class DateUtils {
    public static final long SECOND_IN_MILLIS = 1000, MINUTE_IN_MILLIS = 60_000, HOUR_IN_MILLIS = 3_600_000, DAY_IN_MILLIS = 86_400_000, WEEK_IN_MILLIS = 7 * DAY_IN_MILLIS, YEAR_IN_MILLIS = 52 * WEEK_IN_MILLIS;
    public static final int FORMAT_SHOW_TIME = 1, FORMAT_SHOW_WEEKDAY = 2, FORMAT_SHOW_YEAR = 4, FORMAT_NO_YEAR = 8, FORMAT_SHOW_DATE = 16, FORMAT_NO_MONTH_DAY = 32, FORMAT_12HOUR = 64, FORMAT_24HOUR = 128;
    public static final int FORMAT_CAP_AMPM = 0x100, FORMAT_NO_NOON = 0x200, FORMAT_CAP_NOON = 0x400, FORMAT_NO_MIDNIGHT = 0x800, FORMAT_CAP_MIDNIGHT = 0x1000, FORMAT_UTC = 0x2000, FORMAT_ABBREV_TIME = 0x4000, FORMAT_ABBREV_WEEKDAY = 0x8000;
    public static final int FORMAT_ABBREV_MONTH = 0x10000, FORMAT_NUMERIC_DATE = 0x20000, FORMAT_ABBREV_RELATIVE = 0x40000, FORMAT_ABBREV_ALL = 0x80000, FORMAT_CAP_NOON_MIDNIGHT = 0x1400, FORMAT_NO_NOON_MIDNIGHT = 0xa00;
    public static final int LENGTH_LONG = 10, LENGTH_MEDIUM = 20, LENGTH_SHORT = 30, LENGTH_SHORTER = 40, LENGTH_SHORTEST = 50;

    private static ZoneId zone(int flags, String tz) { return (flags & FORMAT_UTC) != 0 ? ZoneOffset.UTC : tz != null ? TimeZone.getTimeZone(tz).toZoneId() : TimeZone.getDefault().toZoneId(); }
    private static LocalDate day(long t, ZoneId z) { return Instant.ofEpochMilli(t).atZone(z).toLocalDate(); }
    private static String skeleton(LocalDate a, LocalDate b, int flags, boolean h24) {
        // Without any field: the time of one day, dates of several.
        if ((flags & (FORMAT_SHOW_TIME | FORMAT_SHOW_WEEKDAY | FORMAT_SHOW_DATE)) == 0) flags |= FORMAT_SHOW_DATE;
        boolean all = (flags & FORMAT_ABBREV_ALL) != 0, date = (flags & FORMAT_SHOW_DATE) != 0;
        StringBuilder s = new StringBuilder();
        if (date) {
            boolean year = (flags & FORMAT_SHOW_YEAR) != 0 || (flags & FORMAT_NO_YEAR) == 0 && (a.getYear() != b.getYear() || b.getYear() != LocalDate.now().getYear());
            if (year) s.append('y');
            s.append((flags & FORMAT_NUMERIC_DATE) != 0 ? "M" : (flags & FORMAT_ABBREV_MONTH) != 0 || all ? "MMM" : "MMMM");
            if ((flags & FORMAT_NO_MONTH_DAY) == 0) s.append('d');
        }
        if ((flags & FORMAT_SHOW_WEEKDAY) != 0) s.append((flags & FORMAT_ABBREV_WEEKDAY) != 0 || all ? "EEE" : "EEEE");
        if ((flags & FORMAT_SHOW_TIME) != 0) s.append((flags & FORMAT_24HOUR) != 0 || (flags & FORMAT_12HOUR) == 0 && h24 ? "Hm" : "hm");
        return s.toString();
    }
    public static Formatter formatDateRange(Context c, Formatter f, long start, long end, int flags, String tz) {
        ZoneId z = zone(flags, tz);
        LocalDate a = day(start, z), b = day(end, z);
        // A range that ends at midnight does not include that day.
        if (end > start && !a.equals(b) && Instant.ofEpochMilli(end).atZone(z).toLocalTime().toSecondOfDay() == 0 && (flags & FORMAT_SHOW_TIME) == 0) b = b.minusDays(1);
        if (!a.equals(b)) flags |= FORMAT_SHOW_DATE;
        String s = skeleton(a, b, flags, DateFormat.is24HourFormat(c));
        SimpleDateFormat p = new SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), s), Locale.getDefault());
        p.setTimeZone(TimeZone.getTimeZone(z));
        String x = p.format(new Date(start)), y = p.format(new Date(end - (b.equals(day(end, z)) ? 0 : 1)));
        if (a.equals(b) && (flags & FORMAT_SHOW_TIME) != 0 && !x.equals(y)) {
            // The date of one day is not repeated.
            SimpleDateFormat t = new SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), s.replaceAll("[yMdE]", "")), Locale.getDefault());
            t.setTimeZone(p.getTimeZone());
            y = t.format(new Date(end));
        }
        return f.format("%s", x.equals(y) ? x : x + " – " + y);
    }
    public static Formatter formatDateRange(Context c, Formatter f, long start, long end, int flags) { return formatDateRange(c, f, start, end, flags, null); }
    public static String formatDateRange(Context c, long start, long end, int flags) { return formatDateRange(c, new Formatter(new StringBuilder(), Locale.getDefault()), start, end, flags).toString(); }
    public static String formatDateTime(Context c, long t, int flags) { return formatDateRange(c, t, t, flags); }
    public static final CharSequence formatSameDayTime(long then, long now, int dateStyle, int timeStyle) {
        ZoneId z = ZoneId.systemDefault();
        return (day(then, z).equals(day(now, z)) ? java.text.DateFormat.getTimeInstance(timeStyle) : java.text.DateFormat.getDateInstance(dateStyle)).format(new Date(then));
    }
    public static boolean isToday(long t) { ZoneId z = ZoneId.systemDefault(); return day(t, z).equals(LocalDate.now(z)); }

    private static String count(long n, String unit, String brief, boolean future, boolean abbrev) {
        String s = abbrev ? n + " " + brief : n + " " + unit + (n == 1 ? "" : "s");
        return future ? (abbrev ? "in " : "In ") + s : s + " ago";
    }
    public static CharSequence getRelativeTimeSpanString(long t) { return getRelativeTimeSpanString(t, System.currentTimeMillis(), MINUTE_IN_MILLIS); }
    public static CharSequence getRelativeTimeSpanString(long t, long now, long min) { return getRelativeTimeSpanString(t, now, min, FORMAT_SHOW_DATE | FORMAT_SHOW_YEAR | FORMAT_ABBREV_MONTH); }
    public static CharSequence getRelativeTimeSpanString(long t, long now, long min, int flags) {
        boolean abbrev = (flags & (FORMAT_ABBREV_RELATIVE | FORMAT_ABBREV_ALL)) != 0, future = t > now;
        long d = Math.abs(now - t);
        if (d < MINUTE_IN_MILLIS && min < MINUTE_IN_MILLIS) return count(d / SECOND_IN_MILLIS, "second", "sec.", future, abbrev);
        if (d < HOUR_IN_MILLIS && min < HOUR_IN_MILLIS) return count(d / MINUTE_IN_MILLIS, "minute", "min.", future, abbrev);
        if (d < DAY_IN_MILLIS && min < DAY_IN_MILLIS) return count(d / HOUR_IN_MILLIS, "hour", "hr.", future, abbrev);
        if (d < WEEK_IN_MILLIS && min < WEEK_IN_MILLIS) {
            ZoneId z = ZoneId.systemDefault();
            long days = Math.abs(ChronoUnit.DAYS.between(day(t, z), day(now, z)));
            if (days == 0) return "Today";
            if (days == 1) return future ? "Tomorrow" : "Yesterday";
            return count(days, "day", days == 1 ? "day" : "days", future, abbrev);
        }
        return formatDateRange(null, t, t, flags);
    }
    public static CharSequence getRelativeDateTimeString(Context c, long t, long min, long transition, int flags) {
        long now = System.currentTimeMillis();
        String time = formatDateTime(c, t, FORMAT_SHOW_TIME);
        CharSequence when = Math.abs(now - t) < Math.max(DAY_IN_MILLIS, Math.min(WEEK_IN_MILLIS, transition)) ? getRelativeTimeSpanString(t, now, min, flags) : formatDateTime(c, t, FORMAT_SHOW_DATE | FORMAT_NUMERIC_DATE | FORMAT_SHOW_YEAR);
        return when + ", " + time;
    }
    public static CharSequence getRelativeTimeSpanString(Context c, long t, boolean preposition) {
        int f = isToday(t) ? FORMAT_SHOW_TIME : FORMAT_SHOW_DATE | FORMAT_ABBREV_MONTH | (day(t, ZoneId.systemDefault()).getYear() == LocalDate.now().getYear() ? 0 : FORMAT_SHOW_YEAR | FORMAT_NUMERIC_DATE);
        String s = formatDateTime(c, t, f);
        return preposition ? (isToday(t) ? "at " : "on ") + s : s;
    }
    public static CharSequence getRelativeTimeSpanString(Context c, long t) { return getRelativeTimeSpanString(c, t, false); }

    public static CharSequence formatDuration(long ms) { return formatDuration(ms, LENGTH_LONG); }
    public static CharSequence formatDuration(long ms, int length) {
        boolean l = length <= LENGTH_LONG;
        long n = ms >= HOUR_IN_MILLIS ? (ms + 1_800_000) / HOUR_IN_MILLIS : ms >= MINUTE_IN_MILLIS ? (ms + 30_000) / MINUTE_IN_MILLIS : (ms + 500) / SECOND_IN_MILLIS;
        String u = ms >= HOUR_IN_MILLIS ? l ? "hour" : "hr" : ms >= MINUTE_IN_MILLIS ? l ? "minute" : "min" : l ? "second" : "sec";
        return n + " " + u + (l && n != 1 ? "s" : "");
    }
    public static String formatElapsedTime(long s) { return formatElapsedTime(null, s); }
    public static String formatElapsedTime(StringBuilder b, long s) {
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%02d:%02d", s / 60, s % 60);
    }
    public static String getAMPMString(int i) { return DateFormatSymbols.getInstance().getAmPmStrings()[i - Calendar.AM]; }
    public static String getMonthString(int m, int abbrev) {
        DateFormatSymbols s = DateFormatSymbols.getInstance();
        return abbrev == LENGTH_LONG ? s.getMonths()[m] : abbrev == LENGTH_SHORTEST ? s.getMonths()[m].substring(0, 1) : s.getShortMonths()[m];
    }
    public static String getDayOfWeekString(int d, int abbrev) {
        DateFormatSymbols s = DateFormatSymbols.getInstance();
        return abbrev == LENGTH_LONG ? s.getWeekdays()[d] : abbrev == LENGTH_SHORTEST ? s.getWeekdays()[d].substring(0, 1) : s.getShortWeekdays()[d];
    }
}

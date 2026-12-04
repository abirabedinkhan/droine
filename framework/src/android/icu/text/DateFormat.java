package android.icu.text;

import java.text.FieldPosition;
import java.text.ParseException;
import java.text.ParsePosition;
import java.util.Date;
import java.util.Locale;

/** ICU's date format, carried out by the JDK's. Time zones and calendars are the JDK's defaults. */
public abstract class DateFormat extends UFormat {
    public static final int NONE = -1, FULL = 0, LONG = 1, MEDIUM = 2, SHORT = 3, DEFAULT = MEDIUM, RELATIVE = 1 << 7,
            RELATIVE_FULL = RELATIVE | FULL, RELATIVE_LONG = RELATIVE | LONG, RELATIVE_MEDIUM = RELATIVE | MEDIUM,
            RELATIVE_SHORT = RELATIVE | SHORT, RELATIVE_DEFAULT = RELATIVE | DEFAULT;

    protected DateFormat() {}

    public static DateFormat getTimeInstance() { return getTimeInstance(DEFAULT, Locale.getDefault()); }
    public static DateFormat getTimeInstance(int style) { return getTimeInstance(style, Locale.getDefault()); }
    public static DateFormat getTimeInstance(int style, Locale l) { return make(NONE, style, l); }
    public static DateFormat getTimeInstance(int style, android.icu.util.ULocale l) { return getTimeInstance(style, l.toLocale()); }
    public static DateFormat getDateInstance() { return getDateInstance(DEFAULT, Locale.getDefault()); }
    public static DateFormat getDateInstance(int style) { return getDateInstance(style, Locale.getDefault()); }
    public static DateFormat getDateInstance(int style, Locale l) { return make(style, NONE, l); }
    public static DateFormat getDateInstance(int style, android.icu.util.ULocale l) { return getDateInstance(style, l.toLocale()); }
    public static DateFormat getDateTimeInstance() { return getDateTimeInstance(DEFAULT, DEFAULT, Locale.getDefault()); }
    public static DateFormat getDateTimeInstance(int d, int t) { return getDateTimeInstance(d, t, Locale.getDefault()); }
    public static DateFormat getDateTimeInstance(int d, int t, Locale l) { return make(d, t, l); }
    public static DateFormat getDateTimeInstance(int d, int t, android.icu.util.ULocale l) { return getDateTimeInstance(d, t, l.toLocale()); }
    public static final DateFormat getInstance() { return getDateTimeInstance(SHORT, SHORT); }
    public static Locale[] getAvailableLocales() { return java.text.DateFormat.getAvailableLocales(); }

    /** Relative styles ("today") are formatted as their plain style. */
    private static DateFormat make(int d, int t, Locale l) {
        d = d == NONE ? NONE : d & ~RELATIVE;
        t = t == NONE ? NONE : t & ~RELATIVE;
        if (d < NONE || d > SHORT || t < NONE || t > SHORT) throw new IllegalArgumentException("Illegal date style " + d + " or time style " + t);
        java.text.DateFormat f = d == NONE && t == NONE ? new java.text.SimpleDateFormat("", l)
                : d == NONE ? java.text.DateFormat.getTimeInstance(t, l)
                : t == NONE ? java.text.DateFormat.getDateInstance(d, l)
                : java.text.DateFormat.getDateTimeInstance(d, t, l);
        return new SimpleDateFormat(f instanceof java.text.SimpleDateFormat s ? s : new java.text.SimpleDateFormat());
    }

    abstract java.text.DateFormat jdk();

    @Override public StringBuffer format(Object o, StringBuffer b, FieldPosition p) {
        if (o instanceof android.icu.util.Calendar c) o = c.getTime();
        else if (o instanceof java.util.Calendar c) o = c.getTime();
        return jdk().format(o, b, p);
    }
    public StringBuffer format(Date d, StringBuffer b, FieldPosition p) { return jdk().format(d, b, p); }
    public final String format(Date d) { return jdk().format(d); }
    public Date parse(String s) throws ParseException { return jdk().parse(s); }
    public Date parse(String s, ParsePosition p) { return jdk().parse(s, p); }
    @Override public Object parseObject(String s, ParsePosition p) { return parse(s, p); }
    public void setLenient(boolean b) { jdk().setLenient(b); }
    public boolean isLenient() { return jdk().isLenient(); }
    @Override public boolean equals(Object o) { return o instanceof DateFormat f && f.jdk().equals(jdk()); }
    @Override public int hashCode() { return jdk().hashCode(); }
}

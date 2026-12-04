package android.icu.text;

import java.util.Locale;

/** ICU's pattern date format, carried out by the JDK's; the common pattern letters agree. */
public class SimpleDateFormat extends DateFormat {
    private java.text.SimpleDateFormat f;

    SimpleDateFormat(java.text.SimpleDateFormat f) { this.f = f; }
    public SimpleDateFormat() { this(new java.text.SimpleDateFormat()); }
    public SimpleDateFormat(String pattern) { this(new java.text.SimpleDateFormat(pattern)); }
    public SimpleDateFormat(String pattern, Locale l) { this(new java.text.SimpleDateFormat(pattern, l)); }
    public SimpleDateFormat(String pattern, android.icu.util.ULocale l) { this(pattern, l.toLocale()); }

    @Override java.text.DateFormat jdk() { return f; }
    public void applyPattern(String p) { f.applyPattern(p); }
    public void applyLocalizedPattern(String p) { f.applyLocalizedPattern(p); }
    public String toPattern() { return f.toPattern(); }
    public String toLocalizedPattern() { return f.toLocalizedPattern(); }
    @Override public Object clone() { SimpleDateFormat c = (SimpleDateFormat) super.clone(); c.f = (java.text.SimpleDateFormat) f.clone(); return c; }
}

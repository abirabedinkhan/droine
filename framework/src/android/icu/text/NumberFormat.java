package android.icu.text;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.FieldPosition;
import java.text.ParsePosition;
import java.util.Locale;

/** ICU's number format, carried out by the JDK's. */
public abstract class NumberFormat extends UFormat {
    public static final int NUMBERSTYLE = 0, CURRENCYSTYLE = 1, PERCENTSTYLE = 2, SCIENTIFICSTYLE = 3, INTEGERSTYLE = 4,
            ISOCURRENCYSTYLE = 5, PLURALCURRENCYSTYLE = 6, ACCOUNTINGCURRENCYSTYLE = 7, CASHCURRENCYSTYLE = 8, STANDARDCURRENCYSTYLE = 9;
    public static final int INTEGER_FIELD = 0, FRACTION_FIELD = 1;

    public NumberFormat() {}

    public static NumberFormat getInstance() { return getInstance(Locale.getDefault()); }
    public static NumberFormat getInstance(Locale l) { return getInstance(l, NUMBERSTYLE); }
    public static NumberFormat getInstance(android.icu.util.ULocale l) { return getInstance(l.toLocale()); }
    public static NumberFormat getInstance(int style) { return getInstance(Locale.getDefault(), style); }
    public static NumberFormat getInstance(android.icu.util.ULocale l, int style) { return getInstance(l.toLocale(), style); }
    public static NumberFormat getInstance(Locale l, int style) {
        java.text.NumberFormat f = switch (style) {
            case CURRENCYSTYLE, ISOCURRENCYSTYLE, PLURALCURRENCYSTYLE, ACCOUNTINGCURRENCYSTYLE, CASHCURRENCYSTYLE, STANDARDCURRENCYSTYLE -> java.text.NumberFormat.getCurrencyInstance(l);
            case PERCENTSTYLE -> java.text.NumberFormat.getPercentInstance(l);
            case INTEGERSTYLE -> java.text.NumberFormat.getIntegerInstance(l);
            case SCIENTIFICSTYLE -> new java.text.DecimalFormat("#E0", java.text.DecimalFormatSymbols.getInstance(l));
            default -> java.text.NumberFormat.getNumberInstance(l);
        };
        return new DecimalFormat(f instanceof java.text.DecimalFormat d ? d : new java.text.DecimalFormat());
    }
    public static NumberFormat getNumberInstance() { return getInstance(NUMBERSTYLE); }
    public static NumberFormat getNumberInstance(Locale l) { return getInstance(l, NUMBERSTYLE); }
    public static NumberFormat getNumberInstance(android.icu.util.ULocale l) { return getInstance(l, NUMBERSTYLE); }
    public static NumberFormat getCurrencyInstance() { return getInstance(CURRENCYSTYLE); }
    public static NumberFormat getCurrencyInstance(Locale l) { return getInstance(l, CURRENCYSTYLE); }
    public static NumberFormat getCurrencyInstance(android.icu.util.ULocale l) { return getInstance(l, CURRENCYSTYLE); }
    public static NumberFormat getPercentInstance() { return getInstance(PERCENTSTYLE); }
    public static NumberFormat getPercentInstance(Locale l) { return getInstance(l, PERCENTSTYLE); }
    public static NumberFormat getPercentInstance(android.icu.util.ULocale l) { return getInstance(l, PERCENTSTYLE); }
    public static NumberFormat getScientificInstance() { return getInstance(SCIENTIFICSTYLE); }
    public static NumberFormat getScientificInstance(Locale l) { return getInstance(l, SCIENTIFICSTYLE); }
    public static NumberFormat getScientificInstance(android.icu.util.ULocale l) { return getInstance(l, SCIENTIFICSTYLE); }
    public static NumberFormat getIntegerInstance() { return getInstance(INTEGERSTYLE); }
    public static NumberFormat getIntegerInstance(Locale l) { return getInstance(l, INTEGERSTYLE); }
    public static NumberFormat getIntegerInstance(android.icu.util.ULocale l) { return getInstance(l, INTEGERSTYLE); }
    public static Locale[] getAvailableLocales() { return java.text.NumberFormat.getAvailableLocales(); }

    /** The JDK format that does the work. */
    abstract java.text.NumberFormat jdk();

    @Override public StringBuffer format(Object n, StringBuffer to, FieldPosition p) { return jdk().format(n, to, p); }
    @Override public Object parseObject(String s, ParsePosition p) { return parse(s, p); }
    public final String format(double n) { return jdk().format(n); }
    public final String format(long n) { return jdk().format(n); }
    public final String format(BigInteger n) { return jdk().format(n); }
    public final String format(BigDecimal n) { return jdk().format(n); }
    public StringBuffer format(BigDecimal n, StringBuffer to, FieldPosition p) { return jdk().format(n, to, p); }
    public StringBuffer format(double n, StringBuffer to, FieldPosition p) { return jdk().format(n, to, p); }
    public StringBuffer format(long n, StringBuffer to, FieldPosition p) { return jdk().format(n, to, p); }
    public StringBuffer format(BigInteger n, StringBuffer to, FieldPosition p) { return jdk().format(n, to, p); }
    public Number parse(String s, ParsePosition p) { return jdk().parse(s, p); }
    public Number parse(String s) throws java.text.ParseException { return jdk().parse(s); }
    public boolean isParseIntegerOnly() { return jdk().isParseIntegerOnly(); }
    public void setParseIntegerOnly(boolean b) { jdk().setParseIntegerOnly(b); }
    public boolean isGroupingUsed() { return jdk().isGroupingUsed(); }
    public void setGroupingUsed(boolean b) { jdk().setGroupingUsed(b); }
    public int getMaximumIntegerDigits() { return jdk().getMaximumIntegerDigits(); }
    public void setMaximumIntegerDigits(int n) { jdk().setMaximumIntegerDigits(n); }
    public int getMinimumIntegerDigits() { return jdk().getMinimumIntegerDigits(); }
    public void setMinimumIntegerDigits(int n) { jdk().setMinimumIntegerDigits(n); }
    public int getMaximumFractionDigits() { return jdk().getMaximumFractionDigits(); }
    public void setMaximumFractionDigits(int n) { jdk().setMaximumFractionDigits(n); }
    public int getMinimumFractionDigits() { return jdk().getMinimumFractionDigits(); }
    public void setMinimumFractionDigits(int n) { jdk().setMinimumFractionDigits(n); }
    /** ICU's rounding modes share java.math.BigDecimal's numbers. */
    public int getRoundingMode() { return jdk().getRoundingMode().ordinal(); }
    public void setRoundingMode(int m) { jdk().setRoundingMode(java.math.RoundingMode.valueOf(m)); }
    public void setCurrency(android.icu.util.Currency c) { if (c != null) jdk().setCurrency(java.util.Currency.getInstance(c.getCurrencyCode())); }
    @Override public boolean equals(Object o) { return o instanceof NumberFormat f && jdk().equals(f.jdk()); }
    @Override public int hashCode() { return jdk().hashCode(); }
}

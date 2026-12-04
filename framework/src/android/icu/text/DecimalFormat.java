package android.icu.text;

/** ICU's decimal format, carried out by the JDK's. */
public class DecimalFormat extends NumberFormat {
    private final java.text.DecimalFormat f;
    DecimalFormat(java.text.DecimalFormat f) { this.f = f; }
    public DecimalFormat() { this(new java.text.DecimalFormat()); }
    public DecimalFormat(String pattern) { this(new java.text.DecimalFormat(pattern)); }
    @Override java.text.NumberFormat jdk() { return f; }
    public void applyPattern(String p) { f.applyPattern(p); }
    public void applyLocalizedPattern(String p) { f.applyLocalizedPattern(p); }
    public String toPattern() { return f.toPattern(); }
    public String toLocalizedPattern() { return f.toLocalizedPattern(); }
    public String getPositivePrefix() { return f.getPositivePrefix(); }
    public void setPositivePrefix(String s) { f.setPositivePrefix(s); }
    public String getNegativePrefix() { return f.getNegativePrefix(); }
    public void setNegativePrefix(String s) { f.setNegativePrefix(s); }
    public String getPositiveSuffix() { return f.getPositiveSuffix(); }
    public void setPositiveSuffix(String s) { f.setPositiveSuffix(s); }
    public String getNegativeSuffix() { return f.getNegativeSuffix(); }
    public void setNegativeSuffix(String s) { f.setNegativeSuffix(s); }
    public int getMultiplier() { return f.getMultiplier(); }
    public void setMultiplier(int n) { f.setMultiplier(n); }
    public int getGroupingSize() { return f.getGroupingSize(); }
    public void setGroupingSize(int n) { f.setGroupingSize(n); }
    public boolean isDecimalSeparatorAlwaysShown() { return f.isDecimalSeparatorAlwaysShown(); }
    public void setDecimalSeparatorAlwaysShown(boolean b) { f.setDecimalSeparatorAlwaysShown(b); }
    public boolean isParseBigDecimal() { return f.isParseBigDecimal(); }
    public void setParseBigDecimal(boolean b) { f.setParseBigDecimal(b); }
    @Override public Object clone() { return new DecimalFormat((java.text.DecimalFormat) f.clone()); }
}

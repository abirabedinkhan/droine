package android.content.res;

public final class Configuration {
    public static final int ORIENTATION_PORTRAIT = 1, ORIENTATION_LANDSCAPE = 2, UI_MODE_NIGHT_MASK = 0x30, UI_MODE_NIGHT_NO = 0x10, UI_MODE_NIGHT_YES = 0x20, SCREENLAYOUT_SIZE_MASK = 15;
    public int orientation = 1, uiMode = 0x11, screenWidthDp, screenHeightDp, smallestScreenWidthDp, densityDpi, screenLayout = 2, keyboard = 2, mcc, mnc;
    public float fontScale = 1;
    public java.util.Locale locale = java.util.Locale.getDefault();
    public Configuration() {}
    public Configuration(Configuration o) { orientation = o.orientation; uiMode = o.uiMode; screenWidthDp = o.screenWidthDp; screenHeightDp = o.screenHeightDp; smallestScreenWidthDp = o.smallestScreenWidthDp; densityDpi = o.densityDpi; locale = o.locale; }
    public boolean isNightModeActive() { return (uiMode & UI_MODE_NIGHT_MASK) == UI_MODE_NIGHT_YES; }
    public int getLayoutDirection() { return 0; }
    public android.os.LocaleList getLocales() { return new android.os.LocaleList(locale); }
    public void setLocales(android.os.LocaleList l) { if (l != null && !l.isEmpty()) locale = l.get(0); }
    public void setLocale(java.util.Locale l) { locale = l; }
}

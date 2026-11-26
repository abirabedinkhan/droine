package android.content.res;

import android.os.Parcel;
import android.os.Parcelable;
import java.util.Locale;
import java.util.Objects;

public final class Configuration implements Parcelable, Comparable<Configuration> {
    public static final int ORIENTATION_UNDEFINED = 0, ORIENTATION_PORTRAIT = 1, ORIENTATION_LANDSCAPE = 2, UI_MODE_NIGHT_MASK = 0x30, UI_MODE_NIGHT_UNDEFINED = 0, UI_MODE_NIGHT_NO = 0x10, UI_MODE_NIGHT_YES = 0x20, UI_MODE_TYPE_MASK = 15, UI_MODE_TYPE_NORMAL = 1,
        SCREENLAYOUT_SIZE_MASK = 15, SCREENLAYOUT_SIZE_SMALL = 1, SCREENLAYOUT_SIZE_NORMAL = 2, SCREENLAYOUT_SIZE_LARGE = 3, SCREENLAYOUT_SIZE_XLARGE = 4, SCREENLAYOUT_LAYOUTDIR_MASK = 0xc0, KEYBOARD_QWERTY = 2, HARDKEYBOARDHIDDEN_NO = 1;
    public static final Parcelable.Creator<Configuration> CREATOR = new Parcelable.Creator<>() {
        public Configuration createFromParcel(Parcel p) { return new Configuration(); }
        public Configuration[] newArray(int n) { return new Configuration[n]; }
    };
    /** Night when Windows shows apps dark; resources are chosen the same way. */
    private static final boolean NIGHT = night();
    private static boolean night() { try { return dev.droine.host.Native.night(); } catch (Throwable t) { return false; } }
    public int orientation = 1, uiMode = NIGHT ? 0x21 : 0x11, screenWidthDp, screenHeightDp, smallestScreenWidthDp, densityDpi, screenLayout = 2, keyboard = 2, keyboardHidden = 1, hardKeyboardHidden = 1, navigation = 1, navigationHidden = 2, touchscreen = 3, mcc = 310, mnc = 260, colorMode, fontWeightAdjustment;
    public float fontScale = 1;
    public Locale locale = Locale.getDefault();
    public Configuration() {}
    public Configuration(Configuration o) { setTo(o); }
    public void setTo(Configuration o) {
        orientation = o.orientation; uiMode = o.uiMode; screenWidthDp = o.screenWidthDp; screenHeightDp = o.screenHeightDp; smallestScreenWidthDp = o.smallestScreenWidthDp; densityDpi = o.densityDpi; screenLayout = o.screenLayout;
        keyboard = o.keyboard; mcc = o.mcc; mnc = o.mnc; fontScale = o.fontScale; locale = o.locale;
    }
    public int updateFrom(Configuration o) { int d = diff(o); setTo(o); return d; }
    /** CONFIG_* bits that differ. */
    public int diff(Configuration o) {
        return (Objects.equals(locale, o.locale) ? 0 : 4) | (orientation == o.orientation ? 0 : 128) | (uiMode == o.uiMode ? 0 : 512) | (screenWidthDp == o.screenWidthDp && screenHeightDp == o.screenHeightDp ? 0 : 1024)
            | (smallestScreenWidthDp == o.smallestScreenWidthDp ? 0 : 2048) | (densityDpi == o.densityDpi ? 0 : 4096) | (fontScale == o.fontScale ? 0 : 0x40000000);
    }
    public int compareTo(Configuration o) { return diff(o); }
    public boolean equals(Configuration o) { return o != null && diff(o) == 0; }
    @Override public boolean equals(Object o) { return o instanceof Configuration c && equals(c); }
    @Override public int hashCode() { return Objects.hash(locale, orientation, uiMode, screenWidthDp, screenHeightDp, densityDpi, fontScale); }
    public void setToDefaults() { setTo(new Configuration()); }
    public boolean isNightModeActive() { return (uiMode & UI_MODE_NIGHT_MASK) == UI_MODE_NIGHT_YES; }
    public boolean isLayoutSizeAtLeast(int s) { return (screenLayout & SCREENLAYOUT_SIZE_MASK) >= s; }
    public boolean isScreenRound() { return false; }
    public boolean isScreenWideColorGamut() { return false; }
    public boolean isScreenHdr() { return false; }
    public int getLayoutDirection() { return 0; }
    public void setLayoutDirection(Locale l) {}
    public android.os.LocaleList getLocales() { return new android.os.LocaleList(locale); }
    public void setLocales(android.os.LocaleList l) { if (l != null && !l.isEmpty()) locale = l.get(0); }
    public void setLocale(Locale l) { locale = l; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { throw new dev.droine.rt.UnsupportedError("Configuration.writeToParcel", "not implemented"); }
    public void readFromParcel(Parcel p) {}
}

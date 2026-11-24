package android.preference;

import android.content.Context;
import android.content.SharedPreferences;

public class PreferenceManager {
    public static SharedPreferences getDefaultSharedPreferences(Context c) { return c.getSharedPreferences(getDefaultSharedPreferencesName(c), 0); }
    public static String getDefaultSharedPreferencesName(Context c) { return c.getPackageName() + "_preferences"; }
}

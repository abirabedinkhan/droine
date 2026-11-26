package android.view;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;

public class ContextThemeWrapper extends ContextWrapper {
    private Resources.Theme theme;
    private int themeId;
    private LayoutInflater inflater;
    public ContextThemeWrapper() { super(null); }
    public ContextThemeWrapper(Context b, int id) { super(b); themeId = id; }
    /** A wrapper with a copy of a theme (Android 6). */
    public ContextThemeWrapper(Context b, Resources.Theme t) { super(b); if (t != null) { theme = getResources().newTheme(); theme.setTo(t); } }
    public int getThemeResId() { return themeId; }
    /** The night bits switch the app's resources; other fields keep the shared configuration. */
    public void applyOverrideConfiguration(android.content.res.Configuration c) { Resources.night(c); }
    @Override public void setTheme(int id) { themeId = id; if (theme != null) theme.applyStyle(id, true); }
    @Override public Resources.Theme getTheme() {
        if (theme == null) {
            theme = getResources().newTheme();
            if (getBaseContext() != null) theme.setTo(getBaseContext().getTheme());
            if (themeId != 0) theme.applyStyle(themeId, true);
        }
        return theme;
    }
    @Override public Object getSystemService(String n) {
        if (LAYOUT_INFLATER_SERVICE.equals(n)) { if (inflater == null) inflater = new LayoutInflater(this); return inflater; }
        return super.getSystemService(n);
    }
}

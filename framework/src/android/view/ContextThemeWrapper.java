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

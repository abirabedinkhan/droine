package android.widget;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Menu;
import android.view.MenuImpl;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import java.util.List;

/** Shown as a list dialog. */
public class PopupMenu {
    public interface OnMenuItemClickListener { boolean onMenuItemClick(MenuItem i); }
    private final Context ctx;
    private final MenuImpl menu;
    private OnMenuItemClickListener l;
    public PopupMenu(Context c, View anchor) { ctx = c; menu = new MenuImpl(c); }
    public Menu getMenu() { return menu; }
    public MenuInflater getMenuInflater() { return new MenuInflater(ctx); }
    public void inflate(int res) { getMenuInflater().inflate(res, menu); }
    public void setOnMenuItemClickListener(OnMenuItemClickListener x) { l = x; }
    public void show() {
        List<MenuImpl.Item> on = menu.items.stream().filter(i -> i.isVisible() && i.isEnabled()).toList();
        CharSequence[] t = on.stream().map(i -> (i.isChecked() ? "✓ " : "") + i.getTitle()).toArray(CharSequence[]::new);
        new AlertDialog.Builder(ctx).setItems(t, (d, n) -> { MenuImpl.Item i = on.get(n); if (!i.invoke() && l != null) l.onMenuItemClick(i); }).show();
    }
    public void dismiss() {}
}

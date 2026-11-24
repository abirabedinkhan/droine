package android.view;

import android.content.Context;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.List;

/** Menu model used for option menus and submenus. */
public final class MenuImpl implements SubMenu {
    private final Context ctx;
    private final Item owner;
    public final List<Item> items = new ArrayList<>();
    public MenuImpl(Context c) { this(c, null); }
    private MenuImpl(Context c, Item o) { ctx = c; owner = o; }
    public MenuItem add(CharSequence t) { return add(0, 0, 0, t); }
    public MenuItem add(int t) { return add(0, 0, 0, t); }
    public MenuItem add(int g, int id, int o, int t) { return add(g, id, o, ctx.getText(t)); }
    public MenuItem add(int g, int id, int o, CharSequence t) {
        Item i = new Item(g, id, o, t);
        int at = items.size();
        while (at > 0 && items.get(at - 1).order > o) at--;
        items.add(at, i);
        return i;
    }
    public SubMenu addSubMenu(CharSequence t) { return addSubMenu(0, 0, 0, t); }
    public SubMenu addSubMenu(int g, int id, int o, CharSequence t) { Item i = (Item) add(g, id, o, t); return i.sub = new MenuImpl(ctx, i); }
    public MenuItem findItem(int id) {
        for (Item i : items) {
            if (i.id == id) return i;
            MenuItem s = i.sub == null ? null : i.sub.findItem(id);
            if (s != null) return s;
        }
        return null;
    }
    public MenuItem getItem(int i) { return items.get(i); }
    public MenuItem getItem() { return owner; }
    public SubMenu setHeaderTitle(CharSequence t) { return this; }
    public int size() { return items.size(); }
    public void clear() { items.clear(); }
    public void removeItem(int id) { items.removeIf(i -> i.id == id); }
    public boolean hasVisibleItems() { return items.stream().anyMatch(i -> i.visible); }
    public void setGroupVisible(int g, boolean b) { items.forEach(i -> { if (i.group == g) i.visible = b; }); }
    public void setGroupEnabled(int g, boolean b) { items.forEach(i -> { if (i.group == g) i.enabled = b; }); }

    public final class Item implements MenuItem {
        final int group, id, order;
        private CharSequence title;
        private Drawable icon;
        boolean visible = true, enabled = true, checkable, checked;
        int show;
        OnMenuItemClickListener click;
        String onClick;
        MenuImpl sub;
        private View action;
        Item(int g, int id, int o, CharSequence t) { group = g; this.id = id; order = o; title = t; }
        /** True if the action bar should show the item directly. */
        public boolean isAction() { return (show & 3) != 0; }
        /** Runs the item's own listener. */
        public boolean invoke() {
            if (click != null) return click.onMenuItemClick(this);
            if (onClick == null) return false;
            try {
                ctx.getClass().getMethod(onClick, MenuItem.class).invoke(ctx, this);
                return true;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("menu onClick " + onClick, e);
            }
        }
        public int getItemId() { return id; }
        public int getGroupId() { return group; }
        public int getOrder() { return order; }
        public CharSequence getTitle() { return title; }
        public MenuItem setTitle(CharSequence t) { title = t; return this; }
        public MenuItem setTitle(int r) { return setTitle(ctx.getText(r)); }
        public Drawable getIcon() { return icon; }
        public MenuItem setIcon(Drawable d) { icon = d; return this; }
        public MenuItem setIcon(int r) { return setIcon(r == 0 ? null : ctx.getDrawable(r)); }
        public boolean isVisible() { return visible; }
        public MenuItem setVisible(boolean b) { visible = b; return this; }
        public boolean isEnabled() { return enabled; }
        public MenuItem setEnabled(boolean b) { enabled = b; return this; }
        public boolean isCheckable() { return checkable; }
        public MenuItem setCheckable(boolean b) { checkable = b; return this; }
        public boolean isChecked() { return checked; }
        public MenuItem setChecked(boolean b) { checked = b; return this; }
        public void setShowAsAction(int f) { show = f; }
        public MenuItem setOnMenuItemClickListener(OnMenuItemClickListener l) { click = l; return this; }
        public boolean hasSubMenu() { return sub != null; }
        public SubMenu getSubMenu() { return sub; }
        public View getActionView() { return action; }
        public MenuItem setActionView(View v) { action = v; return this; }
    }
}

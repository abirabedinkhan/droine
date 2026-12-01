package android.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuImpl;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;

/** Title bar with action items, an overflow dialog and navigation tabs below. */
public class ActionBar {
    public static final int DISPLAY_HOME_AS_UP = 4, DISPLAY_SHOW_TITLE = 8, DISPLAY_SHOW_CUSTOM = 16, DISPLAY_SHOW_HOME = 2;
    public static final int NAVIGATION_MODE_STANDARD = 0, NAVIGATION_MODE_LIST = 1, NAVIGATION_MODE_TABS = 2;
    private final Activity act;
    /** The bar and the tab strip, as the window places them. */
    final LinearLayout root;
    final LinearLayout bar;
    private final HorizontalScrollView strip;
    private final LinearLayout tabRow;
    private final List<Tab> tabs = new ArrayList<>();
    private Tab selected;
    private int navigation;
    private final int accent;
    private final LinearLayout actions;
    private final TextView title, subtitle, up;
    private MenuImpl menu;

    ActionBar(Activity a) {
        act = a;
        bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int p = px(16);
        TypedArray t = a.obtainStyledAttributes(new int[] {android.R.attr.colorPrimary});
        bar.setBackground(new ColorDrawable(t.getColor(0, 0xff2b5f75)));
        up = button("←");
        up.setVisibility(View.GONE);
        up.setOnClickListener(v -> { MenuImpl m = new MenuImpl(a); act.onMenuItemSelected(0, m.add(0, android.R.id.home, 0, "")); });
        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(p, 0, 0, 0);
        title = text(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        subtitle = text(14);
        subtitle.setVisibility(View.GONE);
        texts.addView(title);
        texts.addView(subtitle);
        actions = new LinearLayout(a);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(up, new LinearLayout.LayoutParams(px(48), px(48)));
        bar.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(actions, new LinearLayout.LayoutParams(-2, -1));
        setTitle(a.getTitle());
        TypedArray ta = a.obtainStyledAttributes(new int[] {android.R.attr.colorAccent});
        accent = ta.getColor(0, 0xffffffff);
        strip = new HorizontalScrollView(a);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setFillViewport(true);
        strip.setBackground(new ColorDrawable(t.getColor(0, 0xff2b5f75)));
        tabRow = new LinearLayout(a);
        strip.addView(tabRow, new FrameLayout.LayoutParams(-2, -1));
        strip.setVisibility(View.GONE);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(bar, new LinearLayout.LayoutParams(-1, px(56)));
        root.addView(strip, new LinearLayout.LayoutParams(-1, px(48)));
    }
    private int px(float dp) { return (int) (dp * act.getResources().getDisplayMetrics().density); }
    private TextView text(int sp) {
        TextView t = new TextView(act);
        t.setTextSize(sp);
        t.setTextColor(0xffffffff);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }
    private TextView button(String s) {
        TextView t = text(18);
        t.setText(s);
        t.setGravity(Gravity.CENTER);
        return t;
    }
    void setMenu(MenuImpl m) {
        menu = m;
        actions.removeAllViews();
        List<MenuImpl.Item> rest = new ArrayList<>();
        int shown = 0;
        for (MenuImpl.Item i : m.items) {
            if (!i.isVisible()) continue;
            if (!i.isAction() || shown >= 3) { rest.add(i); continue; }
            shown++;
            View v;
            if (i.getActionView() != null) { v = i.getActionView(); if (v.getParent() != null) ((android.view.ViewGroup) v.getParent()).removeView(v); }
            else if (i.getIcon() != null) {
                ImageView b = new ImageView(act);
                int p = px(12);
                b.setPadding(p, p, p, p);
                b.setImageDrawable(i.getIcon());
                b.setContentDescription(i.getTitle());
                v = b;
            } else v = button(String.valueOf(i.getTitle()).toUpperCase());
            v.setEnabled(i.isEnabled());
            v.setAlpha(i.isEnabled() ? 1 : .4f);
            if (i.getActionView() == null) v.setOnClickListener(x -> choose(i));
            boolean icon = i.getIcon() != null && i.getActionView() == null;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(icon ? px(48) : -2, px(48));
            lp.rightMargin = icon ? 0 : px(8);
            actions.addView(v, lp);
        }
        if (!rest.isEmpty()) {
            TextView more = button("⋮");
            more.setOnClickListener(x -> popup(rest));
            actions.addView(more, new LinearLayout.LayoutParams(px(40), px(48)));
        }
    }
    void openOverflow() { if (menu != null) popup(menu.items); }
    private void popup(List<MenuImpl.Item> l) {
        List<MenuImpl.Item> on = l.stream().filter(i -> i.isVisible() && i.isEnabled()).toList();
        if (on.isEmpty()) return;
        CharSequence[] t = on.stream().map(i -> (i.isChecked() ? "✓ " : "") + i.getTitle()).toArray(CharSequence[]::new);
        new AlertDialog.Builder(act).setItems(t, (d, n) -> choose(on.get(n))).show();
    }
    private void choose(MenuImpl.Item i) {
        if (i.hasSubMenu()) { act.onMenuItemSelected(0, i); popup(((MenuImpl) i.getSubMenu()).items); }
        else if (!i.invoke()) act.onMenuItemSelected(0, i);
    }
    public void setTitle(CharSequence t) { title.setText(t); }
    public void setTitle(int id) { setTitle(act.getText(id)); }
    public CharSequence getTitle() { return title.getText(); }
    public void setSubtitle(CharSequence t) { subtitle.setText(t); subtitle.setVisibility(t == null ? View.GONE : View.VISIBLE); }
    public void setSubtitle(int id) { setSubtitle(act.getText(id)); }
    public void setDisplayHomeAsUpEnabled(boolean b) { up.setVisibility(b ? View.VISIBLE : View.GONE); }
    public void setHomeButtonEnabled(boolean b) {}
    public void setDisplayShowTitleEnabled(boolean b) { title.setVisibility(b ? View.VISIBLE : View.GONE); }
    public void setDisplayShowHomeEnabled(boolean b) {}
    public void setDisplayUseLogoEnabled(boolean b) {}
    public void setDisplayOptions(int o) { setDisplayHomeAsUpEnabled((o & 4) != 0); setDisplayShowTitleEnabled((o & 8) != 0); }
    public void setBackgroundDrawable(Drawable d) { bar.setBackground(d); }
    public void setElevation(float e) {}
    public void setIcon(int id) {}
    public void setLogo(int id) {}
    public int getHeight() { return bar.getHeight(); }
    public Context getThemedContext() { return act; }
    public void show() { root.setVisibility(View.VISIBLE); }
    public void hide() { root.setVisibility(View.GONE); }
    public boolean isShowing() { return root.getVisibility() == View.VISIBLE; }

    // ---- navigation tabs ----

    public interface TabListener {
        void onTabSelected(Tab tab, FragmentTransaction ft);
        void onTabUnselected(Tab tab, FragmentTransaction ft);
        void onTabReselected(Tab tab, FragmentTransaction ft);
    }
    public interface OnNavigationListener { boolean onNavigationItemSelected(int position, long id); }

    /** A tab of the strip below the bar. */
    public static abstract class Tab {
        public static final int INVALID_POSITION = -1;
        public abstract int getPosition();
        public abstract Drawable getIcon();
        public abstract CharSequence getText();
        public abstract Tab setIcon(Drawable icon);
        public abstract Tab setIcon(int id);
        public abstract Tab setText(CharSequence text);
        public abstract Tab setText(int id);
        public abstract Tab setCustomView(View v);
        public abstract Tab setCustomView(int id);
        public abstract View getCustomView();
        public abstract Tab setTag(Object o);
        public abstract Object getTag();
        public abstract Tab setTabListener(TabListener l);
        public abstract void select();
        public abstract Tab setContentDescription(int id);
        public abstract Tab setContentDescription(CharSequence d);
        public abstract CharSequence getContentDescription();
    }

    private final class TabImpl extends Tab {
        int position = INVALID_POSITION;
        Drawable icon;
        CharSequence text, description;
        View custom;
        Object tag;
        TabListener listener;
        final TextView label = button("");
        final View line = new View(act);
        final LinearLayout cell = new LinearLayout(act);
        TabImpl() {
            label.setTextSize(14);
            cell.setOrientation(LinearLayout.VERTICAL);
            int p = px(16);
            label.setPadding(p, 0, p, 0);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.addView(label, new LinearLayout.LayoutParams(-2, 0, 1));
            cell.addView(line, new LinearLayout.LayoutParams(-1, px(3)));
            cell.setOnClickListener(v -> select());
        }
        public int getPosition() { return position; }
        public Drawable getIcon() { return icon; }
        public CharSequence getText() { return text; }
        public Tab setIcon(Drawable d) { icon = d; return this; }
        public Tab setIcon(int id) { return setIcon(act.getDrawable(id)); }
        public Tab setText(CharSequence t) { text = t; label.setText(t == null ? "" : t.toString().toUpperCase()); return this; }
        public Tab setText(int id) { return setText(act.getText(id)); }
        public Tab setCustomView(View v) {
            if (custom != null) cell.removeView(custom);
            custom = v;
            label.setVisibility(v == null ? View.VISIBLE : View.GONE);
            if (v != null) cell.addView(v, 0, new LinearLayout.LayoutParams(-2, 0, 1));
            return this;
        }
        public Tab setCustomView(int id) { return setCustomView(android.view.LayoutInflater.from(act).inflate(id, null)); }
        public View getCustomView() { return custom; }
        public Tab setTag(Object o) { tag = o; return this; }
        public Object getTag() { return tag; }
        public Tab setTabListener(TabListener l) { listener = l; return this; }
        public void select() { selectTab(this); }
        public Tab setContentDescription(int id) { return setContentDescription(act.getText(id)); }
        public Tab setContentDescription(CharSequence d) { description = d; cell.setContentDescription(d); return this; }
        public CharSequence getContentDescription() { return description; }
    }

    public void setNavigationMode(int mode) {
        navigation = mode;
        strip.setVisibility(mode == NAVIGATION_MODE_TABS ? View.VISIBLE : View.GONE);
        if (mode == NAVIGATION_MODE_TABS && selected == null && !tabs.isEmpty()) selectTab(tabs.get(0));
    }
    public int getNavigationMode() { return navigation; }
    public Tab newTab() { return new TabImpl(); }
    public void addTab(Tab t) { addTab(t, tabs.size(), tabs.isEmpty()); }
    public void addTab(Tab t, boolean select) { addTab(t, tabs.size(), select); }
    public void addTab(Tab t, int position) { addTab(t, position, tabs.isEmpty()); }
    public void addTab(Tab t, int position, boolean select) {
        TabImpl i = (TabImpl) t;
        if (i.listener == null) throw new IllegalStateException("Action Bar Tab must have a Callback");
        tabs.add(position, i);
        tabRow.addView(i.cell, position, new LinearLayout.LayoutParams(-2, -1));
        renumber();
        if (select) selectTab(i);
    }
    public void removeTab(Tab t) { removeTabAt(t.getPosition()); }
    public void removeTabAt(int position) {
        if (position < 0 || position >= tabs.size()) return;
        TabImpl t = (TabImpl) tabs.remove(position);
        tabRow.removeView(t.cell);
        renumber();
        t.position = Tab.INVALID_POSITION;
        if (t == selected) {
            selected = null;
            if (!tabs.isEmpty()) selectTab(tabs.get(Math.max(0, position - 1)));
        }
    }
    public void removeAllTabs() {
        for (Tab t : tabs) ((TabImpl) t).position = Tab.INVALID_POSITION;
        tabs.clear();
        tabRow.removeAllViews();
        selected = null;
    }
    private void renumber() { for (int k = 0; k < tabs.size(); k++) ((TabImpl) tabs.get(k)).position = k; }
    public void selectTab(Tab t) {
        if (navigation != NAVIGATION_MODE_TABS) { selected = t; return; }
        FragmentTransaction ft = act.getFragmentManager().beginTransaction().disallowAddToBackStack();
        if (t == selected) {
            if (t != null) ((TabImpl) t).listener.onTabReselected(t, ft);
        } else {
            Tab old = selected;
            selected = t;
            for (Tab x : tabs) {
                TabImpl i = (TabImpl) x;
                boolean on = x == t;
                i.line.setBackground(on ? new ColorDrawable(accent) : null);
                i.label.setAlpha(on ? 1f : .7f);
            }
            if (old != null) ((TabImpl) old).listener.onTabUnselected(old, ft);
            if (t != null) {
                ((TabImpl) t).listener.onTabSelected(t, ft);
                View cell = ((TabImpl) t).cell;
                strip.post(() -> strip.smoothScrollTo(Math.max(0, cell.getLeft() - px(48)), 0));
            }
        }
        if (!ft.isEmpty()) ft.commit();
    }
    public Tab getSelectedTab() { return navigation == NAVIGATION_MODE_TABS ? selected : null; }
    public Tab getTabAt(int i) { return i >= 0 && i < tabs.size() ? tabs.get(i) : null; }
    public int getTabCount() { return tabs.size(); }
    public int getNavigationItemCount() { return navigation == NAVIGATION_MODE_TABS ? tabs.size() : 0; }
    public int getSelectedNavigationIndex() { return navigation == NAVIGATION_MODE_TABS && selected != null ? selected.getPosition() : Tab.INVALID_POSITION; }
    public void setSelectedNavigationItem(int position) {
        if (navigation == NAVIGATION_MODE_TABS) selectTab(tabs.get(position));
    }
}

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

/** Title bar with action items and an overflow dialog. */
public class ActionBar {
    public static final int DISPLAY_HOME_AS_UP = 4, DISPLAY_SHOW_TITLE = 8, DISPLAY_SHOW_CUSTOM = 16, DISPLAY_SHOW_HOME = 2;
    private final Activity act;
    final LinearLayout bar;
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
    public void show() { bar.setVisibility(View.VISIBLE); }
    public void hide() { bar.setVisibility(View.GONE); }
    public boolean isShowing() { return bar.getVisibility() == View.VISIBLE; }
}

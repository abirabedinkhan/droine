package android.view;

import android.graphics.drawable.Drawable;

public interface MenuItem {
    int SHOW_AS_ACTION_NEVER = 0, SHOW_AS_ACTION_IF_ROOM = 1, SHOW_AS_ACTION_ALWAYS = 2, SHOW_AS_ACTION_WITH_TEXT = 4;
    interface OnMenuItemClickListener { boolean onMenuItemClick(MenuItem i); }
    interface OnActionExpandListener { boolean onMenuItemActionExpand(MenuItem i); boolean onMenuItemActionCollapse(MenuItem i); }
    int getItemId();
    int getGroupId();
    int getOrder();
    CharSequence getTitle();
    MenuItem setTitle(CharSequence t);
    MenuItem setTitle(int id);
    Drawable getIcon();
    MenuItem setIcon(Drawable d);
    MenuItem setIcon(int id);
    boolean isVisible();
    MenuItem setVisible(boolean b);
    boolean isEnabled();
    MenuItem setEnabled(boolean b);
    boolean isCheckable();
    MenuItem setCheckable(boolean b);
    boolean isChecked();
    MenuItem setChecked(boolean b);
    void setShowAsAction(int f);
    MenuItem setOnMenuItemClickListener(OnMenuItemClickListener l);
    boolean hasSubMenu();
    SubMenu getSubMenu();
    View getActionView();
    MenuItem setActionView(View v);
}

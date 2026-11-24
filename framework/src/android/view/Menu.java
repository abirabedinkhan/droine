package android.view;

public interface Menu {
    int NONE = 0, FIRST = 1;
    MenuItem add(CharSequence t);
    MenuItem add(int t);
    MenuItem add(int g, int id, int o, CharSequence t);
    MenuItem add(int g, int id, int o, int t);
    SubMenu addSubMenu(CharSequence t);
    SubMenu addSubMenu(int g, int id, int o, CharSequence t);
    MenuItem findItem(int id);
    MenuItem getItem(int i);
    int size();
    void clear();
    void removeItem(int id);
    boolean hasVisibleItems();
    void setGroupVisible(int g, boolean b);
    void setGroupEnabled(int g, boolean b);
}

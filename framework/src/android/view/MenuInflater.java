package android.view;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;

public class MenuInflater {
    private static final int[] A = {android.R.attr.id, android.R.attr.title, android.R.attr.icon, android.R.attr.showAsAction, android.R.attr.orderInCategory, android.R.attr.visible, android.R.attr.enabled, android.R.attr.checkable, android.R.attr.checked, android.R.attr.onClick, android.R.attr.checkableBehavior};
    private final Context ctx;
    public MenuInflater(Context c) { ctx = c; }
    public void inflate(int res, Menu menu) {
        XmlResourceParser p = ctx.getResources().getXml(res);
        if (p.nextTag() != XmlResourceParser.START_TAG) p.nextTag();
        read(p, menu, 0, 0);
    }
    private void read(XmlResourceParser p, Menu m, int group, int behavior) {
        MenuImpl.Item last = null;
        int depth = p.getDepth();
        for (int e; (e = p.next()) != XmlResourceParser.END_DOCUMENT && !(e == XmlResourceParser.END_TAG && p.getDepth() <= depth); ) {
            if (e != XmlResourceParser.START_TAG) continue;
            TypedArray a = ctx.obtainStyledAttributes(p, A);
            switch (p.getName()) {
                case "group" -> read(p, m, a.getResourceId(0, 0), a.getInt(10, 0));
                case "menu" -> { last.sub = (MenuImpl) new MenuImpl(ctx); read(p, last.sub, 0, 0); }
                case "item" -> {
                    last = (MenuImpl.Item) m.add(group, a.getResourceId(0, 0), a.getInt(4, 0), a.getText(1));
                    // Attributes from the framework theme must not leak into items.
                    if (p.getAttributeValue(null, "icon") != null) last.setIcon(a.getDrawable(2));
                    last.show = a.getInt(3, p.getAttributeIntValue(null, "showAsAction", 0));
                    last.visible = a.getBoolean(5, true);
                    last.enabled = a.getBoolean(6, true);
                    last.checkable = a.getBoolean(7, behavior != 0);
                    last.checked = a.getBoolean(8, false);
                    last.onClick = a.getString(9);
                    MenuImpl.Item me = last;
                    int d = p.getDepth();
                    for (int x; !((x = p.next()) == XmlResourceParser.END_TAG && p.getDepth() <= d); )
                        if (x == XmlResourceParser.START_TAG && p.getName().equals("menu")) { me.sub = new MenuImpl(ctx); read(p, me.sub, 0, 0); }
                }
                default -> throw new InflateException("unexpected <" + p.getName() + "> in menu");
            }
        }
    }
}

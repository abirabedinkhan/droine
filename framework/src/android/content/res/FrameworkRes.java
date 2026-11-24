package android.content.res;

import android.util.TypedValue;
import java.util.HashMap;
import java.util.Map;

/** The few framework resources Droine provides itself. Values are Droine's own design. */
final class FrameworkRes {
    private FrameworkRes() {}
    private static final Map<Integer, Integer> COLORS = new HashMap<>();
    static {
        COLORS.put(android.R.color.white, 0xffffffff);
        COLORS.put(android.R.color.black, 0xff000000);
        COLORS.put(android.R.color.transparent, 0);
        COLORS.put(android.R.color.darker_gray, 0xffaaaaaa);
        COLORS.put(android.R.color.holo_red_light, 0xffff4444);
        COLORS.put(android.R.color.holo_red_dark, 0xffcc0000);
        COLORS.put(android.R.color.holo_green_light, 0xff99cc00);
        COLORS.put(android.R.color.holo_green_dark, 0xff669900);
        COLORS.put(android.R.color.holo_blue_light, 0xff33b5e5);
        COLORS.put(android.R.color.holo_blue_dark, 0xff0099cc);
        COLORS.put(android.R.color.holo_orange_light, 0xffffbb33);
        COLORS.put(android.R.color.holo_orange_dark, 0xffff8800);
        COLORS.put(android.R.color.holo_purple, 0xffaa66cc);
    }
    static Object value(int id) {
        Integer c = COLORS.get(id);
        if (c != null) return color(c);
        if (id == android.R.string.ok) return new TypedValue(3, 0, "OK");
        if (id == android.R.string.cancel) return new TypedValue(3, 0, "Cancel");
        return null;
    }
    private static final Map<Integer, String> STYLES = new HashMap<>();
    static {
        for (java.lang.reflect.Field f : android.R.style.class.getFields()) {
            try { STYLES.put(f.getInt(null), f.getName()); } catch (IllegalAccessException e) { throw new AssertionError(e); }
        }
    }
    private static String style(int id) { return STYLES.getOrDefault(id, ""); }
    static boolean isDark(int id) { return style(id).startsWith("Theme") && !style(id).contains("Light") && !style(id).contains("DayNight"); }
    static boolean hasBar(int id) { String s = style(id); return !s.contains("NoActionBar") && !s.contains("NoTitleBar") && !s.contains("Dialog") && !s.contains("Panel"); }
    private static TypedValue color(int c) { return new TypedValue(TypedValue.TYPE_INT_COLOR_ARGB8, c, null); }
    static TypedValue themeAttr(int a, boolean dark) {
        if (a == android.R.attr.colorPrimary) return color(0xff2b5f75);
        if (a == android.R.attr.colorPrimaryDark) return color(0xff1d4352);
        if (a == android.R.attr.colorAccent) return color(0xff1f7a8c);
        if (a == android.R.attr.colorControlNormal) return color(dark ? 0xffb8c0c4 : 0xff5b656a);
        if (a == android.R.attr.textColorPrimary) return color(dark ? 0xfff2f4f5 : 0xff1b2124);
        if (a == android.R.attr.textColorSecondary) return color(dark ? 0xffb8c0c4 : 0xff5b656a);
        if (a == android.R.attr.textColorHint) return color(0xff8a9499);
        if (a == android.R.attr.windowBackground || a == android.R.attr.colorBackground) return color(dark ? 0xff15191b : 0xfffafbfb);
        return null;
    }
}

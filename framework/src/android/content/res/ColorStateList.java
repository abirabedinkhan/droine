package android.content.res;

import android.util.TypedValue;
import java.util.ArrayList;
import java.util.List;

public class ColorStateList {
    private final int[][] states;
    private final int[] colors;
    public ColorStateList(int[][] s, int[] c) { states = s; colors = c; }
    public static ColorStateList valueOf(int c) { return new ColorStateList(new int[][] {{}}, new int[] {c}); }
    public int getDefaultColor() { return getColorForState(new int[] {android.R.attr.state_enabled}, colors.length > 0 ? colors[colors.length - 1] : 0); }
    public boolean isStateful() { return states.length > 1; }
    public ColorStateList withAlpha(int a) { int[] c = colors.clone(); for (int i = 0; i < c.length; i++) c[i] = c[i] & 0xffffff | a << 24; return new ColorStateList(states, c); }
    public int getColorForState(int[] set, int d) {
        for (int i = 0; i < states.length; i++) if (matches(states[i], set)) return colors[i];
        return d;
    }
    /** True if every wanted state is set, or unset when negative. */
    public static boolean matches(int[] spec, int[] set) {
        for (int s : spec) {
            boolean has = false;
            for (int x : set) if (x == Math.abs(s)) has = true;
            if (has != s > 0) return false;
        }
        return true;
    }
    /** Reads the state_* attributes of the current tag. */
    public static int[] stateSpec(XmlResourceParser p) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < p.getAttributeCount(); i++)
            if (p.getAttributeName(i).startsWith("state_")) {
                int id = p.getAttributeNameResource(i);
                l.add(p.getAttributeBooleanValue(null, p.getAttributeName(i), true) ? id : -id);
            }
        return l.stream().mapToInt(x -> x).toArray();
    }
    private static final int[] ITEM = {android.R.attr.color, android.R.attr.alpha};
    static ColorStateList inflate(Resources r, XmlResourceParser p, Resources.Theme t) {
        List<int[]> s = new ArrayList<>();
        List<Integer> c = new ArrayList<>();
        Resources.Theme th = t == null ? r.newTheme() : t;
        for (int e; (e = p.next()) != XmlResourceParser.END_DOCUMENT; )
            if (e == XmlResourceParser.START_TAG && p.getName().equals("item")) {
                TypedArray a = th.obtainStyledAttributes(p, ITEM, 0, 0);
                int col = a.getColor(0, 0xffff00ff);
                float al = a.getFloat(1, 1);
                s.add(stateSpec(p));
                c.add(col & 0xffffff | Math.round((col >>> 24) * al) << 24);
            }
        return new ColorStateList(s.toArray(new int[0][]), c.stream().mapToInt(x -> x).toArray());
    }
}

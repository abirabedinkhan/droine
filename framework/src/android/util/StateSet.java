package android.util;

import java.util.Arrays;

/** Matching of drawable state sets. */
public class StateSet {
    public static final int[] WILD_CARD = {}, NOTHING = {0};
    public static boolean isWildCard(int[] s) { return s.length == 0 || s[0] == 0; }
    /** True if every wanted state is present, or absent when negated. */
    public static boolean stateSetMatches(int[] spec, int[] set) {
        if (set == null) return spec == null || isWildCard(spec);
        for (int w : spec) {
            if (w == 0) return true;
            boolean has = false;
            for (int x : set) { if (x == 0) break; if (x == Math.abs(w)) has = true; }
            if (has != w > 0) return false;
        }
        return true;
    }
    public static boolean stateSetMatches(int[] spec, int state) {
        for (int w : spec) { if (w == 0) return true; if (w > 0 ? state != w : state == -w) return false; }
        return true;
    }
    public static int[] trimStateSet(int[] s, int n) { return s.length == n ? s : Arrays.copyOf(s, n); }
    public static String dump(int[] s) { return Arrays.toString(s); }
}

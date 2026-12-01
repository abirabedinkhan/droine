package android.view;

import android.os.Parcel;
import android.os.Parcelable;

/** The characters keys type. Every device has the US layout of AOSP's Virtual.kcm. */
public class KeyCharacterMap implements Parcelable {
    public static final int BUILT_IN_KEYBOARD = 0, VIRTUAL_KEYBOARD = -1, NUMERIC = 1, PREDICTIVE = 2, ALPHA = 3, FULL = 4, SPECIAL_FUNCTION = 5;
    public static final char HEX_INPUT = '', PICKER_DIALOG_INPUT = '';
    public static final int MODIFIER_BEHAVIOR_CHORDED = 0, MODIFIER_BEHAVIOR_CHORDED_OR_TOGGLED = 1;
    public static final int COMBINING_ACCENT = 0x80000000, COMBINING_ACCENT_MASK = 0x7FFFFFFF;

    public static class KeyData {
        public static final int META_LENGTH = 4;
        public char displayLabel, number;
        public char[] meta = new char[META_LENGTH];
        public KeyData() {}
    }
    public static class UnavailableException extends android.util.AndroidRuntimeException {
        public UnavailableException(String m) { super(m); }
    }

    private static final KeyCharacterMap MAP = new KeyCharacterMap(FULL);
    private static final char[] BASE = new char[320], SHIFT = new char[320];
    static {
        for (int i = 0; i < 10; i++) { BASE[7 + i] = (char) ('0' + i); BASE[144 + i] = (char) ('0' + i); }
        ")!@#$%^&*(".chars().forEach(new java.util.function.IntConsumer() { int i; public void accept(int c) { SHIFT[7 + i++] = (char) c; } });
        for (int i = 0; i < 26; i++) { BASE[29 + i] = (char) ('a' + i); SHIFT[29 + i] = (char) ('A' + i); }
        put(17, '*', '*'); put(18, '#', '#'); put(55, ',', '<'); put(56, '.', '>'); put(61, '\t', '\t'); put(62, ' ', ' '); put(66, '\n', '\n');
        put(68, '`', '~'); put(69, '-', '_'); put(70, '=', '+'); put(71, '[', '{'); put(72, ']', '}'); put(73, '\\', '|'); put(74, ';', ':');
        put(75, '\'', '"'); put(76, '/', '?'); put(77, '@', '@'); put(81, '+', '+');
        put(154, '/', '/'); put(155, '*', '*'); put(156, '-', '-'); put(157, '+', '+'); put(158, '.', '.'); put(159, ',', ','); put(160, '\n', '\n');
        put(161, '=', '='); put(162, '(', '('); put(163, ')', ')');
    }
    private static void put(int k, char b, char s) { BASE[k] = b; SHIFT[k] = s; }

    private final int type;
    private KeyCharacterMap(int type) { this.type = type; }

    public static KeyCharacterMap obtainEmptyMap(int id) { return new KeyCharacterMap(FULL); }
    public static KeyCharacterMap load(int id) { return MAP; }

    public int get(int code, int meta) {
        if (code < 0 || code >= BASE.length) return 0;
        meta = KeyEvent.normalizeMetaState(meta);
        if ((meta & (KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON | KeyEvent.META_META_ON)) != 0) return 0;
        boolean shift = (meta & KeyEvent.META_SHIFT_ON) != 0;
        if (code >= 29 && code <= 54 && (meta & KeyEvent.META_CAPS_LOCK_ON) != 0) shift = !shift;
        // The number pad types digits only with num lock on.
        if (code >= 144 && code <= 153 && (meta & KeyEvent.META_NUM_LOCK_ON) == 0) return 0;
        char c = shift && SHIFT[code] != 0 ? SHIFT[code] : BASE[code];
        return c;
    }
    public char getNumber(int code) { return code >= 7 && code <= 16 || code >= 144 && code <= 153 ? BASE[code] : code == 17 || code == 18 || code == 81 ? BASE[code] : 0; }
    public char getMatch(int code, char[] chars) { return getMatch(code, chars, 0); }
    public char getMatch(int code, char[] chars, int meta) {
        if (chars == null) throw new IllegalArgumentException("chars must not be null.");
        if (code < 0 || code >= BASE.length) return 0;
        for (char c : chars) if (c != 0 && (c == BASE[code] || c == SHIFT[code])) return c;
        return 0;
    }
    public char getDisplayLabel(int code) { return code < 0 || code >= BASE.length ? 0 : Character.toUpperCase(BASE[code]); }
    public static int getDeadChar(int accent, int c) { return 0; }
    public boolean getKeyData(int code, KeyData d) {
        if (d.meta.length < KeyData.META_LENGTH) throw new IndexOutOfBoundsException("results.meta.length must be >= " + KeyData.META_LENGTH);
        char l = getDisplayLabel(code);
        if (l == 0) return false;
        d.displayLabel = l;
        d.number = getNumber(code);
        d.meta[0] = BASE[code]; d.meta[1] = SHIFT[code]; d.meta[2] = 0; d.meta[3] = 0;
        return true;
    }
    /** The key presses that type the text, or null if a character has no key. */
    public KeyEvent[] getEvents(char[] chars) {
        if (chars == null) throw new IllegalArgumentException("chars must not be null.");
        java.util.List<KeyEvent> out = new java.util.ArrayList<>();
        long now = android.os.SystemClock.uptimeMillis();
        for (char c : chars) {
            int code = -1, meta = 0;
            for (int k = 0; k < BASE.length && code < 0; k++) {
                if (k >= 144 && k <= 163) continue;
                if (BASE[k] == c) code = k;
                else if (SHIFT[k] == c && SHIFT[k] != BASE[k]) { code = k; meta = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON; }
            }
            if (code < 0) return null;
            if (meta != 0) out.add(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, 59, 0, meta, VIRTUAL_KEYBOARD, 0));
            out.add(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta, VIRTUAL_KEYBOARD, 0));
            out.add(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta, VIRTUAL_KEYBOARD, 0));
            if (meta != 0) out.add(new KeyEvent(now, now, KeyEvent.ACTION_UP, 59, 0, 0, VIRTUAL_KEYBOARD, 0));
        }
        return out.toArray(new KeyEvent[0]);
    }
    public boolean isPrintingKey(int code) { return get(code, 0) != 0 && !Character.isWhitespace(BASE[code]) || code == 62; }
    public int getKeyboardType() { return type; }
    public int getModifierBehavior() { return MODIFIER_BEHAVIOR_CHORDED_OR_TOGGLED; }
    public static boolean deviceHasKey(int code) { return code > 0 && code < BASE.length; }
    public static boolean[] deviceHasKeys(int[] codes) { boolean[] r = new boolean[codes.length]; for (int i = 0; i < codes.length; i++) r[i] = deviceHasKey(codes[i]); return r; }
    public void writeToParcel(Parcel p, int f) { p.writeInt(type); }
    public int describeContents() { return 0; }
    @Override public boolean equals(Object o) { return o instanceof KeyCharacterMap k && k.type == type; }
    @Override public int hashCode() { return type; }
    public static final Parcelable.Creator<KeyCharacterMap> CREATOR = new Parcelable.Creator<>() {
        public KeyCharacterMap createFromParcel(Parcel in) { return new KeyCharacterMap(in.readInt()); }
        public KeyCharacterMap[] newArray(int n) { return new KeyCharacterMap[n]; }
    };
}

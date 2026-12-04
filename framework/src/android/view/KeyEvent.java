package android.view;

import android.os.Parcel;
import android.os.Parcelable;

public class KeyEvent extends InputEvent implements Parcelable {
    public interface Callback {
        boolean onKeyDown(int c, KeyEvent e);
        boolean onKeyUp(int c, KeyEvent e);
        boolean onKeyLongPress(int c, KeyEvent e);
        boolean onKeyMultiple(int c, int n, KeyEvent e);
    }
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MULTIPLE = 2, KEYCODE_UNKNOWN = 0, KEYCODE_BACK = 4, KEYCODE_HOME = 3, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22, KEYCODE_DPAD_CENTER = 23,
        KEYCODE_VOLUME_UP = 24, KEYCODE_VOLUME_DOWN = 25, KEYCODE_A = 29, KEYCODE_C = 31, KEYCODE_V = 50, KEYCODE_X = 52, KEYCODE_TAB = 61, KEYCODE_SPACE = 62, KEYCODE_ENTER = 66, KEYCODE_DEL = 67, KEYCODE_MENU = 82,
        KEYCODE_ESCAPE = 111, KEYCODE_FORWARD_DEL = 112, KEYCODE_MOVE_HOME = 122, KEYCODE_MOVE_END = 123, META_SHIFT_ON = 1, META_ALT_ON = 2, META_CTRL_ON = 0x1000;
    public static final int META_SYM_ON = 4, META_FUNCTION_ON = 8, META_ALT_LEFT_ON = 0x10, META_ALT_RIGHT_ON = 0x20, META_SHIFT_LEFT_ON = 0x40, META_SHIFT_RIGHT_ON = 0x80,
        META_CTRL_LEFT_ON = 0x2000, META_CTRL_RIGHT_ON = 0x4000, META_META_ON = 0x10000, META_META_LEFT_ON = 0x20000, META_META_RIGHT_ON = 0x40000,
        META_CAPS_LOCK_ON = 0x100000, META_NUM_LOCK_ON = 0x200000, META_SCROLL_LOCK_ON = 0x400000,
        META_SHIFT_MASK = 0xc1, META_ALT_MASK = 0x32, META_CTRL_MASK = 0x7000, META_META_MASK = 0x70000;
    public static final int FLAG_WOKE_HERE = 1, FLAG_SOFT_KEYBOARD = 2, FLAG_KEEP_TOUCH_MODE = 4, FLAG_FROM_SYSTEM = 8, FLAG_EDITOR_ACTION = 16, FLAG_CANCELED = 32,
        FLAG_VIRTUAL_HARD_KEY = 64, FLAG_LONG_PRESS = 128, FLAG_CANCELED_LONG_PRESS = 256, FLAG_TRACKING = 512, FLAG_FALLBACK = 1024;
    private static final int MODIFIERS = META_SHIFT_MASK | META_ALT_MASK | META_CTRL_MASK | META_META_MASK | META_SYM_ON | META_FUNCTION_ON;

    private final int action, code, meta, repeat, deviceId, scanCode, source;
    /** As AOSP names it: KeyEvent.DispatcherState, copied from AOSP, sets tracking flags. */
    int mFlags;
    private final long downTime;
    private final String characters;

    public KeyEvent(int a, int c) { this(a, c, 0); }
    public KeyEvent(int a, int c, int m) { this(0, android.os.SystemClock.uptimeMillis(), a, c, 0, m, -1, 0, 0, 0x101, null); }
    public KeyEvent(long down, long t, int a, int c, int repeat) { this(down, t, a, c, repeat, 0, -1, 0, 0, 0x101, null); }
    public KeyEvent(long down, long t, int a, int c, int repeat, int m) { this(down, t, a, c, repeat, m, -1, 0, 0, 0x101, null); }
    public KeyEvent(long down, long t, int a, int c, int repeat, int m, int dev, int scan) { this(down, t, a, c, repeat, m, dev, scan, 0, 0x101, null); }
    public KeyEvent(long down, long t, int a, int c, int repeat, int m, int dev, int scan, int f) { this(down, t, a, c, repeat, m, dev, scan, f, 0x101, null); }
    public KeyEvent(long down, long t, int a, int c, int repeat, int m, int dev, int scan, int f, int src) { this(down, t, a, c, repeat, m, dev, scan, f, src, null); }
    public KeyEvent(long t, String chars, int dev, int f) { this(t, t, ACTION_MULTIPLE, KEYCODE_UNKNOWN, 0, 0, dev, 0, f, 0x101, chars); }
    public KeyEvent(KeyEvent o) { this(o.downTime, o.time, o.action, o.code, o.repeat, o.meta, o.deviceId, o.scanCode, o.mFlags, o.source, o.characters); }
    private KeyEvent(long down, long t, int a, int c, int repeat, int m, int dev, int scan, int f, int src, String chars) {
        downTime = down; time = t; action = a; code = c; this.repeat = repeat; meta = m; deviceId = dev; scanCode = scan; mFlags = f; source = src; characters = chars;
    }

    public final int getAction() { return action; }
    public final int getKeyCode() { return code; }
    public final int getMetaState() { return meta; }
    public final int getModifiers() { return normalizeMetaState(meta) & MODIFIERS; }
    public final int getRepeatCount() { return repeat; }
    public final long getDownTime() { return downTime; }
    public final int getScanCode() { return scanCode; }
    public final int getFlags() { return mFlags; }
    public final String getCharacters() { return characters; }
    @Override public int getDeviceId() { return deviceId; }
    @Override public int getSource() { return source; }
    public final KeyCharacterMap getKeyCharacterMap() { return KeyCharacterMap.load(deviceId); }
    public final boolean isCanceled() { return (mFlags & FLAG_CANCELED) != 0; }
    public final boolean isLongPress() { return (mFlags & FLAG_LONG_PRESS) != 0; }
    public final boolean isTracking() { return (mFlags & FLAG_TRACKING) != 0; }
    public final void startTracking() {}
    public final boolean isSystem() { return isSystemKey(code); }
    public final boolean isCtrlPressed() { return (meta & META_CTRL_ON) != 0; }
    public final boolean isShiftPressed() { return (meta & META_SHIFT_ON) != 0; }
    public final boolean isAltPressed() { return (meta & META_ALT_ON) != 0; }
    public final boolean isMetaPressed() { return (meta & META_META_ON) != 0; }
    public final boolean isSymPressed() { return (meta & META_SYM_ON) != 0; }
    public final boolean isFunctionPressed() { return (meta & META_FUNCTION_ON) != 0; }
    public final boolean isCapsLockOn() { return (meta & META_CAPS_LOCK_ON) != 0; }
    public final boolean isNumLockOn() { return (meta & META_NUM_LOCK_ON) != 0; }
    public final boolean isScrollLockOn() { return (meta & META_SCROLL_LOCK_ON) != 0; }
    public final boolean isPrintingKey() { return getUnicodeChar(0) != 0; }
    public final boolean hasNoModifiers() { return getModifiers() == 0; }
    public final boolean hasModifiers(int m) { return getModifiers() == (normalizeMetaState(m) & MODIFIERS); }
    public int getUnicodeChar() { return getUnicodeChar(meta); }
    public int getUnicodeChar(int m) { return KeyCharacterMap.load(deviceId).get(code, m); }
    public char getDisplayLabel() { return KeyCharacterMap.load(deviceId).getDisplayLabel(code); }
    public char getNumber() { return KeyCharacterMap.load(deviceId).getNumber(code); }
    public char getMatch(char[] chars) { return getMatch(chars, 0); }
    public char getMatch(char[] chars, int m) { return KeyCharacterMap.load(deviceId).getMatch(code, chars, m); }
    public boolean getKeyData(KeyCharacterMap.KeyData d) { return KeyCharacterMap.load(deviceId).getKeyData(code, d); }
    public final boolean dispatch(Callback r) {
        return switch (action) {
            case ACTION_DOWN -> r.onKeyDown(code, this);
            case ACTION_UP -> r.onKeyUp(code, this);
            default -> r.onKeyMultiple(code, repeat, this);
        };
    }

    public static KeyEvent changeAction(KeyEvent e, int a) { return new KeyEvent(e.downTime, e.time, a, e.code, e.repeat, e.meta, e.deviceId, e.scanCode, e.mFlags, e.source, e.characters); }
    public static KeyEvent changeFlags(KeyEvent e, int f) { return new KeyEvent(e.downTime, e.time, e.action, e.code, e.repeat, e.meta, e.deviceId, e.scanCode, f, e.source, e.characters); }
    public static KeyEvent changeTimeRepeat(KeyEvent e, long t, int r) { return new KeyEvent(e.downTime, t, e.action, e.code, r, e.meta, e.deviceId, e.scanCode, e.mFlags, e.source, e.characters); }
    public static KeyEvent changeTimeRepeat(KeyEvent e, long t, int r, int f) { return new KeyEvent(e.downTime, t, e.action, e.code, r, e.meta, e.deviceId, e.scanCode, f, e.source, e.characters); }
    public static int getMaxKeyCode() { return 316; }
    public static int getDeadChar(int accent, int c) { return 0; }
    public static boolean isModifierKey(int c) { return c >= 57 && c <= 60 || c >= 113 && c <= 120 || c == 63 || c == 78; }
    public static boolean isGamepadButton(int c) { return c >= 96 && c <= 110 || c >= 188 && c <= 203; }
    public static boolean isMediaSessionKey(int c) { return c == 79 || c >= 85 && c <= 91 || c == 126 || c == 127 || c == 130; }
    static boolean isSystemKey(int c) { return c == KEYCODE_MENU || c == KEYCODE_HOME || c == KEYCODE_BACK || c == KEYCODE_VOLUME_UP || c == KEYCODE_VOLUME_DOWN || c == 164 || isMediaSessionKey(c); }
    public static int normalizeMetaState(int m) {
        if ((m & (META_SHIFT_LEFT_ON | META_SHIFT_RIGHT_ON)) != 0) m |= META_SHIFT_ON;
        if ((m & (META_ALT_LEFT_ON | META_ALT_RIGHT_ON)) != 0) m |= META_ALT_ON;
        if ((m & (META_CTRL_LEFT_ON | META_CTRL_RIGHT_ON)) != 0) m |= META_CTRL_ON;
        if ((m & (META_META_LEFT_ON | META_META_RIGHT_ON)) != 0) m |= META_META_ON;
        return m;
    }
    public static boolean metaStateHasNoModifiers(int m) { return (normalizeMetaState(m) & MODIFIERS) == 0; }
    public static boolean metaStateHasModifiers(int m, int mods) { return (normalizeMetaState(m) & MODIFIERS) == (normalizeMetaState(mods) & MODIFIERS); }
    public static String keyCodeToString(int c) { return KeyCodes.name(c); }
    public static int keyCodeFromString(String s) { return KeyCodes.code(s); }

    @Override public String toString() { return "KeyEvent { action=" + (action == ACTION_DOWN ? "ACTION_DOWN" : action == ACTION_UP ? "ACTION_UP" : "ACTION_MULTIPLE") + ", keyCode=" + keyCodeToString(code) + ", metaState=" + meta + ", repeatCount=" + repeat + " }"; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {
        p.writeInt(2); p.writeInt(deviceId); p.writeInt(source); p.writeInt(action); p.writeInt(code); p.writeInt(repeat); p.writeInt(meta); p.writeInt(scanCode); p.writeInt(mFlags);
        p.writeLong(downTime); p.writeLong(time); p.writeString(characters);
    }
    public static final Parcelable.Creator<KeyEvent> CREATOR = new Parcelable.Creator<>() {
        public KeyEvent createFromParcel(Parcel in) {
            in.readInt();
            int dev = in.readInt(), src = in.readInt(), a = in.readInt(), c = in.readInt(), r = in.readInt(), m = in.readInt(), scan = in.readInt(), f = in.readInt();
            long down = in.readLong(), t = in.readLong();
            return new KeyEvent(down, t, a, c, r, m, dev, scan, f, src, in.readString());
        }
        public KeyEvent[] newArray(int n) { return new KeyEvent[n]; }
    };

    /** Key code names, from the constants AOSP declares. */
    private static final class KeyCodes {
        private static final java.util.Map<Integer, String> NAMES = new java.util.HashMap<>();
        private static final java.util.Map<String, Integer> CODES = new java.util.HashMap<>();
        static {
            for (java.lang.reflect.Field f : KeyEvent.class.getFields()) {
                if (f.getName().startsWith("KEYCODE_") && f.getType() == int.class && java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    try { int v = f.getInt(null); NAMES.putIfAbsent(v, f.getName()); CODES.put(f.getName(), v); } catch (IllegalAccessException e) { /* public */ }
                }
            }
        }
        static String name(int c) { String n = NAMES.get(c); return n != null ? n : Integer.toString(c); }
        static int code(String s) {
            if (s == null) return KEYCODE_UNKNOWN;
            Integer v = CODES.get(s.startsWith("KEYCODE_") ? s : "KEYCODE_" + s);
            if (v != null) return v;
            try { return Integer.parseInt(s); } catch (NumberFormatException e) { return KEYCODE_UNKNOWN; }
        }
    }
}

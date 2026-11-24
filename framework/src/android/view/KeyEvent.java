package android.view;

public class KeyEvent extends InputEvent {
    public interface Callback {
        boolean onKeyDown(int c, KeyEvent e);
        boolean onKeyUp(int c, KeyEvent e);
        boolean onKeyLongPress(int c, KeyEvent e);
        boolean onKeyMultiple(int c, int n, KeyEvent e);
    }
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, KEYCODE_BACK = 4, KEYCODE_HOME = 3, KEYCODE_DPAD_UP = 19, KEYCODE_DPAD_DOWN = 20, KEYCODE_DPAD_LEFT = 21, KEYCODE_DPAD_RIGHT = 22, KEYCODE_DPAD_CENTER = 23,
        KEYCODE_VOLUME_UP = 24, KEYCODE_VOLUME_DOWN = 25, KEYCODE_A = 29, KEYCODE_C = 31, KEYCODE_V = 50, KEYCODE_X = 52, KEYCODE_TAB = 61, KEYCODE_SPACE = 62, KEYCODE_ENTER = 66, KEYCODE_DEL = 67, KEYCODE_MENU = 82,
        KEYCODE_ESCAPE = 111, KEYCODE_FORWARD_DEL = 112, KEYCODE_MOVE_HOME = 122, KEYCODE_MOVE_END = 123, META_SHIFT_ON = 1, META_ALT_ON = 2, META_CTRL_ON = 0x1000;
    private final int action, code, meta;
    public KeyEvent(int a, int c) { this(a, c, 0); }
    public KeyEvent(int a, int c, int m) { action = a; code = c; meta = m; }
    public final int getAction() { return action; }
    public final int getKeyCode() { return code; }
    public final int getMetaState() { return meta; }
    public final int getRepeatCount() { return 0; }
    public final boolean isCtrlPressed() { return (meta & META_CTRL_ON) != 0; }
    public final boolean isShiftPressed() { return (meta & META_SHIFT_ON) != 0; }
    public final boolean isAltPressed() { return (meta & META_ALT_ON) != 0; }
    public int getUnicodeChar() { return code >= 29 && code <= 54 ? (isShiftPressed() ? 'A' : 'a') + code - 29 : code >= 7 && code <= 16 ? '0' + code - 7 : code == 62 ? ' ' : 0; }
}

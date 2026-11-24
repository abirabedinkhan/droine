package android.view;

import android.graphics.Rect;

public class Gravity {
    public static final int NO_GRAVITY = 0, LEFT = 3, RIGHT = 5, TOP = 0x30, BOTTOM = 0x50, CENTER_HORIZONTAL = 1, CENTER_VERTICAL = 0x10, CENTER = 0x11, FILL = 0x77, FILL_HORIZONTAL = 7, FILL_VERTICAL = 0x70,
        START = 0x800003, END = 0x800005, HORIZONTAL_GRAVITY_MASK = 7, VERTICAL_GRAVITY_MASK = 0x70, RELATIVE_HORIZONTAL_GRAVITY_MASK = 0x800007;
    /** Offset of something {@code size} long in {@code room} on one axis (bits as for horizontal). */
    static int offset(int g, int room, int size) { return switch (g & 7) { case 1 -> (room - size) / 2; case 5 -> room - size; default -> 0; }; }
    public static int h(int g, int room, int size) { return offset(g, room, size); }
    public static int v(int g, int room, int size) { return offset(g >> 4, room, size); }
    public static void apply(int g, int w, int h, Rect box, Rect out) { int x = box.left + h(g, box.width(), w), y = box.top + v(g, box.height(), h); out.set(x, y, x + w, y + h); }
}

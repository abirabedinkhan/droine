package dev.droine.host;

import static android.view.Gravity.*;

/** Offsets given by a gravity. */
public final class Place {
    private Place() {}
    public static int h(int g, int room, int size) { return offset(g, room, size); }
    public static int v(int g, int room, int size) { return offset(g >> 4, room, size); }
    static int offset(int g, int room, int size) { return switch (g & 7) { case 1 -> (room - size) / 2; case 5 -> room - size; default -> 0; }; }
}

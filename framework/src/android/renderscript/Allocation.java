package android.renderscript;

import android.graphics.Bitmap;

public class Allocation extends BaseObj {
    public static final int USAGE_SCRIPT = 1, USAGE_GRAPHICS_TEXTURE = 2, USAGE_SHARED = 128;
    public enum MipmapControl { MIPMAP_NONE, MIPMAP_FULL, MIPMAP_ON_SYNC_TO_TEXTURE }
    final Type type;
    /** ARGB. */
    int[] px;
    Allocation(Type t, int[] p) { type = t; px = p; }
    public static Allocation createFromBitmap(RenderScript r, Bitmap b) {
        int[] p = new int[b.getWidth() * b.getHeight()];
        b.getPixels(p, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        return new Allocation(new Type(b.getWidth(), b.getHeight(), new Element(4)), p);
    }
    public static Allocation createFromBitmap(RenderScript r, Bitmap b, MipmapControl m, int usage) { return createFromBitmap(r, b); }
    public static Allocation createTyped(RenderScript r, Type t) { return new Allocation(t, new int[t.getCount()]); }
    public static Allocation createTyped(RenderScript r, Type t, int usage) { return createTyped(r, t); }
    public static Allocation createTyped(RenderScript r, Type t, MipmapControl m, int usage) { return createTyped(r, t); }
    public Type getType() { return type; }
    public Element getElement() { return type.e; }
    public int getBytesSize() { return px.length * 4; }
    public void copyFrom(Bitmap b) { b.getPixels(px, 0, type.w, 0, 0, type.w, type.h); }
    public void copyTo(Bitmap b) { b.setPixels(px, 0, type.w, 0, 0, type.w, type.h); }
    public void copyFrom(Allocation a) { System.arraycopy(a.px, 0, px, 0, Math.min(px.length, a.px.length)); }
    public void syncAll(int usage) {}
}

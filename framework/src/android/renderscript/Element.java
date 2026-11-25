package android.renderscript;

public class Element extends BaseObj {
    final int channels;
    Element(int n) { channels = n; }
    public static Element U8_4(RenderScript r) { return new Element(4); }
    public static Element RGBA_8888(RenderScript r) { return new Element(4); }
    public static Element A_8(RenderScript r) { return new Element(1); }
    public static Element U8(RenderScript r) { return new Element(1); }
    public static Element createFromBitmap(RenderScript r, android.graphics.Bitmap b) { return new Element(4); }
    public boolean isCompatible(Element e) { return e.channels == channels; }
    public int getBytesSize() { return channels; }
}

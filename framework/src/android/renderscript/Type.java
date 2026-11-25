package android.renderscript;

public class Type extends BaseObj {
    final int w, h;
    final Element e;
    Type(int w, int h, Element e) { this.w = w; this.h = h; this.e = e; }
    public int getX() { return w; }
    public int getY() { return h; }
    public int getCount() { return w * Math.max(1, h); }
    public Element getElement() { return e; }
    public static class Builder {
        private final Element e;
        private int x = 1, y;
        public Builder(RenderScript r, Element e) { this.e = e; }
        public Builder setX(int v) { x = v; return this; }
        public Builder setY(int v) { y = v; return this; }
        public Type create() { return new Type(x, y, e); }
    }
}

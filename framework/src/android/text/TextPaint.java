package android.text;

public class TextPaint extends android.graphics.Paint {
    public float density = 1;
    public int linkColor;
    public TextPaint() {}
    public TextPaint(int f) { super(f); }
    public TextPaint(android.graphics.Paint p) { super(p); }
    public int bgColor, baselineShift;
    public int[] drawableState;
    public void set(TextPaint p) { super.set(p); density = p.density; linkColor = p.linkColor; bgColor = p.bgColor; baselineShift = p.baselineShift; drawableState = p.drawableState; }
}

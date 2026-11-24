package android.text;

public class TextPaint extends android.graphics.Paint {
    public float density = 1;
    public int linkColor;
    public TextPaint() {}
    public TextPaint(int f) { super(f); }
    public TextPaint(android.graphics.Paint p) { super(p); }
}

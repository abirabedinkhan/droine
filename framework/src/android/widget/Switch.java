package android.widget;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;

public class Switch extends CompoundButton {
    public Switch(Context c) { super(c); }
    public Switch(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public Switch(Context c, AttributeSet a) { super(c, a); }
    public Switch(Context c, AttributeSet a, int d) { super(c, a, d); }
    @Override float boxWidth() { return 38; }
    @Override void drawBox(Canvas c, Paint p, float x, float cy) {
        int k = p.getColor();
        p.setColor(k & 0xffffff | 0x66000000);
        c.drawRoundRect(x, cy - dp(7), x + dp(36), cy + dp(7), dp(7), dp(7), p);
        p.setColor(isChecked() ? k : 0xfff2f4f5);
        c.drawCircle(isChecked() ? x + dp(27) : x + dp(9), cy, dp(9), p);
        if (!isChecked()) { p.setColor(0xffa7b0b4); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1)); c.drawCircle(x + dp(9), cy, dp(9), p); }
    }
}

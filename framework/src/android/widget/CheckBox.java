package android.widget;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;

public class CheckBox extends CompoundButton {
    public CheckBox(Context c) { super(c); }
    public CheckBox(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public CheckBox(Context c, AttributeSet a) { super(c, a); }
    public CheckBox(Context c, AttributeSet a, int d) { super(c, a, d); }
    @Override void drawBox(Canvas c, Paint p, float x, float cy) {
        float s = dp(18);
        RectF r = new RectF(x, cy - s / 2, x + s, cy + s / 2);
        if (isChecked()) {
            c.drawRoundRect(r, dp(2), dp(2), p);
            Path k = new Path();
            k.moveTo(x + s * .2f, cy);
            k.lineTo(x + s * .42f, cy + s * .22f);
            k.lineTo(x + s * .8f, cy - s * .22f);
            p.setColor(-1);
        p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            c.drawPath(k, p);
        } else {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            r.inset(dp(1), dp(1));
            c.drawRoundRect(r, dp(2), dp(2), p);
        }
    }
}

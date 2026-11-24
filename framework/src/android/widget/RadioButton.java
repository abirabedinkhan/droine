package android.widget;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;

public class RadioButton extends CompoundButton {
    public RadioButton(Context c) { super(c); }
    public RadioButton(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public RadioButton(Context c, AttributeSet a) { super(c, a); }
    public RadioButton(Context c, AttributeSet a, int d) { super(c, a, d); }
    @Override public void toggle() { if (!isChecked()) setChecked(true); }
    @Override void drawBox(Canvas c, Paint p, float x, float cy) {
        float r = dp(9);
        if (isChecked()) c.drawCircle(x + r, cy, dp(5), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2));
        c.drawCircle(x + r, cy, r, p);
    }
}

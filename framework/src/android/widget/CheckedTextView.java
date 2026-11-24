package android.widget;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;

public class CheckedTextView extends TextView implements Checkable {
    private boolean checked;
    public CheckedTextView(Context c) { super(c); }
    public CheckedTextView(Context c, AttributeSet a, int d) { this(c, a); }
    public CheckedTextView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public CheckedTextView(Context c, AttributeSet a) { super(c, a); }
    public boolean isChecked() { return checked; }
    public void setChecked(boolean b) { checked = b; invalidate(); }
    public void toggle() { setChecked(!checked); }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (!checked) return;
        Paint p = new Paint();
        p.setColor(0xff1f7a8c);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2));
        Path k = new Path();
        float x = getWidth() - dp(36), y = getHeight() / 2f;
        k.moveTo(x, y);
        k.lineTo(x + dp(5), y + dp(5));
        k.lineTo(x + dp(15), y - dp(6));
        c.drawPath(k, p);
    }
}

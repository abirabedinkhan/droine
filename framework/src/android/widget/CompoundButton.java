package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;

public abstract class CompoundButton extends TextView implements Checkable {
    public interface OnCheckedChangeListener { void onCheckedChanged(CompoundButton b, boolean c); }
    private boolean checked;
    private OnCheckedChangeListener listener;
    OnCheckedChangeListener group;
    final int accent;
    public CompoundButton(Context c) { this(c, null); }
    public CompoundButton(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public CompoundButton(Context c, AttributeSet a) { this(c, a, 0); }
    public CompoundButton(Context c, AttributeSet a, int d) {
        super(c, a, d);
        setClickable(true);
        setMinimumHeight((int) Math.max(getMinimumHeight(), dp(32)));
        if (getGravity() == (android.view.Gravity.TOP | android.view.Gravity.LEFT)) setGravity(android.view.Gravity.CENTER_VERTICAL);
        TypedArray t = c.obtainStyledAttributes(a, new int[] {android.R.attr.checked});
        checked = t.getBoolean(0, false);
        accent = c.obtainStyledAttributes(new int[] {android.R.attr.colorAccent}).getColor(0, 0xff1f7a8c);
    }
    @Override protected int[] extraState() { return checked ? new int[] {android.R.attr.state_checked} : new int[0]; }
    public boolean isChecked() { return checked; }
    public void setChecked(boolean c) {
        if (c == checked) return;
        checked = c;
        refreshDrawableState();
        if (listener != null) listener.onCheckedChanged(this, c);
        if (group != null) group.onCheckedChanged(this, c);
    }
    public void toggle() { setChecked(!checked); }
    @Override public boolean performClick() { toggle(); super.performClick(); return true; }
    public void setOnCheckedChangeListener(OnCheckedChangeListener l) { listener = l; }
    @Override int extraLeft() { return (int) dp(boxWidth() + 8); }
    float boxWidth() { return 20; }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        Paint p = new Paint();
        p.setColor(!isEnabled() ? 0xffa7b0b4 : isChecked() ? accent : 0xff5b656a);
        drawBox(c, p, getPaddingLeft() + dp(1), getHeight() / 2f);
    }
    abstract void drawBox(Canvas c, Paint p, float x, float cy);
}

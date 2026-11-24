package android.widget;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.MotionEvent;

public class SeekBar extends ProgressBar {
    public interface OnSeekBarChangeListener {
        void onProgressChanged(SeekBar s, int p, boolean user);
        void onStartTrackingTouch(SeekBar s);
        void onStopTrackingTouch(SeekBar s);
    }
    private OnSeekBarChangeListener l;
    private boolean user;
    public SeekBar(Context c) { super(c); init(); }
    public SeekBar(Context c, AttributeSet a, int d) { this(c, a); }
    public SeekBar(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public SeekBar(Context c, AttributeSet a) { super(c, a); init(); }
    private void init() { int p = (int) dp(16); if (getPaddingLeft() == 0) setPadding(p, getPaddingTop(), p, getPaddingBottom()); setMinimumHeight((int) dp(32)); }
    public void setOnSeekBarChangeListener(OnSeekBarChangeListener x) { l = x; }
    @Override public void setProgress(int p) { int o = getProgress(); super.setProgress(p); if (l != null && o != getProgress()) l.onProgressChanged(this, getProgress(), user); }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); if (l != null) l.onStartTrackingTouch(this); }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            float w = getWidth() - getPaddingLeft() - getPaddingRight();
            user = true;
            setProgress(Math.round(Math.max(0, Math.min(1, (e.getX() - getPaddingLeft()) / Math.max(1, w))) * getMax()));
            user = false;
        } else if (l != null) l.onStopTrackingTouch(this);
        return true;
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        Paint p = new Paint();
        p.setColor(accent);
        c.drawCircle(getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight()) * fraction(), getHeight() / 2f, dp(8), p);
    }
}

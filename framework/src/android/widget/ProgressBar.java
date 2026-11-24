package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.*;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

public class ProgressBar extends View {
    private static final int[] A = {android.R.attr.max, android.R.attr.progress, android.R.attr.indeterminate, android.R.attr.indeterminateOnly};
    private int max = 100, progress;
    private boolean spin;
    final boolean bar;
    final int accent;
    public ProgressBar(Context c) { this(c, null); }
    public ProgressBar(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public ProgressBar(Context c, AttributeSet a) { this(c, a, 0); }
    public ProgressBar(Context c, AttributeSet set, int d) {
        super(c, set, d);
        TypedArray a = c.obtainStyledAttributes(set, A, d, 0);
        max = a.getInt(0, 100);
        progress = a.getInt(1, 0);
        int style = set == null ? 0 : set.getStyleAttribute();
        bar = this instanceof SeekBar || d == android.R.attr.progressBarStyleHorizontal || style == android.R.style.Widget_ProgressBar_Horizontal || style == android.R.style.Widget_Material_ProgressBar_Horizontal || style == android.R.style.Widget_Material_Light_ProgressBar_Horizontal
            || style == android.R.attr.progressBarStyleHorizontal || style == android.R.style.Widget_DeviceDefault_ProgressBar_Horizontal || a.hasValue(0) || a.hasValue(1);
        spin = a.getBoolean(2, !bar);
        accent = c.obtainStyledAttributes(new int[] {android.R.attr.colorAccent}).getColor(0, 0xff1f7a8c);
    }
    public int getMax() { return max; }
    public void setMax(int m) { max = m; invalidate(); }
    public int getProgress() { return progress; }
    public void setProgress(int p) { progress = Math.max(0, Math.min(max, p)); invalidate(); }
    public void setProgress(int p, boolean anim) { setProgress(p); }
    public final void incrementProgressBy(int d) { setProgress(progress + d); }
    public void setIndeterminate(boolean b) { spin = b; invalidate(); }
    public boolean isIndeterminate() { return spin; }
    float fraction() { return max <= 0 ? 0 : progress / (float) max; }
    @Override protected void onMeasure(int w, int h) {
        int s = (int) dp(bar ? 24 : 48);
        setMeasuredDimension(resolveSize(Math.max(getSuggestedMinimumWidth(), (bar ? 4 * s : s) + getPaddingLeft() + getPaddingRight()), w), resolveSize(Math.max(getSuggestedMinimumHeight(), s + getPaddingTop() + getPaddingBottom()), h));
    }
    @Override protected void onDraw(Canvas c) {
        android.graphics.drawable.Drawable own = spin ? spinner : progressDrawable;
        if (own != null) {
            own.setLevel(spin ? (int) (SystemClock.uptimeMillis() % 1400 * 10000 / 1400) : (int) (fraction() * 10000));
            own.setBounds(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(), getHeight() - getPaddingBottom());
            own.draw(c);
            if (spin && isShown()) postInvalidateDelayed(33);
            return;
        }
        Paint p = new Paint();
        float l = getPaddingLeft(), r = getWidth() - getPaddingRight(), cy = getHeight() / 2f, t = dp(2);
        float phase = SystemClock.uptimeMillis() % 1400 / 1400f;
        if (bar) {
            p.setColor(accent & 0xffffff | 0x40000000);
            c.drawRoundRect(l, cy - t, r, cy + t, t, t, p);
            p.setColor(accent);
            float a = spin ? l + (r - l) * Math.max(0, phase * 1.4f - .4f) : l, b = l + (r - l) * (spin ? Math.min(1, phase * 1.4f) : fraction());
            if (b > a) c.drawRoundRect(a, cy - t, b, cy + t, t, t, p);
        } else {
            p.setColor(accent);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(4));
            float s = Math.min(r - l, getHeight()) / 2f - dp(6), cx = (l + r) / 2;
            c.drawArc(new RectF(cx - s, cy - s, cx + s, cy + s), phase * 360, 60 + 200 * (float) Math.abs(Math.sin(phase * Math.PI)), false, p);
        }
        if (spin && isShown()) postInvalidateDelayed(33);
    }
    private android.graphics.drawable.Drawable progressDrawable, spinner;
    private int secondary, min;
    public android.graphics.drawable.Drawable getProgressDrawable() { return progressDrawable; }
    public void setProgressDrawable(android.graphics.drawable.Drawable d) { progressDrawable = d; if (d != null) d.setCallback(this); invalidate(); }
    public android.graphics.drawable.Drawable getIndeterminateDrawable() { return spinner; }
    public void setIndeterminateDrawable(android.graphics.drawable.Drawable d) { spinner = d; if (d != null) d.setCallback(this); invalidate(); }
    public int getSecondaryProgress() { return secondary; }
    public void setSecondaryProgress(int p) { secondary = p; invalidate(); }
    public int getMin() { return min; }
    public void setMin(int m) { min = m; }
    public final void incrementSecondaryProgressBy(int d) { setSecondaryProgress(secondary + d); }
    public void setProgressTintList(android.content.res.ColorStateList c) {}
    public void setIndeterminateTintList(android.content.res.ColorStateList c) {}
}

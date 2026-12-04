package android.widget;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

public abstract class AbsSeekBar extends ProgressBar {
    private Drawable thumb, tick;
    private int offset, step = 1;
    private boolean split;
    /** As AOSP names them: RatingBar, copied from AOSP, uses them directly. */
    boolean mIsUserSeekable = true;
    float mTouchProgressOffset;
    int mSampleWidth;
    public AbsSeekBar(Context c) { super(c); }
    public AbsSeekBar(Context c, AttributeSet a) { super(c, a); }
    public AbsSeekBar(Context c, AttributeSet a, int d) { super(c, a); }
    public AbsSeekBar(Context c, AttributeSet a, int d, int r) { super(c, a); }
    public void setThumb(Drawable d) { thumb = d; invalidate(); }
    public Drawable getThumb() { return thumb; }
    public void setThumbOffset(int o) { offset = o; invalidate(); }
    public int getThumbOffset() { return offset; }
    public void setTickMark(Drawable d) { tick = d; invalidate(); }
    public Drawable getTickMark() { return tick; }
    public void setSplitTrack(boolean b) { split = b; }
    public boolean getSplitTrack() { return split; }
    public void setKeyProgressIncrement(int n) { step = Math.abs(n); }
    public int getKeyProgressIncrement() { return step; }
}

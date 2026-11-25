package android.app;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.Drawable;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

/** A message with a progress bar. */
public class ProgressDialog extends AlertDialog {
    public static final int STYLE_SPINNER = 0, STYLE_HORIZONTAL = 1;
    private final ProgressBar bar;
    public ProgressDialog(Context c) { this(c, 0); }
    public ProgressDialog(Context c, int theme) {
        super(c, theme);
        bar = new ProgressBar(getContext());
        LinearLayout l = new LinearLayout(getContext());
        l.addView(bar);
        setView(l);
    }
    public static ProgressDialog show(Context c, CharSequence t, CharSequence m) { return show(c, t, m, false); }
    public static ProgressDialog show(Context c, CharSequence t, CharSequence m, boolean ind) { return show(c, t, m, ind, false, null); }
    public static ProgressDialog show(Context c, CharSequence t, CharSequence m, boolean ind, boolean cancel) { return show(c, t, m, ind, cancel, null); }
    public static ProgressDialog show(Context c, CharSequence t, CharSequence m, boolean ind, boolean cancel, DialogInterface.OnCancelListener l) {
        ProgressDialog d = new ProgressDialog(c);
        d.setTitle(t);
        d.setMessage(m);
        d.setIndeterminate(ind);
        d.setCancelable(cancel);
        d.setOnCancelListener(l);
        d.show();
        return d;
    }
    public void setProgressStyle(int s) {}
    public void setProgress(int v) { bar.setProgress(v); }
    public void setSecondaryProgress(int v) {}
    public int getProgress() { return bar.getProgress(); }
    public void setMax(int v) { bar.setMax(v); }
    public int getMax() { return bar.getMax(); }
    public void incrementProgressBy(int v) { bar.setProgress(bar.getProgress() + v); }
    public void setIndeterminate(boolean b) { bar.setIndeterminate(b); }
    public boolean isIndeterminate() { return bar.isIndeterminate(); }
    public void setProgressDrawable(Drawable d) {}
    public void setIndeterminateDrawable(Drawable d) {}
    public void setProgressNumberFormat(String f) {}
    public void setProgressPercentFormat(java.text.NumberFormat f) {}
}

package android.widget;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import dev.droine.host.Screen;

public class Toast {
    public static final int LENGTH_SHORT = 0, LENGTH_LONG = 1;
    private final Context ctx;
    private CharSequence text;
    private int length;
    private View view;
    public Toast(Context c) { ctx = c; }
    public static Toast makeText(Context c, CharSequence t, int n) { Toast x = new Toast(c); x.text = t; x.length = n; return x; }
    public static Toast makeText(Context c, int id, int n) { return makeText(c, c.getText(id), n); }
    public void setText(CharSequence t) { text = t; }
    public void setDuration(int d) { length = d; }
    public void setGravity(int g, int x, int y) {}
    public void setView(View v) { view = v; }
    public void show() {
        if (view == null) {
            TextView t = new TextView(ctx);
            t.setText(text);
            t.setTextColor(0xffffffff);
            float d = ctx.getResources().getDisplayMetrics().density;
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xe6323a3e);
            g.setCornerRadius(20 * d);
            t.setBackground(g);
            t.setPadding((int) (18 * d), (int) (10 * d), (int) (18 * d), (int) (10 * d));
            view = t;
        }
        android.util.Log.i("droine", "toast: " + String.valueOf(text).replaceAll("[0-9]{2,}", "#"));
        if (!Screen.get().has(view)) Screen.get().addToast(view, length == LENGTH_LONG ? 3500 : 2000);
    }
    public void cancel() { if (view != null) Screen.get().remove(view); }
}

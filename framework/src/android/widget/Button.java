package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.AttributeSet;
import android.view.Gravity;

public class Button extends TextView {
    private static final int[] A = {android.R.attr.background, android.R.attr.textColor, android.R.attr.gravity, android.R.attr.textSize, android.R.attr.textStyle, android.R.attr.backgroundTint, android.R.attr.minHeight, android.R.attr.padding};
    public Button(Context c) { this(c, null); }
    public Button(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public Button(Context c, AttributeSet a) { this(c, a, android.R.attr.buttonStyle); }
    public Button(Context c, AttributeSet set, int d) {
        super(c, set, d);
        setClickable(true);
        TypedArray a = c.obtainStyledAttributes(set, A, d, 0);
        if (!a.hasValue(2)) setGravity(Gravity.CENTER);
        if (!a.hasValue(4)) setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        if (!a.hasValue(6)) { setMinimumHeight((int) dp(48)); setMinimumWidth((int) dp(88)); }
        if (!a.hasValue(0)) {
            int base = a.hasValue(5) ? a.getColor(5, 0) : 0xffd9e3e6;
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[] {-android.R.attr.state_enabled}, shape(0x33808a8e));
            s.addState(new int[] {android.R.attr.state_pressed}, shape(android.graphics.Color.rgb((base >> 16 & 255) * 85 / 100, (base >> 8 & 255) * 85 / 100, (base & 255) * 85 / 100)));
            s.addState(new int[0], shape(base));
            boolean pad = a.hasValue(7);
            int[] p = {getPaddingLeft(), getPaddingTop(), getPaddingRight(), getPaddingBottom()};
            setBackground(s);
            if (pad) setPadding(p[0], p[1], p[2], p[3]); else setPadding((int) dp(16), (int) dp(8), (int) dp(16), (int) dp(8));
            if (!a.hasValue(1) && !a.hasValue(5)) setTextColor(0xff1b2124);
        }
    }
    private GradientDrawable shape(int c) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(dp(4)); return g; }
}

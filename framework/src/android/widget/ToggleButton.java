package android.widget;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;

public class ToggleButton extends CheckBox {
    private CharSequence on = "ON", off = "OFF";
    public ToggleButton(Context c) { this(c, null); }
    public ToggleButton(Context c, AttributeSet a) {
        super(c, a);
        TypedArray t = c.obtainStyledAttributes(a, new int[] {android.R.attr.textOn, android.R.attr.textOff});
        if (t.hasValue(0)) on = t.getText(0);
        if (t.hasValue(1)) off = t.getText(1);
        setText(isChecked() ? on : off);
    }
    @Override public void setChecked(boolean c) { super.setChecked(c); setText(c ? on : off); }
}

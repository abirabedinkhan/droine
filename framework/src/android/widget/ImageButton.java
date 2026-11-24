package android.widget;

import android.content.Context;
import android.util.AttributeSet;

public class ImageButton extends ImageView {
    public ImageButton(Context c) { this(c, null); }
    public ImageButton(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public ImageButton(Context c, AttributeSet a) { this(c, a, 0); }
    public ImageButton(Context c, AttributeSet a, int d) { super(c, a, d); setClickable(true); if (getPaddingLeft() == 0) { int p = (int) dp(10); setPadding(p, p, p, p); } }
}

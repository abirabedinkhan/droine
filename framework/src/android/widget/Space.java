package android.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

public final class Space extends View {
    public Space(Context c) { super(c); }
    public Space(Context c, AttributeSet a, int d) { this(c, a); }
    public Space(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public Space(Context c, AttributeSet a) { super(c, a); }
    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(resolveSize(0, w), resolveSize(0, h)); }
}

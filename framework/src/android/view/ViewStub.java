package android.view;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.util.AttributeSet;

/** Invisible placeholder replaced by its layout when shown. */
public final class ViewStub extends View {
    public interface OnInflateListener { void onInflate(ViewStub s, View v); }
    private int layout, inflatedId;
    private OnInflateListener listener;
    private LayoutInflater inflater;
    private View inflated;
    public ViewStub(Context c) { this(c, null); }
    public ViewStub(Context c, int layout) { this(c, null); this.layout = layout; }
    public ViewStub(Context c, AttributeSet a) { this(c, a, 0); }
    public ViewStub(Context c, AttributeSet a, int d) { this(c, a, d, 0); }
    public ViewStub(Context c, AttributeSet a, int d, int r) {
        super(c, a, d, r);
        TypedArray t = c.obtainStyledAttributes(a, new int[] {android.R.attr.layout, android.R.attr.inflatedId}, d, r);
        layout = t.getResourceId(0, 0);
        inflatedId = t.getResourceId(1, NO_ID);
        super.setVisibility(GONE);
    }
    public int getInflatedId() { return inflatedId; }
    public void setInflatedId(int i) { inflatedId = i; }
    public int getLayoutResource() { return layout; }
    public void setLayoutResource(int l) { layout = l; }
    public void setLayoutInflater(LayoutInflater i) { inflater = i; }
    public LayoutInflater getLayoutInflater() { return inflater; }
    public void setOnInflateListener(OnInflateListener l) { listener = l; }
    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(0, 0); }
    @Override public void draw(Canvas c) {}
    @Override public void setVisibility(int v) {
        if (inflated != null) inflated.setVisibility(v);
        else { super.setVisibility(v); if (v == VISIBLE || v == INVISIBLE) inflate(); }
    }
    public View inflate() {
        if (!(getParent() instanceof ViewGroup p)) throw new IllegalStateException("ViewStub must have a non-null ViewGroup viewParent");
        if (layout == 0) throw new IllegalArgumentException("ViewStub must have a valid layoutResource");
        View v = (inflater != null ? inflater : LayoutInflater.from(getContext())).inflate(layout, p, false);
        if (inflatedId != NO_ID) v.setId(inflatedId);
        int i = p.indexOfChild(this);
        ViewGroup.LayoutParams lp = getLayoutParams();
        p.removeViewAt(i);
        if (lp != null) p.addView(v, i, lp); else p.addView(v, i);
        inflated = v;
        if (listener != null) listener.onInflate(this, v);
        return v;
    }
}

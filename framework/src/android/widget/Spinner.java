package android.widget;

import android.app.AlertDialog;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

/** Shows the selected row; choosing opens a list dialog. */
public class Spinner extends AdapterView<SpinnerAdapter> {
    private SpinnerAdapter adapter;
    private int sel = -1;
    public Spinner(Context c) { this(c, null); }
    public Spinner(Context c, AttributeSet a, int d) { this(c, a); }
    public Spinner(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public Spinner(Context c, AttributeSet a) {
        super(c, a, 0);
        setClickable(true);
        int id = c.obtainStyledAttributes(a, new int[] {android.R.attr.entries}).getResourceId(0, 0);
        if (id != 0) setAdapter(new ArrayAdapter<>(c, android.R.layout.simple_spinner_item, c.getResources().getTextArray(id)));
    }
    @Override public SpinnerAdapter getAdapter() { return adapter; }
    @Override public void setAdapter(SpinnerAdapter a) { adapter = a; sel = -1; if (a != null && a.getCount() > 0) setSelection(0); }
    @Override public void setSelection(int i) {
        if (i == sel) return;
        sel = i;
        removeAllViews();
        addView(adapter.getView(i, null, this), new LayoutParams(-1, -2));
        post(() -> { if (itemSelected != null && i == sel) itemSelected.onItemSelected(this, getChildAt(0), i, adapter.getItemId(i)); });
    }
    public int getSelectedItemPosition() { return sel; }
    public Object getSelectedItem() { return getItemAtPosition(sel); }
    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) { return true; }
    @Override public boolean performClick() {
        if (super.performClick() || adapter == null) return true;
        CharSequence[] t = new CharSequence[adapter.getCount()];
        for (int i = 0; i < t.length; i++) t[i] = String.valueOf(adapter.getItem(i));
        new AlertDialog.Builder(getContext()).setItems(t, (d, i) -> setSelection(i)).show();
        return true;
    }
    @Override protected void onMeasure(int w, int h) {
        measureChildren(w, h);
        View v = getChildAt(0);
        int cw = v == null ? (int) dp(80) : v.getMeasuredWidth(), ch = v == null ? (int) dp(48) : v.getMeasuredHeight();
        setMeasuredDimension(resolveSize(cw + getPaddingLeft() + getPaddingRight(), w), resolveSize(ch + getPaddingTop() + getPaddingBottom(), h));
    }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) { View v = getChildAt(0); if (v != null) v.layout(getPaddingLeft(), getPaddingTop(), getPaddingLeft() + v.getMeasuredWidth(), getPaddingTop() + v.getMeasuredHeight()); }
    @Override protected void dispatchDraw(android.graphics.Canvas c) {
        super.dispatchDraw(c);
        android.graphics.Path p = new android.graphics.Path();
        float x = getWidth() - dp(20), y = getHeight() / 2f;
        p.moveTo(x - dp(5), y - dp(2));
        p.lineTo(x + dp(5), y - dp(2));
        p.lineTo(x, y + dp(4));
        p.close();
        android.graphics.Paint q = new android.graphics.Paint();
        q.setColor(0xff5b656a);
        c.drawPath(p, q);
    }
}

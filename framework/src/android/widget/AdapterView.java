package android.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

public abstract class AdapterView<T extends Adapter> extends ViewGroup {
    public interface OnItemClickListener { void onItemClick(AdapterView<?> p, View v, int i, long id); }
    public interface OnItemLongClickListener { boolean onItemLongClick(AdapterView<?> p, View v, int i, long id); }
    public interface OnItemSelectedListener { void onItemSelected(AdapterView<?> p, View v, int i, long id); void onNothingSelected(AdapterView<?> p); }
    public static final int INVALID_POSITION = -1, ITEM_VIEW_TYPE_IGNORE = -1, ITEM_VIEW_TYPE_HEADER_OR_FOOTER = -2;
    public static final long INVALID_ROW_ID = Long.MIN_VALUE;
    private View empty;
    OnItemClickListener itemClick;
    OnItemLongClickListener itemLong;
    OnItemSelectedListener itemSelected;
    public AdapterView(Context c) { super(c); }
    public AdapterView(Context c, AttributeSet a) { super(c, a); }
    public AdapterView(Context c, AttributeSet a, int d) { super(c, a, d); }
    /** Android's lays nothing out itself; lists override it and may call it first. */
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {}
    public abstract T getAdapter();
    public abstract void setAdapter(T a);
    public abstract void setSelection(int i);
    public final void setOnItemClickListener(OnItemClickListener l) { itemClick = l; }
    public final OnItemClickListener getOnItemClickListener() { return itemClick; }
    public void setOnItemLongClickListener(OnItemLongClickListener l) { itemLong = l; }
    public void setOnItemSelectedListener(OnItemSelectedListener l) { itemSelected = l; }
    public final OnItemLongClickListener getOnItemLongClickListener() { return itemLong; }
    public final OnItemSelectedListener getOnItemSelectedListener() { return itemSelected; }
    public boolean performItemClick(View v, int i, long id) {
        if (itemClick == null) return false;
        itemClick.onItemClick(this, v, i, id);
        return true;
    }
    public long getItemIdAtPosition(int i) { return getAdapter() == null || i < 0 ? INVALID_ROW_ID : getAdapter().getItemId(i); }
    public int getFirstVisiblePosition() { return 0; }
    public int getLastVisiblePosition() { return getFirstVisiblePosition() + getChildCount() - 1; }
    public int getPositionForView(View v) {
        for (View x = v; x != null; x = x.getParent() instanceof View w ? w : null) if (x.getParent() == this) return getFirstVisiblePosition() + indexOfChild(x);
        return INVALID_POSITION;
    }
    void showEmpty() {
        if (empty == null) return;
        boolean e = getAdapter() == null || getAdapter().isEmpty();
        empty.setVisibility(e ? VISIBLE : GONE);
        setVisibility(e ? GONE : VISIBLE);
    }
    public void setEmptyView(View v) { empty = v; showEmpty(); }
    public View getEmptyView() { return empty; }
    public Object getItemAtPosition(int i) { return getAdapter() == null || i < 0 ? null : getAdapter().getItem(i); }
    public int getCount() { return getAdapter() == null ? 0 : getAdapter().getCount(); }
}

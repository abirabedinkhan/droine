package android.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

public abstract class AdapterView<T extends Adapter> extends ViewGroup {
    public interface OnItemClickListener { void onItemClick(AdapterView<?> p, View v, int i, long id); }
    public interface OnItemLongClickListener { boolean onItemLongClick(AdapterView<?> p, View v, int i, long id); }
    public interface OnItemSelectedListener { void onItemSelected(AdapterView<?> p, View v, int i, long id); void onNothingSelected(AdapterView<?> p); }
    public static final int INVALID_POSITION = -1;
    OnItemClickListener itemClick;
    OnItemLongClickListener itemLong;
    OnItemSelectedListener itemSelected;
    public AdapterView(Context c, AttributeSet a, int d) { super(c, a, d); }
    public abstract T getAdapter();
    public abstract void setAdapter(T a);
    public abstract void setSelection(int i);
    public final void setOnItemClickListener(OnItemClickListener l) { itemClick = l; }
    public final OnItemClickListener getOnItemClickListener() { return itemClick; }
    public void setOnItemLongClickListener(OnItemLongClickListener l) { itemLong = l; }
    public void setOnItemSelectedListener(OnItemSelectedListener l) { itemSelected = l; }
    public Object getItemAtPosition(int i) { return getAdapter() == null || i < 0 ? null : getAdapter().getItem(i); }
    public int getCount() { return getAdapter() == null ? 0 : getAdapter().getCount(); }
}

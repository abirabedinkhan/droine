package android.widget;

import android.database.DataSetObserver;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

public abstract class BaseAdapter implements ListAdapter, SpinnerAdapter {
    private final List<DataSetObserver> obs = new ArrayList<>();
    public void registerDataSetObserver(DataSetObserver o) { obs.add(o); }
    public void unregisterDataSetObserver(DataSetObserver o) { obs.remove(o); }
    public void notifyDataSetChanged() { new ArrayList<>(obs).forEach(DataSetObserver::onChanged); }
    public void notifyDataSetInvalidated() { new ArrayList<>(obs).forEach(DataSetObserver::onInvalidated); }
    public boolean hasStableIds() { return false; }
    public boolean areAllItemsEnabled() { return true; }
    public boolean isEnabled(int i) { return true; }
    public int getItemViewType(int i) { return 0; }
    public int getViewTypeCount() { return 1; }
    public boolean isEmpty() { return getCount() == 0; }
    public View getDropDownView(int i, View v, ViewGroup p) { return getView(i, v, p); }
}

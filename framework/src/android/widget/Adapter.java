package android.widget;

import android.database.DataSetObserver;
import android.view.View;
import android.view.ViewGroup;

public interface Adapter {
    int IGNORE_ITEM_VIEW_TYPE = -1, NO_SELECTION = Integer.MIN_VALUE;
    void registerDataSetObserver(DataSetObserver o);
    void unregisterDataSetObserver(DataSetObserver o);
    int getCount();
    Object getItem(int i);
    long getItemId(int i);
    boolean hasStableIds();
    View getView(int i, View v, ViewGroup p);
    int getItemViewType(int i);
    int getViewTypeCount();
    boolean isEmpty();
}

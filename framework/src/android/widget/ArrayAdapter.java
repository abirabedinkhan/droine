package android.widget;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

public class ArrayAdapter<T> extends BaseAdapter {
    private final Context ctx;
    private final int res, field;
    private final List<T> data;
    private boolean notify = true;
    public ArrayAdapter(Context c, int res) { this(c, res, new ArrayList<>()); }
    public ArrayAdapter(Context c, int res, T[] d) { this(c, res, 0, Arrays.asList(d)); }
    public ArrayAdapter(Context c, int res, List<T> d) { this(c, res, 0, d); }
    public ArrayAdapter(Context c, int res, int field, T[] d) { this(c, res, field, Arrays.asList(d)); }
    public ArrayAdapter(Context c, int res, int field, List<T> d) { ctx = c; this.res = res; this.field = field; data = d; }
    public static ArrayAdapter<CharSequence> createFromResource(Context c, int arr, int layout) { return new ArrayAdapter<>(c, layout, new ArrayList<>(Arrays.asList(c.getResources().getTextArray(arr)))); }
    public Context getContext() { return ctx; }
    private void changed() { if (notify) notifyDataSetChanged(); }
    public void setNotifyOnChange(boolean b) { notify = b; }
    public void add(T t) { data.add(t); changed(); }
    public void addAll(Collection<? extends T> c) { data.addAll(c); changed(); }
    public void addAll(T... t) { data.addAll(Arrays.asList(t)); changed(); }
    public void insert(T t, int i) { data.add(i, t); changed(); }
    public void remove(T t) { data.remove(t); changed(); }
    public void clear() { data.clear(); changed(); }
    public void sort(Comparator<? super T> c) { data.sort(c); changed(); }
    public int getCount() { return data.size(); }
    public T getItem(int i) { return data.get(i); }
    public int getPosition(T t) { return data.indexOf(t); }
    public long getItemId(int i) { return i; }
    public void setDropDownViewResource(int r) {}
    public View getView(int i, View v, ViewGroup p) {
        if (v == null) v = LayoutInflater.from(ctx).inflate(res, p, false);
        TextView t = field == 0 ? (TextView) v : v.findViewById(field);
        T o = getItem(i);
        t.setText(o instanceof CharSequence s ? s : String.valueOf(o));
        return v;
    }
}

package android.widget;

import android.content.Context;
import android.util.AttributeSet;

/** A text field; suggestions are not shown. */
public class AutoCompleteTextView extends EditText implements Filter.FilterListener {
    public interface Validator { boolean isValid(CharSequence t); CharSequence fixText(CharSequence t); }
    public interface OnDismissListener { void onDismiss(); }
    private ListAdapter adapter;
    private int threshold = 2;
    private AdapterView.OnItemClickListener click;
    private AdapterView.OnItemSelectedListener select;
    private Validator validator;
    public AutoCompleteTextView(Context c) { super(c); }
    public AutoCompleteTextView(Context c, AttributeSet a) { super(c, a); }
    public AutoCompleteTextView(Context c, AttributeSet a, int d) { super(c, a, d); }
    public AutoCompleteTextView(Context c, AttributeSet a, int d, int r) { super(c, a, d); }
    /** With a theme for the drop-down (Android 7). */
    public AutoCompleteTextView(Context c, AttributeSet a, int d, int r, android.content.res.Resources.Theme t) { super(c, a, d); }
    public <T extends ListAdapter & Filterable> void setAdapter(T a) { adapter = a; }
    public ListAdapter getAdapter() { return adapter; }
    public void setThreshold(int n) { threshold = Math.max(1, n); }
    public int getThreshold() { return threshold; }
    public boolean enoughToFilter() { return getText().length() >= threshold; }
    public void setOnItemClickListener(AdapterView.OnItemClickListener l) { click = l; }
    public AdapterView.OnItemClickListener getOnItemClickListener() { return click; }
    public void setOnItemSelectedListener(AdapterView.OnItemSelectedListener l) { select = l; }
    public AdapterView.OnItemSelectedListener getOnItemSelectedListener() { return select; }
    public void setValidator(Validator v) { validator = v; }
    public Validator getValidator() { return validator; }
    public boolean isPopupShowing() { return false; }
    public void showDropDown() {}
    public void dismissDropDown() {}
    public void setOnDismissListener(OnDismissListener l) {}
    public void onFilterComplete(int n) {}
    public void setText(CharSequence t, boolean filter) { setText(t); }
}

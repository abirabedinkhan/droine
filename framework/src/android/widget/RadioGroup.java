package android.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;

public class RadioGroup extends LinearLayout {
    public interface OnCheckedChangeListener { void onCheckedChanged(RadioGroup g, int id); }
    private int checked = -1;
    private OnCheckedChangeListener listener;
    public RadioGroup(Context c) { this(c, null); }
    public RadioGroup(Context c, AttributeSet a, int d) { this(c, a); }
    public RadioGroup(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public RadioGroup(Context c, AttributeSet a) { super(c, a); if (a == null || a.getAttributeValue(null, "orientation") == null) setOrientation(VERTICAL); }
    @Override public void onViewAdded(View v) {
        if (!(v instanceof RadioButton b)) return;
        if (b.getId() == NO_ID) b.setId(generateViewId());
        if (b.isChecked()) checked = b.getId();
        b.group = (x, c) -> { if (c) select(x.getId()); };
    }
    private void select(int id) {
        if (id == checked) return;
        checked = id;
        for (int i = 0; i < getChildCount(); i++) if (getChildAt(i) instanceof RadioButton b && b.getId() != id) b.setChecked(false);
        if (listener != null) listener.onCheckedChanged(this, id);
    }
    public void check(int id) { if (id == -1) { clearCheck(); return; } View v = findViewById(id); if (v instanceof RadioButton b) b.setChecked(true); }
    public void clearCheck() { select(-1); }
    public int getCheckedRadioButtonId() { return checked; }
    public void setOnCheckedChangeListener(OnCheckedChangeListener l) { listener = l; }
}

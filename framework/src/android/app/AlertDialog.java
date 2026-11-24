package android.app;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

public class AlertDialog extends Dialog {
    private final LinearLayout root, buttons, custom;
    private final TextView title, message;
    private final Button[] b = new Button[3];
    private ListView list;
    protected AlertDialog(Context c) { this(c, 0); }
    protected AlertDialog(Context c, int theme) {
        super(c, theme);
        float d = c.getResources().getDisplayMetrics().density;
        int p = (int) (20 * d);
        Context x = getContext();
        root = new LinearLayout(x);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(p, p, p, p / 2);
        title = text(x, 20, p / 2);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        message = text(x, 16, p / 2);
        custom = new LinearLayout(x);
        custom.setOrientation(LinearLayout.VERTICAL);
        root.addView(custom, new LinearLayout.LayoutParams(-1, -2));
        buttons = new LinearLayout(x);
        buttons.setGravity(Gravity.END);
        root.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        super.setContentView(root, new ViewGroup.LayoutParams((int) (320 * d), -2));
    }
    private TextView text(Context x, int sp, int pad) {
        TextView t = new TextView(x);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setPadding(0, 0, 0, pad);
        t.setVisibility(View.GONE);
        root.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }
    private static void put(TextView t, CharSequence s) { t.setText(s); t.setVisibility(s == null ? View.GONE : View.VISIBLE); }
    @Override public void setTitle(CharSequence t) { put(title, t); }
    public void setMessage(CharSequence t) { put(message, t); }
    public void setView(View v) { custom.removeAllViews(); if (v != null) custom.addView(v, new LinearLayout.LayoutParams(-1, -2)); }
    public ListView getListView() { return list; }
    public Button getButton(int which) { return b[-which - 1]; }
    public void setButton(int which, CharSequence t, OnClickListener l) {
        Button n = new Button(getContext());
        n.setText(t);
        n.setOnClickListener(v -> { if (l != null) l.onClick(this, which); dismiss(); });
        b[-which - 1] = n;
        buttons.removeAllViews();
        for (int i = 2; i >= 0; i--) {
            if (b[i] == null) continue;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.leftMargin = (int) (8 * getContext().getResources().getDisplayMetrics().density);
            buttons.addView(b[i], p);
        }
    }
    void items(CharSequence[] t, int checked, boolean close, OnClickListener l) {
        list = new ListView(getContext());
        list.setAdapter(new ArrayAdapter<>(getContext(), checked >= -1 && !close ? android.R.layout.simple_list_item_single_choice : android.R.layout.simple_list_item_1, t));
        list.setOnItemClickListener((p, v, i, id) -> { if (l != null) l.onClick(this, i); if (close) dismiss(); });
        float d = getContext().getResources().getDisplayMetrics().density;
        custom.addView(list, new LinearLayout.LayoutParams(-1, (int) (Math.min(t.length, 7) * 48 * d)));
    }

    public static class Builder {
        private final AlertDialog d;
        private final Context c;
        public Builder(Context c) { this(c, 0); }
        public Builder(Context c, int theme) { this.c = c; d = new AlertDialog(c, theme); }
        public Context getContext() { return d.getContext(); }
        public Builder setTitle(CharSequence t) { d.setTitle(t); return this; }
        public Builder setTitle(int id) { return setTitle(c.getText(id)); }
        public Builder setMessage(CharSequence t) { d.setMessage(t); return this; }
        public Builder setMessage(int id) { return setMessage(c.getText(id)); }
        public Builder setIcon(int id) { return this; }
        public Builder setIcon(Drawable i) { return this; }
        public Builder setView(View v) { d.setView(v); return this; }
        public Builder setView(int id) { return setView(d.getLayoutInflater().inflate(id, null)); }
        public Builder setCancelable(boolean b) { d.setCancelable(b); return this; }
        public Builder setPositiveButton(CharSequence t, OnClickListener l) { d.setButton(BUTTON_POSITIVE, t, l); return this; }
        public Builder setPositiveButton(int id, OnClickListener l) { return setPositiveButton(c.getText(id), l); }
        public Builder setNegativeButton(CharSequence t, OnClickListener l) { d.setButton(BUTTON_NEGATIVE, t, l); return this; }
        public Builder setNegativeButton(int id, OnClickListener l) { return setNegativeButton(c.getText(id), l); }
        public Builder setNeutralButton(CharSequence t, OnClickListener l) { d.setButton(BUTTON_NEUTRAL, t, l); return this; }
        public Builder setNeutralButton(int id, OnClickListener l) { return setNeutralButton(c.getText(id), l); }
        public Builder setItems(CharSequence[] t, OnClickListener l) { d.items(t, -2, true, l); return this; }
        public Builder setItems(int id, OnClickListener l) { return setItems(c.getResources().getTextArray(id), l); }
        public Builder setSingleChoiceItems(CharSequence[] t, int checked, OnClickListener l) { d.items(t, checked, false, l); return this; }
        public Builder setOnCancelListener(OnCancelListener l) { d.setOnCancelListener(l); return this; }
        public Builder setOnDismissListener(OnDismissListener l) { d.setOnDismissListener(l); return this; }
        public AlertDialog create() { return d; }
        public AlertDialog show() { d.show(); return d; }
    }
}

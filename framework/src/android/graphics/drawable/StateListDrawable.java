package android.graphics.drawable;

import android.content.res.ColorStateList;
import android.graphics.*;
import java.util.ArrayList;
import java.util.List;

public class StateListDrawable extends Drawable {
    private final List<int[]> specs = new ArrayList<>();
    private final List<Drawable> items = new ArrayList<>();
    private Drawable cur;
    public void addState(int[] s, Drawable d) { specs.add(s); items.add(d); if (cur == null) onStateChange(getState()); }
    @Override public boolean isStateful() { return true; }
    @Override protected boolean onStateChange(int[] s) {
        Drawable old = cur;
        cur = null;
        for (int i = 0; i < specs.size() && cur == null; i++) if (ColorStateList.matches(specs.get(i), s)) cur = items.get(i);
        if (cur != null) { cur.setBounds(getBounds()); cur.setState(s); }
        return cur != old;
    }
    @Override protected void onBoundsChange(Rect r) { if (cur != null) cur.setBounds(r); }
    @Override public Drawable getCurrent() { return cur; }
    @Override public int getIntrinsicWidth() { return items.stream().mapToInt(Drawable::getIntrinsicWidth).max().orElse(-1); }
    @Override public int getIntrinsicHeight() { return items.stream().mapToInt(Drawable::getIntrinsicHeight).max().orElse(-1); }
    @Override public boolean getPadding(Rect r) { return items.isEmpty() ? super.getPadding(r) : items.get(0).getPadding(r); }
    @Override public void getOutline(Outline o) { if (cur != null) cur.getOutline(o); else o.setEmpty(); }
    @Override public void draw(Canvas c) { if (cur != null) cur.draw(c); }
    @Override public void setAlpha(int a) { items.forEach(d -> d.setAlpha(a)); }
    @Override public void setColorFilter(ColorFilter f) { items.forEach(d -> d.setColorFilter(f)); invalidateSelf(); }
    @Override public void setTintList(ColorStateList c) { items.forEach(d -> d.setTintList(c)); }
    @Override Drawable copy() { StateListDrawable n = new StateListDrawable(); for (int i = 0; i < items.size(); i++) n.addState(specs.get(i), items.get(i).copy()); return n; }
    @Override public String toString() { StringBuilder b = new StringBuilder("states" + java.util.Arrays.toString(getState())); for (int i = 0; i < items.size(); i++) b.append(items.get(i) == cur ? " *" : " ").append(java.util.Arrays.toString(specs.get(i))).append(items.get(i)); return b.toString(); }
}

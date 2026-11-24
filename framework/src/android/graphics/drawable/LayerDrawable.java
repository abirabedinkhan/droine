package android.graphics.drawable;

import android.graphics.*;
import java.util.ArrayList;
import java.util.List;

public class LayerDrawable extends Drawable {
    private final List<Drawable> l = new ArrayList<>();
    private final List<int[]> insets = new ArrayList<>();
    public LayerDrawable(Drawable[] d) { for (Drawable x : d) add(x, new int[4]); }
    void add(Drawable d, int[] inset) { l.add(d); insets.add(inset); }
    public int getNumberOfLayers() { return l.size(); }
    public Drawable getDrawable(int i) { return l.get(i); }
    @Override protected void onBoundsChange(Rect r) { for (int i = 0; i < l.size(); i++) { int[] n = insets.get(i); l.get(i).setBounds(r.left + n[0], r.top + n[1], r.right - n[2], r.bottom - n[3]); } }
    @Override public boolean isStateful() { return l.stream().anyMatch(Drawable::isStateful); }
    @Override protected boolean onStateChange(int[] s) { boolean c = false; for (Drawable d : l) c |= d.setState(s); return c; }
    @Override public int getIntrinsicWidth() { return l.stream().mapToInt(Drawable::getIntrinsicWidth).max().orElse(-1); }
    @Override public int getIntrinsicHeight() { return l.stream().mapToInt(Drawable::getIntrinsicHeight).max().orElse(-1); }
    @Override public boolean getPadding(Rect r) { for (Drawable d : l) if (d.getPadding(r)) return true; return super.getPadding(r); }
    @Override public void draw(Canvas c) { l.forEach(d -> d.draw(c)); }
    @Override public void setAlpha(int a) { l.forEach(d -> d.setAlpha(a)); }
    @Override public void setColorFilter(ColorFilter f) {}
}

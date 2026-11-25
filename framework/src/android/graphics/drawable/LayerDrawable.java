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
    @Override public void getOutline(Outline o) { o.setEmpty(); for (Drawable d : l) { d.getOutline(o); if (!o.isEmpty()) return; } }
    @Override public void draw(Canvas c) { l.forEach(d -> d.draw(c)); }
    @Override public void setAlpha(int a) { l.forEach(d -> d.setAlpha(a)); }
    @Override public void setColorFilter(ColorFilter f) { l.forEach(d -> d.setColorFilter(f)); invalidateSelf(); }
    @Override public void setTintList(android.content.res.ColorStateList c) { l.forEach(d -> d.setTintList(c)); }
    @Override Drawable copy() { LayerDrawable n = new LayerDrawable(new Drawable[0]); copyInto(n); return n; }
    final void copyInto(LayerDrawable n) { for (int i = 0; i < l.size(); i++) n.add(l.get(i).copy(), insets.get(i).clone()); n.ids.putAll(ids); }
    private final java.util.Map<Integer, Integer> ids = new java.util.HashMap<>();
    public void setId(int i, int id) { ids.put(i, id); }
    public int getId(int i) { return ids.getOrDefault(i, -1); }
    public Drawable findDrawableByLayerId(int id) { for (var e : ids.entrySet()) if (e.getValue() == id) return l.get(e.getKey()); return null; }
    public int findIndexByLayerId(int id) { for (var e : ids.entrySet()) if (e.getValue() == id) return e.getKey(); return -1; }
    public boolean setDrawableByLayerId(int id, Drawable d) { int i = findIndexByLayerId(id); if (i < 0) return false; setDrawable(i, d); return true; }
    public void setDrawable(int i, Drawable d) { l.set(i, d); onBoundsChange(getBounds()); invalidateSelf(); }
    public int addLayer(Drawable d) { add(d, new int[4]); return l.size() - 1; }
    public void setLayerInset(int i, int a, int b, int c, int d) { insets.set(i, new int[] {a, b, c, d}); onBoundsChange(getBounds()); }
    public void setLayerGravity(int i, int g) {}
    public void setLayerSize(int i, int w, int h) {}
    public void setPaddingMode(int m) {}
    @Override protected boolean onLevelChange(int v) { boolean c = false; for (Drawable d : l) c |= d.setLevel(v); return c; }
}

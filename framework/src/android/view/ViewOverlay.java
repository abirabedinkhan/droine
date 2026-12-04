package android.view;

import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.List;

/** Drawables, and for a {@link ViewGroupOverlay} views, drawn over a view after its content. */
public class ViewOverlay {
    final Group group;

    ViewOverlay(View host) { group = new Group(host); }

    public void add(Drawable d) {
        if (d == null) throw new IllegalArgumentException("drawable must be non-null");
        if (group.drawables.contains(d)) return;
        group.drawables.add(d);
        d.setCallback(group);
        group.invalidate();
    }

    public void remove(Drawable d) {
        if (d == null) throw new IllegalArgumentException("drawable must be non-null");
        if (group.drawables.remove(d)) { d.setCallback(null); group.invalidate(); }
    }

    public void clear() {
        for (Drawable d : group.drawables) d.setCallback(null);
        group.drawables.clear();
        group.removeAllViews();
    }

    boolean isEmpty() { return group.drawables.isEmpty() && group.getChildCount() == 0; }

    /** Sized to its host, never laid out by it: views keep the place they had when added. */
    static final class Group extends ViewGroup {
        final View host;
        final List<Drawable> drawables = new ArrayList<>();

        Group(View host) {
            super(host.getContext());
            this.host = host;
            if (host instanceof ViewGroup g) parent = g;
        }

        @Override protected void onLayout(boolean c, int l, int t, int r, int b) {}
        @Override protected boolean verifyDrawable(Drawable d) { return drawables.contains(d) || super.verifyDrawable(d); }
        @Override public void requestLayout() { invalidate(); }

        void drawOver(Canvas c) {
            for (Drawable d : drawables) d.draw(c);
            dispatchDraw(c);
        }
    }
}

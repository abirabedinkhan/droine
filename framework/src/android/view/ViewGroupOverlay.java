package android.view;

/** An overlay that also holds views, drawn over the group's children. */
public class ViewGroupOverlay extends ViewOverlay {
    ViewGroupOverlay(ViewGroup host) { super(host); }

    /** As on Android: the view leaves its parent but stays where it was on screen. */
    public void add(View v) {
        if (v == null) throw new IllegalArgumentException("view must be non-null");
        if (v.getParent() instanceof ViewGroup p) {
            if (p != group && p.isAttachedToWindow()) {
                int[] from = new int[2], to = new int[2];
                p.getLocationInWindow(from);
                group.host.getLocationInWindow(to);
                v.offsetLeftAndRight(from[0] - to[0]);
                v.offsetTopAndBottom(from[1] - to[1]);
            }
            p.removeView(v);
            if (p.getLayoutTransition() != null) p.getLayoutTransition().cancel(android.animation.LayoutTransition.DISAPPEARING);
        }
        group.addView(v);
    }

    public void remove(View v) {
        if (v == null) throw new IllegalArgumentException("view must be non-null");
        group.removeView(v);
    }
}

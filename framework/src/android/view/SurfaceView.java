package android.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.util.AttributeSet;

/** Takes its place in the layout, but its surface never becomes available. */
public class SurfaceView extends View {
    private boolean top;
    private float radius;
    private final SurfaceHolder holder = new SurfaceHolder() {
        public void addCallback(Callback c) {}
        public void removeCallback(Callback c) {}
        public boolean isCreating() { return false; }
        public void setType(int t) {}
        public void setFixedSize(int w, int h) {}
        public void setSizeFromLayout() {}
        public void setFormat(int f) {}
        public void setKeepScreenOn(boolean b) {}
        public Canvas lockCanvas() { return null; }
        public Canvas lockCanvas(Rect r) { return null; }
        public void unlockCanvasAndPost(Canvas c) {}
        public Rect getSurfaceFrame() { return new Rect(0, 0, getWidth(), getHeight()); }
        public Surface getSurface() { return null; }
    };
    public SurfaceView(Context c) { super(c); }
    public SurfaceView(Context c, AttributeSet a) { super(c, a); }
    public SurfaceView(Context c, AttributeSet a, int d) { super(c, a, d); }
    public SurfaceView(Context c, AttributeSet a, int d, int r) { super(c, a, d); }
    public SurfaceHolder getHolder() { return holder; }
    public void setZOrderOnTop(boolean b) { top = b; }
    public boolean isZOrderedOnTop() { return top; }
    public void setZOrderMediaOverlay(boolean b) {}
    public void setSecure(boolean b) {}
    public void setCornerRadius(float r) { radius = r; }
    public float getCornerRadius() { return radius; }
}

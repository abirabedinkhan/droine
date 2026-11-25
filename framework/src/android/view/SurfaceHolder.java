package android.view;

import android.graphics.Canvas;
import android.graphics.Rect;

public interface SurfaceHolder {
    int SURFACE_TYPE_NORMAL = 0, SURFACE_TYPE_HARDWARE = 1, SURFACE_TYPE_GPU = 2, SURFACE_TYPE_PUSH_BUFFERS = 3;
    class BadSurfaceTypeException extends RuntimeException {
        public BadSurfaceTypeException() {}
        public BadSurfaceTypeException(String n) { super(n); }
    }
    interface Callback {
        void surfaceCreated(SurfaceHolder h);
        void surfaceChanged(SurfaceHolder h, int format, int w, int hh);
        void surfaceDestroyed(SurfaceHolder h);
    }
    interface Callback2 extends Callback {
        void surfaceRedrawNeeded(SurfaceHolder h);
        default void surfaceRedrawNeededAsync(SurfaceHolder h, Runnable done) { surfaceRedrawNeeded(h); done.run(); }
    }
    void addCallback(Callback c);
    void removeCallback(Callback c);
    boolean isCreating();
    void setType(int t);
    void setFixedSize(int w, int h);
    void setSizeFromLayout();
    void setFormat(int f);
    void setKeepScreenOn(boolean b);
    Canvas lockCanvas();
    Canvas lockCanvas(Rect r);
    default Canvas lockHardwareCanvas() { throw new IllegalStateException("This SurfaceHolder doesn't support lockHardwareCanvas"); }
    void unlockCanvasAndPost(Canvas c);
    Rect getSurfaceFrame();
    Surface getSurface();
}

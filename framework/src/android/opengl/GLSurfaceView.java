package android.opengl;

import android.content.Context;
import android.util.AttributeSet;
import android.util.Log;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

/** OpenGL content is not drawn. */
public class GLSurfaceView extends SurfaceView implements SurfaceHolder.Callback2 {
    public static final int RENDERMODE_WHEN_DIRTY = 0, RENDERMODE_CONTINUOUSLY = 1, DEBUG_CHECK_GL_ERROR = 1, DEBUG_LOG_GL_CALLS = 2;
    private int mode = RENDERMODE_CONTINUOUSLY;
    private boolean keep;
    public interface Renderer {
        void onSurfaceCreated(javax.microedition.khronos.opengles.GL10 gl, javax.microedition.khronos.egl.EGLConfig c);
        void onSurfaceChanged(javax.microedition.khronos.opengles.GL10 gl, int w, int h);
        void onDrawFrame(javax.microedition.khronos.opengles.GL10 gl);
    }
    public interface EGLConfigChooser { javax.microedition.khronos.egl.EGLConfig chooseConfig(javax.microedition.khronos.egl.EGL10 e, javax.microedition.khronos.egl.EGLDisplay d); }
    public interface EGLContextFactory {
        javax.microedition.khronos.egl.EGLContext createContext(javax.microedition.khronos.egl.EGL10 e, javax.microedition.khronos.egl.EGLDisplay d, javax.microedition.khronos.egl.EGLConfig c);
        void destroyContext(javax.microedition.khronos.egl.EGL10 e, javax.microedition.khronos.egl.EGLDisplay d, javax.microedition.khronos.egl.EGLContext c);
    }
    public interface EGLWindowSurfaceFactory {
        javax.microedition.khronos.egl.EGLSurface createWindowSurface(javax.microedition.khronos.egl.EGL10 e, javax.microedition.khronos.egl.EGLDisplay d, javax.microedition.khronos.egl.EGLConfig c, Object w);
        void destroySurface(javax.microedition.khronos.egl.EGL10 e, javax.microedition.khronos.egl.EGLDisplay d, javax.microedition.khronos.egl.EGLSurface s);
    }
    public void setEGLConfigChooser(EGLConfigChooser c) {}
    public void setEGLContextFactory(EGLContextFactory f) {}
    public void setEGLWindowSurfaceFactory(EGLWindowSurfaceFactory f) {}
    public GLSurfaceView(Context c) { super(c); }
    public GLSurfaceView(Context c, AttributeSet a) { super(c, a); }
    public void setRenderer(Renderer r) { Log.w("droine", "OpenGL content is not drawn"); }
    public void setRenderMode(int m) { mode = m; }
    public int getRenderMode() { return mode; }
    public void setPreserveEGLContextOnPause(boolean b) { keep = b; }
    public boolean getPreserveEGLContextOnPause() { return keep; }
    public void setEGLContextClientVersion(int v) {}
    public void setEGLConfigChooser(boolean depth) {}
    public void setEGLConfigChooser(int r, int g, int b, int a, int d, int s) {}
    public void requestRender() {}
    public void queueEvent(Runnable r) {}
    public void onPause() {}
    public void onResume() {}
    public void surfaceCreated(SurfaceHolder h) {}
    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {}
    public void surfaceDestroyed(SurfaceHolder h) {}
    public void surfaceRedrawNeeded(SurfaceHolder h) {}
}

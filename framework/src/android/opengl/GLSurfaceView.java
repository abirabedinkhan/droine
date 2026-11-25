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
    private final Object lock = new Object();
    private final java.util.ArrayDeque<Runnable> events = new java.util.ArrayDeque<>();
    private Renderer renderer;
    private EGLConfigChooser chooser;
    private EGLContextFactory contexts;
    private EGLWindowSurfaceFactory windows;
    private int version = 2, sw, sh;
    private boolean live, paused, dirty, gone;
    private Thread thread;
    public GLSurfaceView(Context c) { super(c); getHolder().addCallback(this); }
    public GLSurfaceView(Context c, AttributeSet a) { super(c, a); getHolder().addCallback(this); }
    public void setEGLConfigChooser(EGLConfigChooser c) { chooser = c; }
    public void setEGLContextFactory(EGLContextFactory f) { contexts = f; }
    public void setEGLWindowSurfaceFactory(EGLWindowSurfaceFactory f) { windows = f; }
    public void setEGLConfigChooser(boolean depth) {}
    public void setEGLConfigChooser(int r, int g, int b, int a, int d, int s) {}
    public void setEGLContextClientVersion(int v) { version = v; }
    public void setPreserveEGLContextOnPause(boolean b) { keep = b; }
    public boolean getPreserveEGLContextOnPause() { return keep; }
    public void setDebugFlags(int f) {}
    public int getDebugFlags() { return 0; }
    public void setRenderer(Renderer r) {
        if (renderer != null) throw new IllegalStateException("setRenderer has already been called for this instance.");
        renderer = r;
        begin();
    }
    private void begin() {
        if (renderer == null || thread != null) return;
        gone = false;
        thread = new Thread(this::run, "GLThread");
        thread.setDaemon(true);
        thread.start();
    }
    private void wake(Runnable r) { synchronized (lock) { r.run(); lock.notifyAll(); } }
    public void setRenderMode(int m) { wake(() -> mode = m); }
    public int getRenderMode() { return mode; }
    public void requestRender() { wake(() -> dirty = true); }
    public void queueEvent(Runnable r) { wake(() -> events.add(r)); }
    public void onPause() { wake(() -> paused = true); }
    public void onResume() { wake(() -> { paused = false; dirty = true; }); }
    public void surfaceCreated(SurfaceHolder h) { wake(() -> live = true); }
    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { wake(() -> { sw = w; sh = hh; dirty = true; }); }
    public void surfaceDestroyed(SurfaceHolder h) { wake(() -> live = false); }
    public void surfaceRedrawNeeded(SurfaceHolder h) { requestRender(); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); begin(); }
    @Override protected void onDetachedFromWindow() {
        Thread t = thread;
        thread = null;
        wake(() -> gone = true);
        super.onDetachedFromWindow();
    }
    private void run() {
        var egl = (javax.microedition.khronos.egl.EGL10) javax.microedition.khronos.egl.EGLContext.getEGL();
        var d = egl.eglGetDisplay(null);
        if (!egl.eglInitialize(d, new int[2])) return;
        Thread me = Thread.currentThread();
        var one = new javax.microedition.khronos.egl.EGLConfig[1];
        egl.eglChooseConfig(d, new int[0], one, 1, new int[1]);
        var config = chooser != null ? chooser.chooseConfig(egl, d) : one[0];
        javax.microedition.khronos.egl.EGLContext c = null;
        javax.microedition.khronos.egl.EGLSurface s = null;
        int w = 0, h = 0;
        boolean created = false;
        try {
            while (true) {
                Runnable event = null;
                synchronized (lock) {
                    while (true) {
                        if (gone && thread != me) return;
                        if (!events.isEmpty()) { event = events.poll(); break; }
                        boolean can = live && !paused && sw > 0 && sh > 0;
                        if (!can && s != null) break;
                        if (can && (mode == RENDERMODE_CONTINUOUSLY || dirty || s == null)) break;
                        lock.wait();
                    }
                }
                if (event != null) { event.run(); continue; }
                if (!live || paused) {
                    egl.eglMakeCurrent(d, javax.microedition.khronos.egl.EGL10.EGL_NO_SURFACE, javax.microedition.khronos.egl.EGL10.EGL_NO_SURFACE, javax.microedition.khronos.egl.EGL10.EGL_NO_CONTEXT);
                    egl.eglDestroySurface(d, s);
                    s = null;
                    continue;
                }
                if (c == null) {
                    int[] a = {0x3098, version, 0x3038};
                    c = contexts != null ? contexts.createContext(egl, d, config) : egl.eglCreateContext(d, config, javax.microedition.khronos.egl.EGL10.EGL_NO_CONTEXT, a);
                    created = false;
                }
                if (s == null) {
                    s = windows != null ? windows.createWindowSurface(egl, d, config, getHolder()) : egl.eglCreateWindowSurface(d, config, getHolder(), null);
                    if (s == null || s == javax.microedition.khronos.egl.EGL10.EGL_NO_SURFACE || !egl.eglMakeCurrent(d, s, s, c)) return;
                    w = 0;
                }
                if (!created) { created = true; renderer.onSurfaceCreated(null, config); }
                int nw, nh;
                synchronized (lock) { nw = sw; nh = sh; dirty = false; }
                if (nw != w || nh != h) { w = nw; h = nh; renderer.onSurfaceChanged(null, w, h); }
                renderer.onDrawFrame(null);
                egl.eglSwapBuffers(d, s);
                if (mode == RENDERMODE_CONTINUOUSLY) Thread.sleep(12);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            egl.eglMakeCurrent(d, javax.microedition.khronos.egl.EGL10.EGL_NO_SURFACE, javax.microedition.khronos.egl.EGL10.EGL_NO_SURFACE, javax.microedition.khronos.egl.EGL10.EGL_NO_CONTEXT);
            if (c != null) { if (contexts != null) contexts.destroyContext(egl, d, c); else egl.eglDestroyContext(d, c); }
        }
    }
}

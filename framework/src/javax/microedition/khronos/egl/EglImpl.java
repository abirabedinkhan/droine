package javax.microedition.khronos.egl;

import dev.droine.host.Gl;

/** EGL on off-screen contexts. */
final class EglImpl implements EGL11 {
    static final class Display extends EGLDisplay {}
    static final class Config extends EGLConfig {}
    static final class Surface extends EGLSurface { Gl.Surf s; }
    static final class Context extends EGLContext {
        Gl.Ctx c;
        public javax.microedition.khronos.opengles.GL getGL() { return (javax.microedition.khronos.opengles.GL) Gl10.get(); }
    }
    private static final Display DISPLAY = new Display();
    private static final Config CONFIG = new Config();
    private static final ThreadLocal<Object[]> CURRENT = ThreadLocal.withInitial(() -> new Object[] {EGL_NO_CONTEXT, EGL_NO_SURFACE});
    private static final ThreadLocal<Integer> ERROR = ThreadLocal.withInitial(() -> EGL_SUCCESS);
    private static <T> T fail(int e, T v) { ERROR.set(e); return v; }
    /** The sink of whatever an app calls a window. */
    static Gl.Sink sink(Object o) {
        if (o instanceof android.view.SurfaceView v) o = v.getHolder();
        if (o instanceof android.view.SurfaceHolder h) o = h.getSurface();
        if (o instanceof android.graphics.SurfaceTexture t) return t.hostSink();
        return o instanceof android.view.Surface s ? s.hostSink() : null;
    }
    public EGLDisplay eglGetDisplay(Object n) { return DISPLAY; }
    public boolean eglInitialize(EGLDisplay d, int[] v) {
        if (!Gl.available()) return fail(EGL_NOT_INITIALIZED, false);
        if (v != null && v.length > 1) { v[0] = 1; v[1] = 4; }
        return true;
    }
    public boolean eglTerminate(EGLDisplay d) { return true; }
    public int eglGetError() { int e = ERROR.get(); ERROR.set(EGL_SUCCESS); return e; }
    public boolean eglChooseConfig(EGLDisplay d, int[] a, EGLConfig[] c, int n, int[] out) {
        if (c != null && n > 0) c[0] = CONFIG;
        if (out != null) out[0] = 1;
        return true;
    }
    public boolean eglGetConfigs(EGLDisplay d, EGLConfig[] c, int n, int[] out) { return eglChooseConfig(d, null, c, n, out); }
    public boolean eglGetConfigAttrib(EGLDisplay d, EGLConfig c, int a, int[] v) { v[0] = attribute(a); return true; }
    static int attribute(int a) {
        switch (a) {
            case 0x3020: return 32;
            case 0x3021: case 0x3022: case 0x3023: case 0x3024: case 0x3026: return 8;
            case 0x3025: return 24;
            case 0x3028: case 0x302E: return 1;
            case 0x3033: return 7;
            case 0x3040: case 0x3042: return 0x44;
            case 0x3027: case 0x3038: return 0x3038;
            case 0x302A: case 0x302C: return 8192;
            default: return 0;
        }
    }
    public EGLContext eglCreateContext(EGLDisplay d, EGLConfig c, EGLContext share, int[] a) {
        Gl.Ctx x = Gl.create(share instanceof Context s ? s.c : null);
        if (x == null) return fail(EGL_BAD_ALLOC, EGL_NO_CONTEXT);
        Context r = new Context();
        r.c = x;
        return r;
    }
    public boolean eglDestroyContext(EGLDisplay d, EGLContext c) { if (c instanceof Context x) Gl.destroy(x.c); return true; }
    public EGLSurface eglCreateWindowSurface(EGLDisplay d, EGLConfig c, Object w, int[] a) {
        Gl.Sink s = sink(w);
        if (s == null) return fail(EGL_BAD_NATIVE_WINDOW, EGL_NO_SURFACE);
        Surface r = new Surface();
        r.s = new Gl.Surf(s, s.width(), s.height());
        return r;
    }
    public EGLSurface eglCreatePbufferSurface(EGLDisplay d, EGLConfig c, int[] a) {
        int w = 1, h = 1;
        if (a != null) for (int i = 0; i + 1 < a.length && a[i] != EGL_NONE; i += 2) { if (a[i] == EGL_WIDTH) w = a[i + 1]; if (a[i] == EGL_HEIGHT) h = a[i + 1]; }
        Surface r = new Surface();
        r.s = new Gl.Surf(null, w, h);
        return r;
    }
    public EGLSurface eglCreatePixmapSurface(EGLDisplay d, EGLConfig c, Object p, int[] a) { return fail(EGL_BAD_ATTRIBUTE, EGL_NO_SURFACE); }
    public boolean eglDestroySurface(EGLDisplay d, EGLSurface s) { if (s instanceof Surface x && x.s != null) x.s.dead = true; return true; }
    public boolean eglMakeCurrent(EGLDisplay d, EGLSurface draw, EGLSurface read, EGLContext c) {
        Gl.Ctx x = c instanceof Context k ? k.c : null;
        Gl.Surf s = draw instanceof Surface k ? k.s : null;
        if (!Gl.makeCurrent(x, s)) return fail(EGL_BAD_ACCESS, false);
        CURRENT.set(new Object[] {x == null ? EGL_NO_CONTEXT : c, s == null ? EGL_NO_SURFACE : draw});
        return true;
    }
    public boolean eglSwapBuffers(EGLDisplay d, EGLSurface s) { return s instanceof Surface x && Gl.swap(x.s) || fail(EGL_BAD_SURFACE, false); }
    public boolean eglCopyBuffers(EGLDisplay d, EGLSurface s, Object p) { return false; }
    public EGLContext eglGetCurrentContext() { return (EGLContext) CURRENT.get()[0]; }
    public EGLSurface eglGetCurrentSurface(int which) { return (EGLSurface) CURRENT.get()[1]; }
    public EGLDisplay eglGetCurrentDisplay() { return CURRENT.get()[0] == EGL_NO_CONTEXT ? EGL_NO_DISPLAY : DISPLAY; }
    public boolean eglQueryContext(EGLDisplay d, EGLContext c, int a, int[] v) { v[0] = a == 0x3098 ? 3 : 1; return true; }
    public String eglQueryString(EGLDisplay d, int n) { return n == EGL_VENDOR ? "Droine" : n == EGL_VERSION ? "1.4 Droine" : n == EGL_EXTENSIONS ? "" : "OpenGL_ES"; }
    public boolean eglQuerySurface(EGLDisplay d, EGLSurface s, int a, int[] v) {
        if (!(s instanceof Surface x) || x.s == null) return fail(EGL_BAD_SURFACE, false);
        if (x.s.sink != null && x.s.sink.width() > 0) v[0] = a == EGL_WIDTH ? x.s.sink.width() : a == EGL_HEIGHT ? x.s.sink.height() : 0;
        else v[0] = a == EGL_WIDTH ? x.s.w : a == EGL_HEIGHT ? x.s.h : 0;
        return true;
    }
    public boolean eglReleaseThread() { return eglMakeCurrent(DISPLAY, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT); }
    public boolean eglWaitGL() { Gl.call("glFinish", 0); return true; }
    public boolean eglWaitNative(int e, Object o) { return true; }
}

package javax.microedition.khronos.egl;

/** Fails every request. */
final class NoEgl implements EGL11 {
    static final class Display extends EGLDisplay {}
    static final class Surface extends EGLSurface {}
    static final class Context extends EGLContext { public javax.microedition.khronos.opengles.GL getGL() { return null; } }
    public boolean eglChooseConfig(EGLDisplay a0, int[] a1, EGLConfig[] a2, int a3, int[] a4) { return false; }
    public boolean eglCopyBuffers(EGLDisplay a0, EGLSurface a1, Object a2) { return false; }
    public EGLContext eglCreateContext(EGLDisplay a0, EGLConfig a1, EGLContext a2, int[] a3) { return EGL_NO_CONTEXT; }
    public EGLSurface eglCreatePbufferSurface(EGLDisplay a0, EGLConfig a1, int[] a2) { return EGL_NO_SURFACE; }
    public EGLSurface eglCreatePixmapSurface(EGLDisplay a0, EGLConfig a1, Object a2, int[] a3) { return EGL_NO_SURFACE; }
    public EGLSurface eglCreateWindowSurface(EGLDisplay a0, EGLConfig a1, Object a2, int[] a3) { return EGL_NO_SURFACE; }
    public boolean eglDestroyContext(EGLDisplay a0, EGLContext a1) { return false; }
    public boolean eglDestroySurface(EGLDisplay a0, EGLSurface a1) { return false; }
    public boolean eglGetConfigAttrib(EGLDisplay a0, EGLConfig a1, int a2, int[] a3) { return false; }
    public boolean eglGetConfigs(EGLDisplay a0, EGLConfig[] a1, int a2, int[] a3) { return false; }
    public EGLContext eglGetCurrentContext() { return EGL_NO_CONTEXT; }
    public EGLDisplay eglGetCurrentDisplay() { return EGL_NO_DISPLAY; }
    public EGLSurface eglGetCurrentSurface(int a0) { return EGL_NO_SURFACE; }
    public EGLDisplay eglGetDisplay(Object a0) { return EGL_NO_DISPLAY; }
    public int eglGetError() { return EGL_NOT_INITIALIZED; }
    public boolean eglInitialize(EGLDisplay a0, int[] a1) { return false; }
    public boolean eglMakeCurrent(EGLDisplay a0, EGLSurface a1, EGLSurface a2, EGLContext a3) { return false; }
    public boolean eglQueryContext(EGLDisplay a0, EGLContext a1, int a2, int[] a3) { return false; }
    public String eglQueryString(EGLDisplay a0, int a1) { return null; }
    public boolean eglQuerySurface(EGLDisplay a0, EGLSurface a1, int a2, int[] a3) { return false; }
    public boolean eglReleaseThread() { return false; }
    public boolean eglSwapBuffers(EGLDisplay a0, EGLSurface a1) { return false; }
    public boolean eglTerminate(EGLDisplay a0) { return false; }
    public boolean eglWaitGL() { return false; }
    public boolean eglWaitNative(int a0, Object a1) { return false; }
}

package android.opengl;

import dev.droine.host.Gl;

/** EGL on off-screen contexts. */
public class EGL14 {
    public static final int EGL_DEFAULT_DISPLAY = 0, EGL_FALSE = 0, EGL_TRUE = 1, EGL_SUCCESS = 12288, EGL_NOT_INITIALIZED = 12289, EGL_BAD_ACCESS = 12290, EGL_BAD_ALLOC = 12291, EGL_BAD_ATTRIBUTE = 12292, EGL_BAD_CONFIG = 12293, EGL_BAD_CONTEXT = 12294, EGL_BAD_CURRENT_SURFACE = 12295, EGL_BAD_DISPLAY = 12296, EGL_BAD_MATCH = 12297, EGL_BAD_NATIVE_PIXMAP = 12298, EGL_BAD_NATIVE_WINDOW = 12299, EGL_BAD_PARAMETER = 12300, EGL_BAD_SURFACE = 12301, EGL_CONTEXT_LOST = 12302, EGL_BUFFER_SIZE = 12320, EGL_ALPHA_SIZE = 12321, EGL_BLUE_SIZE = 12322, EGL_GREEN_SIZE = 12323, EGL_RED_SIZE = 12324, EGL_DEPTH_SIZE = 12325, EGL_STENCIL_SIZE = 12326, EGL_CONFIG_CAVEAT = 12327, EGL_CONFIG_ID = 12328, EGL_LEVEL = 12329, EGL_MAX_PBUFFER_HEIGHT = 12330, EGL_MAX_PBUFFER_PIXELS = 12331, EGL_MAX_PBUFFER_WIDTH = 12332, EGL_NATIVE_RENDERABLE = 12333, EGL_NATIVE_VISUAL_ID = 12334, EGL_NATIVE_VISUAL_TYPE = 12335, EGL_SAMPLES = 12337, EGL_SAMPLE_BUFFERS = 12338, EGL_SURFACE_TYPE = 12339, EGL_TRANSPARENT_TYPE = 12340, EGL_TRANSPARENT_BLUE_VALUE = 12341, EGL_TRANSPARENT_GREEN_VALUE = 12342, EGL_TRANSPARENT_RED_VALUE = 12343, EGL_NONE = 12344, EGL_BIND_TO_TEXTURE_RGB = 12345, EGL_BIND_TO_TEXTURE_RGBA = 12346, EGL_MIN_SWAP_INTERVAL = 12347, EGL_MAX_SWAP_INTERVAL = 12348, EGL_LUMINANCE_SIZE = 12349, EGL_ALPHA_MASK_SIZE = 12350, EGL_COLOR_BUFFER_TYPE = 12351, EGL_RENDERABLE_TYPE = 12352, EGL_MATCH_NATIVE_PIXMAP = 12353, EGL_CONFORMANT = 12354, EGL_SLOW_CONFIG = 12368, EGL_NON_CONFORMANT_CONFIG = 12369, EGL_TRANSPARENT_RGB = 12370, EGL_RGB_BUFFER = 12430, EGL_LUMINANCE_BUFFER = 12431, EGL_NO_TEXTURE = 12380, EGL_TEXTURE_RGB = 12381, EGL_TEXTURE_RGBA = 12382, EGL_TEXTURE_2D = 12383, EGL_PBUFFER_BIT = 1, EGL_PIXMAP_BIT = 2, EGL_WINDOW_BIT = 4, EGL_VG_COLORSPACE_LINEAR_BIT = 32, EGL_VG_ALPHA_FORMAT_PRE_BIT = 64, EGL_MULTISAMPLE_RESOLVE_BOX_BIT = 512, EGL_SWAP_BEHAVIOR_PRESERVED_BIT = 1024, EGL_OPENGL_ES_BIT = 1, EGL_OPENVG_BIT = 2, EGL_OPENGL_ES2_BIT = 4, EGL_OPENGL_BIT = 8, EGL_VENDOR = 12371, EGL_VERSION = 12372, EGL_EXTENSIONS = 12373, EGL_CLIENT_APIS = 12429, EGL_HEIGHT = 12374, EGL_WIDTH = 12375, EGL_LARGEST_PBUFFER = 12376, EGL_TEXTURE_FORMAT = 12416, EGL_TEXTURE_TARGET = 12417, EGL_MIPMAP_TEXTURE = 12418, EGL_MIPMAP_LEVEL = 12419, EGL_RENDER_BUFFER = 12422, EGL_VG_COLORSPACE = 12423, EGL_VG_ALPHA_FORMAT = 12424, EGL_HORIZONTAL_RESOLUTION = 12432, EGL_VERTICAL_RESOLUTION = 12433, EGL_PIXEL_ASPECT_RATIO = 12434, EGL_SWAP_BEHAVIOR = 12435, EGL_MULTISAMPLE_RESOLVE = 12441, EGL_BACK_BUFFER = 12420, EGL_SINGLE_BUFFER = 12421, EGL_VG_COLORSPACE_sRGB = 12425, EGL_VG_COLORSPACE_LINEAR = 12426, EGL_VG_ALPHA_FORMAT_NONPRE = 12427, EGL_VG_ALPHA_FORMAT_PRE = 12428, EGL_DISPLAY_SCALING = 10000, EGL_BUFFER_PRESERVED = 12436, EGL_BUFFER_DESTROYED = 12437, EGL_OPENVG_IMAGE = 12438, EGL_CONTEXT_CLIENT_TYPE = 12439, EGL_CONTEXT_CLIENT_VERSION = 12440, EGL_MULTISAMPLE_RESOLVE_DEFAULT = 12442, EGL_MULTISAMPLE_RESOLVE_BOX = 12443, EGL_OPENGL_ES_API = 12448, EGL_OPENVG_API = 12449, EGL_OPENGL_API = 12450, EGL_DRAW = 12377, EGL_READ = 12378, EGL_CORE_NATIVE_ENGINE = 12379;
    public static final EGLContext EGL_NO_CONTEXT = new EGLContext(null);
    public static final EGLDisplay EGL_NO_DISPLAY = new EGLDisplay();
    public static final EGLSurface EGL_NO_SURFACE = new EGLSurface(null);
    private static final EGLDisplay DISPLAY = new EGLDisplay();
    private static final EGLConfig CONFIG = new EGLConfig();
    private static final ThreadLocal<Object[]> CURRENT = ThreadLocal.withInitial(() -> new Object[] {EGL_NO_CONTEXT, EGL_NO_SURFACE});
    private static final ThreadLocal<Integer> ERROR = ThreadLocal.withInitial(() -> EGL_SUCCESS);
    private static <T> T fail(int e, T v) { ERROR.set(e); return v; }
    public static int eglGetError() { int e = ERROR.get(); ERROR.set(EGL_SUCCESS); return e; }
    public static EGLDisplay eglGetDisplay(int n) { return DISPLAY; }
    public static boolean eglInitialize(EGLDisplay d, int[] a, int ao, int[] b, int bo) {
        if (!Gl.available()) return fail(EGL_NOT_INITIALIZED, false);
        if (a != null) a[ao] = 1;
        if (b != null) b[bo] = 4;
        return true;
    }
    public static boolean eglTerminate(EGLDisplay d) { return true; }
    public static boolean eglReleaseThread() { return eglMakeCurrent(DISPLAY, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT); }
    public static boolean eglBindAPI(int a) { return true; }
    public static int eglQueryAPI() { return EGL_OPENGL_ES_API; }
    public static String eglQueryString(EGLDisplay d, int n) { return n == EGL_VENDOR ? "Droine" : n == EGL_VERSION ? "1.4 Droine" : n == EGL_EXTENSIONS ? "" : "OpenGL_ES"; }
    public static boolean eglChooseConfig(EGLDisplay d, int[] a, int ao, EGLConfig[] c, int co, int n, int[] out, int oo) {
        if (c != null && n > 0) c[co] = CONFIG;
        if (out != null) out[oo] = 1;
        return true;
    }
    public static boolean eglGetConfigs(EGLDisplay d, EGLConfig[] c, int co, int n, int[] out, int oo) { return eglChooseConfig(d, null, 0, c, co, n, out, oo); }
    public static boolean eglGetConfigAttrib(EGLDisplay d, EGLConfig c, int a, int[] v, int o) {
        int[] t = new int[1];
        ((javax.microedition.khronos.egl.EGL10) javax.microedition.khronos.egl.EGLContext.getEGL()).eglGetConfigAttrib(null, null, a, t);
        v[o] = t[0];
        return true;
    }
    public static EGLContext eglCreateContext(EGLDisplay d, EGLConfig c, EGLContext share, int[] a, int o) {
        Gl.Ctx x = Gl.create(share == null ? null : share.c);
        return x == null ? fail(EGL_BAD_ALLOC, EGL_NO_CONTEXT) : new EGLContext(x);
    }
    public static boolean eglDestroyContext(EGLDisplay d, EGLContext c) { if (c != null) Gl.destroy(c.c); return true; }
    public static EGLSurface eglCreateWindowSurface(EGLDisplay d, EGLConfig c, Object w, int[] a, int o) {
        if (w instanceof android.view.SurfaceView v) w = v.getHolder();
        if (w instanceof android.view.SurfaceHolder h) w = h.getSurface();
        Gl.Sink s = w instanceof android.graphics.SurfaceTexture t ? t.hostSink() : w instanceof android.view.Surface f ? f.hostSink() : null;
        if (s == null) return fail(EGL_BAD_NATIVE_WINDOW, EGL_NO_SURFACE);
        return new EGLSurface(new Gl.Surf(s, s.width(), s.height()));
    }
    public static EGLSurface eglCreatePbufferSurface(EGLDisplay d, EGLConfig c, int[] a, int o) {
        int w = 1, h = 1;
        if (a != null) for (int i = o; i + 1 < a.length && a[i] != EGL_NONE; i += 2) { if (a[i] == EGL_WIDTH) w = a[i + 1]; if (a[i] == EGL_HEIGHT) h = a[i + 1]; }
        return new EGLSurface(new Gl.Surf(null, w, h));
    }
    public static boolean eglDestroySurface(EGLDisplay d, EGLSurface s) { if (s != null && s.s != null) s.s.dead = true; return true; }
    public static boolean eglMakeCurrent(EGLDisplay d, EGLSurface draw, EGLSurface read, EGLContext c) {
        Gl.Ctx x = c == null ? null : c.c;
        Gl.Surf s = draw == null ? null : draw.s;
        if (!Gl.makeCurrent(x, s)) return fail(EGL_BAD_ACCESS, false);
        CURRENT.set(new Object[] {x == null ? EGL_NO_CONTEXT : c, s == null ? EGL_NO_SURFACE : draw});
        return true;
    }
    public static EGLContext eglGetCurrentContext() { return (EGLContext) CURRENT.get()[0]; }
    public static EGLSurface eglGetCurrentSurface(int which) { return (EGLSurface) CURRENT.get()[1]; }
    public static EGLDisplay eglGetCurrentDisplay() { return CURRENT.get()[0] == EGL_NO_CONTEXT ? EGL_NO_DISPLAY : DISPLAY; }
    public static boolean eglQueryContext(EGLDisplay d, EGLContext c, int a, int[] v, int o) { v[o] = a == EGL_CONTEXT_CLIENT_VERSION ? 3 : 1; return true; }
    public static boolean eglQuerySurface(EGLDisplay d, EGLSurface s, int a, int[] v, int o) {
        if (s == null || s.s == null) return fail(EGL_BAD_SURFACE, false);
        Gl.Sink k = s.s.sink;
        boolean live = k != null && k.width() > 0;
        v[o] = a == EGL_WIDTH ? (live ? k.width() : s.s.w) : a == EGL_HEIGHT ? (live ? k.height() : s.s.h) : 0;
        return true;
    }
    public static boolean eglSurfaceAttrib(EGLDisplay d, EGLSurface s, int a, int v) { return true; }
    public static boolean eglSwapInterval(EGLDisplay d, int n) { return true; }
    public static boolean eglSwapBuffers(EGLDisplay d, EGLSurface s) { return s != null && Gl.swap(s.s) || fail(EGL_BAD_SURFACE, false); }
    public static boolean eglWaitGL() { Gl.call("glFinish", 0); return true; }
    public static boolean eglWaitClient() { return eglWaitGL(); }
    public static boolean eglWaitNative(int e) { return true; }
}

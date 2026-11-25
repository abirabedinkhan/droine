package javax.microedition.khronos.egl;

public interface EGL10 extends EGL {
    int EGL_SUCCESS = 12288, EGL_NOT_INITIALIZED = 12289, EGL_BAD_ACCESS = 12290, EGL_BAD_ALLOC = 12291, EGL_BAD_ATTRIBUTE = 12292, EGL_BAD_CONFIG = 12293, EGL_BAD_CONTEXT = 12294, EGL_BAD_CURRENT_SURFACE = 12295, EGL_BAD_DISPLAY = 12296, EGL_BAD_MATCH = 12297, EGL_BAD_NATIVE_PIXMAP = 12298, EGL_BAD_NATIVE_WINDOW = 12299, EGL_BAD_PARAMETER = 12300, EGL_BAD_SURFACE = 12301, EGL_BUFFER_SIZE = 12320, EGL_ALPHA_SIZE = 12321, EGL_BLUE_SIZE = 12322, EGL_GREEN_SIZE = 12323, EGL_RED_SIZE = 12324, EGL_DEPTH_SIZE = 12325, EGL_STENCIL_SIZE = 12326, EGL_CONFIG_CAVEAT = 12327, EGL_CONFIG_ID = 12328, EGL_LEVEL = 12329, EGL_MAX_PBUFFER_HEIGHT = 12330, EGL_MAX_PBUFFER_PIXELS = 12331, EGL_MAX_PBUFFER_WIDTH = 12332, EGL_NATIVE_RENDERABLE = 12333, EGL_NATIVE_VISUAL_ID = 12334, EGL_NATIVE_VISUAL_TYPE = 12335, EGL_SAMPLES = 12337, EGL_SAMPLE_BUFFERS = 12338, EGL_SURFACE_TYPE = 12339, EGL_TRANSPARENT_TYPE = 12340, EGL_TRANSPARENT_BLUE_VALUE = 12341, EGL_TRANSPARENT_GREEN_VALUE = 12342, EGL_TRANSPARENT_RED_VALUE = 12343, EGL_NONE = 12344, EGL_LUMINANCE_SIZE = 12349, EGL_ALPHA_MASK_SIZE = 12350, EGL_COLOR_BUFFER_TYPE = 12351, EGL_RENDERABLE_TYPE = 12352, EGL_SLOW_CONFIG = 12368, EGL_NON_CONFORMANT_CONFIG = 12369, EGL_TRANSPARENT_RGB = 12370, EGL_RGB_BUFFER = 12430, EGL_LUMINANCE_BUFFER = 12431, EGL_VENDOR = 12371, EGL_VERSION = 12372, EGL_EXTENSIONS = 12373, EGL_HEIGHT = 12374, EGL_WIDTH = 12375, EGL_LARGEST_PBUFFER = 12376, EGL_RENDER_BUFFER = 12422, EGL_COLORSPACE = 12423, EGL_ALPHA_FORMAT = 12424, EGL_HORIZONTAL_RESOLUTION = 12432, EGL_VERTICAL_RESOLUTION = 12433, EGL_PIXEL_ASPECT_RATIO = 12434, EGL_SINGLE_BUFFER = 12421, EGL_CORE_NATIVE_ENGINE = 12379, EGL_DRAW = 12377, EGL_READ = 12378, EGL_DONT_CARE = -1, EGL_PBUFFER_BIT = 1, EGL_PIXMAP_BIT = 2, EGL_WINDOW_BIT = 4;
    Object EGL_DEFAULT_DISPLAY = null;
    EGLDisplay EGL_NO_DISPLAY = new EglImpl.Display();
    EGLContext EGL_NO_CONTEXT = new EglImpl.Context();
    EGLSurface EGL_NO_SURFACE = new EglImpl.Surface();
    boolean eglChooseConfig(EGLDisplay a0, int[] a1, EGLConfig[] a2, int a3, int[] a4);
    boolean eglCopyBuffers(EGLDisplay a0, EGLSurface a1, Object a2);
    EGLContext eglCreateContext(EGLDisplay a0, EGLConfig a1, EGLContext a2, int[] a3);
    EGLSurface eglCreatePbufferSurface(EGLDisplay a0, EGLConfig a1, int[] a2);
    EGLSurface eglCreatePixmapSurface(EGLDisplay a0, EGLConfig a1, Object a2, int[] a3);
    EGLSurface eglCreateWindowSurface(EGLDisplay a0, EGLConfig a1, Object a2, int[] a3);
    boolean eglDestroyContext(EGLDisplay a0, EGLContext a1);
    boolean eglDestroySurface(EGLDisplay a0, EGLSurface a1);
    boolean eglGetConfigAttrib(EGLDisplay a0, EGLConfig a1, int a2, int[] a3);
    boolean eglGetConfigs(EGLDisplay a0, EGLConfig[] a1, int a2, int[] a3);
    EGLContext eglGetCurrentContext();
    EGLDisplay eglGetCurrentDisplay();
    EGLSurface eglGetCurrentSurface(int a0);
    EGLDisplay eglGetDisplay(Object a0);
    int eglGetError();
    boolean eglInitialize(EGLDisplay a0, int[] a1);
    boolean eglMakeCurrent(EGLDisplay a0, EGLSurface a1, EGLSurface a2, EGLContext a3);
    boolean eglQueryContext(EGLDisplay a0, EGLContext a1, int a2, int[] a3);
    String eglQueryString(EGLDisplay a0, int a1);
    boolean eglQuerySurface(EGLDisplay a0, EGLSurface a1, int a2, int[] a3);
    boolean eglReleaseThread();
    boolean eglSwapBuffers(EGLDisplay a0, EGLSurface a1);
    boolean eglTerminate(EGLDisplay a0);
    boolean eglWaitGL();
    boolean eglWaitNative(int a0, Object a1);
}

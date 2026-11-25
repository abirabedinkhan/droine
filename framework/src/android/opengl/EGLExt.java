package android.opengl;

public class EGLExt {
    public static final int EGL_CONTEXT_MAJOR_VERSION_KHR = 0x3098, EGL_CONTEXT_MINOR_VERSION_KHR = 0x30FB, EGL_CONTEXT_FLAGS_KHR = 0x30FC, EGL_OPENGL_ES3_BIT_KHR = 0x40, EGL_RECORDABLE_ANDROID = 0x3142;
    public static boolean eglPresentationTimeANDROID(EGLDisplay d, EGLSurface s, long t) { if (s != null && s.s != null) s.s.time = t; return true; }
}

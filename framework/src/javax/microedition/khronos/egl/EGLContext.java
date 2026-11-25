package javax.microedition.khronos.egl;

/** There is no OpenGL: every request fails as on a device without a working driver. */
public abstract class EGLContext {
    private static final EGL NONE = new NoEgl();
    public static EGL getEGL() { return NONE; }
    public abstract javax.microedition.khronos.opengles.GL getGL();
}

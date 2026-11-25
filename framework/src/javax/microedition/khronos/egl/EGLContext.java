package javax.microedition.khronos.egl;

public abstract class EGLContext {
    private static final EGL EGL = new EglImpl();
    public static EGL getEGL() { return EGL; }
    public abstract javax.microedition.khronos.opengles.GL getGL();
}

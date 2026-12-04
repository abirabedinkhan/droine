package android.opengl;

import dev.droine.host.Gl;

/** OpenGL ES 1.0: only what apps use to ask about the driver. ES 2 and 3 are in GLES20 and GLES30. */
public class GLES10 {
    public static final int GL_VENDOR = 0x1F00, GL_RENDERER = 0x1F01, GL_VERSION = 0x1F02, GL_EXTENSIONS = 0x1F03;
    public static final int GL_MAX_TEXTURE_SIZE = 0x0D33, GL_NO_ERROR = 0;
    public GLES10() {}
    public static String glGetString(int name) { return Gl.text(Gl.call("glGetString", 0, name)); }
    public static void glGetIntegerv(int name, int[] v, int at) { GLES20.glGetIntegerv(name, v, at); }
    public static void glGetIntegerv(int name, java.nio.IntBuffer v) { GLES20.glGetIntegerv(name, v); }
    public static int glGetError() { return GLES20.glGetError(); }
}

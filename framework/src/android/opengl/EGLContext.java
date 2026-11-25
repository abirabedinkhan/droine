package android.opengl;

public class EGLContext extends EGLObjectHandle {
    final dev.droine.host.Gl.Ctx c;
    EGLContext(dev.droine.host.Gl.Ctx c) { this.c = c; }
}

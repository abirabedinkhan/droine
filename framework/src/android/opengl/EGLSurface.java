package android.opengl;

public class EGLSurface extends EGLObjectHandle {
    final dev.droine.host.Gl.Surf s;
    EGLSurface(dev.droine.host.Gl.Surf s) { this.s = s; }
}

package android.opengl;

public abstract class EGLObjectHandle {
    private static int next = 1;
    private final int id;
    EGLObjectHandle() { synchronized (EGLObjectHandle.class) { id = next++; } }
    public int getHandle() { return id; }
    public long getNativeHandle() { return id; }
}

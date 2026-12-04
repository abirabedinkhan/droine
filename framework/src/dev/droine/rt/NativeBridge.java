package dev.droine.rt;

import java.io.File;
import java.util.concurrent.ConcurrentHashMap;

/** Target of rewritten native methods and System.loadLibrary calls. */
public final class NativeBridge {
    private static final ConcurrentHashMap<String, Long> CACHE = new ConcurrentHashMap<>();
    private NativeBridge() {}
    private static native String load0(String path);
    private static native long find0(String cls, String name, String sig);
    private static native int pollLooper0();
    private static native long callJ0(long f, String sig, Object self, long[] p, Object[] r);
    private static native Object callL0(long f, String sig, Object self, long[] p, Object[] r);

    private static native int readFd0(int fd, byte[] b, int off, int len);
    private static native int writeFd0(int fd, byte[] b, int off, int len);
    private static native void closeFd0(int fd);
    private static native void glCurrent0(long ctx, long surface, int fbo, int w, int h);
    /** Tells native EGL what Java's EGL14 made current on this thread (ctx 0 for nothing). */
    public static void glCurrent(long ctx, long surface, int fbo, int w, int h) { glCurrent0(ctx, surface, fbo, w, h); }
    /** Reads from a descriptor that native code made: the count, -1 at the end, or minus an errno. */
    public static int readFd(int fd, byte[] b, int off, int len) { return loaded ? readFd0(fd, b, off, len) : -9; }
    /** Writes to a descriptor that native code made: the count or minus an errno. */
    public static int writeFd(int fd, byte[] b, int off, int len) { return loaded ? writeFd0(fd, b, off, len) : -9; }
    public static void closeFd(int fd) { if (loaded) closeFd0(fd); }

    private static volatile boolean loaded;
    /** Runs native callbacks for descriptors that this thread's loop watches; returns how many it watches. */
    public static int pollLooper() { return loaded ? pollLooper0() : 0; }
    public static void loadLibrary(String name) {
        load(new File(System.getProperty("droine.lib"), "lib" + name + ".so").getPath());
    }
    public static void load(String path) {
        // Files of the app's own data directory, where apps unpack libraries, or of the APK by name.
        File f = new File(path);
        if (!inside(f, System.getProperty("droine.data")) || !f.exists()) f = new File(System.getProperty("droine.lib"), f.getName());
        if (!f.exists()) throw new UnsatisfiedLinkError("library not found: " + f.getName());
        loaded = true;
        String e = load0(f.getPath());
        if (e != null) throw new UnsatisfiedLinkError(e);
    }
    /** True if the app may record. */
    /** Native windows: width << 32 | height of a surface's sink, 0 without one. */
    public static long surfaceSize(android.view.Surface s) {
        dev.droine.host.Gl.Sink k = s == null ? null : s.hostSink();
        return k == null ? 0 : (long) k.width() << 32 | (k.height() & 0xffffffffL);
    }
    /** Native windows: shows a posted buffer (ARGB, top row first). False once the surface is gone. */
    public static boolean surfacePost(android.view.Surface s, int[] px, int w, int h) {
        dev.droine.host.Gl.Sink k = s == null ? null : s.hostSink();
        if (k == null) return false;
        k.frame(px, w, h, System.nanoTime());
        return true;
    }
    public static boolean microphone() { return android.app.Permissions.check("android.permission.RECORD_AUDIO") == 0; }
    private static boolean inside(File f, String dir) {
        try {
            return f.getCanonicalFile().toPath().startsWith(new File(dir).getCanonicalFile().toPath());
        } catch (java.io.IOException e) {
            return false;
        }
    }
    public static String mapLibraryName(String name) { if (name == null) throw new NullPointerException(); return "lib" + name + ".so"; }
    public static void loadLibrary(Runtime r, String name) { loadLibrary(name); }
    public static void load(Runtime r, String path) { load(path); }

    /** JNI FindClass, without running the static initialiser. */
    public static Class<?> findClass(String name) {
        try {
            return Class.forName(name.replace('/', '.'), false, NativeBridge.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw (NoClassDefFoundError) new NoClassDefFoundError(name).initCause(e);
        }
    }

    /** ClassLoader.loadClass for native code; as on Android, it also gives array classes. */
    public static Class<?> loadClass(ClassLoader l, String name) throws ClassNotFoundException {
        return name.startsWith("[") ? Class.forName(name.replace('/', '.'), false, l) : l.loadClass(name);
    }

    private static long find(String cls, String name, String sig) {
        String k = cls + "." + name + sig;
        Long f = CACHE.get(k);
        if (f != null) return f;
        long a = find0(cls, name, sig);
        if (a == 0) throw new UnsatisfiedLinkError("No implementation found for " + k);
        CACHE.put(k, a);
        return a;
    }
    /** Calls a method with a primitive or void result; returns its raw bits. */
    public static long callJ(String cls, String name, String sig, Object self, long[] p, Object[] r) { return callJ0(find(cls, name, sig), sig, self, p, r); }
    /** Calls a method with a reference result. */
    public static Object callL(String cls, String name, String sig, Object self, long[] p, Object[] r) { return callL0(find(cls, name, sig), sig, self, p, r); }
}

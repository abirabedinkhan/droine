package dev.droine.rt;

import java.io.File;
import java.util.concurrent.ConcurrentHashMap;

/** Target of rewritten native methods and System.loadLibrary calls. */
public final class NativeBridge {
    private static final ConcurrentHashMap<String, Long> CACHE = new ConcurrentHashMap<>();
    private NativeBridge() {}
    private static native String load0(String path);
    private static native long find0(String cls, String name, String sig);
    private static native long callJ0(long f, String sig, Object self, long[] p, Object[] r);
    private static native Object callL0(long f, String sig, Object self, long[] p, Object[] r);

    public static void loadLibrary(String name) {
        load(new File(System.getProperty("droine.lib"), "lib" + name + ".so").getPath());
    }
    public static void load(String path) {
        // Apps may build paths from ApplicationInfo.nativeLibraryDir; only its files are loadable.
        File f = new File(System.getProperty("droine.lib"), new File(path).getName());
        if (!f.exists()) throw new UnsatisfiedLinkError("library not found: " + f.getName());
        String e = load0(f.getPath());
        if (e != null) throw new UnsatisfiedLinkError(e);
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

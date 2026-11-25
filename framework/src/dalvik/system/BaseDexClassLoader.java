package dalvik.system;

import java.io.File;
import java.nio.ByteBuffer;

/** A class loader for code that did not come with the app. Droine translates apps before they run, so such classes are not found. */
public class BaseDexClassLoader extends ClassLoader {
    private final String path, libs;
    public BaseDexClassLoader(String dex, File opt, String lib, ClassLoader parent) { this(dex, opt, lib, parent, false); }
    public BaseDexClassLoader(String dex, File opt, String lib, ClassLoader parent, boolean trusted) {
        super(parent);
        path = dex;
        libs = lib;
        android.util.Log.w("droine", "code loaded at run time is not translated: " + (dex == null ? "in memory" : new File(dex).getName()));
    }
    public BaseDexClassLoader(ByteBuffer[] b, String lib, ClassLoader parent) { this(null, null, lib, parent); }
    @Override protected Class<?> findClass(String n) throws ClassNotFoundException { throw new ClassNotFoundException("Didn't find class \"" + n + "\": code loaded at run time is not supported"); }
    @Override public String findLibrary(String n) {
        if (libs != null) for (String d : libs.split(File.pathSeparator)) { File f = new File(d, "lib" + n + ".so"); if (f.exists()) return f.getPath(); }
        return null;
    }
    public String getLdLibraryPath() { return libs == null ? "" : libs; }
    @Override public String toString() { return getClass().getName() + "[" + path + "]"; }
}

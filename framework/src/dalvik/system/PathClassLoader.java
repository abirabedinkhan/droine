package dalvik.system;

public class PathClassLoader extends BaseDexClassLoader {
    public PathClassLoader(String dex, ClassLoader parent) { super(dex, null, null, parent); }
    public PathClassLoader(String dex, String lib, ClassLoader parent) { super(dex, null, lib, parent); }
}

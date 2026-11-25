package dalvik.system;

public final class DelegateLastClassLoader extends PathClassLoader {
    public DelegateLastClassLoader(String dex, ClassLoader parent) { super(dex, null, parent); }
    public DelegateLastClassLoader(String dex, String lib, ClassLoader parent) { super(dex, lib, parent); }
}

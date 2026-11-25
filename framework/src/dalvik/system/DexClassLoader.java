package dalvik.system;

public class DexClassLoader extends BaseDexClassLoader {
    public DexClassLoader(String dex, String opt, String lib, ClassLoader parent) { super(dex, null, lib, parent); }
}

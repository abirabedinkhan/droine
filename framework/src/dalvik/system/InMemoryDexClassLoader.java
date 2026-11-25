package dalvik.system;

import java.nio.ByteBuffer;

public final class InMemoryDexClassLoader extends BaseDexClassLoader {
    public InMemoryDexClassLoader(ByteBuffer b, ClassLoader parent) { super(new ByteBuffer[] {b}, null, parent); }
    public InMemoryDexClassLoader(ByteBuffer[] b, ClassLoader parent) { super(b, null, parent); }
    public InMemoryDexClassLoader(ByteBuffer[] b, String lib, ClassLoader parent) { super(b, lib, parent); }
}

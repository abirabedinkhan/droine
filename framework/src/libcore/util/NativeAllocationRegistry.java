package libcore.util;

/** Objects of copied classes own no native memory. */
public class NativeAllocationRegistry {
    public interface Allocator { long allocate(); }
    public NativeAllocationRegistry(ClassLoader l, long free, long size) {}
    public static NativeAllocationRegistry createNonmalloced(ClassLoader l, long free, long size) { return new NativeAllocationRegistry(l, free, size); }
    public static NativeAllocationRegistry createMalloced(ClassLoader l, long free, long size) { return new NativeAllocationRegistry(l, free, size); }
    public static NativeAllocationRegistry createMalloced(ClassLoader l, long free) { return new NativeAllocationRegistry(l, free, 0); }
    public Runnable registerNativeAllocation(Object o, long p) { return () -> {}; }
    public static void applyFreeFunction(long free, long p) {}
}

package dalvik.system;

/** The array helpers of Android's runtime; heap tuning is left to the JVM. */
public final class VMRuntime {
    private static final VMRuntime INSTANCE = new VMRuntime();
    private VMRuntime() {}
    public static VMRuntime getRuntime() { return INSTANCE; }
    public Object newUnpaddedArray(Class<?> c, int n) { return java.lang.reflect.Array.newInstance(c, n); }
    public Object newNonMovableArray(Class<?> c, int n) { return java.lang.reflect.Array.newInstance(c, n); }
    public boolean is64Bit() { return true; }
    public String vmInstructionSet() { return "arm64"; }
    public String vmVersion() { return "2.1.0"; }
    public int getTargetSdkVersion() { return Integer.getInteger("droine.targetSdk", 34); }
    public static boolean is64BitAbi(String a) { return a.contains("64"); }
    public static String getCurrentInstructionSet() { return "arm64"; }
}

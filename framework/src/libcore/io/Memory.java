package libcore.io;

import sun.misc.Unsafe;

/** Raw memory access, as protobuf and others use it through reflection or directly. */
public final class Memory {
    private static final Unsafe U = unsafe();
    private Memory() {}
    private static Unsafe unsafe() {
        try {
            var f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            return (Unsafe) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
    public static byte peekByte(long a) { return U.getByte(a); }
    public static int peekInt(long a, boolean swap) { int v = U.getInt(a); return swap ? Integer.reverseBytes(v) : v; }
    public static long peekLong(long a, boolean swap) { long v = U.getLong(a); return swap ? Long.reverseBytes(v) : v; }
    public static short peekShort(long a, boolean swap) { short v = U.getShort(a); return swap ? Short.reverseBytes(v) : v; }
    public static void pokeByte(long a, byte v) { U.putByte(a, v); }
    public static void pokeInt(long a, int v, boolean swap) { U.putInt(a, swap ? Integer.reverseBytes(v) : v); }
    public static void pokeLong(long a, long v, boolean swap) { U.putLong(a, swap ? Long.reverseBytes(v) : v); }
    public static void pokeShort(long a, short v, boolean swap) { U.putShort(a, swap ? Short.reverseBytes(v) : v); }
    public static void peekByteArray(long a, byte[] d, int o, int n) { U.copyMemory(null, a, d, Unsafe.ARRAY_BYTE_BASE_OFFSET + o, n); }
    public static void pokeByteArray(long a, byte[] s, int o, int n) { U.copyMemory(s, Unsafe.ARRAY_BYTE_BASE_OFFSET + o, null, a, n); }
}

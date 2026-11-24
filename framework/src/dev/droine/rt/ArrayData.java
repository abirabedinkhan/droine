package dev.droine.rt;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Support for fill-array-data. */
public final class ArrayData {
    private ArrayData() {}

    /** Copies little-endian elements from Latin-1 text into {@code array} at {@code at}. */
    public static void fill(Object array, String data, int at, int width) {
        ByteBuffer b = ByteBuffer.wrap(data.getBytes(StandardCharsets.ISO_8859_1));
        b.order(ByteOrder.LITTLE_ENDIAN);
        int n = data.length() / width;
        for (int i = at; i < at + n; i++) {
            if (array instanceof int[] a) a[i] = b.getInt();
            else if (array instanceof byte[] a) a[i] = b.get();
            else if (array instanceof char[] a) a[i] = b.getChar();
            else if (array instanceof short[] a) a[i] = b.getShort();
            else if (array instanceof boolean[] a) a[i] = b.get() != 0;
            else if (array instanceof float[] a) a[i] = b.getFloat();
            else if (array instanceof long[] a) a[i] = b.getLong();
            else if (array instanceof double[] a) a[i] = b.getDouble();
            else throw new NullPointerException("array");
        }
    }
}

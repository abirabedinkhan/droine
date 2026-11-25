package android.media;

import dev.droine.host.Native;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Host helper: sample formats and decoded files. */
final class Pcm {
    final int rate, channels;
    final short[] data;
    private Pcm(int r, int c, short[] d) { rate = r; channels = c; data = d; }
    static Pcm decode(byte[] file) {
        short[] s = Native.decodeSound(file);
        return s == null ? null : new Pcm(s[0] << 15 | s[1], s[2], java.util.Arrays.copyOfRange(s, 3, s.length));
    }
    int frames() { return data.length / channels; }
    /** Bytes of a sample. */
    static int size(int encoding) {
        switch (encoding) {
            case AudioFormat.ENCODING_PCM_8BIT: return 1;
            case AudioFormat.ENCODING_DEFAULT: case AudioFormat.ENCODING_PCM_16BIT: return 2;
            case AudioFormat.ENCODING_PCM_24BIT_PACKED: return 3;
            case AudioFormat.ENCODING_PCM_FLOAT: case AudioFormat.ENCODING_PCM_32BIT: return 4;
            default: return 0;
        }
    }
    static short[] shorts(ByteBuffer b, int bytes, int encoding) {
        int z = size(encoding);
        short[] o = new short[bytes / z];
        ByteBuffer s = b.slice().order(ByteOrder.nativeOrder());
        for (int i = 0; i < o.length; i++) {
            if (z == 1) o[i] = (short) ((s.get() & 255) - 128 << 8);
            else if (z == 2) o[i] = s.getShort();
            else if (z == 3) { s.get(); o[i] = s.getShort(); }
            else if (encoding == AudioFormat.ENCODING_PCM_FLOAT) o[i] = (short) (Math.max(-1, Math.min(1, s.getFloat())) * 32767);
            else o[i] = (short) (s.getInt() >> 16);
        }
        return o;
    }
    static void put(short[] v, int n, ByteBuffer to, int encoding) {
        for (int i = 0; i < n; i++) {
            if (encoding == AudioFormat.ENCODING_PCM_8BIT) to.put((byte) ((v[i] >> 8) + 128));
            else if (encoding == AudioFormat.ENCODING_PCM_FLOAT) to.putFloat(v[i] / 32768f);
            else if (encoding == AudioFormat.ENCODING_PCM_24BIT_PACKED) to.put((byte) 0).putShort(v[i]);
            else if (encoding == AudioFormat.ENCODING_PCM_32BIT) to.putInt(v[i] << 16);
            else to.putShort(v[i]);
        }
    }
}

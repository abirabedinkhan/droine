package dev.droine.rt;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.security.SecureRandom;

/**
 * FileInputStream of apps: the translator creates it in place of the JDK's for paths. Linux
 * devices without a Windows file behind them are served here: /dev/urandom and /dev/random give
 * random bytes, /dev/null nothing.
 */
public final class AndroidFileInputStream extends FileInputStream {
    private final SecureRandom random;
    /** Content of a virtual /proc or /sys file, or null. */
    private final java.io.ByteArrayInputStream text;

    public AndroidFileInputStream(String path) throws FileNotFoundException {
        super(windows(path));
        random = isRandom(path) ? new SecureRandom() : null;
        String v = Proc.read(unix(path));
        text = v == null ? null : new java.io.ByteArrayInputStream(v.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    public AndroidFileInputStream(File f) throws FileNotFoundException { this(f == null ? null : f.getPath()); }

    private static String unix(String p) { return p == null ? null : p.replace('\\', '/'); }
    private static boolean isRandom(String p) { String u = unix(p); return "/dev/urandom".equals(u) || "/dev/random".equals(u); }
    private static String windows(String p) throws FileNotFoundException {
        if (p == null) throw new NullPointerException();
        String u = unix(p);
        if (isRandom(p) || "/dev/null".equals(u) || "/dev/zero".equals(u)) return "NUL";
        if (u.startsWith("/proc/") || u.startsWith("/sys/")) {
            if (Proc.read(u) == null) throw new FileNotFoundException(p + ": open failed: ENOENT (No such file or directory)");
            return "NUL";
        }
        return Storage.windows(p);
    }

    @Override public int read() throws java.io.IOException {
        if (text != null) return text.read();
        if (random == null) return super.read();
        byte[] b = new byte[1];
        random.nextBytes(b);
        return b[0] & 0xff;
    }
    @Override public int read(byte[] b) throws java.io.IOException { return read(b, 0, b.length); }
    @Override public int read(byte[] b, int off, int len) throws java.io.IOException {
        if (text != null) return text.read(b, off, len);
        if (random == null) return super.read(b, off, len);
        java.util.Objects.checkFromIndexSize(off, len, b.length);
        byte[] r = new byte[len];
        random.nextBytes(r);
        System.arraycopy(r, 0, b, off, len);
        return len;
    }
    @Override public byte[] readAllBytes() throws java.io.IOException { return text != null ? text.readAllBytes() : super.readAllBytes(); }
    @Override public byte[] readNBytes(int len) throws java.io.IOException {
        if (text != null) return text.readNBytes(len);
        if (random == null) return super.readNBytes(len);
        byte[] r = new byte[len];
        random.nextBytes(r);
        return r;
    }
    @Override public int readNBytes(byte[] b, int off, int len) throws java.io.IOException { return text != null ? text.readNBytes(b, off, len) : random == null ? super.readNBytes(b, off, len) : read(b, off, len); }
    @Override public long skip(long n) throws java.io.IOException { return text != null ? text.skip(n) : random == null ? super.skip(n) : Math.max(0, n); }
    @Override public int available() throws java.io.IOException { return text != null ? text.available() : random == null ? super.available() : Integer.MAX_VALUE; }
}

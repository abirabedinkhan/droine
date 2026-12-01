package dev.droine.rt;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.CharBuffer;

/** FileReader of apps: Linux device and system files (/dev, /proc, /sys) read through AndroidFileInputStream. */
public final class AndroidFileReader extends FileReader {
    private final Reader v;

    public AndroidFileReader(String p) throws FileNotFoundException {
        super(virtual(p) ? "NUL" : Storage.windows(p));
        v = virtual(p) ? new InputStreamReader(new AndroidFileInputStream(p), java.nio.charset.StandardCharsets.UTF_8) : null;
    }
    public AndroidFileReader(File f) throws FileNotFoundException { this(f.getPath()); }

    private static boolean virtual(String p) {
        String u = p == null ? "" : p.replace('\\', '/');
        return u.startsWith("/proc/") || u.startsWith("/sys/") || u.startsWith("/dev/");
    }
    @Override public int read() throws IOException { return v != null ? v.read() : super.read(); }
    @Override public int read(char[] b, int off, int len) throws IOException { return v != null ? v.read(b, off, len) : super.read(b, off, len); }
    @Override public int read(char[] b) throws IOException { return read(b, 0, b.length); }
    @Override public int read(CharBuffer b) throws IOException { return v != null ? v.read(b) : super.read(b); }
    @Override public boolean ready() throws IOException { return v != null ? v.ready() : super.ready(); }
    @Override public long skip(long n) throws IOException { return v != null ? v.skip(n) : super.skip(n); }
    @Override public void close() throws IOException { if (v != null) v.close(); super.close(); }
}

package dev.droine.rt;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.RandomAccessFile;

/**
 * RandomAccessFile of apps: the translator creates it in place of the JDK's, so that /proc and
 * /sys files (as {@link Proc} serves them), Linux devices and Android paths open as they do
 * through the other file classes.
 */
public final class AndroidRandomAccessFile extends RandomAccessFile {
    public AndroidRandomAccessFile(String path, String mode) throws FileNotFoundException { super(windows(path, mode), mode); }
    public AndroidRandomAccessFile(File f, String mode) throws FileNotFoundException { this(f == null ? null : f.getPath(), mode); }

    private static String windows(String p, String mode) throws FileNotFoundException {
        if (p == null) throw new NullPointerException();
        String u = p.replace('\\', '/');
        if (u.equals("/dev/null") || u.equals("/dev/zero")) return "NUL";
        if (u.startsWith("/proc/") || u.startsWith("/sys/")) {
            String v = Proc.read(u);
            if (v == null) throw new FileNotFoundException(p + ": open failed: ENOENT (No such file or directory)");
            if (!"r".equals(mode)) throw new FileNotFoundException(p + ": open failed: EACCES (Permission denied)");
            // A snapshot of the virtual file, as reading the real one gives.
            try {
                File t = File.createTempFile("droine-proc", ".txt");
                t.deleteOnExit();
                java.nio.file.Files.writeString(t.toPath(), v);
                return t.getPath();
            } catch (java.io.IOException e) {
                throw new FileNotFoundException(p + ": " + e.getMessage());
            }
        }
        return Storage.windows(p);
    }
}

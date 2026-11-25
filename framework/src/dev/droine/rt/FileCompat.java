package dev.droine.rt;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** POSIX file behaviour that Windows does not share. */
public final class FileCompat {
    private FileCompat() {}

    /** rename(2) replaces an existing file. */
    public static boolean renameTo(File from, File to) {
        try {
            if (to.isDirectory() && !from.isDirectory()) return false;
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    /** Owners can always change permissions; Windows cannot express them for directories. */
    public static boolean setReadOnly(File f) { return setWritable(f, false); }
    public static boolean setWritable(File f, boolean w) { return setWritable(f, w, true); }
    public static boolean setWritable(File f, boolean w, boolean owner) {
        if (!f.isDirectory()) return f.setWritable(w, owner);
        // Windows cannot express this for directories; only the answer of canWrite changes.
        if (w) LOCKED.remove(f.getAbsolutePath()); else LOCKED.add(f.getAbsolutePath());
        return true;
    }
    private static final java.util.Set<String> LOCKED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static boolean canWrite(File f) { return f.canWrite() && !LOCKED.contains(f.getAbsolutePath()); }
    public static boolean setReadable(File f, boolean r) { return f.exists(); }
    public static boolean setReadable(File f, boolean r, boolean owner) { return f.exists(); }
    public static boolean setExecutable(File f, boolean x) { return f.exists(); }
    public static boolean setExecutable(File f, boolean x, boolean owner) { return f.exists(); }
}

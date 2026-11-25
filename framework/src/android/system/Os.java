package android.system;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

/** System calls that Java can answer. */
public final class Os {
    private Os() {}
    private static ErrnoException err(String f, int e) { return new ErrnoException(f, e); }
    public static long sysconf(int name) {
        return switch (name) {
            case 6 -> 100;
            case 39, 40 -> 4096;
            case 96, 97 -> Runtime.getRuntime().availableProcessors();
            // The heap may use a quarter of the memory.
            case 98 -> Runtime.getRuntime().maxMemory() / 1024;
            case 99 -> Runtime.getRuntime().maxMemory() / 4096;
            default -> -1;
        };
    }
    public static int getpid() { return android.os.Process.myPid(); }
    public static int gettid() { return android.os.Process.myTid(); }
    public static int getuid() { return android.os.Process.myUid(); }
    public static int geteuid() { return getuid(); }
    public static int getgid() { return getuid(); }
    public static int getppid() { return 1; }
    public static String getenv(String n) { return System.getenv(n); }
    public static String strerror(int e) { return OsConstants.errnoName(e); }
    public static boolean access(String p, int mode) throws ErrnoException {
        File f = new File(p);
        if (!f.exists()) throw err("access", OsConstants.ENOENT);
        if ((mode & 4) != 0 && !f.canRead() || (mode & 2) != 0 && !f.canWrite()) throw err("access", OsConstants.EACCES);
        return true;
    }
    public static StructStat stat(String p) throws ErrnoException {
        try {
            BasicFileAttributes a = Files.readAttributes(Path.of(p), BasicFileAttributes.class);
            int mode = (a.isDirectory() ? 0040000 : a.isSymbolicLink() ? 0120000 : 0100000) | (a.isDirectory() ? 0700 : 0600);
            long s = 1000;
            return new StructStat(1, Integer.toUnsignedLong(p.hashCode()), mode, 1, getuid(), getuid(), 0, a.size(), a.lastAccessTime().toMillis() / s, a.lastModifiedTime().toMillis() / s, a.lastModifiedTime().toMillis() / s, 4096, (a.size() + 511) / 512);
        } catch (NoSuchFileException | InvalidPathException e) {
            throw err("stat", OsConstants.ENOENT);
        } catch (IOException e) {
            throw err("stat", OsConstants.EIO);
        }
    }
    public static StructStat lstat(String p) throws ErrnoException { return stat(p); }
    public static void mkdir(String p, int mode) throws ErrnoException {
        File f = new File(p);
        if (f.exists()) throw err("mkdir", OsConstants.EEXIST);
        if (!f.mkdir()) throw err("mkdir", OsConstants.ENOENT);
    }
    public static void remove(String p) throws ErrnoException {
        File f = new File(p);
        if (!f.exists()) throw err("remove", OsConstants.ENOENT);
        if (!f.delete()) throw err("remove", OsConstants.EACCES);
    }
    public static void unlink(String p) throws ErrnoException { remove(p); }
    public static void rename(String a, String b) throws ErrnoException {
        try {
            Files.move(Path.of(a), Path.of(b), StandardCopyOption.REPLACE_EXISTING);
        } catch (NoSuchFileException e) {
            throw err("rename", OsConstants.ENOENT);
        } catch (IOException e) {
            throw err("rename", OsConstants.EACCES);
        }
    }
    public static void chmod(String p, int mode) {}
    public static StructUtsname uname() { return new StructUtsname("Linux", "localhost", "6.1.0-droine", "#1", "aarch64"); }
}

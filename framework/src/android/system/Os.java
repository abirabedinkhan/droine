package android.system;

import dev.droine.rt.Storage;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Map;

/** System calls that Java can answer. Android paths are taken as Droine places them on Windows. */
public final class Os {
    private Os() {}
    private static ErrnoException err(String f, int e) { return new ErrnoException(f, e); }
    private static String w(String p) { return Storage.windows(p); }
    private static Path path(String f, String p) throws ErrnoException {
        if (p == null) throw new NullPointerException("path == null");
        try { return Path.of(w(p)); } catch (InvalidPathException e) { throw err(f, OsConstants.ENOENT); }
    }
    private static ErrnoException io(String f, IOException e) {
        if (e instanceof NoSuchFileException) return err(f, OsConstants.ENOENT);
        if (e instanceof FileAlreadyExistsException) return err(f, OsConstants.EEXIST);
        if (e instanceof DirectoryNotEmptyException) return err(f, OsConstants.ENOTEMPTY);
        if (e instanceof NotDirectoryException) return err(f, OsConstants.ENOTDIR);
        if (e instanceof AccessDeniedException) return err(f, OsConstants.EACCES);
        return err(f, OsConstants.EIO);
    }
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
    public static int getegid() { return getuid(); }
    public static int getppid() { return 1; }
    public static int getpgid(int pid) { return pid == 0 ? getpid() : pid; }
    public static int umask(int mask) { return 077; }
    public static String getenv(String n) { String v = ENV.get(n); return v != null || ENV.containsKey(n) ? v : System.getenv(n); }
    private static final Map<String, String> ENV = new java.util.concurrent.ConcurrentHashMap<>();
    public static void setenv(String n, String v, boolean overwrite) throws ErrnoException {
        if (n == null || n.isEmpty() || n.indexOf('=') >= 0) throw err("setenv", OsConstants.EINVAL);
        if (overwrite || getenv(n) == null) ENV.put(n, v);
    }
    public static void unsetenv(String n) throws ErrnoException {
        if (n == null || n.isEmpty() || n.indexOf('=') >= 0) throw err("unsetenv", OsConstants.EINVAL);
        ENV.remove(n);
    }
    public static String[] environ() {
        Map<String, String> m = new java.util.TreeMap<>(System.getenv());
        m.putAll(ENV);
        return m.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toArray(String[]::new);
    }
    public static String strerror(int e) { return OsConstants.errnoName(e); }
    public static boolean access(String p, int mode) throws ErrnoException {
        File f = new File(w(p));
        if (!f.exists()) throw err("access", OsConstants.ENOENT);
        if ((mode & 4) != 0 && !f.canRead() || (mode & 2) != 0 && !f.canWrite()) throw err("access", OsConstants.EACCES);
        return true;
    }
    private static StructStat stat(String f, String p, LinkOption... o) throws ErrnoException {
        Path q = path(f, p);
        try {
            BasicFileAttributes a = Files.readAttributes(q, BasicFileAttributes.class, o);
            boolean dir = a.isDirectory(), link = a.isSymbolicLink();
            int mode = (dir ? OsConstants.S_IFDIR : link ? OsConstants.S_IFLNK : OsConstants.S_IFREG) | (dir || link ? 0700 : 0600);
            if (!dir && !link && executable(q)) mode |= 0100;
            long s = 1000;
            Object key = a.fileKey();
            long ino = key != null ? Integer.toUnsignedLong(key.hashCode()) : Integer.toUnsignedLong(q.toAbsolutePath().normalize().toString().hashCode());
            return new StructStat(1, ino, mode, 1, getuid(), getuid(), 0, a.size(), a.lastAccessTime().toMillis() / s, a.lastModifiedTime().toMillis() / s, a.lastModifiedTime().toMillis() / s, 4096, (a.size() + 511) / 512);
        } catch (IOException e) {
            throw io(f, e);
        }
    }
    /** Windows has no execute bit; Droine keeps the ones chmod set, and folders of programs have it. */
    private static boolean executable(Path q) {
        String n = q.toAbsolutePath().normalize().toString();
        synchronized (EXEC) { if (EXEC.contains(n)) return true; }
        Path parent = q.getParent();
        String d = parent == null || parent.getFileName() == null ? "" : parent.getFileName().toString();
        return d.equals("bin") || d.equals("libexec") || d.equals("xbin");
    }
    private static final java.util.Set<String> EXEC = new java.util.HashSet<>();
    public static StructStat stat(String p) throws ErrnoException { return stat("stat", p); }
    public static StructStat lstat(String p) throws ErrnoException { return stat("lstat", p, LinkOption.NOFOLLOW_LINKS); }
    public static void mkdir(String p, int mode) throws ErrnoException {
        File f = new File(w(p));
        if (f.exists()) throw err("mkdir", OsConstants.EEXIST);
        if (!f.mkdir()) throw err("mkdir", OsConstants.ENOENT);
    }
    public static void rmdir(String p) throws ErrnoException {
        Path q = path("rmdir", p);
        if (!Files.isDirectory(q, LinkOption.NOFOLLOW_LINKS)) throw err("rmdir", Files.exists(q, LinkOption.NOFOLLOW_LINKS) ? OsConstants.ENOTDIR : OsConstants.ENOENT);
        try { Files.delete(q); } catch (IOException e) { throw io("rmdir", e); }
    }
    public static void remove(String p) throws ErrnoException {
        Path q = path("remove", p);
        try { Files.delete(q); } catch (IOException e) { throw io("remove", e); }
    }
    public static void unlink(String p) throws ErrnoException {
        Path q = path("unlink", p);
        if (Files.isDirectory(q, LinkOption.NOFOLLOW_LINKS)) throw err("unlink", OsConstants.EISDIR);
        try { Files.delete(q); } catch (IOException e) { throw io("unlink", e); }
    }
    public static void rename(String a, String b) throws ErrnoException {
        try {
            Files.move(path("rename", a), path("rename", b), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw io("rename", e);
        }
    }
    public static void chmod(String p, int mode) throws ErrnoException {
        Path q = path("chmod", p);
        if (!Files.exists(q)) throw err("chmod", OsConstants.ENOENT);
        String n = q.toAbsolutePath().normalize().toString();
        synchronized (EXEC) { if ((mode & 0111) != 0) EXEC.add(n); else EXEC.remove(n); }
    }
    public static void fchmod(java.io.FileDescriptor fd, int mode) {}
    public static void chown(String p, int uid, int gid) throws ErrnoException { if (!Files.exists(path("chown", p))) throw err("chown", OsConstants.ENOENT); }
    public static void lchown(String p, int uid, int gid) throws ErrnoException { if (!Files.exists(path("lchown", p), LinkOption.NOFOLLOW_LINKS)) throw err("lchown", OsConstants.ENOENT); }
    public static void link(String a, String b) throws ErrnoException {
        try { Files.createLink(path("link", b), path("link", a)); } catch (IOException e) { throw io("link", e); }
    }

    /** Links whose target did not exist yet, made when it does: link path to target path. */
    private static final Map<Path, Path> PENDING = new java.util.LinkedHashMap<>();
    /**
     * A symbolic link. Windows makes them only for administrators or in developer mode; otherwise
     * a file target is hard linked and a folder copied, which reads the same.
     */
    public static void symlink(String target, String link) throws ErrnoException {
        Path l = path("symlink", link);
        if (Files.exists(l, LinkOption.NOFOLLOW_LINKS)) throw err("symlink", OsConstants.EEXIST);
        if (l.getParent() != null && !Files.isDirectory(l.getParent())) throw err("symlink", OsConstants.ENOENT);
        boolean absolute = target.startsWith("/");
        Path t = absolute ? path("symlink", target) : Path.of(target.replace('/', File.separatorChar));
        try {
            Files.createSymbolicLink(l, t);
            return;
        } catch (UnsupportedOperationException | IOException e) {
            if (e instanceof FileAlreadyExistsException) throw err("symlink", OsConstants.EEXIST);
        }
        Path resolved = absolute ? t : l.resolveSibling(t).normalize();
        synchronized (PENDING) {
            if (!Files.exists(resolved)) { PENDING.put(l, resolved); return; }
            copyLink(resolved, l);
            // Links waiting for this one.
            for (boolean more = true; more; ) {
                more = false;
                for (var it = PENDING.entrySet().iterator(); it.hasNext(); ) {
                    var e = it.next();
                    if (!Files.exists(e.getValue())) continue;
                    it.remove();
                    try { copyLink(e.getValue(), e.getKey()); more = true; } catch (ErrnoException x) { /* stays dangling */ }
                }
            }
        }
    }
    private static void copyLink(Path target, Path link) throws ErrnoException {
        try {
            if (Files.isDirectory(target)) {
                try (var s = Files.walk(target)) {
                    for (Path p : (Iterable<Path>) s::iterator) {
                        Path to = link.resolve(target.relativize(p).toString());
                        if (Files.isDirectory(p)) Files.createDirectories(to); else Files.copy(p, to, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            } else {
                try { Files.createLink(link, target); } catch (IOException | UnsupportedOperationException e) { Files.copy(target, link); }
                String n = target.toAbsolutePath().normalize().toString();
                synchronized (EXEC) { if (EXEC.contains(n)) EXEC.add(link.toAbsolutePath().normalize().toString()); }
            }
        } catch (IOException e) {
            throw io("symlink", e);
        }
    }
    public static String readlink(String p) throws ErrnoException {
        Path q = path("readlink", p);
        if (!Files.isSymbolicLink(q)) throw err("readlink", Files.exists(q, LinkOption.NOFOLLOW_LINKS) ? OsConstants.EINVAL : OsConstants.ENOENT);
        try { return Files.readSymbolicLink(q).toString().replace(File.separatorChar, '/'); } catch (IOException e) { throw io("readlink", e); }
    }
    public static String realpath(String p) throws ErrnoException {
        try { return path("realpath", p).toRealPath().toString(); } catch (IOException e) { throw io("realpath", e); }
    }
    public static void kill(int pid, int signal) throws ErrnoException {
        if (pid == getpid() || pid == 0) {
            if (signal == 0) return;
            if (signal == OsConstants.SIGKILL || signal == OsConstants.SIGTERM) Runtime.getRuntime().halt(128 + signal);
            return;
        }
        if (pid < 0) throw err("kill", OsConstants.ESRCH);
        ProcessHandle h = ProcessHandle.of(pid).orElseThrow(() -> err("kill", OsConstants.ESRCH));
        if (signal == 0) return;
        if (signal == OsConstants.SIGKILL) h.destroyForcibly(); else h.destroy();
    }
    public static boolean isatty(java.io.FileDescriptor fd) { return false; }
    public static StructUtsname uname() { return new StructUtsname("Linux", "localhost", "6.1.0-droine", "#1", "aarch64"); }
}

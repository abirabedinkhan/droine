package android.os;

import java.io.Closeable;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;

/** An open file. It has no number: descriptors are not shared with native code. */
public class ParcelFileDescriptor implements Parcelable, Closeable {
    public static final int MODE_READ_ONLY = 0x10000000, MODE_WRITE_ONLY = 0x20000000, MODE_READ_WRITE = 0x30000000, MODE_CREATE = 0x08000000, MODE_TRUNCATE = 0x04000000, MODE_APPEND = 0x02000000, MODE_WORLD_READABLE = 1, MODE_WORLD_WRITEABLE = 2;
    public interface OnCloseListener { void onClose(IOException e); }
    private final FileDescriptor fd;
    private final RandomAccessFile file;
    private final File path;
    private boolean closed;
    /** The number of a descriptor of native code that this takes over, or -1. */
    private int adopted = -1;
    private ParcelFileDescriptor(File p, String mode) throws IOException { path = p; file = new RandomAccessFile(p, mode); fd = file.getFD(); }
    public ParcelFileDescriptor(FileDescriptor f) { fd = f; file = null; path = null; }
    public ParcelFileDescriptor(ParcelFileDescriptor o) { fd = o.fd; file = o.file; path = o.path; }
    public static ParcelFileDescriptor open(File f, int mode) throws FileNotFoundException {
        boolean write = (mode & MODE_WRITE_ONLY) != 0;
        if (!f.exists() && (mode & MODE_CREATE) == 0) throw new FileNotFoundException(f.getPath() + ": open failed: ENOENT (No such file or directory)");
        try {
            ParcelFileDescriptor p = new ParcelFileDescriptor(f, write ? "rw" : "r");
            if (write && (mode & MODE_TRUNCATE) != 0) p.file.setLength(0);
            if (write && (mode & MODE_APPEND) != 0) p.file.seek(p.file.length());
            return p;
        } catch (IOException e) {
            throw (FileNotFoundException) new FileNotFoundException(e.getMessage()).initCause(e);
        }
    }
    public static int parseMode(String m) {
        return switch (m) {
            case "r" -> MODE_READ_ONLY;
            case "w", "wt" -> MODE_WRITE_ONLY | MODE_CREATE | MODE_TRUNCATE;
            case "wa" -> MODE_WRITE_ONLY | MODE_CREATE | MODE_APPEND;
            case "rw" -> MODE_READ_WRITE | MODE_CREATE;
            case "rwt" -> MODE_READ_WRITE | MODE_CREATE | MODE_TRUNCATE;
            default -> throw new IllegalArgumentException("Bad mode '" + m + "'");
        };
    }
    /** Takes over a descriptor that native code made (a pipe, say): reads go to native code. */
    public static ParcelFileDescriptor adoptFd(int fd) {
        ParcelFileDescriptor p = new ParcelFileDescriptor(new FileDescriptor());
        p.adopted = fd;
        return p;
    }
    public static ParcelFileDescriptor fromFd(int fd) { return adoptFd(fd); }
    public static ParcelFileDescriptor dup(FileDescriptor f) { return new ParcelFileDescriptor(f); }
    /** A second opening of the same file. */
    public ParcelFileDescriptor dup() throws IOException {
        if (path == null) return new ParcelFileDescriptor(fd);
        ParcelFileDescriptor p = new ParcelFileDescriptor(path, "r");
        p.file.seek(file.getFilePointer());
        return p;
    }
    public FileDescriptor getFileDescriptor() { return fd; }
    public long getStatSize() { return path == null ? -1 : path.length(); }
    public long seekTo(long at) throws IOException { if (file == null) throw new IOException("not a file"); file.seek(at); return at; }
    public int getFd() { if (closed) throw new IllegalStateException("Already closed"); return adopted; }
    public int detachFd() { int f = getFd(); closed = true; adopted = -1; return f; }
    public void close() throws IOException {
        if (closed) return;
        closed = true;
        if (file != null) file.close();
        if (adopted >= 0) dev.droine.rt.NativeBridge.closeFd(adopted);
    }
    public void closeWithError(String m) throws IOException { close(); }
    public boolean canDetectErrors() { return false; }
    public void checkError() {}
    public int describeContents() { return CONTENTS_FILE_DESCRIPTOR; }
    public void writeToParcel(Parcel p, int f) { throw new UnsupportedOperationException("descriptors stay in one process"); }
    @Override public String toString() { return "{ParcelFileDescriptor: " + path + "}"; }

    public static class AutoCloseInputStream extends FileInputStream {
        private final ParcelFileDescriptor p;
        public AutoCloseInputStream(ParcelFileDescriptor p) { super(p.getFileDescriptor()); this.p = p; }
        @Override public int read() throws IOException {
            if (p.adopted < 0) return super.read();
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (p.adopted < 0) return super.read(b, off, len);
            if (len == 0) return 0;
            int n = dev.droine.rt.NativeBridge.readFd(p.adopted, b, off, len);
            if (n < -1) throw new IOException("read failed: errno " + -n);
            return n;
        }
        @Override public int read(byte[] b) throws IOException { return read(b, 0, b.length); }
        @Override public int available() throws IOException { return p.adopted < 0 ? super.available() : 0; }
        @Override public void close() throws IOException { try { super.close(); } finally { p.close(); } }
    }
    public static class AutoCloseOutputStream extends FileOutputStream {
        private final ParcelFileDescriptor p;
        public AutoCloseOutputStream(ParcelFileDescriptor p) { super(p.getFileDescriptor()); this.p = p; }
        @Override public void write(int b) throws IOException { write(new byte[] {(byte) b}, 0, 1); }
        @Override public void write(byte[] b, int off, int len) throws IOException {
            if (p.adopted < 0) { super.write(b, off, len); return; }
            int n = dev.droine.rt.NativeBridge.writeFd(p.adopted, b, off, len);
            if (n < 0) throw new IOException("write failed: errno " + -n);
        }
        @Override public void close() throws IOException { try { super.close(); } finally { p.close(); } }
    }
}

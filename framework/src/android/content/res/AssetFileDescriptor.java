package android.content.res;

import android.os.Bundle;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Parcelable;
import java.io.Closeable;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Part of an open file. */
public class AssetFileDescriptor implements Parcelable, Closeable {
    public static final long UNKNOWN_LENGTH = -1;
    private final ParcelFileDescriptor fd;
    private final long start, length;
    private final Bundle extras;
    public AssetFileDescriptor(ParcelFileDescriptor f, long start, long length) { this(f, start, length, null); }
    public AssetFileDescriptor(ParcelFileDescriptor f, long start, long length, Bundle e) {
        if (f == null) throw new IllegalArgumentException("fd must not be null");
        if (length < 0 && start != 0) throw new IllegalArgumentException("startOffset must be 0 when using UNKNOWN_LENGTH");
        fd = f;
        this.start = start;
        this.length = length;
        extras = e;
    }
    /** A file of the APK, unpacked once. */
    static AssetFileDescriptor of(String entry, byte[] b) throws IOException {
        Path dir = Path.of(System.getProperty("droine.data"), "cache", "droine-entries");
        Files.createDirectories(dir);
        Path f = dir.resolve(Integer.toHexString(entry.hashCode()) + "-" + Integer.toHexString(java.util.Arrays.hashCode(b)));
        if (!Files.exists(f) || Files.size(f) != b.length) Files.write(f, b);
        return new AssetFileDescriptor(ParcelFileDescriptor.open(f.toFile(), ParcelFileDescriptor.MODE_READ_ONLY), 0, b.length);
    }
    public ParcelFileDescriptor getParcelFileDescriptor() { return fd; }
    public FileDescriptor getFileDescriptor() { return fd.getFileDescriptor(); }
    public long getStartOffset() { return start; }
    public Bundle getExtras() { return extras; }
    public long getLength() { return length >= 0 ? length : fd.getStatSize(); }
    public long getDeclaredLength() { return length; }
    public void close() throws IOException { fd.close(); }
    public FileInputStream createInputStream() throws IOException {
        if (start > 0) fd.seekTo(start);
        return new ParcelFileDescriptor.AutoCloseInputStream(fd);
    }
    public FileOutputStream createOutputStream() throws IOException { return new ParcelFileDescriptor.AutoCloseOutputStream(fd); }
    public int describeContents() { return fd.describeContents(); }
    public void writeToParcel(Parcel p, int f) { fd.writeToParcel(p, f); }
}

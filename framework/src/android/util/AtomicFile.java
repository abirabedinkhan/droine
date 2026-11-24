package android.util;

import dev.droine.rt.FileCompat;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

/** Writes to a temporary file that replaces the original when finished. */
public class AtomicFile {
    private final File base, tmp;
    public AtomicFile(File f) { base = f; tmp = new File(f.getPath() + ".new"); }
    public File getBaseFile() { return base; }
    public void delete() { base.delete(); tmp.delete(); }
    public FileOutputStream startWrite() throws IOException {
        File d = base.getParentFile();
        if (d != null) d.mkdirs();
        return new FileOutputStream(tmp);
    }
    public void finishWrite(FileOutputStream o) {
        if (o == null) return;
        try { o.getFD().sync(); o.close(); } catch (IOException e) { Log.e("AtomicFile", "Failed to close file output stream", e); }
        if (!FileCompat.renameTo(tmp, base)) Log.e("AtomicFile", "Failed to rename " + tmp + " to " + base);
    }
    public void failWrite(FileOutputStream o) {
        if (o == null) return;
        try { o.close(); } catch (IOException e) { Log.e("AtomicFile", "Failed to close file output stream", e); }
        tmp.delete();
    }
    public FileInputStream openRead() throws FileNotFoundException { return new FileInputStream(base); }
    public boolean exists() { return base.exists(); }
    public long getLastModifiedTime() { return base.lastModified(); }
    public byte[] readFully() throws IOException { try (FileInputStream i = openRead()) { return i.readAllBytes(); } }
}

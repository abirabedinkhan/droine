package dev.droine.rt;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

/** The FileOutputStream apps open by path: Android's storage paths name Windows folders. */
public class AndroidFileOutputStream extends FileOutputStream {
    public AndroidFileOutputStream(String path) throws FileNotFoundException { super(Storage.windows(path)); }
    public AndroidFileOutputStream(String path, boolean append) throws FileNotFoundException { super(Storage.windows(path), append); }
    public AndroidFileOutputStream(File f) throws FileNotFoundException { super(f == null ? null : new File(Storage.windows(f.getPath()))); }
    public AndroidFileOutputStream(File f, boolean append) throws FileNotFoundException { super(f == null ? null : new File(Storage.windows(f.getPath())), append); }
}

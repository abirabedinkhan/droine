package dev.droine.rt;

import java.io.File;

/** The File apps make: Android's storage paths name Windows folders. */
public class AndroidFile extends File {
    public AndroidFile(String path) { super(Storage.windows(path)); }
    public AndroidFile(String parent, String child) { super(Storage.child(parent, child)); }
    public AndroidFile(File parent, String child) { super(Storage.child(parent == null ? null : parent.getPath(), child)); }
}

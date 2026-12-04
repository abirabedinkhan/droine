package dev.droine.rt;

import java.io.File;
import java.io.IOException;
import java.util.jar.JarFile;

/**
 * JarFile of apps, mapped like {@link AndroidZipFile}: an app may open its own APK as a jar by the
 * installed-looking {@code sourceDir} that {@link Storage} maps to the real Windows file.
 */
public final class AndroidJarFile extends JarFile {
    public AndroidJarFile(String name) throws IOException { super(Storage.windows(name)); }
    public AndroidJarFile(String name, boolean verify) throws IOException { super(Storage.windows(name), verify); }
    public AndroidJarFile(File f) throws IOException { super(map(f)); }
    public AndroidJarFile(File f, boolean verify) throws IOException { super(map(f), verify); }

    private static File map(File f) {
        if (f == null) throw new NullPointerException();
        return new File(Storage.windows(f.getPath()));
    }
}

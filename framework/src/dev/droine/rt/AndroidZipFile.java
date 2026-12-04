package dev.droine.rt;

import java.io.File;
import java.io.IOException;
import java.util.zip.ZipFile;

/**
 * ZipFile of apps: the translator creates it in place of the JDK's so that Android paths map to
 * the Windows files behind them. An app commonly opens its own APK by the installed-looking
 * {@code sourceDir} ({@code /data/app/<package>-1/base.apk}, as {@link Storage} maps it);
 * {@link ZipFile} is a host-JVM class that would otherwise open the raw path and fail. Windows
 * paths pass through {@link Storage#windows} unchanged, so wrapping is idempotent.
 */
public final class AndroidZipFile extends ZipFile {
    public AndroidZipFile(String name) throws IOException { super(Storage.windows(name)); }
    public AndroidZipFile(File f) throws IOException { super(map(f)); }
    public AndroidZipFile(File f, int mode) throws IOException { super(map(f), mode); }

    private static File map(File f) {
        if (f == null) throw new NullPointerException();
        return new File(Storage.windows(f.getPath()));
    }
}

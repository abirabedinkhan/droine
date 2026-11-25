package android.content.res;

import dev.droine.host.Native;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

public final class AssetManager {
    AssetManager() {}
    /** Apps join paths with File.separator, which is a backslash here. */
    private static String norm(String p) { return p.replace((char) 92, (char) 47); }
    public InputStream open(String path) throws IOException {
        byte[] b = Native.readEntry("assets/" + norm(path));
        if (b == null) throw new FileNotFoundException(path);
        return new ByteArrayInputStream(b);
    }
    public AssetFileDescriptor openFd(String path) throws IOException {
        byte[] b = Native.readEntry("assets/" + norm(path));
        if (b == null) throw new FileNotFoundException(path);
        return AssetFileDescriptor.of("assets/" + norm(path), b);
    }
    public InputStream open(String path, int mode) throws IOException { return open(path); }
    public String[] list(String path) throws IOException {
        String s = Native.listEntries(path.isEmpty() ? "assets/" : "assets/" + norm(path) + "/");
        return s.isEmpty() ? new String[0] : s.split("\n");
    }
    public void close() {}
}

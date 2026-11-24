package android.os;

import java.io.File;

public class StatFs {
    private File f;
    public StatFs(String path) { restat(path); }
    public void restat(String path) { f = new File(path); }
    public long getBlockSizeLong() { return 4096; }
    public int getBlockSize() { return 4096; }
    public long getBlockCountLong() { return f.getTotalSpace() / 4096; }
    public int getBlockCount() { return (int) getBlockCountLong(); }
    public long getAvailableBlocksLong() { return f.getUsableSpace() / 4096; }
    public int getAvailableBlocks() { return (int) getAvailableBlocksLong(); }
    public long getFreeBlocksLong() { return f.getFreeSpace() / 4096; }
    public long getAvailableBytes() { return f.getUsableSpace(); }
    public long getFreeBytes() { return f.getFreeSpace(); }
    public long getTotalBytes() { return f.getTotalSpace(); }
}

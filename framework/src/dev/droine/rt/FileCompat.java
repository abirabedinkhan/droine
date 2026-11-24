package dev.droine.rt;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** POSIX file behaviour that Windows does not share. */
public final class FileCompat {
    private FileCompat() {}

    /** rename(2) replaces an existing file. */
    public static boolean renameTo(File from, File to) {
        try {
            if (to.isDirectory() && !from.isDirectory()) return false;
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException | SecurityException e) {
            return false;
        }
    }
}

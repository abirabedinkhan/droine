package dev.droine.rt;

import java.io.File;

/** Android's shared storage on Windows. `/sdcard` is a folder shared by all apps; some of its
 *  folders (DCIM, Download, ...) are Windows folders, as config.toml says. */
public final class Storage {
    private Storage() {}
    /** Names Android gives /sdcard. */
    private static final String[] ROOTS = {"/sdcard", "/storage/emulated/0", "/storage/self/primary", "/mnt/sdcard", "/storage/emulated/legacy", "/mnt/user/0/primary"};
    /** Android's shared folders that may be elsewhere. */
    private static final String[] SHARED = {"DCIM", "Pictures", "Download", "Movies", "Music", "Documents"};

    /** The shared storage folder. */
    public static String root() {
        String r = System.getProperty("droine.storage");
        if (r == null || r.isEmpty()) r = new File(System.getProperty("droine.data", "."), "external").getPath();
        new File(r).mkdirs();
        return r;
    }
    /** Where a folder of /sdcard is: a Windows folder or one inside the shared storage. */
    public static String folder(String name) {
        for (String s : SHARED) {
            if (!s.equalsIgnoreCase(name)) continue;
            String p = System.getProperty("droine.storage." + s);
            if (p != null && !p.isEmpty()) return p;
            return root() + File.separator + s;
        }
        return root() + File.separator + name;
    }
    /** An Android path as a Windows one; other paths stay as they are. */
    public static String windows(String p) {
        if (p == null || p.isEmpty() || p.charAt(0) != '/') return p;
        // Native code makes Unix paths of Windows ones ("/C:/Users/..."; file URLs give them too).
        if (p.length() >= 3 && p.charAt(2) == ':' && Character.isLetter(p.charAt(1)) && (p.length() == 3 || p.charAt(3) == '/' || p.charAt(3) == '\\'))
            return p.length() == 3 ? p.substring(1) + File.separator : p.substring(1);
        String u = p.replace('\\', '/');
        for (String r : ROOTS) {
            if (!u.equals(r) && !u.startsWith(r + "/")) continue;
            String rest = u.substring(r.length());
            while (rest.startsWith("/")) rest = rest.substring(1);
            if (rest.isEmpty()) return root();
            int s = rest.indexOf('/');
            String top = s < 0 ? rest : rest.substring(0, s);
            String after = s < 0 ? "" : rest.substring(s).replace('/', File.separatorChar);
            return folder(top) + after;
        }
        return p;
    }
    /** `new File(parent, child)` where parent may be the shared storage itself. */
    public static String child(String parent, String child) {
        if (parent == null) return windows(child);
        // On Android an absolute child is appended to the parent; a Windows one would put a
        // drive's colon inside the path ("cache\C:\..."), so the colon goes.
        if (child != null && child.length() >= 2 && child.charAt(1) == ':' && Character.isLetter(child.charAt(0)))
            child = child.charAt(0) + child.substring(2);
        String w = windows(parent);
        if (child != null && same(w, root())) {
            String c = child.replace('\\', '/');
            while (c.startsWith("/")) c = c.substring(1);
            return windows("/sdcard/" + c);
        }
        return new File(w, child == null ? "" : child).getPath();
    }
    private static boolean same(String a, String b) {
        return new File(a).getAbsoluteFile().toPath().normalize().equals(new File(b).getAbsoluteFile().toPath().normalize());
    }
}

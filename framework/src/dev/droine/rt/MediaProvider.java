package dev.droine.rt;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** MediaStore ("content://media/..."): the pictures, videos and sounds in the shared folders,
 *  which are Windows folders (see Storage). Queries run on an in-memory table of them, so the
 *  apps' own selections and sort orders work. Files are only read when apps open them. */
public final class MediaProvider extends ContentProvider {
    /** Folders whose files are listed, in Android's names. */
    private static final String[] FOLDERS = {"DCIM", "Pictures", "Movies", "Music", "Download", "Documents"};
    private static final String[] COLUMNS = {
        "_id INTEGER PRIMARY KEY", "_data TEXT", "_display_name TEXT", "title TEXT", "_size INTEGER", "mime_type TEXT",
        "media_type INTEGER", "date_added INTEGER", "date_modified INTEGER", "datetaken INTEGER", "width INTEGER",
        "height INTEGER", "orientation INTEGER", "duration INTEGER", "bucket_id INTEGER", "bucket_display_name TEXT",
        "relative_path TEXT", "volume_name TEXT", "is_pending INTEGER", "is_trashed INTEGER", "is_favorite INTEGER",
        "owner_package_name TEXT", "parent INTEGER", "resolution TEXT", "album TEXT", "artist TEXT", "is_download INTEGER",
        "generation_added INTEGER", "generation_modified INTEGER", "_hash TEXT"};
    /** Ids stay the same for a file while the app runs. */
    private static final Map<String, Long> IDS = new HashMap<>();
    private static final Map<Long, File> FILES = new HashMap<>();
    private static long next = 1;
    private SQLiteDatabase db;
    private long built;

    public boolean onCreate() { return true; }

    static synchronized long id(File f) {
        String k = f.getAbsolutePath().toLowerCase(Locale.ROOT);
        Long id = IDS.get(k);
        if (id == null) { id = next++; IDS.put(k, id); }
        FILES.put(id, f);
        return id;
    }
    public static synchronized File file(long id) { return FILES.get(id); }

    /** 1 picture, 2 sound, 3 video, 0 other. */
    static int kind(String mime) { return mime.startsWith("image/") ? 1 : mime.startsWith("audio/") ? 2 : mime.startsWith("video/") ? 3 : 0; }
    public static String mime(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        String e = dot < 0 ? "" : n.substring(dot + 1);
        return switch (e) {
            case "jpg", "jpeg", "jfif" -> "image/jpeg";
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            case "heic" -> "image/heic";
            case "heif" -> "image/heif";
            case "mp4", "m4v" -> "video/mp4";
            case "3gp" -> "video/3gpp";
            case "webm" -> "video/webm";
            case "mkv" -> "video/x-matroska";
            case "mov" -> "video/quicktime";
            case "avi" -> "video/avi";
            case "mp3" -> "audio/mpeg";
            case "m4a", "aac" -> "audio/mp4";
            case "ogg", "opus" -> "audio/ogg";
            case "wav" -> "audio/x-wav";
            case "flac" -> "audio/flac";
            case "pdf" -> "application/pdf";
            case "txt" -> "text/plain";
            case "zip" -> "application/zip";
            case "apk" -> "application/vnd.android.package-archive";
            case "doc" -> "application/msword";
            case "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            default -> "application/octet-stream";
        };
    }

    /** The table, made again when it is a few seconds old. */
    private synchronized SQLiteDatabase table() {
        if (db != null && System.currentTimeMillis() - built < 3000) return db;
        if (db == null) {
            db = SQLiteDatabase.create(null);
            db.execSQL("CREATE TABLE files (" + String.join(", ", COLUMNS) + ")");
        }
        db.beginTransaction();
        try {
            db.execSQL("DELETE FROM files");
            LinkedHashSet<String> seen = new LinkedHashSet<>();
            int[] budget = {20000};
            for (String name : FOLDERS) {
                File dir = new File(Storage.folder(name));
                if (seen.add(dir.getAbsolutePath().toLowerCase(Locale.ROOT))) walk(dir, name + "/", 0, budget);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        built = System.currentTimeMillis();
        return db;
    }
    private void walk(File dir, String relative, int depth, int[] budget) {
        File[] l = dir.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (budget[0] <= 0) return;
            String n = f.getName();
            if (n.startsWith(".") || n.equalsIgnoreCase("desktop.ini")) continue;
            if (f.isDirectory()) {
                if (depth < 6) walk(f, relative + n + "/", depth + 1, budget);
                continue;
            }
            budget[0]--;
            row(f, relative);
        }
    }
    private void row(File f, String relative) {
        String m = mime(f.getName());
        long modified = f.lastModified() / 1000;
        String parent = f.getParentFile().getName();
        String title = f.getName().contains(".") ? f.getName().substring(0, f.getName().lastIndexOf('.')) : f.getName();
        db.execSQL("INSERT INTO files (_id, _data, _display_name, title, _size, mime_type, media_type, date_added, date_modified, datetaken, width, height,"
                + " orientation, duration, bucket_id, bucket_display_name, relative_path, volume_name, is_pending, is_trashed, is_favorite, is_download)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, 0, ?, ?, ?, 'external_primary', 0, 0, 0, ?)",
            new Object[] {id(f), f.getAbsolutePath(), f.getName(), title, f.length(), m, kind(m), modified, modified, modified * 1000,
                (long) f.getParentFile().getAbsolutePath().toLowerCase(Locale.ROOT).hashCode(), parent, relative,
                relative.startsWith("Download/") ? 1 : 0});
    }

    /** The rows a URI names: content://media/<volume>/<images|video|audio|file|downloads>/media[/<id>]. */
    private static String filter(Uri u) {
        List<String> s = u.getPathSegments();
        StringBuilder w = new StringBuilder();
        String what = s.size() > 1 ? s.get(1) : "file";
        switch (what) {
            case "images" -> w.append("media_type = 1");
            case "video" -> w.append("media_type = 3");
            case "audio" -> w.append("media_type = 2");
            case "downloads" -> w.append("is_download = 1");
            default -> w.append("1");
        }
        String last = s.isEmpty() ? "" : s.get(s.size() - 1);
        if (last.matches("\\d+")) w.append(" AND _id = ").append(last);
        return w.toString();
    }
    private static final Pattern NO_COLUMN = Pattern.compile("no such column: ([A-Za-z_][A-Za-z0-9_]*)");

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return query(u, p, s, a, o, null); }
    @Override public Cursor query(Uri u, String[] p, Bundle b, android.os.CancellationSignal c) {
        String s = b == null ? null : b.getString("android:query-arg-sql-selection");
        String[] a = b == null ? null : b.getStringArray("android:query-arg-sql-selection-args");
        String o = b == null ? null : b.getString("android:query-arg-sql-sort-order");
        if (o == null && b != null && b.getStringArray("android:query-arg-sort-columns") != null) {
            o = String.join(", ", b.getStringArray("android:query-arg-sort-columns")) + (b.getInt("android:query-arg-sort-direction", 0) == 1 ? " DESC" : " ASC");
        }
        if (b != null && b.containsKey("android:query-arg-limit")) {
            o = (o == null ? "_id" : o) + " LIMIT " + b.getInt("android:query-arg-limit") + (b.containsKey("android:query-arg-offset") ? " OFFSET " + b.getInt("android:query-arg-offset") : "");
        }
        return query(u, p, s, a, o, c);
    }
    @Override public synchronized Cursor query(Uri u, String[] p, String s, String[] a, String o, android.os.CancellationSignal c) {
        SQLiteDatabase d = table();
        String sql = "SELECT " + (p == null || p.length == 0 ? "*" : String.join(", ", p)) + " FROM files WHERE (" + filter(u) + ")"
            + (s == null || s.isBlank() ? "" : " AND (" + s + ")") + (o == null || o.isBlank() ? "" : " ORDER BY " + o);
        for (int tries = 0; ; tries++) {
            try (Cursor r = d.rawQuery(sql, a)) {
                // A copy: the table is made again later.
                MatrixCursor m = new MatrixCursor(r.getColumnNames());
                while (r.moveToNext()) {
                    Object[] row = new Object[r.getColumnCount()];
                    for (int i = 0; i < row.length; i++) {
                        row[i] = switch (r.getType(i)) {
                            case Cursor.FIELD_TYPE_INTEGER -> r.getLong(i);
                            case Cursor.FIELD_TYPE_FLOAT -> r.getDouble(i);
                            case Cursor.FIELD_TYPE_BLOB -> r.getBlob(i);
                            case Cursor.FIELD_TYPE_NULL -> null;
                            default -> r.getString(i);
                        };
                    }
                    m.addRow(row);
                }
                return m;
            } catch (SQLiteException e) {
                // Columns Droine does not fill are there, empty.
                Matcher x = NO_COLUMN.matcher(String.valueOf(e.getMessage()));
                if (tries > 20 || !x.find()) throw e;
                d.execSQL("ALTER TABLE files ADD COLUMN " + x.group(1));
            }
        }
    }

    @Override public String getType(Uri u) {
        List<String> s = u.getPathSegments();
        String last = s.isEmpty() ? "" : s.get(s.size() - 1);
        if (last.matches("\\d+")) {
            File f = file(Long.parseLong(last));
            return f == null ? null : mime(f.getName());
        }
        String what = s.size() > 1 ? s.get(1) : "file";
        return switch (what) {
            case "images" -> "vnd.android.cursor.dir/image";
            case "video" -> "vnd.android.cursor.dir/video";
            case "audio" -> "vnd.android.cursor.dir/audio";
            default -> "vnd.android.cursor.dir/file";
        };
    }

    /** A new file where the values say (relative_path, _display_name), as apps save pictures. */
    @Override public synchronized Uri insert(Uri u, ContentValues v) {
        if (v == null) return null;
        List<String> s = u.getPathSegments();
        String what = s.size() > 1 ? s.get(1) : "file";
        String name = v.getAsString("_display_name");
        String mimeType = v.getAsString("mime_type");
        if (name == null) name = "media_" + System.currentTimeMillis();
        if (!name.contains(".") && mimeType != null) name += switch (mimeType) {
            case "image/jpeg" -> ".jpg"; case "image/png" -> ".png"; case "image/gif" -> ".gif"; case "image/webp" -> ".webp";
            case "video/mp4" -> ".mp4"; case "audio/mpeg" -> ".mp3"; default -> "";
        };
        String rel = v.getAsString("relative_path");
        if (rel == null || rel.isBlank()) rel = switch (what) { case "video" -> "Movies"; case "audio" -> "Music"; case "downloads" -> "Download"; default -> "Pictures"; };
        String p = Storage.windows("/sdcard/" + rel.replace('\\', '/'));
        File dir = new File(p);
        dir.mkdirs();
        File f = new File(dir, name.replace('/', '_').replace('\\', '_'));
        for (int k = 1; f.exists(); k++) {
            int dot = name.lastIndexOf('.');
            f = new File(dir, (dot < 0 ? name : name.substring(0, dot)) + " (" + k + ")" + (dot < 0 ? "" : name.substring(dot)));
        }
        try {
            if (!f.createNewFile()) return null;
        } catch (java.io.IOException e) {
            return null;
        }
        built = 0;
        return Uri.parse("content://media/" + (s.isEmpty() ? "external_primary" : s.get(0)) + "/" + ("file".equals(what) ? "file" : what + "/media") + "/" + id(f));
    }
    @Override public synchronized int delete(Uri u, String sel, String[] a) {
        int n = 0;
        try (Cursor c = query(u, new String[] {"_id"}, sel, a, null)) {
            while (c.moveToNext()) {
                File f = file(c.getLong(0));
                if (f != null && f.delete()) n++;
            }
        }
        built = 0;
        return n;
    }
    /** Values such as is_pending need no keeping; renames are not supported. */
    @Override public int update(Uri u, ContentValues v, String sel, String[] a) {
        try (Cursor c = query(u, new String[] {"_id"}, sel, a, null)) { return c.getCount(); }
    }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        String last = u.getLastPathSegment();
        File f = last != null && last.matches("\\d+") ? file(Long.parseLong(last)) : null;
        if (f == null) throw new FileNotFoundException("no media item " + u);
        // Only writing changes the table; galleries open every picture they show.
        if (!"r".equals(mode)) built = 0;
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode));
    }
}

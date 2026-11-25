package android.webkit;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Common file types. */
public class MimeTypeMap {
    private static final MimeTypeMap ONE = new MimeTypeMap();
    private final Map<String, String> types = new HashMap<>(), extensions = new HashMap<>();
    private MimeTypeMap() {
        String all = "jpg image/jpeg;"
            + "jpeg image/jpeg;"
            + "png image/png;"
            + "gif image/gif;"
            + "webp image/webp;"
            + "bmp image/x-ms-bmp;"
            + "heic image/heic;"
            + "heif image/heif;"
            + "svg image/svg+xml;"
            + "ico image/x-icon;"
            + "tif image/tiff;"
            + "tiff image/tiff;"
            + "avif image/avif;"
            + "mp4 video/mp4;"
            + "m4v video/mp4;"
            + "3gp video/3gpp;"
            + "3gpp video/3gpp;"
            + "mkv video/x-matroska;"
            + "webm video/webm;"
            + "avi video/avi;"
            + "mov video/quicktime;"
            + "mpeg video/mpeg;"
            + "mpg video/mpeg;"
            + "ts video/mp2ts;"
            + "flv video/x-flv;"
            + "wmv video/x-ms-wmv;"
            + "mp3 audio/mpeg;"
            + "m4a audio/mp4;"
            + "aac audio/aac;"
            + "ogg audio/ogg;"
            + "oga audio/ogg;"
            + "opus audio/ogg;"
            + "wav audio/x-wav;"
            + "flac audio/flac;"
            + "amr audio/amr;"
            + "mid audio/midi;"
            + "midi audio/midi;"
            + "wma audio/x-ms-wma;"
            + "txt text/plain;"
            + "text text/plain;"
            + "log text/plain;"
            + "htm text/html;"
            + "html text/html;"
            + "css text/css;"
            + "csv text/comma-separated-values;"
            + "xml text/xml;"
            + "vcf text/x-vcard;"
            + "ics text/calendar;"
            + "md text/markdown;"
            + "js application/javascript;"
            + "json application/json;"
            + "pdf application/pdf;"
            + "zip application/zip;"
            + "rar application/rar;"
            + "7z application/x-7z-compressed;"
            + "tar application/x-tar;"
            + "gz application/gzip;"
            + "apk application/vnd.android.package-archive;"
            + "doc application/msword;"
            + "docx application/vnd.openxmlformats-officedocument.wordprocessingml.document;"
            + "xls application/vnd.ms-excel;"
            + "xlsx application/vnd.openxmlformats-officedocument.spreadsheetml.sheet;"
            + "ppt application/vnd.ms-powerpoint;"
            + "pptx application/vnd.openxmlformats-officedocument.presentationml.presentation;"
            + "rtf application/rtf;"
            + "epub application/epub+zip;"
            + "jar application/java-archive;"
            + "torrent application/x-bittorrent;"
            + "ttf font/ttf;"
            + "otf font/otf;"
            + "woff font/woff;"
            + "woff2 font/woff2;"
            + "swf application/x-shockwave-flash;"
            + "bin application/octet-stream";
        for (String e : all.split(";")) {
            String[] p = e.split(" ");
            types.put(p[0], p[1]);
            // The first extension is the usual one.
            extensions.putIfAbsent(p[1], p[0]);
        }
    }
    public static MimeTypeMap getSingleton() { return ONE; }
    public static String getFileExtensionFromUrl(String u) {
        if (u == null || u.isEmpty()) return "";
        int f = u.lastIndexOf('#');
        if (f > 0) u = u.substring(0, f);
        int q = u.lastIndexOf('?');
        if (q > 0) u = u.substring(0, q);
        String n = u.substring(u.lastIndexOf('/') + 1);
        // Like Android: names with other characters have no extension.
        if (!n.matches("[a-zA-Z_0-9.\\-()%]+")) return "";
        int d = n.lastIndexOf('.');
        return d < 0 ? "" : n.substring(d + 1);
    }
    private static String low(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
    public boolean hasMimeType(String t) { return extensions.containsKey(low(t)); }
    public boolean hasExtension(String e) { return types.containsKey(low(e)); }
    public String getMimeTypeFromExtension(String e) { return types.get(low(e)); }
    public String getExtensionFromMimeType(String t) { return extensions.get(low(t)); }
}

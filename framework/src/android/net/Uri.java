package android.net;

import android.os.Parcel;
import android.os.Parcelable;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class Uri implements Parcelable, Comparable<Uri> {
    public static final Uri EMPTY = new Uri("");
    public static final Parcelable.Creator<Uri> CREATOR = new Parcelable.Creator<>() {
        public Uri createFromParcel(Parcel p) { return parse(p.readString()); }
        public Uri[] newArray(int n) { return new Uri[n]; }
    };
    private final String s;
    private static final char BACK = 92;
    private Uri(String s) { this.s = s; }
    private static boolean letter(char c) { return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z'; }
    /** True for a Windows path from position i. */
    private static boolean drive(String s, int i) { return s.length() > i + 2 && letter(s.charAt(i)) && s.charAt(i + 1) == ':' && (s.charAt(i + 2) == '/' || s.charAt(i + 2) == '\\'); }
    /** Where the scheme ends; a drive letter is none. */
    private static int colon(String s) { return drive(s, 0) ? -1 : s.indexOf(':'); }
    public static Uri parse(String s) {
        // Apps put "file://" before a path, which on Android begins with a slash.
        if (s.startsWith("file:")) {
            int i = 5;
            while (i < s.length() && i < 8 && s.charAt(i) == '/') i++;
            if (drive(s, i)) return new Uri("file:///" + s.substring(i).replace('\\', '/'));
        }
        return new Uri(s);
    }
    public static Uri fromFile(java.io.File f) { return parse("file://" + encode(f.getAbsolutePath().replace('\\', '/'), "/:")); }
    public static String encode(String s) { return s == null ? null : URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20"); }
    public static String decode(String s) { return s == null ? null : URLDecoder.decode(s.replace("+", "%2B"), StandardCharsets.UTF_8); }
    public static Uri withAppendedPath(Uri u, String p) { return new Uri(u.s + (u.s.endsWith("/") ? "" : "/") + p); }
    public String getScheme() { int i = colon(s); return i < 0 ? null : s.substring(0, i); }
    private String rest() { int i = colon(s); String r = i < 0 ? s : s.substring(i + 1); i = r.indexOf('#'); return i < 0 ? r : r.substring(0, i); }
    public String getFragment() { int i = s.indexOf('#'); return i < 0 ? null : decode(s.substring(i + 1)); }
    public String getEncodedSchemeSpecificPart() { return rest(); }
    public String getSchemeSpecificPart() { return decode(rest()); }
    public String getAuthority() { String r = rest(); return r.startsWith("//") ? r.substring(2).split("[/?]", 2)[0] : null; }
    public String getHost() { String a = getAuthority(); if (a == null) return null; a = a.substring(a.indexOf('@') + 1); int i = a.lastIndexOf(':'); return i < 0 ? a : a.substring(0, i); }
    public int getPort() { String a = getAuthority(); int i = a == null ? -1 : a.lastIndexOf(':'); try { return i < 0 ? -1 : Integer.parseInt(a.substring(i + 1)); } catch (NumberFormatException e) { return -1; } }
    public String getEncodedPath() { String r = rest(); int q = r.indexOf('?'); if (q >= 0) r = r.substring(0, q); if (r.startsWith("//")) { int i = r.indexOf('/', 2); return i < 0 ? "" : r.substring(i); } return isHierarchical() ? r : null; }
    public String getPath() {
        String p = decode(getEncodedPath());
        // The drive is the root.
        return p != null && p.startsWith("/") && drive(p, 1) ? p.substring(1) : p;
    }
    public String getEncodedQuery() { String r = rest(); int q = r.indexOf('?'); return q < 0 ? null : r.substring(q + 1); }
    public String getQuery() { return decode(getEncodedQuery()); }
    public boolean isHierarchical() { return getScheme() == null || rest().startsWith("/"); }
    public boolean isOpaque() { return !isHierarchical(); }
    public boolean isRelative() { return getScheme() == null; }
    public boolean isAbsolute() { return !isRelative(); }
    public List<String> getPathSegments() { List<String> l = new ArrayList<>(); String p = getEncodedPath(); if (p != null) for (String x : (drive(p, 0) ? p.replace(BACK, '/') : p).split("/")) if (!x.isEmpty()) l.add(decode(x)); return l; }
    public String getLastPathSegment() { List<String> l = getPathSegments(); return l.isEmpty() ? null : l.get(l.size() - 1); }
    public String getQueryParameter(String k) {
        String q = getEncodedQuery();
        if (q != null) for (String p : q.split("&")) { String[] kv = p.split("=", 2); if (decode(kv[0]).equals(k)) return kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : ""; }
        return null;
    }
    public java.util.Set<String> getQueryParameterNames() {
        if (isOpaque()) throw new UnsupportedOperationException("This isn't a hierarchical URI.");
        java.util.Set<String> l = new java.util.LinkedHashSet<>();
        String q = getEncodedQuery();
        if (q != null) for (String p : q.split("&")) if (!p.isEmpty()) l.add(decode(p.split("=", 2)[0]));
        return java.util.Collections.unmodifiableSet(l);
    }
    public List<String> getQueryParameters(String k) {
        if (isOpaque()) throw new UnsupportedOperationException("This isn't a hierarchical URI.");
        List<String> l = new ArrayList<>();
        String q = getEncodedQuery();
        if (q != null) for (String p : q.split("&")) { String[] kv = p.split("=", 2); if (decode(kv[0]).equals(k)) l.add(kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : ""); }
        return l;
    }
    public boolean getBooleanQueryParameter(String k, boolean d) {
        String v = getQueryParameter(k);
        return v == null ? d : !"false".equalsIgnoreCase(v) && !"0".equals(v);
    }
    public String getEncodedAuthority() { return getAuthority(); }
    public Uri normalizeScheme() { String x = getScheme(); return x == null ? this : new Uri(x.toLowerCase(java.util.Locale.ROOT) + s.substring(x.length())); }
    public static Uri fromParts(String scheme, String ssp, String fragment) { return new Uri(scheme + ":" + encode(ssp, null) + (fragment == null ? "" : "#" + encode(fragment))); }
    /** Characters in allow stay as they are. */
    public static String encode(String s, String allow) {
        if (s == null) return null;
        StringBuilder b = new StringBuilder();
        s.codePoints().forEach(c -> { if (allow != null && allow.indexOf(c) >= 0) b.appendCodePoint(c); else b.append(encode(new String(Character.toChars(c)))); });
        return b.toString();
    }
    public Builder buildUpon() { return new Builder(this); }
    @Override public String toString() { return s; }
    @Override public boolean equals(Object o) { return o instanceof Uri u && u.s.equals(s); }
    @Override public int hashCode() { return s.hashCode(); }
    public int compareTo(Uri u) { return s.compareTo(u.s); }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { p.writeString(s); }

    public static final class Builder {
        private String scheme, authority, path = "", query, fragment;
        public Builder() {}
        Builder(Uri u) { scheme = u.getScheme(); authority = u.getAuthority(); path = u.getEncodedPath() == null ? "" : u.getEncodedPath(); query = u.getEncodedQuery(); fragment = u.getFragment(); }
        public Builder scheme(String v) { scheme = v; return this; }
        public Builder authority(String v) { authority = v; return this; }
        public Builder path(String v) { path = v.startsWith("/") ? v : "/" + v; return this; }
        public Builder appendPath(String v) { path += (path.endsWith("/") ? "" : "/") + encode(v); return this; }
        public Builder appendEncodedPath(String v) { path += (path.endsWith("/") ? "" : "/") + v; return this; }
        public Builder appendQueryParameter(String k, String v) { query = (query == null ? "" : query + "&") + encode(k) + "=" + encode(v); return this; }
        public Builder clearQuery() { query = null; return this; }
        public Builder fragment(String v) { fragment = v; return this; }
        public Uri build() { return new Uri((scheme == null ? "" : scheme + ":") + (authority == null ? "" : "//" + authority) + path + (query == null ? "" : "?" + query) + (fragment == null ? "" : "#" + encode(fragment))); }
        @Override public String toString() { return build().toString(); }
    }
}

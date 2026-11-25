package android.app;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

/** Preferences stored in Android's XML map format. */
final class SharedPreferencesImpl implements SharedPreferences {
    private static final Map<String, SharedPreferencesImpl> CACHE = new HashMap<>();
    private final File file;
    private final Map<String, Object> map = new LinkedHashMap<>();
    private final Set<OnSharedPreferenceChangeListener> listeners = Collections.newSetFromMap(new WeakHashMap<>());

    static synchronized SharedPreferencesImpl get(File f) { return CACHE.computeIfAbsent(f.getPath(), k -> new SharedPreferencesImpl(f)); }

    private SharedPreferencesImpl(File f) {
        file = f;
        if (!f.exists()) return;
        try {
            parse(new String(Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.e("SharedPreferences", "cannot read " + f, e);
        }
    }
    /** Reads the map. Unlike XML parsers it takes every character, because apps store binary text. */
    private void parse(String s) {
        String name = null;
        Set<String> set = null;
        for (int i = s.indexOf('<'); i >= 0; ) {
            int end = s.indexOf('>', i);
            if (end < 0) throw new IllegalStateException("cut off");
            String tag = s.substring(i + 1, end);
            boolean empty = tag.endsWith("/");
            int next = s.indexOf('<', end);
            String kind = tag.split("[ /]", 2)[0];
            switch (kind) {
                case "string" -> {
                    String t = empty ? "" : unesc(s.substring(end + 1, next));
                    if (set != null) set.add(t); else map.put(attr(tag, "name"), t);
                }
                case "set" -> {
                    name = attr(tag, "name");
                    map.put(name, set = new LinkedHashSet<>());
                    if (empty) set = null;
                }
                case "int" -> map.put(attr(tag, "name"), Integer.valueOf(attr(tag, "value")));
                case "long" -> map.put(attr(tag, "name"), Long.valueOf(attr(tag, "value")));
                case "float" -> map.put(attr(tag, "name"), Float.valueOf(attr(tag, "value")));
                case "boolean" -> map.put(attr(tag, "name"), Boolean.valueOf(attr(tag, "value")));
                default -> { if (tag.equals("/set")) set = null; }
            }
            i = next;
        }
    }
    private static String attr(String tag, String n) {
        int i = tag.indexOf(" " + n + "=\"");
        if (i < 0) throw new IllegalStateException("no " + n);
        i += n.length() + 3;
        return unesc(tag.substring(i, tag.indexOf('"', i)));
    }
    private static String unesc(String s) {
        if (s.indexOf('&') < 0) return s;
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            int e = s.charAt(i) == '&' ? s.indexOf(';', i) : -1;
            if (e < 0) { o.append(s.charAt(i)); continue; }
            String n = s.substring(i + 1, e);
            switch (n) {
                case "amp" -> o.append('&');
                case "lt" -> o.append('<');
                case "gt" -> o.append('>');
                case "quot" -> o.append('"');
                case "apos" -> o.append('\'');
                default -> o.appendCodePoint(n.startsWith("#x") ? Integer.parseInt(n.substring(2), 16) : Integer.parseInt(n.substring(1)));
            }
            i = e;
        }
        return o.toString();
    }
    private static String esc(Object v) {
        String s = v.toString();
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean pair = Character.isHighSurrogate(c) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1));
            if (c == '&') o.append("&amp;");
            else if (c == '<') o.append("&lt;");
            else if (c == '>') o.append("&gt;");
            else if (c == '"') o.append("&quot;");
            else if (pair) o.append(c).append(s.charAt(++i));
            else if (c < ' ' || Character.isSurrogate(c) || c >= 0xfffe) o.append("&#").append((int) c).append(';');
            else o.append(c);
        }
        return o.toString();
    }
    private synchronized boolean save() {
        StringBuilder s = new StringBuilder("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n");
        map.forEach((k, v) -> {
            String n = " name=\"" + esc(k) + "\"";
            if (v instanceof String) s.append("<string").append(n).append('>').append(esc(v)).append("</string>\n");
            else if (v instanceof Set<?> c) {
                s.append("<set").append(n).append(">");
                c.forEach(x -> s.append("<string>").append(esc(x)).append("</string>"));
                s.append("</set>\n");
            } else {
                String t = v instanceof Integer ? "int" : v instanceof Long ? "long" : v instanceof Float ? "float" : "boolean";
                s.append('<').append(t).append(n).append(" value=\"").append(v).append("\" />\n");
            }
        });
        try {
            File tmp = new File(file.getPath() + ".bak");
            Files.writeString(tmp.toPath(), s.append("</map>\n"));
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (java.io.IOException e) {
            Log.e("SharedPreferences", "cannot write " + file, e);
            return false;
        }
    }
    private synchronized Object g(String k, Object d) { Object v = map.get(k); return v == null ? d : v; }
    public synchronized Map<String, ?> getAll() { return new LinkedHashMap<>(map); }
    public String getString(String k, String d) { return (String) g(k, d); }
    @SuppressWarnings("unchecked") public Set<String> getStringSet(String k, Set<String> d) { return (Set<String>) g(k, d); }
    public int getInt(String k, int d) { return (Integer) g(k, d); }
    public long getLong(String k, long d) { return (Long) g(k, d); }
    public float getFloat(String k, float d) { return (Float) g(k, d); }
    public boolean getBoolean(String k, boolean d) { return (Boolean) g(k, d); }
    public synchronized boolean contains(String k) { return map.containsKey(k); }
    public synchronized void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { listeners.add(l); }
    public synchronized void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { listeners.remove(l); }
    public Editor edit() {
        return new Editor() {
            private final Map<String, Object> ch = new LinkedHashMap<>();
            private boolean clear;
            private Editor p(String k, Object v) { ch.put(k, v); return this; }
            public Editor putString(String k, String v) { return p(k, v); }
            public Editor putStringSet(String k, Set<String> v) { return p(k, v == null ? null : new LinkedHashSet<>(v)); }
            public Editor putInt(String k, int v) { return p(k, v); }
            public Editor putLong(String k, long v) { return p(k, v); }
            public Editor putFloat(String k, float v) { return p(k, v); }
            public Editor putBoolean(String k, boolean v) { return p(k, v); }
            public Editor remove(String k) { return p(k, null); }
            public Editor clear() { clear = true; return this; }
            public void apply() { commit(); }
            public boolean commit() {
                List<String> keys = new ArrayList<>();
                List<OnSharedPreferenceChangeListener> ls;
                boolean ok;
                synchronized (SharedPreferencesImpl.this) {
                    if (clear) map.clear();
                    ch.forEach((k, v) -> { if (v == null) map.remove(k); else map.put(k, v); keys.add(k); });
                    ls = new ArrayList<>(listeners);
                    ok = save();
                }
                if (!ls.isEmpty()) new Handler(Looper.getMainLooper()).post(() -> { for (var l : ls) for (String k : keys) l.onSharedPreferenceChanged(SharedPreferencesImpl.this, k); });
                return ok;
            }
        };
    }
}

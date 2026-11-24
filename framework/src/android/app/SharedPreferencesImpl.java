package android.app;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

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
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            NodeList l = dbf.newDocumentBuilder().parse(f).getDocumentElement().getChildNodes();
            for (int i = 0; i < l.getLength(); i++) {
                if (!(l.item(i) instanceof Element e)) continue;
                String v = e.getAttribute("value");
                map.put(e.getAttribute("name"), switch (e.getTagName()) {
                    case "int" -> Integer.valueOf(v);
                    case "long" -> Long.valueOf(v);
                    case "float" -> Float.valueOf(v);
                    case "boolean" -> Boolean.valueOf(v);
                    case "set" -> {
                        Set<String> s = new LinkedHashSet<>();
                        NodeList c = e.getElementsByTagName("string");
                        for (int k = 0; k < c.getLength(); k++) s.add(c.item(k).getTextContent());
                        yield s;
                    }
                    default -> e.getTextContent();
                });
            }
        } catch (Exception e) {
            Log.e("SharedPreferences", "cannot read " + f, e);
        }
    }
    private static String esc(Object o) { return o.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("\n", "&#10;").replace("\r", "&#13;"); }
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

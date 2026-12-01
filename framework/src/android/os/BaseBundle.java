package android.os;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Typed map shared by Bundle and PersistableBundle. */
public class BaseBundle {
    BaseBundle() {}
    final Map<String, Object> m = new LinkedHashMap<>();
    @SuppressWarnings("unchecked") <T> T g(String k, Class<T> c, T d) { Object v = m.get(k); return c.isInstance(v) ? (T) v : d; }
    public int size() { return m.size(); }
    public boolean isEmpty() { return m.isEmpty(); }
    public void clear() { m.clear(); }
    public boolean containsKey(String k) { return m.containsKey(k); }
    public Object get(String k) { return m.get(k); }
    public void remove(String k) { m.remove(k); }
    public Set<String> keySet() { return m.keySet(); }
    public void putString(String k, String v) { m.put(k, v); }
    public void putInt(String k, int v) { m.put(k, v); }
    public void putLong(String k, long v) { m.put(k, v); }
    public void putFloat(String k, float v) { m.put(k, v); }
    public void putDouble(String k, double v) { m.put(k, v); }
    public void putBoolean(String k, boolean v) { m.put(k, v); }
    public void putStringArray(String k, String[] v) { m.put(k, v); }
    public void putIntArray(String k, int[] v) { m.put(k, v); }
    public void putLongArray(String k, long[] v) { m.put(k, v); }
    public void putBooleanArray(String k, boolean[] v) { m.put(k, v); }
    public String getString(String k) { return g(k, String.class, null); }
    public String getString(String k, String d) { return g(k, String.class, d); }
    public int getInt(String k) { return getInt(k, 0); }
    public int getInt(String k, int d) { return g(k, Integer.class, d); }
    public long getLong(String k) { return getLong(k, 0); }
    public long getLong(String k, long d) { return g(k, Long.class, d); }
    public float getFloat(String k) { return getFloat(k, 0); }
    public float getFloat(String k, float d) { return g(k, Float.class, d); }
    public double getDouble(String k) { return getDouble(k, 0); }
    public double getDouble(String k, double d) { return g(k, Double.class, d); }
    public boolean getBoolean(String k) { return getBoolean(k, false); }
    public boolean getBoolean(String k, boolean d) { return g(k, Boolean.class, d); }
    public String[] getStringArray(String k) { return g(k, String[].class, null); }
    public int[] getIntArray(String k) { return g(k, int[].class, null); }
    public long[] getLongArray(String k) { return g(k, long[].class, null); }
    public boolean[] getBooleanArray(String k) { return g(k, boolean[].class, null); }
    public void putDoubleArray(String k, double[] v) { m.put(k, v); }
    public double[] getDoubleArray(String k) { return g(k, double[].class, null); }
}

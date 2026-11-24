package android.util;

import java.util.LinkedHashMap;
import java.util.Map;

/** Least-recently-used cache bounded by the sum of entry sizes. */
public class LruCache<K, V> {
    private final LinkedHashMap<K, V> map = new LinkedHashMap<>(16, 0.75f, true);
    private int size, max, puts, creates, evictions, hits, misses;
    public LruCache(int n) { if (n <= 0) throw new IllegalArgumentException("maxSize <= 0"); max = n; }
    public void resize(int n) { if (n <= 0) throw new IllegalArgumentException("maxSize <= 0"); synchronized (this) { max = n; } trimToSize(n); }
    private int weigh(K k, V v) { int s = sizeOf(k, v); if (s < 0) throw new IllegalStateException("Negative size: " + k + "=" + v); return s; }
    public final V get(K k) {
        if (k == null) throw new NullPointerException("key == null");
        synchronized (this) { V v = map.get(k); if (v != null) { hits++; return v; } misses++; }
        V made = create(k);
        if (made == null) return null;
        V old;
        synchronized (this) { creates++; old = map.put(k, made); if (old != null) map.put(k, old); else size += weigh(k, made); }
        if (old != null) { entryRemoved(false, k, made, old); return old; }
        trimToSize(max);
        return made;
    }
    public final V put(K k, V v) {
        if (k == null || v == null) throw new NullPointerException("key == null || value == null");
        V old;
        synchronized (this) { puts++; size += weigh(k, v); old = map.put(k, v); if (old != null) size -= weigh(k, old); }
        if (old != null) entryRemoved(false, k, old, v);
        trimToSize(max);
        return old;
    }
    public void trimToSize(int n) {
        while (true) {
            K k;
            V v;
            synchronized (this) {
                if (size <= n || map.isEmpty()) return;
                Map.Entry<K, V> e = map.entrySet().iterator().next();
                k = e.getKey();
                v = e.getValue();
                map.remove(k);
                size -= weigh(k, v);
                evictions++;
            }
            entryRemoved(true, k, v, null);
        }
    }
    public final V remove(K k) {
        if (k == null) throw new NullPointerException("key == null");
        V old;
        synchronized (this) { old = map.remove(k); if (old != null) size -= weigh(k, old); }
        if (old != null) entryRemoved(false, k, old, null);
        return old;
    }
    protected void entryRemoved(boolean evicted, K k, V old, V now) {}
    protected V create(K k) { return null; }
    protected int sizeOf(K k, V v) { return 1; }
    public final void evictAll() { trimToSize(-1); }
    public synchronized final int size() { return size; }
    public synchronized final int maxSize() { return max; }
    public synchronized final int hitCount() { return hits; }
    public synchronized final int missCount() { return misses; }
    public synchronized final int createCount() { return creates; }
    public synchronized final int putCount() { return puts; }
    public synchronized final int evictionCount() { return evictions; }
    public synchronized final Map<K, V> snapshot() { return new LinkedHashMap<>(map); }
}

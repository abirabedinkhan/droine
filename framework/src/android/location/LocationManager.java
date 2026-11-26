package android.location;

import android.app.Permissions;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dev.droine.host.Native;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Positions from Windows' location service, given under every provider name. A position can
 * also be set instead: the variable DROINE_LOCATION, or the file location.txt in Droine's data
 * folder, holds "latitude,longitude" and optionally ",accuracy in metres".
 */
public class LocationManager {
    public static final String GPS_PROVIDER = "gps", NETWORK_PROVIDER = "network", PASSIVE_PROVIDER = "passive", FUSED_PROVIDER = "fused";
    public static final String KEY_LOCATION_CHANGED = "location", KEY_PROVIDER_ENABLED = "providerEnabled", KEY_PROXIMITY_ENTERING = "entering", KEY_STATUS_CHANGED = "status", KEY_LOCATIONS = "locations", KEY_FLUSH_COMPLETE = "flushComplete";
    public static final String MODE_CHANGED_ACTION = "android.location.MODE_CHANGED", PROVIDERS_CHANGED_ACTION = "android.location.PROVIDERS_CHANGED", EXTRA_PROVIDER_NAME = "android.location.extra.PROVIDER_NAME", EXTRA_PROVIDER_ENABLED = "android.location.extra.PROVIDER_ENABLED", EXTRA_LOCATION_ENABLED = "android.location.extra.LOCATION_ENABLED";
    private static final List<String> ALL = List.of(PASSIVE_PROVIDER, GPS_PROVIDER, NETWORK_PROVIDER, FUSED_PROVIDER);
    /** How long a position from Windows is reused. */
    private static final long FRESH_MS = 30_000;

    private static final ScheduledExecutorService WORK = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "droine-location");
        t.setDaemon(true);
        return t;
    });
    private static double[] last;
    private static long lastAt = Long.MIN_VALUE / 2;
    /** True once Windows gave no position and there is none to reuse. */
    private static volatile boolean off;
    private static final Map<Object, ScheduledFuture<?>> UPDATES = new IdentityHashMap<>();

    public LocationManager() {}

    /** A position set by the user, or null. */
    private static double[] configured() {
        String s = System.getenv("DROINE_LOCATION");
        if (s == null || s.isBlank()) {
            try {
                String d = System.getProperty("droine.data");
                File f = d == null ? null : new File(new File(d).getParentFile(), "location.txt");
                if (f != null && f.isFile()) s = Files.readString(f.toPath()).trim();
            } catch (Exception e) { s = null; }
        }
        if (s == null || s.isBlank()) return null;
        try {
            String[] p = s.split("[,;\\s]+");
            double lat = Double.parseDouble(p[0]), lon = Double.parseDouble(p[1]);
            if (Math.abs(lat) > 90 || Math.abs(lon) > 180) return null;
            return new double[] {lat, lon, Double.NaN, p.length > 2 ? Double.parseDouble(p[2]) : 20, System.currentTimeMillis()};
        } catch (RuntimeException e) {
            android.util.Log.w("droine", "location: cannot read \"" + s + "\"; expected latitude,longitude");
            return null;
        }
    }
    /** The current position; asks Windows unless a recent one is known. Blocking. */
    private static synchronized double[] fix() {
        double[] c = configured();
        if (c != null) { off = false; return c; }
        long now = SystemClock.elapsedRealtime();
        if (last != null && now - lastAt < FRESH_MS) return last;
        double[] d;
        try { d = Native.location(); } catch (Throwable t) { d = null; }
        if (d != null) { last = d; lastAt = now; }
        off = last == null;
        return last;
    }
    private static Location of(double[] d, String provider) {
        if (d == null) return null;
        Location l = new Location(provider);
        l.setLatitude(d[0]);
        l.setLongitude(d[1]);
        if (!Double.isNaN(d[2])) l.setAltitude(d[2]);
        l.setAccuracy((float) d[3]);
        l.setTime((long) d[4]);
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos() - Math.max(0, System.currentTimeMillis() - (long) d[4]) * 1_000_000);
        return l;
    }
    private static boolean allowed() {
        return Permissions.check("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED
            || Permissions.check("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED;
    }
    private static void need() {
        if (!allowed()) throw new SecurityException("uid " + android.os.Process.myUid() + " does not have android.permission.ACCESS_COARSE_LOCATION or android.permission.ACCESS_FINE_LOCATION.");
    }
    private static String known(String p) {
        if (p == null) throw new IllegalArgumentException("invalid null provider");
        return p;
    }
    private static Executor on(Looper l) {
        Looper k = l != null ? l : Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper();
        Handler h = new Handler(k);
        return h::post;
    }

    public List<String> getAllProviders() { return new ArrayList<>(ALL); }
    public List<String> getProviders(boolean enabledOnly) { return enabledOnly && off ? new ArrayList<>(List.of(PASSIVE_PROVIDER)) : getAllProviders(); }
    public List<String> getProviders(Criteria c, boolean enabledOnly) { return getProviders(enabledOnly); }
    public String getBestProvider(Criteria c, boolean enabledOnly) { return enabledOnly && off ? null : NETWORK_PROVIDER; }
    public boolean hasProvider(String p) { return ALL.contains(p); }
    public boolean isProviderEnabled(String p) { return ALL.contains(known(p)) && (p.equals(PASSIVE_PROVIDER) || !off); }
    public boolean isLocationEnabled() { return !off; }
    public String getGnssHardwareModelName() { return null; }
    public int getGnssYearOfHardware() { return 0; }

    public Location getLastKnownLocation(String p) {
        known(p);
        need();
        double[] c = configured();
        if (c != null) return of(c, p);
        synchronized (LocationManager.class) {
            if (last == null || SystemClock.elapsedRealtime() - lastAt >= FRESH_MS) WORK.execute(LocationManager::fix);
            return of(last, p);
        }
    }

    public void getCurrentLocation(String p, android.os.CancellationSignal s, Executor e, Consumer<Location> c) {
        known(p);
        need();
        WORK.execute(() -> { Location l = of(fix(), p); e.execute(() -> c.accept(l)); });
    }
    public void requestSingleUpdate(String p, LocationListener l, Looper k) {
        known(p);
        need();
        Executor e = on(k);
        WORK.execute(() -> deliver(p, l, e, true));
    }
    public void requestSingleUpdate(Criteria c, LocationListener l, Looper k) { requestSingleUpdate(NETWORK_PROVIDER, l, k); }
    public void requestSingleUpdate(String p, android.app.PendingIntent i) { android.util.Log.w("droine", "location updates by PendingIntent are not delivered"); }
    public void requestSingleUpdate(Criteria c, android.app.PendingIntent i) { requestSingleUpdate(NETWORK_PROVIDER, i); }

    public void requestLocationUpdates(String p, long ms, float m, LocationListener l) { requestLocationUpdates(p, ms, m, l, null); }
    public void requestLocationUpdates(String p, long ms, float m, LocationListener l, Looper k) { start(p, ms, l, on(k)); }
    public void requestLocationUpdates(String p, long ms, float m, Executor e, LocationListener l) { start(p, ms, l, e); }
    public void requestLocationUpdates(long ms, float m, Criteria c, LocationListener l, Looper k) { start(NETWORK_PROVIDER, ms, l, on(k)); }
    public void requestLocationUpdates(long ms, float m, Criteria c, Executor e, LocationListener l) { start(NETWORK_PROVIDER, ms, l, e); }
    public void requestLocationUpdates(String p, long ms, float m, android.app.PendingIntent i) { requestSingleUpdate(p, i); }
    public void requestLocationUpdates(long ms, float m, Criteria c, android.app.PendingIntent i) { requestSingleUpdate(NETWORK_PROVIDER, i); }

    private static void start(String p, long ms, LocationListener l, Executor e) {
        known(p);
        need();
        if (l == null) throw new IllegalArgumentException("invalid null listener");
        synchronized (UPDATES) {
            ScheduledFuture<?> old = UPDATES.remove(l);
            if (old != null) old.cancel(false);
            // Windows' answers change slowly; at most one a second.
            UPDATES.put(l, WORK.scheduleWithFixedDelay(() -> deliver(p, l, e, false), 0, Math.max(1000, ms), TimeUnit.MILLISECONDS));
        }
    }
    private static void deliver(String p, LocationListener l, Executor e, boolean once) {
        Location x = of(fix(), p);
        if (x != null) e.execute(() -> l.onLocationChanged(x));
        else if (once) e.execute(() -> l.onProviderDisabled(p));
    }
    public void removeUpdates(LocationListener l) {
        synchronized (UPDATES) {
            ScheduledFuture<?> f = UPDATES.remove(l);
            if (f != null) f.cancel(false);
        }
    }
    public void removeUpdates(android.app.PendingIntent i) {}
}

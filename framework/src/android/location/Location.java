package android.location;

import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

/** A position at a time, from a provider. */
public class Location implements Parcelable {
    public static final int FORMAT_DEGREES = 0, FORMAT_MINUTES = 1, FORMAT_SECONDS = 2;
    private String provider;
    private long time, nanos;
    private double lat, lon, alt, mslAlt;
    private float speed, bearing, acc, altAcc, speedAcc, bearingAcc, mslAltAcc;
    private boolean hasAlt, hasSpeed, hasBearing, hasAcc, hasAltAcc, hasSpeedAcc, hasBearingAcc, hasMsl, hasMslAcc, mock;
    private Bundle extras;

    public Location(String provider) { this.provider = provider; }
    public Location(Location l) { set(l); }
    public void set(Location l) {
        provider = l.provider; time = l.time; nanos = l.nanos; lat = l.lat; lon = l.lon; alt = l.alt; mslAlt = l.mslAlt;
        speed = l.speed; bearing = l.bearing; acc = l.acc; altAcc = l.altAcc; speedAcc = l.speedAcc; bearingAcc = l.bearingAcc; mslAltAcc = l.mslAltAcc;
        hasAlt = l.hasAlt; hasSpeed = l.hasSpeed; hasBearing = l.hasBearing; hasAcc = l.hasAcc; hasAltAcc = l.hasAltAcc; hasSpeedAcc = l.hasSpeedAcc;
        hasBearingAcc = l.hasBearingAcc; hasMsl = l.hasMsl; hasMslAcc = l.hasMslAcc; mock = l.mock; extras = l.extras == null ? null : new Bundle(l.extras);
    }
    public void reset() { set(new Location((String) null)); }

    public String getProvider() { return provider; }
    public void setProvider(String p) { provider = p; }
    public long getTime() { return time; }
    public void setTime(long t) { time = t; }
    public long getElapsedRealtimeNanos() { return nanos; }
    public long getElapsedRealtimeMillis() { return nanos / 1_000_000; }
    public long getElapsedRealtimeAgeMillis() { return android.os.SystemClock.elapsedRealtime() - getElapsedRealtimeMillis(); }
    public long getElapsedRealtimeAgeMillis(long now) { return now - getElapsedRealtimeMillis(); }
    public void setElapsedRealtimeNanos(long n) { nanos = n; }
    public boolean hasElapsedRealtimeUncertaintyNanos() { return false; }
    public double getElapsedRealtimeUncertaintyNanos() { return 0; }
    public void setElapsedRealtimeUncertaintyNanos(double n) {}
    public void removeElapsedRealtimeUncertaintyNanos() {}
    public double getLatitude() { return lat; }
    public void setLatitude(double v) { lat = v; }
    public double getLongitude() { return lon; }
    public void setLongitude(double v) { lon = v; }
    public boolean hasAltitude() { return hasAlt; }
    public double getAltitude() { return alt; }
    public void setAltitude(double v) { alt = v; hasAlt = true; }
    public void removeAltitude() { alt = 0; hasAlt = false; }
    public boolean hasSpeed() { return hasSpeed; }
    public float getSpeed() { return speed; }
    public void setSpeed(float v) { speed = v; hasSpeed = true; }
    public void removeSpeed() { speed = 0; hasSpeed = false; }
    public boolean hasBearing() { return hasBearing; }
    public float getBearing() { return bearing; }
    public void setBearing(float v) { bearing = (v % 360 + 360) % 360; hasBearing = true; }
    public void removeBearing() { bearing = 0; hasBearing = false; }
    public boolean hasAccuracy() { return hasAcc; }
    public float getAccuracy() { return acc; }
    public void setAccuracy(float v) { acc = v; hasAcc = true; }
    public void removeAccuracy() { acc = 0; hasAcc = false; }
    public boolean hasVerticalAccuracy() { return hasAltAcc; }
    public float getVerticalAccuracyMeters() { return altAcc; }
    public void setVerticalAccuracyMeters(float v) { altAcc = v; hasAltAcc = true; }
    public void removeVerticalAccuracy() { altAcc = 0; hasAltAcc = false; }
    public boolean hasSpeedAccuracy() { return hasSpeedAcc; }
    public float getSpeedAccuracyMetersPerSecond() { return speedAcc; }
    public void setSpeedAccuracyMetersPerSecond(float v) { speedAcc = v; hasSpeedAcc = true; }
    public void removeSpeedAccuracy() { speedAcc = 0; hasSpeedAcc = false; }
    public boolean hasBearingAccuracy() { return hasBearingAcc; }
    public float getBearingAccuracyDegrees() { return bearingAcc; }
    public void setBearingAccuracyDegrees(float v) { bearingAcc = v; hasBearingAcc = true; }
    public void removeBearingAccuracy() { bearingAcc = 0; hasBearingAcc = false; }
    public boolean hasMslAltitude() { return hasMsl; }
    public double getMslAltitudeMeters() { return mslAlt; }
    public void setMslAltitudeMeters(double v) { mslAlt = v; hasMsl = true; }
    public void removeMslAltitude() { hasMsl = false; }
    public boolean hasMslAltitudeAccuracy() { return hasMslAcc; }
    public float getMslAltitudeAccuracyMeters() { return mslAltAcc; }
    public void setMslAltitudeAccuracyMeters(float v) { mslAltAcc = v; hasMslAcc = true; }
    public void removeMslAltitudeAccuracy() { hasMslAcc = false; }
    public boolean isFromMockProvider() { return mock; }
    public boolean isMock() { return mock; }
    public void setMock(boolean m) { mock = m; }
    public Bundle getExtras() { return extras; }
    public void setExtras(Bundle b) { extras = b == null ? null : new Bundle(b); }
    public boolean isComplete() { return provider != null && hasAcc && time != 0 && nanos != 0; }

    private static final double R = 6_371_008.8;
    /** Distance in metres along the earth's surface; results[1] and [2] get the start and end bearings. */
    public static void distanceBetween(double lat1, double lon1, double lat2, double lon2, float[] results) {
        if (results == null || results.length < 1) throw new IllegalArgumentException("results is null or has length < 1");
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        results[0] = (float) (2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
        if (results.length > 1) results[1] = (float) bearing(p1, p2, dl);
        if (results.length > 2) { double b = bearing(p2, p1, -dl) + 180; results[2] = (float) (b > 180 ? b - 360 : b); }
    }
    private static double bearing(double p1, double p2, double dl) {
        double y = Math.sin(dl) * Math.cos(p2), x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        double b = Math.toDegrees(Math.atan2(y, x));
        return b > 180 ? b - 360 : b;
    }
    public float distanceTo(Location l) { float[] r = new float[1]; distanceBetween(lat, lon, l.lat, l.lon, r); return r[0]; }
    public float bearingTo(Location l) { float[] r = new float[2]; distanceBetween(lat, lon, l.lat, l.lon, r); return r[1]; }

    public static String convert(double d, int format) {
        if (d < -180 || d > 180 || Double.isNaN(d)) throw new IllegalArgumentException("coordinate=" + d);
        StringBuilder s = new StringBuilder();
        if (d < 0) { s.append('-'); d = -d; }
        java.text.DecimalFormat f = new java.text.DecimalFormat("###.#####", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.ROOT));
        if (format == FORMAT_MINUTES || format == FORMAT_SECONDS) {
            int deg = (int) Math.floor(d);
            s.append(deg).append(':');
            d = (d - deg) * 60;
            if (format == FORMAT_SECONDS) {
                int min = (int) Math.floor(d);
                s.append(min).append(':');
                d = (d - min) * 60;
            }
        }
        return s.append(f.format(d)).toString();
    }
    public static double convert(String c) {
        String[] p = c.split(":");
        double d = Math.abs(Double.parseDouble(p[0]));
        if (p.length > 1) d += Double.parseDouble(p[1]) / 60;
        if (p.length > 2) d += Double.parseDouble(p[2]) / 3600;
        return c.startsWith("-") ? -d : d;
    }

    @Override public String toString() {
        return "Location[" + provider + " " + String.format(java.util.Locale.ROOT, "%.6f,%.6f", lat, lon) + (hasAcc ? " hAcc=" + acc : "") + (time == 0 ? " t=?!?" : "") + (hasAlt ? " alt=" + alt : "") + "]";
    }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel p, int flags) {
        p.writeString(provider); p.writeLong(time); p.writeLong(nanos); p.writeDouble(lat); p.writeDouble(lon);
        p.writeInt(hasAlt ? 1 : 0); p.writeDouble(alt); p.writeInt(hasSpeed ? 1 : 0); p.writeFloat(speed);
        p.writeInt(hasBearing ? 1 : 0); p.writeFloat(bearing); p.writeInt(hasAcc ? 1 : 0); p.writeFloat(acc); p.writeInt(mock ? 1 : 0);
    }
    public static final Parcelable.Creator<Location> CREATOR = new Parcelable.Creator<>() {
        @Override public Location createFromParcel(Parcel p) {
            Location l = new Location(p.readString());
            l.time = p.readLong(); l.nanos = p.readLong(); l.lat = p.readDouble(); l.lon = p.readDouble();
            l.hasAlt = p.readInt() != 0; l.alt = p.readDouble(); l.hasSpeed = p.readInt() != 0; l.speed = p.readFloat();
            l.hasBearing = p.readInt() != 0; l.bearing = p.readFloat(); l.hasAcc = p.readInt() != 0; l.acc = p.readFloat(); l.mock = p.readInt() != 0;
            return l;
        }
        @Override public Location[] newArray(int n) { return new Location[n]; }
    };
}

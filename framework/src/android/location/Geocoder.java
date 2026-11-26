package android.location;

import android.content.Context;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Names of places. Droine has no geocoding service, as phones without one: lookups find nothing. */
public final class Geocoder {
    public interface GeocodeListener {
        void onGeocode(List<Address> a);
        default void onError(String message) {}
    }
    public Geocoder(Context c) {}
    public Geocoder(Context c, Locale l) {}
    public static boolean isPresent() { return false; }
    public List<Address> getFromLocation(double lat, double lon, int max) throws IOException { check(lat, lon); throw new IOException("Service not Available"); }
    public void getFromLocation(double lat, double lon, int max, GeocodeListener l) { check(lat, lon); l.onError("Service not Available"); }
    public List<Address> getFromLocationName(String name, int max) throws IOException { throw new IOException("Service not Available"); }
    public List<Address> getFromLocationName(String name, int max, double a, double b, double c, double d) throws IOException { throw new IOException("Service not Available"); }
    public void getFromLocationName(String name, int max, GeocodeListener l) { l.onError("Service not Available"); }
    private static void check(double lat, double lon) {
        if (lat < -90 || lat > 90) throw new IllegalArgumentException("latitude == " + lat);
        if (lon < -180 || lon > 180) throw new IllegalArgumentException("longitude == " + lon);
    }
}

package android.location;

import android.os.Bundle;
import java.util.List;

public interface LocationListener {
    void onLocationChanged(Location l);
    default void onLocationChanged(List<Location> l) { for (Location x : l) onLocationChanged(x); }
    default void onFlushComplete(int code) {}
    default void onStatusChanged(String provider, int status, Bundle extras) {}
    default void onProviderEnabled(String provider) {}
    default void onProviderDisabled(String provider) {}
}

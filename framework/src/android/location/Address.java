package android.location;

import android.os.Bundle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A place by its names. */
public class Address implements android.os.Parcelable {
    private final Locale locale;
    private final List<String> lines = new ArrayList<>();
    private String feature, admin, subAdmin, locality, subLocality, thoroughfare, subThoroughfare, premises, postal, countryCode, country, phone, url;
    private double lat, lon;
    private boolean hasLat, hasLon;
    private Bundle extras;
    public Address(Locale l) { locale = l; }
    public Locale getLocale() { return locale; }
    public int getMaxAddressLineIndex() { return lines.size() - 1; }
    public String getAddressLine(int i) { if (i < 0) throw new IllegalArgumentException("index = " + i + " < 0"); return i < lines.size() ? lines.get(i) : null; }
    public void setAddressLine(int i, String s) { if (i < 0) throw new IllegalArgumentException("index = " + i + " < 0"); while (lines.size() <= i) lines.add(null); lines.set(i, s); }
    public String getFeatureName() { return feature; }
    public void setFeatureName(String s) { feature = s; }
    public String getAdminArea() { return admin; }
    public void setAdminArea(String s) { admin = s; }
    public String getSubAdminArea() { return subAdmin; }
    public void setSubAdminArea(String s) { subAdmin = s; }
    public String getLocality() { return locality; }
    public void setLocality(String s) { locality = s; }
    public String getSubLocality() { return subLocality; }
    public void setSubLocality(String s) { subLocality = s; }
    public String getThoroughfare() { return thoroughfare; }
    public void setThoroughfare(String s) { thoroughfare = s; }
    public String getSubThoroughfare() { return subThoroughfare; }
    public void setSubThoroughfare(String s) { subThoroughfare = s; }
    public String getPremises() { return premises; }
    public void setPremises(String s) { premises = s; }
    public String getPostalCode() { return postal; }
    public void setPostalCode(String s) { postal = s; }
    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String s) { countryCode = s; }
    public String getCountryName() { return country; }
    public void setCountryName(String s) { country = s; }
    public boolean hasLatitude() { return hasLat; }
    public double getLatitude() { if (!hasLat) throw new IllegalStateException(); return lat; }
    public void setLatitude(double v) { lat = v; hasLat = true; }
    public void clearLatitude() { hasLat = false; }
    public boolean hasLongitude() { return hasLon; }
    public double getLongitude() { if (!hasLon) throw new IllegalStateException(); return lon; }
    public void setLongitude(double v) { lon = v; hasLon = true; }
    public void clearLongitude() { hasLon = false; }
    public String getPhone() { return phone; }
    public void setPhone(String s) { phone = s; }
    public String getUrl() { return url; }
    public void setUrl(String s) { url = s; }
    public Bundle getExtras() { return extras; }
    public void setExtras(Bundle b) { extras = b == null ? null : new Bundle(b); }
    @Override public String toString() { return "Address[addressLines=" + lines + ",feature=" + feature + ",admin=" + admin + ",locality=" + locality + ",countryCode=" + countryCode + ",countryName=" + country + "]"; }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(android.os.Parcel p, int f) {
        p.writeString(locale.toLanguageTag()); p.writeString(feature); p.writeString(admin); p.writeString(locality); p.writeString(countryCode); p.writeString(country);
        p.writeInt(hasLat ? 1 : 0); p.writeDouble(lat); p.writeInt(hasLon ? 1 : 0); p.writeDouble(lon);
    }
    public static final android.os.Parcelable.Creator<Address> CREATOR = new android.os.Parcelable.Creator<>() {
        @Override public Address createFromParcel(android.os.Parcel p) {
            Address a = new Address(Locale.forLanguageTag(p.readString()));
            a.feature = p.readString(); a.admin = p.readString(); a.locality = p.readString(); a.countryCode = p.readString(); a.country = p.readString();
            a.hasLat = p.readInt() != 0; a.lat = p.readDouble(); a.hasLon = p.readInt() != 0; a.lon = p.readDouble();
            return a;
        }
        @Override public Address[] newArray(int n) { return new Address[n]; }
    };
}

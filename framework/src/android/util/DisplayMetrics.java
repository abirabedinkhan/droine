package android.util;

public class DisplayMetrics {
    public static final int DENSITY_DEFAULT = 160, DENSITY_MEDIUM = 160, DENSITY_HIGH = 240, DENSITY_XHIGH = 320;
    public int widthPixels, heightPixels, densityDpi;
    public float density, scaledDensity, xdpi, ydpi;
    public void set(int w, int h, float d) { widthPixels = w; heightPixels = h; density = scaledDensity = d; densityDpi = Math.round(d * 160); xdpi = ydpi = densityDpi; }
    public void setTo(DisplayMetrics o) { set(o.widthPixels, o.heightPixels, o.density); }
}

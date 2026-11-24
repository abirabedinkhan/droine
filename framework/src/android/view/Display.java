package android.view;

import android.content.res.Resources;
import android.graphics.Point;
import android.util.DisplayMetrics;

public final class Display {
    public void getMetrics(DisplayMetrics m) { m.setTo(Resources.getSystem().getDisplayMetrics()); }
    public void getRealMetrics(DisplayMetrics m) { getMetrics(m); }
    public void getSize(Point p) { DisplayMetrics m = Resources.getSystem().getDisplayMetrics(); p.set(m.widthPixels, m.heightPixels); }
    public int getWidth() { return Resources.getSystem().getDisplayMetrics().widthPixels; }
    public int getHeight() { return Resources.getSystem().getDisplayMetrics().heightPixels; }
    public int getRotation() { return 0; }
    public float getRefreshRate() { return 60; }
}

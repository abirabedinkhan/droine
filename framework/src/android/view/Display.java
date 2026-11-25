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
    public void getRealSize(Point p) { getSize(p); }
    public void getRectSize(android.graphics.Rect r) { r.set(0, 0, getWidth(), getHeight()); }
    public void getCurrentSizeRange(Point small, Point large) {
        int w = getWidth(), h = getHeight();
        small.set(Math.min(w, h), Math.min(w, h));
        large.set(Math.max(w, h), Math.max(w, h));
    }
    public int getDisplayId() { return DEFAULT_DISPLAY; }
    public String getName() { return "Droine"; }
    public boolean isValid() { return true; }
    public int getOrientation() { return 0; }
    public int getState() { return STATE_ON; }
    public int getFlags() { return 0; }
    public boolean isHdr() { return false; }
    public boolean isWideColorGamut() { return false; }
    public float[] getSupportedRefreshRates() { return new float[] {60}; }
    public Mode getMode() { return new Mode(1, getWidth(), getHeight(), 60); }
    public Mode[] getSupportedModes() { return new Mode[] {getMode()}; }
    public static final int DEFAULT_DISPLAY = 0, STATE_ON = 2;
    public static final class Mode {
        private final int id, w, h;
        private final float rate;
        public Mode(int w, int h, float rate) { this(0, w, h, rate); }
        public Mode(int id, int w, int h, float rate) { this.id = id; this.w = w; this.h = h; this.rate = rate; }
        public int getModeId() { return id; }
        public int getPhysicalWidth() { return w; }
        public int getPhysicalHeight() { return h; }
        public float getRefreshRate() { return rate; }
        public float[] getAlternativeRefreshRates() { return new float[0]; }
        public int[] getSupportedHdrTypes() { return new int[0]; }
        public boolean matches(int w, int h, float r) { return w == this.w && h == this.h && Math.abs(r - rate) < .01f; }
        @Override public boolean equals(Object o) { return o instanceof Mode m && m.id == id && matches(m.w, m.h, m.rate); }
        @Override public int hashCode() { return w * 31 + h; }
    }
}

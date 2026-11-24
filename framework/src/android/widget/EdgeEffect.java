package android.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;

/** Overscroll is not drawn. */
public class EdgeEffect {
    public EdgeEffect(Context c) {}
    public EdgeEffect(Context c, AttributeSet a) {}
    public void setSize(int w, int h) {}
    public boolean isFinished() { return true; }
    public void finish() {}
    public void onPull(float d) {}
    public void onPull(float d, float x) {}
    public float onPullDistance(float d, float x) { return 0; }
    public float getDistance() { return 0; }
    public void onRelease() {}
    public void onAbsorb(int v) {}
    public void setColor(int c) {}
    public int getColor() { return 0; }
    public boolean draw(Canvas c) { return false; }
    public int getMaxHeight() { return 0; }
}

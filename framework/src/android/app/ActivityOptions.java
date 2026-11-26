package android.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.Pair;
import android.view.View;

/** Animations between activities, which are not shown. */
public class ActivityOptions {
    private ActivityOptions() {}
    public static ActivityOptions makeBasic() { return new ActivityOptions(); }
    public static ActivityOptions makeCustomAnimation(Context c, int in, int out) { return makeBasic(); }
    public static ActivityOptions makeCustomAnimation(Context c, int in, int out, int color) { return makeBasic(); }
    public static ActivityOptions makeScaleUpAnimation(View v, int x, int y, int w, int h) { return makeBasic(); }
    public static ActivityOptions makeClipRevealAnimation(View v, int x, int y, int w, int h) { return makeBasic(); }
    public static ActivityOptions makeThumbnailScaleUpAnimation(View v, Bitmap b, int x, int y) { return makeBasic(); }
    public static ActivityOptions makeSceneTransitionAnimation(Activity a, View v, String n) { return makeBasic(); }
    @SafeVarargs public static ActivityOptions makeSceneTransitionAnimation(Activity a, Pair<View, String>... p) { return makeBasic(); }
    public Bundle toBundle() { return new Bundle(); }
    public void update(ActivityOptions o) {}
    public ActivityOptions setLaunchDisplayId(int d) { return this; }
    public ActivityOptions setShareIdentityEnabled(boolean on) { return this; }
    public boolean isShareIdentityEnabled() { return false; }
    public ActivityOptions setPendingIntentBackgroundActivityStartMode(int m) { return this; }
    public ActivityOptions setPendingIntentCreatorBackgroundActivityStartMode(int m) { return this; }
    public ActivityOptions setLaunchBounds(android.graphics.Rect r) { return this; }
    public ActivityOptions setLockTaskEnabled(boolean on) { return this; }
    public ActivityOptions setSplashScreenStyle(int s) { return this; }
    public int getLaunchDisplayId() { return -1; }
}

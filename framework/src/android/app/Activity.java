package android.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.*;

public class Activity extends ContextThemeWrapper implements LayoutInflater.Factory2, Window.Callback, KeyEvent.Callback, android.content.ComponentCallbacks2 {
    public static final int RESULT_OK = -1, RESULT_CANCELED = 0, RESULT_FIRST_USER = 1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    Intent intent;
    ComponentName component;
    Window window;
    boolean finished, destroyed, resumed;
    int resultCode, requestCode = -1;
    Intent resultData;
    Activity caller;
    private CharSequence title;
    final FragmentManager fragments = new FragmentManager(this);
    public FragmentManager getFragmentManager() { return fragments; }
    private ActionBar bar;
    private boolean barChecked, noTitle;

    final void attach(Context base, Intent i, ComponentName c, int theme) {
        attachBaseContext(base);
        intent = i;
        component = c;
        if (theme != 0) setTheme(theme);
        window = new Window(this);
        window.setCallback(this);
        title = System.getProperty("droine.label");
    }
    protected void onCreate(Bundle b) {}
    protected void onPostCreate(Bundle b) {}
    protected void onStart() {}
    protected void onRestart() {}
    protected void onRestoreInstanceState(Bundle b) {}
    protected void onResume() {}
    protected void onPostResume() {}
    protected void onPause() {}
    protected void onStop() {}
    protected void onDestroy() {}
    protected void onSaveInstanceState(Bundle b) {}
    protected void onNewIntent(Intent i) {}
    protected void onActivityResult(int req, int res, Intent d) {}
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {}
    public void onConfigurationChanged(Configuration c) {}
    public void onWindowFocusChanged(boolean f) {}
    public void onAttachedToWindow() {}
    public void onDetachedFromWindow() {}
    public void onContentChanged() {}
    public void onUserInteraction() {}
    protected void onUserLeaveHint() {}
    public void onLowMemory() {}
    public void onTrimMemory(int l) {}
    public void onBackPressed() { finish(); }
    final void create(Bundle b) { onCreate(b); fragments.move(1, b); }

    public Window getWindow() { return window; }
    public WindowManager getWindowManager() { return new android.view.WindowManagerImpl(); }
    public LayoutInflater getLayoutInflater() { return LayoutInflater.from(this); }
    /** Creates the action bar if the theme wants one. */
    final void initBar() {
        if (barChecked) return;
        barChecked = true;
        if (noTitle || !getTheme().wantsActionBar()) return;
        bar = new ActionBar(this);
        window.setBar(bar.bar, (int) (56 * getResources().getDisplayMetrics().density));
    }
    public ActionBar getActionBar() { initBar(); return bar; }
    public MenuInflater getMenuInflater() { return new MenuInflater(this); }
    public boolean onCreateOptionsMenu(Menu m) { return true; }
    public boolean onPrepareOptionsMenu(Menu m) { return true; }
    public boolean onOptionsItemSelected(MenuItem i) { return false; }
    public void onOptionsMenuClosed(Menu m) {}
    public boolean onMenuOpened(int f, Menu m) { return true; }
    public boolean onMenuItemSelected(int f, MenuItem i) { return onOptionsItemSelected(i); }
    public void openOptionsMenu() { if (bar != null) bar.openOverflow(); }
    public void invalidateOptionsMenu() {
        if (bar == null) return;
        MenuImpl m = new MenuImpl(this);
        if (onCreateOptionsMenu(m)) onPrepareOptionsMenu(m);
        bar.setMenu(m);
    }
    public void setContentView(int id) { initBar(); window.setContentView(id); onContentChanged(); }
    public void setContentView(View v) { initBar(); window.setContentView(v); onContentChanged(); }
    public void setContentView(View v, ViewGroup.LayoutParams p) { initBar(); window.setContentView(v, p); onContentChanged(); }
    public void addContentView(View v, ViewGroup.LayoutParams p) { window.addContentView(v, p); }
    @SuppressWarnings("unchecked") public <T extends View> T findViewById(int id) { return (T) window.getDecorView().findViewById(id); }
    public final <T extends View> T requireViewById(int id) { T v = findViewById(id); if (v == null) throw new IllegalArgumentException("ID does not reference a View inside this Activity"); return v; }
    public View getCurrentFocus() { return window.getDecorView().findFocus(); }
    public final boolean requestWindowFeature(int f) { if (f == Window.FEATURE_NO_TITLE) noTitle = true; return true; }
    public Intent getIntent() { return intent; }
    public void setIntent(Intent i) { intent = i; }
    public ComponentName getComponentName() { return component; }
    public String getLocalClassName() { return component.getShortClassName(); }
    public final Application getApplication() { return ContextImpl.app; }
    public SharedPreferences getPreferences(int mode) { return getSharedPreferences(getLocalClassName(), mode); }
    public CharSequence getTitle() { return title; }
    public void setTitle(CharSequence t) { title = t; if (bar != null) bar.setTitle(t); if (resumed) ActivityStack.get().retitle(); }
    public void setTitle(int id) { setTitle(getText(id)); }
    public final void runOnUiThread(Runnable r) { if (Looper.getMainLooper().isCurrentThread()) r.run(); else handler.post(r); }
    @Override public void startActivity(Intent i) { startActivityForResult(i, -1); }
    @Override public void startActivity(Intent i, Bundle o) { startActivityForResult(i, -1); }
    public void startActivityForResult(Intent i, int req) { ActivityStack.get().start(i, this, req); }
    public void startActivityForResult(Intent i, int req, Bundle o) { startActivityForResult(i, req); }
    public final void setResult(int c) { resultCode = c; resultData = null; }
    public final void setResult(int c, Intent d) { resultCode = c; resultData = d; }
    public void finish() { if (!finished) { finished = true; ActivityStack.get().finish(this); } }
    public void finishAffinity() { ActivityStack.get().finishAll(); }
    public void finishAndRemoveTask() { finish(); }
    public boolean isFinishing() { return finished; }
    public boolean isDestroyed() { return destroyed; }
    public boolean isChangingConfigurations() { return false; }
    public boolean isTaskRoot() { return ActivityStack.get().isRoot(this); }
    /** The task is the app's window, which goes to the back by minimising. Apps call this when back
     *  is pressed on their first screen, and fall back to super.onBackPressed if it fails. */
    public boolean moveTaskToBack(boolean nonRoot) {
        if (!nonRoot && !isTaskRoot()) return false;
        dev.droine.host.Native.minimize();
        return true;
    }
    public void recreate() { ActivityStack.get().recreate(this); }
    public void setRequestedOrientation(int o) {}
    public int getRequestedOrientation() { return -1; }
    public int getTaskId() { return 1; }
    public final void setVolumeControlStream(int s) {}
    public Uri getReferrer() { return null; }
    public final void requestPermissions(String[] p, int req) {
        handler.post(() -> {
            int[] r = new int[p.length];
            for (int i = 0; i < p.length; i++) r[i] = Permissions.request(p[i]);
            onRequestPermissionsResult(req, p, r);
        });
    }
    public boolean shouldShowRequestPermissionRationale(String p) { return false; }
    public boolean dispatchTouchEvent(MotionEvent e) { onUserInteraction(); return window.superDispatchTouchEvent(e) || onTouchEvent(e); }
    public boolean dispatchKeyEvent(KeyEvent e) {
        onUserInteraction();
        return window.superDispatchKeyEvent(e) || (e.getAction() == KeyEvent.ACTION_DOWN ? onKeyDown(e.getKeyCode(), e) : onKeyUp(e.getKeyCode(), e));
    }
    public boolean onTouchEvent(MotionEvent e) { return false; }
    public boolean onKeyDown(int c, KeyEvent e) { return c == KeyEvent.KEYCODE_BACK; }
    private final android.window.OnBackInvokedDispatcher.Impl back = new android.window.OnBackInvokedDispatcher.Impl();
    public android.window.OnBackInvokedDispatcher getOnBackInvokedDispatcher() { return back; }
    public boolean onKeyUp(int c, KeyEvent e) { if (c == KeyEvent.KEYCODE_BACK) { if (!back.dispatch()) onBackPressed(); return true; } if (c == KeyEvent.KEYCODE_MENU) { openOptionsMenu(); return true; } return false; }
    public boolean onKeyLongPress(int c, KeyEvent e) { return false; }
    public boolean onKeyMultiple(int c, int n, KeyEvent e) { return false; }
    public View onCreateView(String n, Context c, AttributeSet a) { return null; }
    public View onCreateView(View p, String n, Context c, AttributeSet a) { return onCreateView(n, c, a); }
    public boolean hasWindowFocus() { return resumed; }
    public boolean isChild() { return false; }
    public boolean isInMultiWindowMode() { return false; }
    public boolean isInPictureInPictureMode() { return false; }
    public ComponentName getCallingActivity() { return caller == null ? null : caller.component; }
    public String getCallingPackage() { return caller == null ? null : getPackageName(); }
    private android.window.SplashScreen splash;
    public final android.window.SplashScreen getSplashScreen() { if (splash == null) splash = new android.window.SplashScreen.Impl(); return splash; }
    public Object getLastNonConfigurationInstance() { return null; }
    public Object onRetainNonConfigurationInstance() { return null; }
    public Display getDisplay() { return new Display(); }
    public void onCreate(Bundle b, android.os.PersistableBundle p) { onCreate(b); }
    public boolean startActivityIfNeeded(Intent i, int r) { startActivityForResult(i, r); return true; }
    public void finishAfterTransition() { finish(); }
    public void finishActivity(int r) {}
    public Intent getParentActivityIntent() { return null; }
    public boolean navigateUpTo(Intent i) { finish(); return true; }
    public boolean shouldUpRecreateTask(Intent i) { return false; }
    public boolean onCreatePanelMenu(int f, Menu m) { return f != 0 || onCreateOptionsMenu(m); }
    public boolean onPreparePanel(int f, View v, Menu m) { return true; }
    public void onPanelClosed(int f, Menu m) {}
    public View onCreatePanelView(int f) { return null; }
    protected void onTitleChanged(CharSequence t, int c) {}
    public boolean dispatchKeyShortcutEvent(KeyEvent e) { return false; }
    public boolean dispatchTrackballEvent(MotionEvent e) { return false; }
    public boolean dispatchGenericMotionEvent(MotionEvent e) { return window.getDecorView().dispatchGenericMotionEvent(e); }
    final java.util.List<Application.ActivityLifecycleCallbacks> callbacks = new java.util.ArrayList<>();
    boolean started;
    public void registerActivityLifecycleCallbacks(Application.ActivityLifecycleCallbacks c) { callbacks.add(c); }
    public void unregisterActivityLifecycleCallbacks(Application.ActivityLifecycleCallbacks c) { callbacks.remove(c); }
    public void reportFullyDrawn() {}
    public void dump(String p, java.io.FileDescriptor f, java.io.PrintWriter w, String[] a) {}
    int enterAnim = -1, exitAnim = -1;
    /** Animations for the activity change being made; 0 means none. */
    public void overridePendingTransition(int in, int out) { ActivityStack.get().override(in, out); }
    public void overridePendingTransition(int in, int out, int color) { overridePendingTransition(in, out); }
    public void overrideActivityTransition(int type, int in, int out) { if (type == 0) { enterAnim = in; exitAnim = out; } else { closeEnter = in; closeExit = out; } }
    public void overrideActivityTransition(int type, int in, int out, int color) { overrideActivityTransition(type, in, out); }
    int closeEnter = -1, closeExit = -1;
}

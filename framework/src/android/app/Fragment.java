package android.app;

import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.os.Bundle;
import android.view.View;

/** Headless fragments: lifecycle only, no view hierarchy. */
public class Fragment implements android.content.ComponentCallbacks2 {
    Activity host;
    String tag;
    int state;
    private Bundle args;
    public final Activity getActivity() { return host; }
    public Context getContext() { return host; }
    public final String getTag() { return tag; }
    public final boolean isAdded() { return host != null; }
    public final boolean isResumed() { return state >= 3; }
    public final boolean isDetached() { return host == null; }
    public final boolean isRemoving() { return false; }
    public final boolean isVisible() { return false; }
    public final Resources getResources() { return host.getResources(); }
    public final FragmentManager getFragmentManager() { return host == null ? null : host.getFragmentManager(); }
    public final FragmentManager getChildFragmentManager() { return getFragmentManager(); }
    public final Fragment getParentFragment() { return null; }
    public void setArguments(Bundle b) { args = b; }
    public final Bundle getArguments() { return args; }
    public void setRetainInstance(boolean b) {}
    public View getView() { return null; }
    public void startActivity(Intent i) { host.startActivity(i); }
    public void startActivityForResult(Intent i, int r) { host.startActivityForResult(i, r); }
    public final void requestPermissions(String[] p, int r) { host.requestPermissions(p, r); }
    public boolean shouldShowRequestPermissionRationale(String p) { return false; }
    public void onAttach(Context c) { onAttach(host); }
    public void onAttach(Activity a) {}
    public void onCreate(Bundle b) {}
    public void onActivityCreated(Bundle b) {}
    public void onStart() {}
    public void onResume() {}
    public void onPause() {}
    public void onStop() {}
    public void onDestroyView() {}
    public void onDestroy() {}
    public void onDetach() {}
    public void onSaveInstanceState(Bundle b) {}
    public void onActivityResult(int q, int r, Intent d) {}
    public void onRequestPermissionsResult(int q, String[] p, int[] r) {}
    public void onHiddenChanged(boolean b) {}
    public void onConfigurationChanged(android.content.res.Configuration c) {}
    public void onLowMemory() {}
    public void onTrimMemory(int l) {}
    /** Moves to 0 detached, 1 created, 2 started or 3 resumed. */
    void to(int want, Bundle b) {
        while (state < want) switch (++state) {
            case 1 -> { onAttach((Context) host); onCreate(b); onActivityCreated(b); }
            case 2 -> onStart();
            default -> onResume();
        }
        while (state > want) switch (state--) {
            case 3 -> onPause();
            case 2 -> onStop();
            default -> { onDestroyView(); onDestroy(); onDetach(); }
        }
    }
}

package android.app;

import android.content.*;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import dev.droine.host.Native;
import dev.droine.host.Screen;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The single task: activity lifecycle, results and event routing. */
public final class ActivityStack {
    /** Activities whose view tree goes to the log 10 and 30 s after they resume: dump.txt in Droine's folder, one class a line. */
    private static final java.util.Set<String> DUMP = dumpList();
    private static java.util.Set<String> dumpList() {
        try {
            String home = System.getenv("DROINE_HOME");
            java.nio.file.Path p = home == null ? null : java.nio.file.Path.of(home, "dump.txt");
            if (p == null || !java.nio.file.Files.isRegularFile(p)) return java.util.Set.of();
            return new java.util.HashSet<>(java.nio.file.Files.readAllLines(p).stream().map(String::trim).filter(x -> !x.isEmpty()).toList());
        } catch (Exception e) { return java.util.Set.of(); }
    }
    private static final ActivityStack INSTANCE = new ActivityStack();
    private final List<Activity> stack = new ArrayList<>();
    private final Map<String, Integer> themes = new HashMap<>();
    private Handler handler;
    private boolean launched;
    /** Starts that are queued; the task must not end before they ran. */
    private final java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger();
    private Activity front;

    public static ActivityStack get() { return INSTANCE; }

    static Object make(String cls) {
        try {
            return Class.forName(cls).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Unable to instantiate " + cls, e);
        }
    }

    public void boot() {
        handler = new Handler(Looper.getMainLooper());
        for (String s : System.getProperty("droine.activities").split(",")) {
            String[] kv = s.split("=");
            if (kv.length == 2) themes.put(kv[0], Integer.parseUnsignedInt(kv[1]));
        }
    }

    /** Runs once the window size is known. */
    private void launch() {
        String cls = System.getProperty("droine.application");
        Application a = cls.isEmpty() ? new Application() : (Application) make(cls);
        ContextImpl.app = a;
        a.attach(new ContextImpl(a));
        var providers = new ArrayList<>(android.content.pm.Manifest.get().providers.values());
        providers.sort((x, y) -> y.initOrder - x.initOrder);
        String main = System.getProperty("droine.package");
        for (var p : providers) {
            // Providers of other processes are not started; Droine runs a single process.
            if (p.enabled && p.processName.equals(main)) ((android.content.ContentProvider) make(p.name)).attachInfo(a, p);
        }
        a.onCreate();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(System.getProperty("droine.package"), System.getProperty("droine.launcher"));
        start(i, null, -1);
    }

    /** The application, for providers Droine makes itself. */
    public static android.content.Context appContext() { return ContextImpl.app; }

    /** Tells the application's callbacks, then the activity's own; the other way round on the way down. */
    private void each(Activity a, boolean up, Consumer<Application.ActivityLifecycleCallbacks> f) {
        List<Application.ActivityLifecycleCallbacks> app = new ArrayList<>(ContextImpl.app.callbacks), own = new ArrayList<>(a.callbacks);
        if (up) { app.forEach(f); own.forEach(f); return; }
        java.util.Collections.reverse(own);
        own.forEach(f);
        app.forEach(f);
    }
    private void started(Activity a) {
        each(a, true, x -> x.onActivityPreStarted(a));
        a.started = true;
        a.onStart();
        a.fragments.move(2, null);
        each(a, true, x -> x.onActivityStarted(a));
        each(a, true, x -> x.onActivityPostStarted(a));
    }
    private void stopped(Activity a, int fragments) {
        each(a, false, x -> x.onActivityPreStopped(a));
        a.started = false;
        a.fragments.move(fragments, null);
        a.onStop();
        each(a, false, x -> x.onActivityStopped(a));
        each(a, false, x -> x.onActivityPostStopped(a));
    }

    private int in = -1, out = -1;
    private boolean closing;
    /** Applies to the change that is queued or under way. */
    void override(int a, int b) { in = a; out = b; }
    private static android.view.animation.Animation load(Activity a, int id) {
        if (id == 0) return null;
        try {
            return android.view.animation.AnimationUtils.loadAnimation(a, id);
        } catch (RuntimeException e) {
            Log.w("droine", "cannot load window animation: " + e);
            return null;
        }
    }
    /** The platform's usual change: a short slide with a fade. */
    private static android.view.animation.Animation usual(boolean enter, boolean close) {
        var s = new android.view.animation.AnimationSet(true);
        s.addAnimation(enter ? new android.view.animation.AlphaAnimation(close ? 1 : 0, 1) : new android.view.animation.AlphaAnimation(1, close ? 0 : 1));
        int rel = android.view.animation.Animation.RELATIVE_TO_SELF;
        float from = enter == close ? 0 : enter ? .08f : 0, to = enter == close ? 0 : enter ? 0 : .08f;
        s.addAnimation(new android.view.animation.TranslateAnimation(rel, from, rel, to, rel, 0, rel, 0));
        s.setDuration(220);
        s.setInterpolator(new android.view.animation.DecelerateInterpolator());
        return s;
    }
    private void animateChange(Activity a, Activity old, boolean close) {
        int i = in, o = out;
        in = out = -1;
        Activity rule = close ? old : a;
        if (rule != null && i < 0) { i = close ? rule.closeEnter : rule.enterAnim; o = close ? rule.closeExit : rule.exitAnim; }
        var x = i < 0 ? usual(true, close) : load(a, i);
        var y = old == null ? null : o < 0 ? usual(false, close) : load(old, o);
        if (x != null) a.window.getDecorView().startAnimation(x);
        if (y != null) Screen.get().leave(old.window.getDecorView(), y, close);
    }

    void start(Intent i, Activity caller, int req) {
        Intent it = new Intent(i);
        if (Intent.ACTION_CHOOSER.equals(it.getAction())) it = i.getParcelableExtra(Intent.EXTRA_INTENT);
        ComponentName c = it.getComponent();
        if (c == null) { external(it); return; }
        if (!themes.containsKey(c.getClassName())) throw new ActivityNotFoundException("Unable to find explicit activity class " + c + "; have you declared this activity in your AndroidManifest.xml?");
        Intent go = it;
        pending.incrementAndGet();
        handler.post(() -> {
            pending.decrementAndGet();
            Log.i("droine", "starting " + c.getClassName());
            Activity top = top();
            if ((go.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TASK) != 0) for (Activity x : new ArrayList<>(stack)) { x.finished = true; destroy(x); }
            if ((go.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TOP) != 0 && stack.stream().anyMatch(x -> x.component.equals(c))) {
                while (!top().component.equals(c)) { Activity x = top(); x.finished = true; destroy(x); }
                newIntent(top(), go);
                settle();
                return;
            }
            var info = android.content.pm.Manifest.get().activities.get(c.getClassName());
            int mode = info == null ? 0 : info.launchMode;
            // singleTask and singleInstance: the existing one, with everything above it closed.
            if (mode >= 2 && stack.stream().anyMatch(x -> x.component.equals(c) && !x.finished)) {
                while (!top().component.equals(c)) { Activity x = top(); x.finished = true; destroy(x); }
                newIntent(top(), go);
                settle();
                return;
            }
            if (((go.getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0 || mode == 1) && top != null && top.component.equals(c)) { newIntent(top, go); return; }
            if (front != null) pause();
            Activity a = (Activity) make(c.getClassName());
            a.caller = caller;
            a.requestCode = req;
            a.attach(new ContextImpl(a), go, c, themes.get(c.getClassName()));
            stack.add(a);
            create(a, null);
            changing = top;
            closing = false;
            settle();
            changing = null;
            in = out = -1;
            if (top != null && stack.contains(top) && !top.finished) stop(top);
        });
    }

    /** A resumed activity is paused while it receives the intent. */
    private void newIntent(Activity a, Intent i) {
        boolean was = a == front;
        if (was) pause();
        a.onNewIntent(i);
        if (was) settle();
    }

    private void external(Intent i) {
        Uri u = i.getData();
        String s = u == null ? null : u.getScheme();
        boolean web = Intent.ACTION_VIEW.equals(i.getAction()) && ("http".equals(s) || "https".equals(s));
        // System settings pages exist on every phone and apps open them without checking; Droine
        // has none, so the request is noted and the app goes on.
        if (i.getAction() != null && i.getAction().startsWith("android.settings.")) {
            Log.w("droine", "system settings are not available: " + i.getAction());
            return;
        }
        if (!web) throw new ActivityNotFoundException("No Activity found to handle " + i);
        // Opening the browser leaves the app's sandbox, so the user decides.
        if (Native.ask(System.getProperty("droine.label"), "Open this link in your browser?\n\n" + u)) {
            try {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", u.toString()).start();
            } catch (java.io.IOException e) {
                throw new ActivityNotFoundException(e.getMessage());
            }
        }
    }

    private Activity top() { return stack.isEmpty() ? null : stack.get(stack.size() - 1); }

    private void create(Activity a, Bundle b) {
        each(a, true, x -> x.onActivityPreCreated(a, b));
        a.create(b);
        each(a, true, x -> x.onActivityCreated(a, b));
        each(a, true, x -> x.onActivityPostCreated(a, b));
        // An activity that finished in onCreate is not started, as on Android.
        if (a.finished) return;
        started(a);
        if (b != null) a.onRestoreInstanceState(b);
        a.onPostCreate(b);
    }

    private void pause() {
        Activity a = front;
        front = null;
        a.resumed = false;
        each(a, false, x -> x.onActivityPrePaused(a));
        a.fragments.move(2, null);
        a.onPause();
        each(a, false, x -> x.onActivityPaused(a));
        each(a, false, x -> x.onActivityPostPaused(a));
    }

    private void stop(Activity a) {
        Screen.get().remove(a.window.getDecorView());
        stopped(a, 1);
        Bundle b = new Bundle();
        each(a, false, x -> x.onActivityPreSaveInstanceState(a, b));
        a.onSaveInstanceState(b);
        each(a, false, x -> x.onActivitySaveInstanceState(a, b));
        each(a, false, x -> x.onActivityPostSaveInstanceState(a, b));
    }

    private void destroy(Activity a) {
        if (a == front) pause();
        Screen.get().remove(a.window.getDecorView());
        if (a.started) stopped(a, 1);
        each(a, false, x -> x.onActivityPreDestroyed(a));
        a.fragments.move(0, null);
        a.onDestroy();
        a.destroyed = true;
        each(a, false, x -> x.onActivityDestroyed(a));
        each(a, false, x -> x.onActivityPostDestroyed(a));
        Screen.get().removeOwned(a);
        stack.remove(a);
    }

    /** Brings the top activity to the resumed state, dropping finished ones. */
    private Activity changing;
    private void settle() {
        Activity a;
        while ((a = top()) != null && a.finished) destroy(a);
        if (a == null && pending.get() > 0) return;
        if (a == null) { Log.i("droine", "last activity finished"); quit(); return; }
        if (a == front) return;
        Activity t = a;
        if (!Screen.get().has(a.window.getDecorView())) {
            if (a.window.wasShown) { a.onRestart(); started(a); }
            if (!a.window.wasShown) { a.initBar(); a.invalidateOptionsMenu(); }
            a.window.wasShown = true;
            Screen.get().addActivity(a);
            if (changing != null) animateChange(a, changing, closing);
        }
        front = a;
        each(a, true, x -> x.onActivityPreResumed(t));
        a.onResume();
        a.fragments.move(3, null);
        a.resumed = true;
        each(a, true, x -> x.onActivityResumed(t));
        each(a, true, x -> x.onActivityPostResumed(t));
        a.onPostResume();
        Log.i("droine", "resumed " + a.component.getClassName());
        if (DUMP.contains(a.component.getClassName())) { Activity shown = a; for (int ms : new int[] {10000, 30000}) handler.postDelayed(() -> { if (front == shown) dev.droine.host.Screen.get().dumpAll(); }, ms); }
        a.onWindowFocusChanged(true);
        a.getWindow().getDecorView().getViewTreeObserver().hostWindowFocus(true);
        retitle();
    }

    void finish(Activity a) {
        handler.post(() -> {
            if (!stack.contains(a)) return;
            Activity c = a.caller;
            if (a == front) pause();
            if (c != null && a.requestCode >= 0 && stack.contains(c)) c.onActivityResult(a.requestCode, a.resultCode, a.resultData);
            changing = a == top() && a.window.wasShown ? a : null;
            closing = true;
            destroy(a);
            settle();
            changing = null;
            in = out = -1;
        });
    }

    void recreate(Activity a) {
        handler.post(() -> {
            int i = stack.indexOf(a);
            if (i < 0) return;
            Bundle b = new Bundle();
            a.onSaveInstanceState(b);
            destroy(a);
            Activity n = (Activity) make(a.component.getClassName());
            n.caller = a.caller;
            n.requestCode = a.requestCode;
            n.attach(new ContextImpl(n), a.intent, a.component, themes.get(a.component.getClassName()));
            stack.add(i, n);
            create(n, b);
            settle();
        });
    }

    void finishAll() { handler.post(() -> { stack.forEach(a -> a.finished = true); settle(); }); }
    boolean isRoot(Activity a) { return !stack.isEmpty() && stack.get(0) == a; }
    void retitle() {
        String label = System.getProperty("droine.label");
        CharSequence t = front == null ? label : front.getTitle();
        Native.setTitle(t == null || t.length() == 0 ? label : t.toString());
    }
    private void quit() { Looper.getMainLooper().quit(); Native.quit(); }

    /** Runs on the input thread: decodes host events and posts them to the main looper. */
    public void inputLoop() {
        for (byte[] e; (e = Native.nextEvent()) != null; ) {
            ByteBuffer b = ByteBuffer.wrap(e).order(ByteOrder.LITTLE_ENDIAN);
            switch (b.get()) {
                case 1 -> {
                    int a = b.getInt();
                    float x = b.getFloat(), y = b.getFloat(), dx = b.getFloat(), dy = b.getFloat();
                    long t = android.os.SystemClock.uptimeMillis();
                    handler.post(() -> { MotionEvent m = new MotionEvent(a, x, y, dx, dy); m.hostTime(t); Screen.get().touch(m); });
                }
                case 2 -> {
                    KeyEvent k = new KeyEvent(b.getInt(), b.getInt(), b.getInt());
                    handler.post(() -> Screen.get().key(k));
                }
                case 3 -> {
                    String s = StandardCharsets.UTF_8.decode(b).toString();
                    handler.post(() -> Screen.get().text(s));
                }
                case 4 -> {
                    int w = b.getInt(), h = b.getInt();
                    float d = b.getFloat();
                    handler.post(() -> resize(w, h, d));
                }
                case 5 -> handler.post(this::finishAll);
                case 7 -> {
                    int id = b.getInt(), what = b.getInt(), extra = b.getInt();
                    String s = StandardCharsets.UTF_8.decode(b).toString();
                    handler.post(() -> android.webkit.WebView.hostEvent(id, what, extra, s));
                }
                case 6 -> {
                    boolean on = b.get() != 0;
                    handler.post(() -> { if (front != null) { front.onWindowFocusChanged(on); front.getWindow().getDecorView().getViewTreeObserver().hostWindowFocus(on); } });
                }
                default -> Log.w("droine", "unknown event");
            }
        }
    }

    private void resize(int w, int h, float d) {
        Resources.getSystem().update(w, h, d);
        Screen.get().resize();
        if (!launched) {
            launched = true;
            launch();
        } else if (front != null) {
            // Windows resize continuously, so activities always get the callback, never a restart.
            ContextImpl.app.onConfigurationChanged(Resources.getSystem().getConfiguration());
            Context.configurationChanged(Resources.getSystem().getConfiguration());
            front.onConfigurationChanged(Resources.getSystem().getConfiguration());
        }
    }
}

package dev.droine.host;

import android.app.ActivityStack;
import android.os.Looper;
import android.util.Log;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

/** JVM entry point, called by droine-host on the app's main thread. */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        watchCrashes();
        // Values every ART device reports; libraries use them to detect native multidex.
        System.setProperty("java.vm.version", "2.1.0");
        System.setProperty("java.vm.name", "Dalvik");
        System.setProperty("java.vm.vendor", "The Android Project");
        System.setProperty("java.vendor", "The Android Project");
        System.setProperty("http.agent", "Droine");
        System.setProperty("java.io.tmpdir", System.getProperty("droine.data") + "/cache");
        java.security.Security.addProvider(new dev.droine.rt.AndroidCrypto());
        java.security.Security.addProvider(new dev.droine.rt.AndroidKeyStore());
        Looper.prepareMainLooper();
        ActivityStack.get().boot();
        Thread input = new Thread(() -> ActivityStack.get().inputLoop(), "droine-input");
        input.setDaemon(true);
        input.start();
        try {
            Looper.loop();
        } catch (Throwable e) {
            crash(Thread.currentThread(), e);
        }
    }

    private static volatile boolean crashed;
    private static Throwable last;
    /** Host hook: the exit code of an app that ends itself. */
    public static int exitCode() { return crashed ? 1 : 0; }
    /** Reports an error and lets the app's own handler deal with it. */
    private static final class Reporter implements Thread.UncaughtExceptionHandler {
        final Thread.UncaughtExceptionHandler app;
        Reporter(Thread.UncaughtExceptionHandler a) { app = a; }
        public void uncaughtException(Thread t, Throwable e) {
            report(t, e);
            if (app != null) app.uncaughtException(t, e);
            else Runtime.getRuntime().halt(1);
        }
    }
    /** Apps replace the handler and then end without a word, so theirs is wrapped. */
    private static void watchCrashes() {
        Thread.setDefaultUncaughtExceptionHandler(new Reporter(null));
        Thread w = new Thread(() -> {
            while (true) {
                Thread.UncaughtExceptionHandler h = Thread.getDefaultUncaughtExceptionHandler();
                if (!(h instanceof Reporter)) Thread.setDefaultUncaughtExceptionHandler(new Reporter(h));
                try { Thread.sleep(250); } catch (InterruptedException e) { return; }
            }
        }, "droine-watch");
        w.setDaemon(true);
        w.start();
    }
    private static void crash(Thread t, Throwable e) {
        report(t, e);
        Runtime.getRuntime().halt(1);
    }
    private static synchronized void report(Thread t, Throwable e) {
        if (e == last) return;
        last = e;
        crashed = true;
        StringWriter w = new StringWriter();
        e.printStackTrace(new PrintWriter(w));
        String report = "droine crash report\npackage: " + System.getProperty("droine.package") + "\nversion: "
                + System.getProperty("droine.versionName") + "\nthread: " + t.getName() + "\ntime: "
                + java.time.Instant.now() + "\n\n" + w;
        Log.e("AndroidRuntime", report);
        try {
            Path dir = Path.of(System.getProperty("droine.data"), "crash");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("crash-" + System.currentTimeMillis() + ".txt"), report);
        } catch (java.io.IOException io) {
            Log.e("droine", "cannot write crash report: " + io);
        }
    }
}

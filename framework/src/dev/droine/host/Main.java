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
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> crash(t, e));
        // Values every ART device reports; libraries use them to detect native multidex.
        System.setProperty("java.vm.version", "2.1.0");
        System.setProperty("java.vm.name", "Dalvik");
        System.setProperty("java.vm.vendor", "The Android Project");
        System.setProperty("java.vendor", "The Android Project");
        System.setProperty("http.agent", "Droine");
        System.setProperty("java.io.tmpdir", System.getProperty("droine.data") + "/cache");
        java.security.Security.addProvider(new dev.droine.rt.AndroidCrypto());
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

    private static void crash(Thread t, Throwable e) {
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
        Runtime.getRuntime().halt(1);
    }
}

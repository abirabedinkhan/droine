package dev.droine.demo;

public class DemoApp extends android.app.Application {
    static int created;
    @Override public void onCreate() { super.onCreate(); created++; }
}

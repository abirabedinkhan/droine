package android.content.pm;

import android.content.IntentFilter;
import android.content.res.XmlResourceParser;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The app's own manifest, read once. */
public final class Manifest {
    public final ApplicationInfo app = new ApplicationInfo();
    public final Map<String, ActivityInfo> activities = new LinkedHashMap<>(), receivers = new LinkedHashMap<>();
    public final Map<String, ServiceInfo> services = new LinkedHashMap<>();
    public final Map<String, ProviderInfo> providers = new LinkedHashMap<>();
    public final Map<String, List<IntentFilter>> filters = new LinkedHashMap<>();
    /** Whether plain HTTP is permitted; a network security configuration is taken as permission. */
    public boolean cleartext;
    private static Manifest instance;
    public static synchronized Manifest get() { if (instance == null) instance = new Manifest(); return instance; }
    private static String p(String k) { return System.getProperty("droine." + k); }
    private static String qualify(String n) { return n == null ? null : n.startsWith(".") ? p("package") + n : n.contains(".") ? n : p("package") + "." + n; }
    private Manifest() {
        app.packageName = app.processName = app.taskAffinity = p("package");
        app.dataDir = app.deviceProtectedDataDir = p("dataPath");
        app.sourceDir = app.publicSourceDir = p("apkPath");
        app.nativeLibraryDir = p("libPath");
        app.className = app.name = p("application").isEmpty() ? null : p("application");
        app.targetSdkVersion = Integer.parseInt(p("targetSdk"));
        app.theme = Integer.parseUnsignedInt(p("theme"));
        XmlResourceParser x = android.content.res.Resources.getSystem().xml("AndroidManifest.xml");
        PackageItemInfo cur = null;
        IntentFilter f = null;
        boolean inApp = false;
        for (int e; (e = x.next()) != XmlResourceParser.END_DOCUMENT; ) {
            String tag = x.getName();
            if (e == XmlResourceParser.END_TAG) {
                if (tag.matches("activity|activity-alias|service|receiver|provider")) cur = app;
                if (tag.equals("application")) inApp = false;
                continue;
            }
            if (e != XmlResourceParser.START_TAG) continue;
            // <queries> names components of other apps.
            if (!inApp && tag.matches("activity|activity-alias|service|receiver|provider|intent-filter|intent")) continue;
            String name = x.getAttributeValue(null, "name");
            switch (tag) {
                case "uses-sdk" -> app.minSdkVersion = x.getAttributeIntValue(null, "minSdkVersion", 1);
                case "application" -> { inApp = true; cur = app; cleartext = x.getAttributeResourceValue(null, "networkSecurityConfig", 0) != 0 || x.getAttributeBooleanValue(null, "usesCleartextTraffic", app.targetSdkVersion < 28); app.icon = x.getAttributeResourceValue(null, "icon", 0); app.labelRes = x.getAttributeResourceValue(null, "label", 0); }
                case "activity", "activity-alias", "receiver" -> {
                    ActivityInfo i = new ActivityInfo();
                    cur = fill(i, x, name);
                    i.theme = x.getAttributeResourceValue(null, "theme", app.theme);
                    i.launchMode = x.getAttributeIntValue(null, "launchMode", 0);
                    i.screenOrientation = x.getAttributeIntValue(null, "screenOrientation", -1);
                    i.parentActivityName = qualify(x.getAttributeValue(null, "parentActivityName"));
                    i.targetActivity = qualify(x.getAttributeValue(null, "targetActivity"));
                    (tag.equals("receiver") ? receivers : activities).put(i.name, i);
                }
                case "service" -> { ServiceInfo i = new ServiceInfo(); cur = fill(i, x, name); services.put(i.name, i); }
                case "provider" -> {
                    ProviderInfo i = new ProviderInfo();
                    cur = fill(i, x, name);
                    i.authority = x.getAttributeValue(null, "authorities");
                    i.initOrder = x.getAttributeIntValue(null, "initOrder", 0);
                    i.grantUriPermissions = x.getAttributeBooleanValue(null, "grantUriPermissions", false);
                    providers.put(i.name, i);
                }
                case "intent-filter" -> { f = new IntentFilter(); if (cur != null && cur.name != null) filters.computeIfAbsent(cur.name, k -> new ArrayList<>()).add(f); }
                case "action" -> { if (f != null && name != null) f.addAction(name); }
                case "category" -> { if (f != null && name != null) f.addCategory(name); }
                case "data" -> { String s = x.getAttributeValue(null, "scheme"); if (f != null && s != null) f.addDataScheme(s); }
                case "meta-data" -> { if (inApp && cur != null && name != null) meta(x, name, cur.metaData); }
                default -> { }
            }
        }
    }
    private ComponentInfo fill(ComponentInfo i, XmlResourceParser x, String name) {
        i.name = qualify(name);
        i.packageName = p("package");
        i.applicationInfo = app;
        i.enabled = x.getAttributeBooleanValue(null, "enabled", true);
        i.exported = x.getAttributeBooleanValue(null, "exported", false);
        i.processName = x.getAttributeValue(null, "process");
        if (i.processName == null) i.processName = p("package");
        else if (i.processName.startsWith(":")) i.processName = p("package") + i.processName;
        i.icon = x.getAttributeResourceValue(null, "icon", app.icon);
        i.labelRes = x.getAttributeResourceValue(null, "label", app.labelRes);
        return i;
    }
    private static void meta(XmlResourceParser x, String name, Bundle b) {
        int res = x.getAttributeResourceValue(null, "resource", 0);
        if (res != 0) { b.putInt(name, res); return; }
        int ref = x.getAttributeResourceValue(null, "value", 0);
        android.util.TypedValue v = new android.util.TypedValue();
        if (ref != 0) {
            try { android.content.res.Resources.getSystem().getValue(ref, v, true); } catch (android.content.res.Resources.NotFoundException e) { b.putInt(name, ref); return; }
        } else if (!x.valueOf("value", v)) return;
        if (v.type == android.util.TypedValue.TYPE_STRING) b.putString(name, v.string.toString());
        else if (v.type == android.util.TypedValue.TYPE_INT_BOOLEAN) b.putBoolean(name, v.data != 0);
        else if (v.type == android.util.TypedValue.TYPE_FLOAT) b.putFloat(name, v.getFloat());
        else b.putInt(name, v.data);
    }
}

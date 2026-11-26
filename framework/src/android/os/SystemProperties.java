package android.os;

public class SystemProperties {
    public static String get(String k) { return get(k, ""); }
    public static String get(String k, String d) {
        return switch (k) {
            case "ro.build.version.sdk" -> "34";
            case "ro.build.version.release" -> "14";
            case "ro.product.cpu.abi", "ro.product.cpu.abilist", "ro.product.cpu.abilist64" -> "arm64-v8a";
            case "ro.product.model" -> Build.MODEL;
            case "ro.product.brand", "ro.product.manufacturer" -> Build.BRAND;
            case "ro.product.device" -> Build.DEVICE;
            case "ro.product.name" -> Build.PRODUCT;
            // Says plainly that this is a virtual device.
            case "ro.kernel.qemu", "ro.boot.qemu" -> "1";
            case "ro.hardware" -> Build.HARDWARE;
            default -> d;
        };
    }
    public static int getInt(String k, int d) { try { return Integer.parseInt(get(k)); } catch (NumberFormatException e) { return d; } }
    public static long getLong(String k, long d) { return getInt(k, (int) d); }
    public static boolean getBoolean(String k, boolean d) { String v = get(k); return v.isEmpty() ? d : v.equals("1") || v.equals("true"); }
    public static void set(String k, String v) { throw new RuntimeException("failed to set system property"); }
}

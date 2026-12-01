package android.os;

public class Build {
    /** Apps see a common phone, as other Android players on Windows show; the build itself is Droine's own. */
    public static final String MANUFACTURER = "samsung", BRAND = "samsung", MODEL = "SM-S942B", DEVICE = "m1", PRODUCT = "m1xx",
        HARDWARE = "qcom", ID = "DROINE", DISPLAY = "DROINE", TYPE = "user", TAGS = "release-keys",
        BOARD = "sun", FINGERPRINT = "samsung/m1xx/m1:14/DROINE/1:user/release-keys", CPU_ABI = "x86_64", USER = "droine", HOST = "droine";
    /** Droine runs arm64 libraries by translation. */
    /** 32-bit ARM libraries run too (armeabi-v7a, armeabi), as on arm64 phones that keep 32-bit support. */
    public static final String[] SUPPORTED_ABIS = {"x86_64", "arm64-v8a", "armeabi-v7a", "armeabi"}, SUPPORTED_64_BIT_ABIS = {"x86_64", "arm64-v8a"}, SUPPORTED_32_BIT_ABIS = {"armeabi-v7a", "armeabi"};
    public static class VERSION {
        public static final int SDK_INT = 34;
        public static final String RELEASE = "14", CODENAME = "REL", INCREMENTAL = "1", SDK = "34";
    }
    public static class VERSION_CODES {
        public static final int BASE = 1, HONEYCOMB = 11, ICE_CREAM_SANDWICH = 14, JELLY_BEAN = 16, KITKAT = 19, LOLLIPOP = 21, LOLLIPOP_MR1 = 22,
            M = 23, N = 24, N_MR1 = 25, O = 26, O_MR1 = 27, P = 28, Q = 29, R = 30, S = 31, S_V2 = 32, TIRAMISU = 33, UPSIDE_DOWN_CAKE = 34;
    }
}

package android.os;

public class Build {
    public static final String MANUFACTURER = "Droine", BRAND = "droine", MODEL = "Droine on Windows", DEVICE = "droine",
        PRODUCT = "droine", HARDWARE = "droine", ID = "DROINE", DISPLAY = "DROINE", TYPE = "user", TAGS = "release-keys",
        BOARD = "droine", FINGERPRINT = "droine/droine/droine:14/DROINE/1:user/release-keys", CPU_ABI = "x86_64", USER = "droine", HOST = "droine";
    /** Droine runs arm64 libraries by translation. */
    public static final String[] SUPPORTED_ABIS = {"x86_64", "arm64-v8a"}, SUPPORTED_64_BIT_ABIS = {"x86_64", "arm64-v8a"}, SUPPORTED_32_BIT_ABIS = {};
    public static class VERSION {
        public static final int SDK_INT = 34;
        public static final String RELEASE = "14", CODENAME = "REL", INCREMENTAL = "1", SDK = "34";
    }
    public static class VERSION_CODES {
        public static final int BASE = 1, HONEYCOMB = 11, ICE_CREAM_SANDWICH = 14, JELLY_BEAN = 16, KITKAT = 19, LOLLIPOP = 21, LOLLIPOP_MR1 = 22,
            M = 23, N = 24, N_MR1 = 25, O = 26, O_MR1 = 27, P = 28, Q = 29, R = 30, S = 31, S_V2 = 32, TIRAMISU = 33, UPSIDE_DOWN_CAKE = 34;
    }
}

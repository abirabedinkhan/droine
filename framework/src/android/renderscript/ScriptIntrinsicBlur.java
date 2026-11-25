package android.renderscript;

/** Three box blurs, which come close to a Gaussian one. */
public final class ScriptIntrinsicBlur extends ScriptIntrinsic {
    private float radius = 5;
    private Allocation in;
    public static ScriptIntrinsicBlur create(RenderScript r, Element e) { return new ScriptIntrinsicBlur(); }
    public void setInput(Allocation a) { in = a; }
    public void setRadius(float r) {
        if (r <= 0 || r > 25) throw new IllegalArgumentException("Radius out of range (0 < r <= 25).");
        radius = r;
    }
    public void forEach(Allocation out) { forEach(out, null); }
    public void forEach(Allocation out, LaunchOptions o) {
        int w = in.type.w, h = Math.max(1, in.type.h), n = w * h;
        int box = Math.max(1, Math.round(radius * .4f + .6f));
        int[][] c = new int[4][n];
        for (int i = 0; i < n; i++) {
            int p = in.px[i], a = p >>> 24;
            c[0][i] = a;
            c[1][i] = (p >> 16 & 255) * a / 255;
            c[2][i] = (p >> 8 & 255) * a / 255;
            c[3][i] = (p & 255) * a / 255;
        }
        int[] t = new int[n];
        for (int k = 0; k < 4; k++) for (int pass = 0; pass < 3; pass++) {
            for (int y = 0; y < h; y++) line(c[k], t, y * w, 1, w, box);
            for (int x = 0; x < w; x++) line(t, c[k], x, w, h, box);
        }
        for (int i = 0; i < n; i++) {
            int a = c[0][i];
            out.px[i] = a == 0 ? 0 : a << 24 | Math.min(255, c[1][i] * 255 / a) << 16 | Math.min(255, c[2][i] * 255 / a) << 8 | Math.min(255, c[3][i] * 255 / a);
        }
    }
    private static void line(int[] s, int[] d, int at, int step, int n, int r) {
        int sum = 0, size = 2 * r + 1;
        for (int i = -r; i <= r; i++) sum += s[at + Math.max(0, Math.min(n - 1, i)) * step];
        for (int i = 0; i < n; i++) {
            d[at + i * step] = (sum + size / 2) / size;
            sum += s[at + Math.min(n - 1, i + r + 1) * step] - s[at + Math.max(0, i - r) * step];
        }
    }
}

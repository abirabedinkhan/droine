package android.graphics;

/**
 * An effect on a render node's drawing. Droine records which one was asked for but does not draw
 * it yet: RenderNode.setRenderEffect reports that it was not applied.
 */
public final class RenderEffect {
    /** What the effect is, for debugging. */
    private final String kind;
    private RenderEffect(String kind) { this.kind = kind; }
    public static RenderEffect createOffsetEffect(float x, float y) { return new RenderEffect("offset"); }
    public static RenderEffect createOffsetEffect(float x, float y, RenderEffect in) { return new RenderEffect("offset"); }
    public static RenderEffect createBlurEffect(float rx, float ry, RenderEffect in, Shader.TileMode m) { return new RenderEffect("blur"); }
    public static RenderEffect createBlurEffect(float rx, float ry, Shader.TileMode m) { return new RenderEffect("blur"); }
    public static RenderEffect createBitmapEffect(Bitmap b) { return new RenderEffect("bitmap"); }
    public static RenderEffect createBitmapEffect(Bitmap b, Rect src, Rect dst) { return new RenderEffect("bitmap"); }
    public static RenderEffect createColorFilterEffect(ColorFilter f, RenderEffect in) { return new RenderEffect("color filter"); }
    public static RenderEffect createColorFilterEffect(ColorFilter f) { return new RenderEffect("color filter"); }
    public static RenderEffect createBlendModeEffect(RenderEffect dst, RenderEffect src, BlendMode m) { return new RenderEffect("blend"); }
    public static RenderEffect createChainEffect(RenderEffect outer, RenderEffect inner) { return new RenderEffect("chain"); }
    public static RenderEffect createShaderEffect(Shader s) { return new RenderEffect("shader"); }
    public static RenderEffect createRuntimeShaderEffect(RuntimeShader s, String input) { return new RenderEffect("runtime shader"); }
    @Override public String toString() { return "RenderEffect(" + kind + ")"; }
}

package android.graphics;

/** Only the first shader is drawn. */
public class ComposeShader extends Shader {
    final Shader a;
    public ComposeShader(Shader a, Shader b, Xfermode m) { this.a = a; }
    public ComposeShader(Shader a, Shader b, PorterDuff.Mode m) { this.a = a; }
    public ComposeShader(Shader a, Shader b, BlendMode m) { this.a = a; }
}

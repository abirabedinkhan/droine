package android.security;

/** Follows the manifest; per-domain configuration is not read. */
public class NetworkSecurityPolicy {
    private static final NetworkSecurityPolicy I = new NetworkSecurityPolicy();
    public static NetworkSecurityPolicy getInstance() { return I; }
    public boolean isCleartextTrafficPermitted() { return android.content.pm.Manifest.get().cleartext; }
    public boolean isCleartextTrafficPermitted(String h) { return android.content.pm.Manifest.get().cleartext; }
    public boolean isCertificateTransparencyVerificationRequired(String h) { return false; }
}

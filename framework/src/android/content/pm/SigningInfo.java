package android.content.pm;

public final class SigningInfo {
    private final Signature[] s;
    SigningInfo(Signature[] s) { this.s = s; }
    public SigningInfo(SigningInfo o) { s = o.s; }
    public boolean hasMultipleSigners() { return s.length > 1; }
    public boolean hasPastSigningCertificates() { return false; }
    public Signature[] getSigningCertificateHistory() { return hasMultipleSigners() ? null : s.clone(); }
    public Signature[] getApkContentsSigners() { return s.clone(); }
    public int describeContents() { return 0; }
}

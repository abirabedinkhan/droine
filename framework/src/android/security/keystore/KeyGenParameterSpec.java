package android.security.keystore;

import java.math.BigInteger;
import java.security.spec.AlgorithmParameterSpec;
import java.util.Date;
import javax.security.auth.x500.X500Principal;

/** What to generate in the Android key store: alias, purposes, size and certificate fields. */
public final class KeyGenParameterSpec implements AlgorithmParameterSpec {
    private final Builder b;
    private KeyGenParameterSpec(Builder b) { this.b = b; }
    public String getKeystoreAlias() { return b.alias; }
    public int getPurposes() { return b.purposes; }
    public int getKeySize() { return b.size; }
    public AlgorithmParameterSpec getAlgorithmParameterSpec() { return b.params; }
    public X500Principal getCertificateSubject() { return b.subject; }
    public BigInteger getCertificateSerialNumber() { return b.serial; }
    public Date getCertificateNotBefore() { return b.notBefore; }
    public Date getCertificateNotAfter() { return b.notAfter; }
    public Date getKeyValidityStart() { return b.validStart; }
    public Date getKeyValidityForOriginationEnd() { return b.validEnd; }
    public Date getKeyValidityForConsumptionEnd() { return b.validEnd; }
    public String[] getDigests() { return b.digests.clone(); }
    public boolean isDigestsSpecified() { return b.digests.length > 0; }
    public String[] getEncryptionPaddings() { return b.encPad.clone(); }
    public String[] getSignaturePaddings() { return b.sigPad.clone(); }
    public String[] getBlockModes() { return b.modes.clone(); }
    public boolean isRandomizedEncryptionRequired() { return b.randomized; }
    public boolean isUserAuthenticationRequired() { return b.userAuth; }
    public int getUserAuthenticationValidityDurationSeconds() { return b.authSeconds; }
    public int getUserAuthenticationType() { return b.authType; }
    public byte[] getAttestationChallenge() { return b.challenge == null ? null : b.challenge.clone(); }
    public boolean isDevicePropertiesAttestationIncluded() { return false; }
    public boolean isStrongBoxBacked() { return b.strongBox; }
    public boolean isInvalidatedByBiometricEnrollment() { return b.invalidated; }
    public boolean isUnlockedDeviceRequired() { return b.unlocked; }
    public boolean isUserPresenceRequired() { return false; }
    public boolean isUserConfirmationRequired() { return false; }
    public boolean isUserAuthenticationValidWhileOnBody() { return false; }
    public int getMaxUsageCount() { return KeyProperties.UNRESTRICTED_USAGE_COUNT; }
    public String getAttestKeyAlias() { return null; }

    public static final class Builder {
        private final String alias;
        private final int purposes;
        private int size = -1, authSeconds = 0, authType = KeyProperties.AUTH_BIOMETRIC_STRONG;
        private AlgorithmParameterSpec params;
        private X500Principal subject = new X500Principal("CN=fake");
        private BigInteger serial = BigInteger.ONE;
        private Date notBefore = new Date(0), notAfter = new Date(2461449600000L), validStart, validEnd;
        private String[] digests = {}, encPad = {}, sigPad = {}, modes = {};
        private boolean randomized = true, userAuth, strongBox, invalidated = true, unlocked;
        private byte[] challenge;
        public Builder(String alias, int purposes) {
            if (alias == null || alias.isEmpty()) throw new IllegalArgumentException("keystoreAlias must not be empty");
            this.alias = alias;
            this.purposes = purposes;
        }
        public Builder(KeyGenParameterSpec s) { this(s.b.alias, s.b.purposes); }
        public Builder setKeySize(int n) { size = n; return this; }
        public Builder setAlgorithmParameterSpec(AlgorithmParameterSpec p) { params = p; return this; }
        public Builder setCertificateSubject(X500Principal p) { subject = p; return this; }
        public Builder setCertificateSerialNumber(BigInteger n) { serial = n; return this; }
        public Builder setCertificateNotBefore(Date d) { notBefore = d; return this; }
        public Builder setCertificateNotAfter(Date d) { notAfter = d; return this; }
        public Builder setKeyValidityStart(Date d) { validStart = d; return this; }
        public Builder setKeyValidityEnd(Date d) { validEnd = d; return this; }
        public Builder setKeyValidityForOriginationEnd(Date d) { validEnd = d; return this; }
        public Builder setKeyValidityForConsumptionEnd(Date d) { validEnd = d; return this; }
        public Builder setDigests(String... d) { digests = d.clone(); return this; }
        public Builder setEncryptionPaddings(String... p) { encPad = p.clone(); return this; }
        public Builder setSignaturePaddings(String... p) { sigPad = p.clone(); return this; }
        public Builder setBlockModes(String... m) { modes = m.clone(); return this; }
        public Builder setRandomizedEncryptionRequired(boolean on) { randomized = on; return this; }
        public Builder setUserAuthenticationRequired(boolean on) { userAuth = on; return this; }
        public Builder setUserAuthenticationValidityDurationSeconds(int s) { authSeconds = s; return this; }
        public Builder setUserAuthenticationParameters(int timeout, int type) { authSeconds = timeout; authType = type; return this; }
        public Builder setUserAuthenticationValidWhileOnBody(boolean on) { return this; }
        public Builder setUserPresenceRequired(boolean on) { return this; }
        public Builder setUserConfirmationRequired(boolean on) { return this; }
        public Builder setInvalidatedByBiometricEnrollment(boolean on) { invalidated = on; return this; }
        public Builder setIsStrongBoxBacked(boolean on) { strongBox = on; return this; }
        public Builder setUnlockedDeviceRequired(boolean on) { unlocked = on; return this; }
        /** Kept, but Droine has no attestation: certificate chains hold only the key's own certificate. */
        public Builder setAttestationChallenge(byte[] c) { challenge = c == null ? null : c.clone(); return this; }
        public Builder setDevicePropertiesAttestationIncluded(boolean on) { return this; }
        public Builder setMaxUsageCount(int n) { return this; }
        public Builder setAttestKeyAlias(String a) { return this; }
        public Builder setMgf1Digests(String... d) { return this; }
        public KeyGenParameterSpec build() { return new KeyGenParameterSpec(this); }
    }
}

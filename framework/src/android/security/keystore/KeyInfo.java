package android.security.keystore;

import java.security.Key;
import java.security.interfaces.ECKey;
import java.security.interfaces.RSAKey;
import java.security.spec.KeySpec;
import java.util.Date;

/** What the key store knows about a key. Droine's keys are software keys, and say so. */
public class KeyInfo implements KeySpec {
    private final String alias;
    private final int size;
    public KeyInfo(String alias, Key k) {
        this.alias = alias;
        size = k instanceof ECKey e ? e.getParams().getCurve().getField().getFieldSize()
            : k instanceof RSAKey r ? r.getModulus().bitLength()
            : k.getEncoded() != null ? k.getEncoded().length * 8 : 0;
    }
    public String getKeystoreAlias() { return alias; }
    public boolean isInsideSecureHardware() { return false; }
    public int getSecurityLevel() { return KeyProperties.SECURITY_LEVEL_SOFTWARE; }
    public int getOrigin() { return KeyProperties.ORIGIN_GENERATED; }
    public int getKeySize() { return size; }
    public Date getKeyValidityStart() { return null; }
    public Date getKeyValidityForConsumptionEnd() { return null; }
    public Date getKeyValidityForOriginationEnd() { return null; }
    public int getPurposes() { return KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT | KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY; }
    public String[] getBlockModes() { return new String[0]; }
    public String[] getEncryptionPaddings() { return new String[0]; }
    public String[] getSignaturePaddings() { return new String[0]; }
    public String[] getDigests() { return new String[0]; }
    public boolean isUserAuthenticationRequired() { return false; }
    public boolean isUserConfirmationRequired() { return false; }
    public int getUserAuthenticationValidityDurationSeconds() { return 0; }
    public int getUserAuthenticationType() { return 0; }
    public boolean isUserAuthenticationRequirementEnforcedBySecureHardware() { return false; }
    public boolean isUserAuthenticationValidWhileOnBody() { return false; }
    public boolean isInvalidatedByBiometricEnrollment() { return false; }
    public boolean isTrustedUserPresenceRequired() { return false; }
    public int getRemainingUsageCount() { return KeyProperties.UNRESTRICTED_USAGE_COUNT; }
}

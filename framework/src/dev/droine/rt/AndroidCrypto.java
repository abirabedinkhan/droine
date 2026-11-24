package dev.droine.rt;

import java.security.AlgorithmParameters;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.Key;
import java.security.NoSuchAlgorithmException;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.spec.AlgorithmParameterSpec;
import javax.crypto.BadPaddingException;
import javax.crypto.Cipher;
import javax.crypto.CipherSpi;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.ShortBufferException;

/** Android's names for ciphers the JDK has under other names. */
public final class AndroidCrypto extends Provider {
    private static final String[][] NAMES = {
        {"RSA/None/NoPadding", "RSA/ECB/NoPadding"}, {"RSA/None/PKCS1Padding", "RSA/ECB/PKCS1Padding"}, {"RSA/None/OAEPPadding", "RSA/ECB/OAEPPadding"},
        {"RSA/None/OAEPWithSHA-1AndMGF1Padding", "RSA/ECB/OAEPWithSHA-1AndMGF1Padding"}, {"RSA/None/OAEPWithSHA-256AndMGF1Padding", "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"},
        {"AES/CBC/PKCS7Padding", "AES/CBC/PKCS5Padding"}, {"AES/ECB/PKCS7Padding", "AES/ECB/PKCS5Padding"}, {"DESede/CBC/PKCS7Padding", "DESede/CBC/PKCS5Padding"}, {"DES/CBC/PKCS7Padding", "DES/CBC/PKCS5Padding"}};

    public AndroidCrypto() {
        super("DroineCompat", "1.0", "Android cipher names");
        for (String[] n : NAMES) {
            putService(new Service(this, "Cipher", n[0], Delegate.class.getName(), null, null) {
                @Override public Object newInstance(Object o) throws NoSuchAlgorithmException {
                    try {
                        return new Delegate(Cipher.getInstance(n[1]));
                    } catch (NoSuchPaddingException e) {
                        throw new NoSuchAlgorithmException(e);
                    }
                }
            });
        }
    }

    /** Passes everything to the JDK's cipher. */
    public static final class Delegate extends CipherSpi {
        private final Cipher c;
        Delegate(Cipher c) { this.c = c; }
        @Override protected void engineSetMode(String m) {}
        @Override protected void engineSetPadding(String p) {}
        @Override protected int engineGetBlockSize() { return c.getBlockSize(); }
        @Override protected int engineGetOutputSize(int n) { return c.getOutputSize(n); }
        @Override protected byte[] engineGetIV() { return c.getIV(); }
        @Override protected AlgorithmParameters engineGetParameters() { return c.getParameters(); }
        @Override protected void engineInit(int m, Key k, SecureRandom r) throws InvalidKeyException { if (r == null) c.init(m, k); else c.init(m, k, r); }
        @Override protected void engineInit(int m, Key k, AlgorithmParameterSpec s, SecureRandom r) throws InvalidKeyException, InvalidAlgorithmParameterException { if (r == null) c.init(m, k, s); else c.init(m, k, s, r); }
        @Override protected void engineInit(int m, Key k, AlgorithmParameters s, SecureRandom r) throws InvalidKeyException, InvalidAlgorithmParameterException { if (r == null) c.init(m, k, s); else c.init(m, k, s, r); }
        @Override protected byte[] engineUpdate(byte[] b, int o, int n) { return c.update(b, o, n); }
        @Override protected int engineUpdate(byte[] b, int o, int n, byte[] d, int p) throws ShortBufferException { return c.update(b, o, n, d, p); }
        @Override protected byte[] engineDoFinal(byte[] b, int o, int n) throws IllegalBlockSizeException, BadPaddingException { return b == null ? c.doFinal() : c.doFinal(b, o, n); }
        @Override protected int engineDoFinal(byte[] b, int o, int n, byte[] d, int p) throws ShortBufferException, IllegalBlockSizeException, BadPaddingException { return b == null ? c.doFinal(d, p) : c.doFinal(b, o, n, d, p); }
        @Override protected byte[] engineWrap(Key k) throws IllegalBlockSizeException, InvalidKeyException { return c.wrap(k); }
        @Override protected Key engineUnwrap(byte[] b, String a, int t) throws InvalidKeyException, NoSuchAlgorithmException { return c.unwrap(b, a, t); }
        @Override protected int engineGetKeySize(Key k) throws InvalidKeyException {
            if (k instanceof java.security.interfaces.RSAKey r) return r.getModulus().bitLength();
            byte[] e = k.getEncoded();
            if (e == null) throw new InvalidKeyException("no encoding");
            return e.length * 8;
        }
        @Override protected void engineUpdateAAD(byte[] b, int o, int n) { c.updateAAD(b, o, n); }
    }
}

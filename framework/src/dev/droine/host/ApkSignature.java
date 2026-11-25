package dev.droine.host;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PSSParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Checks the signature of an APK (scheme 2 or 3) and gives the certificates of its signers. */
public final class ApkSignature {
    private ApkSignature() {}
    private static List<byte[]> cached;
    /** Empty if the APK is not signed in a supported way, or was changed after it was signed. */
    public static synchronized List<byte[]> certificates(File f) {
        if (cached == null) {
            cached = List.of();
            try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
                cached = List.copyOf(check(r));
            } catch (IOException | GeneralSecurityException | RuntimeException e) {
                android.util.Log.w("droine", "the signature of the APK is not valid: " + e);
            }
        }
        return cached;
    }
    private static ByteBuffer read(RandomAccessFile r, long at, long n) throws IOException {
        byte[] b = new byte[Math.toIntExact(n)];
        r.seek(at);
        r.readFully(b);
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
    }
    /** A part preceded by its length. */
    private static ByteBuffer part(ByteBuffer b) {
        int n = b.getInt();
        ByteBuffer p = b.slice(b.position(), n).order(ByteOrder.LITTLE_ENDIAN);
        b.position(b.position() + n);
        return p;
    }
    private static byte[] bytes(ByteBuffer b) {
        byte[] o = new byte[b.remaining()];
        b.duplicate().get(o);
        return o;
    }
    private static List<byte[]> check(RandomAccessFile r) throws IOException, GeneralSecurityException {
        long size = r.length();
        int tail = (int) Math.min(size, 65557);
        ByteBuffer t = read(r, size - tail, tail);
        int e = tail - 22;
        while (e >= 0 && t.getInt(e) != 0x06054b50) e--;
        if (e < 0) throw new IOException("not a ZIP file");
        long eocd = size - tail + e, dir = Integer.toUnsignedLong(t.getInt(e + 16));
        ByteBuffer foot = read(r, dir - 24, 24);
        long n = foot.getLong(), start = dir - n - 8;
        if (foot.getLong() != 0x20676953204b5041L || foot.getLong() != 0x3234206b636f6c42L) return List.of();
        ByteBuffer pairs = read(r, start + 8, n - 24), block = null;
        boolean v3 = false;
        while (pairs.remaining() > 12) {
            int len = Math.toIntExact(pairs.getLong()), p = pairs.position(), id = pairs.getInt();
            if (id == 0x7109871a && block == null || id == 0xf05368c0) {
                v3 = id == 0xf05368c0;
                block = pairs.slice(p + 4, len - 4).order(ByteOrder.LITTLE_ENDIAN);
            }
            pairs.position(p + len);
        }
        if (block == null) return List.of();
        List<byte[]> certs = new ArrayList<>();
        ByteBuffer signers = part(block);
        while (signers.hasRemaining()) {
            ByteBuffer s = part(signers), signed = part(s);
            if (v3) { s.getInt(); s.getInt(); }
            ByteBuffer sigs = part(s);
            byte[] key = bytes(part(s)), raw = bytes(signed);
            ByteBuffer digests = part(signed);
            byte[] cert = bytes(part(part(signed)));
            X509Certificate x = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(cert));
            if (!Arrays.equals(x.getPublicKey().getEncoded(), key)) throw new GeneralSecurityException("another key");
            boolean good = false;
            while (sigs.hasRemaining() && !good) {
                ByteBuffer one = part(sigs);
                int alg = one.getInt();
                Signature v = signature(alg);
                if (v == null) continue;
                v.initVerify(KeyFactory.getInstance(x.getPublicKey().getAlgorithm()).generatePublic(new X509EncodedKeySpec(key)));
                v.update(raw);
                if (!v.verify(bytes(part(one)))) throw new GeneralSecurityException("wrong signature");
                for (ByteBuffer d = digests.duplicate().order(ByteOrder.LITTLE_ENDIAN); d.hasRemaining(); ) {
                    ByteBuffer q = part(d);
                    if (q.getInt() != alg) continue;
                    byte[] is = content(r, start, dir, eocd, wide(alg) ? "SHA-512" : "SHA-256");
                    if (!MessageDigest.isEqual(is, bytes(part(q)))) throw new GeneralSecurityException("changed content");
                    good = true;
                }
            }
            if (!good) throw new GeneralSecurityException("no supported signature");
            certs.add(cert);
        }
        return certs;
    }
    private static boolean wide(int alg) { return alg == 0x102 || alg == 0x104 || alg == 0x202; }
    private static Signature signature(int alg) throws GeneralSecurityException {
        switch (alg) {
            case 0x101: case 0x102: {
                String h = wide(alg) ? "SHA-512" : "SHA-256";
                Signature s = Signature.getInstance("RSASSA-PSS");
                s.setParameter(new PSSParameterSpec(h, "MGF1", new MGF1ParameterSpec(h), wide(alg) ? 64 : 32, 1));
                return s;
            }
            case 0x103: return Signature.getInstance("SHA256withRSA");
            case 0x104: return Signature.getInstance("SHA512withRSA");
            case 0x201: return Signature.getInstance("SHA256withECDSA");
            case 0x202: return Signature.getInstance("SHA512withECDSA");
            case 0x301: return Signature.getInstance("SHA256withDSA");
            default: return null;
        }
    }
    /** Digest of the pieces of 1 MB of the three sections around the signing block. */
    private static byte[] content(RandomAccessFile r, long start, long dir, long eocd, String alg) throws IOException, GeneralSecurityException {
        long[][] parts = {{0, start}, {dir, eocd}, {eocd, r.length()}};
        MessageDigest one = MessageDigest.getInstance(alg), all = MessageDigest.getInstance(alg);
        int count = 0;
        for (long[] p : parts) count += (int) ((p[1] - p[0] + (1 << 20) - 1) >> 20);
        all.update((byte) 0x5a);
        all.update(le(count));
        for (int i = 0; i < 3; i++) {
            for (long at = parts[i][0]; at < parts[i][1]; at += 1 << 20) {
                int n = (int) Math.min(1 << 20, parts[i][1] - at);
                ByteBuffer b = read(r, at, n);
                // The directory moves to where the signing block was.
                if (i == 2 && at == eocd) b.putInt(16, (int) start);
                one.update((byte) 0xa5);
                one.update(le(n));
                one.update(b.array());
                all.update(one.digest());
            }
        }
        return all.digest();
    }
    private static byte[] le(int v) { return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array(); }
}

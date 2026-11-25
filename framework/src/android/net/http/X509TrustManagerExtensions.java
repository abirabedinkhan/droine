package android.net.http;

import java.security.GeneralSecurityException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.net.ssl.X509TrustManager;

/** Checks a server's certificates with a trust manager; callers compare the host name themselves. */
public class X509TrustManagerExtensions {
    private final X509TrustManager manager;
    public X509TrustManagerExtensions(X509TrustManager m) { if (m == null) throw new IllegalArgumentException("null trust manager"); manager = m; }
    public List<X509Certificate> checkServerTrusted(X509Certificate[] chain, String auth, String host) throws CertificateException {
        // Java's name for a key exchange that the certificate does not depend on, as in TLS 1.3.
        try {
            manager.checkServerTrusted(chain, "GENERIC".equals(auth) ? "UNKNOWN" : auth);
        } catch (RuntimeException e) {
            // Java's answer when no root is trusted at all.
            throw new CertificateException(e);
        }
        List<X509Certificate> r = new ArrayList<>(Arrays.asList(chain));
        X509Certificate last = chain[chain.length - 1];
        for (X509Certificate ca : manager.getAcceptedIssuers()) {
            if (!ca.getSubjectX500Principal().equals(last.getIssuerX500Principal()) || ca.equals(last)) continue;
            try {
                last.verify(ca.getPublicKey());
                r.add(ca);
                break;
            } catch (GeneralSecurityException e) { /* another key of the same name */ }
        }
        return r;
    }
    public boolean isUserAddedCertificate(X509Certificate c) { return false; }
    public boolean isSameTrustConfiguration(String a, String b) { return true; }
}

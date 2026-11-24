package android.net.ssl;

import javax.net.ssl.SSLSocket;

/** The JDK's sockets lack Android's session-ticket control. */
public class SSLSockets {
    public static boolean isSupportedSocket(SSLSocket s) { return false; }
    public static void setUseSessionTickets(SSLSocket s, boolean b) { throw new IllegalArgumentException("Socket is not a supported socket"); }
}

package android.net;

import android.os.Parcel;
import android.os.Parcelable;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLConnection;
import java.net.UnknownHostException;

/** The host's connection. */
public class Network implements Parcelable {
    final int id;
    Network(int id) { this.id = id; }
    public InetAddress getByName(String h) throws UnknownHostException { return InetAddress.getByName(h); }
    public InetAddress[] getAllByName(String h) throws UnknownHostException { return InetAddress.getAllByName(h); }
    public javax.net.SocketFactory getSocketFactory() { return javax.net.SocketFactory.getDefault(); }
    public URLConnection openConnection(URL u) throws IOException { return u.openConnection(); }
    public void bindSocket(java.net.Socket s) {}
    public void bindSocket(java.net.DatagramSocket s) {}
    public long getNetworkHandle() { return id; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { p.writeInt(id); }
    @Override public boolean equals(Object o) { return o instanceof Network n && n.id == id; }
    @Override public int hashCode() { return id; }
    @Override public String toString() { return String.valueOf(id); }
}

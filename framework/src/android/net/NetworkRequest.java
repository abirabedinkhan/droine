package android.net;

/** Any request is satisfied by the host's connection. */
public class NetworkRequest {
    public static class Builder {
        public Builder() {}
        public Builder(NetworkRequest r) {}
        public NetworkRequest build() { return new NetworkRequest(); }
        public Builder addCapability(int c) { return this; }
        public Builder removeCapability(int c) { return this; }
        public Builder addTransportType(int t) { return this; }
        public Builder removeTransportType(int t) { return this; }
        public Builder clearCapabilities() { return this; }
        public Builder setNetworkSpecifier(String s) { return this; }
        public Builder setIncludeOtherUidNetworks(boolean b) { return this; }
    }
    public boolean hasCapability(int c) { return c == 12; }
    public boolean hasTransport(int t) { return t == 1; }
}

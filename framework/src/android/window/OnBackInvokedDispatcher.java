package android.window;

public interface OnBackInvokedDispatcher {
    int PRIORITY_DEFAULT = 0, PRIORITY_OVERLAY = 1000000, PRIORITY_SYSTEM_NAVIGATION_OBSERVER = -2;
    void registerOnBackInvokedCallback(int priority, OnBackInvokedCallback c);
    void unregisterOnBackInvokedCallback(OnBackInvokedCallback c);
    default void registerSystemOnBackInvokedCallback(OnBackInvokedCallback c) {}

    /** @hide The callbacks of one window; the newest of the highest priority gets the back key. */
    final class Impl implements OnBackInvokedDispatcher {
        private final java.util.List<Object[]> list = new java.util.ArrayList<>();
        @Override public void registerOnBackInvokedCallback(int priority, OnBackInvokedCallback c) {
            if (c == null) throw new IllegalArgumentException("callback cannot be null");
            unregisterOnBackInvokedCallback(c);
            list.add(new Object[] {priority, c});
        }
        @Override public void unregisterOnBackInvokedCallback(OnBackInvokedCallback c) { list.removeIf(e -> e[1] == c); }
        /** Calls the callback that gets the key; false if there is none. */
        public boolean dispatch() {
            Object[] best = null;
            for (Object[] e : list) if ((int) e[0] >= 0 && (best == null || (int) e[0] >= (int) best[0])) best = e;
            if (best == null) return false;
            ((OnBackInvokedCallback) best[1]).onBackInvoked();
            return true;
        }
    }
}

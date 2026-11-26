package android.webkit;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import dev.droine.host.Native;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Web pages, shown by Microsoft Edge WebView2 in a window placed over the view's area. The window
 * follows the view while it is drawn and hides when it is not. Objects given to
 * addJavascriptInterface can be called from pages; such calls return nothing to the page, as
 * they cross to Java on their own. Without a window (headless runs) a note stands in.
 */
public class WebView extends FrameLayout {
    public interface FindListener { void onFindResultReceived(int a, int n, boolean d); }
    public interface PictureListener { void onNewPicture(WebView v, android.graphics.Picture p); }
    public static class HitTestResult { public static final int UNKNOWN_TYPE = 0, SRC_ANCHOR_TYPE = 7, IMAGE_TYPE = 5; public int getType() { return UNKNOWN_TYPE; } public String getExtra() { return null; } }
    public class WebViewTransport { private WebView v; public synchronized void setWebView(WebView w) { v = w; } public synchronized WebView getWebView() { return v; } }
    public abstract static class VisualStateCallback { public abstract void onComplete(long id); }

    private static Boolean live;
    private static int next = 1, frame;
    private static final Map<Integer, WebView> OPEN = new HashMap<>();
    /** Calls from pages run here, as on Android's JavaBridge thread. */
    private static final ExecutorService BRIDGE = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "JavaBridge"); t.setDaemon(true); return t; });

    private final WebSettings settings = makeSettings();
    /** The class is completed, and made concrete, after this source is compiled. */
    private static WebSettings makeSettings() { try { return WebSettings.class.getDeclaredConstructor().newInstance(); } catch (ReflectiveOperationException e) { throw new AssertionError(e); } }
    private final int id = next++;
    private final boolean shown;
    private TextView note;
    private Button open;
    private String url, title;
    private int progress = 100, drawn = -1;
    private final int[] bounds = {0, 0, 0, 0, 0};
    private final List<String> history = new ArrayList<>();
    private int at = -1;
    private boolean navigating, htmlLoaded;
    private int blank;
    private final Map<String, Object> bridges = new LinkedHashMap<>();
    private final Map<Integer, ValueCallback<String>> results = new HashMap<>();
    private int nextResult;
    private WebViewClient client = new WebViewClient();
    private WebChromeClient chrome;
    private DownloadListener downloads;

    public WebView(Context c) { this(c, null); }
    public WebView(Context c, AttributeSet a) { this(c, a, 0); }
    public WebView(Context c, AttributeSet a, int d, boolean priv) { this(c, a, d); }
    public WebView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public WebView(Context c, AttributeSet a, int d) {
        super(c, a, d);
        shown = available();
        setWillNotDraw(false);
        if (shown) {
            OPEN.put(id, this);
            Native.webOpen(id, 0, 0, 1, 1, false);
            return;
        }
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        note = new TextView(c);
        note.setGravity(Gravity.CENTER);
        int p = (int) (24 * getResources().getDisplayMetrics().density);
        note.setPadding(p, p, p, p);
        open = new Button(c);
        open.setText("Open in browser");
        open.setVisibility(GONE);
        open.setOnClickListener(v -> getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
        l.addView(note, new LinearLayout.LayoutParams(-1, -2));
        l.addView(open, new LinearLayout.LayoutParams(-2, -2));
        super.addView(l, -1, new FrameLayout.LayoutParams(-1, -1));
    }
    private static boolean available() {
        if (live == null) {
            try { live = Native.webInit(System.getProperty("droine.data") + java.io.File.separator + "app_webview"); }
            catch (Throwable t) { live = false; }
        }
        return live;
    }

    // Placement.
    @Override protected void onDraw(Canvas c) { super.onDraw(c); drawn = frame; }
    /** Host hook after each frame: web views follow their views, and hide when not drawn. */
    public static void afterFrame() {
        for (WebView w : OPEN.values()) w.place();
        frame++;
    }
    private void place() {
        int[] p = new int[2];
        getLocationInWindow(p);
        int[] o = isAttachedToWindow() ? dev.droine.host.Screen.get().origin(getRootView()) : null;
        boolean on = drawn == frame && o != null && isShown() && getWidth() > 0 && getHeight() > 0;
        int x = o == null ? 0 : p[0] + o[0], y = o == null ? 0 : p[1] + o[1];
        int[] b = {x, y, getWidth(), getHeight(), on ? 1 : 0};
        if (java.util.Arrays.equals(b, bounds)) return;
        System.arraycopy(b, 0, bounds, 0, 5);
        Native.webBounds(id, x, y, Math.max(1, getWidth()), Math.max(1, getHeight()), on);
    }
    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (shown && bounds[4] != 0) { bounds[4] = 0; Native.webBounds(id, bounds[0], bounds[1], Math.max(1, bounds[2]), Math.max(1, bounds[3]), false); }
    }

    // Loading.
    public void loadUrl(String u) {
        if (u == null) return;
        if (u.startsWith("javascript:")) { evaluateJavascript(Uri.decode(u.substring(11)), null); return; }
        url = u;
        if (!shown) {
            boolean web = u.startsWith("http://") || u.startsWith("https://");
            note.setText("Web pages cannot be shown here." + (web ? "\n\n" + Uri.parse(u).getHost() : ""));
            open.setVisibility(web ? VISIBLE : GONE);
            return;
        }
        Native.webUrl(id, u);
    }
    public void loadUrl(String u, Map<String, String> h) { loadUrl(u); }
    public void postUrl(String u, byte[] b) { loadUrl(u); }
    public void loadData(String d, String mime, String enc) {
        String html = "base64".equalsIgnoreCase(enc) ? new String(android.util.Base64.decode(d, 0), java.nio.charset.StandardCharsets.UTF_8) : d;
        html(html, null);
    }
    public void loadDataWithBaseURL(String base, String d, String mime, String enc, String historyUrl) { html(d == null ? "" : d, base); }
    private void html(String html, String base) {
        if (!shown) { note.setText("Web pages cannot be shown here."); return; }
        if (base != null && !base.isEmpty() && !base.startsWith("data:") && !html.contains("<base")) {
            String tag = "<base href=\"" + base.replace("\"", "%22") + "\">";
            int head = html.toLowerCase(java.util.Locale.ROOT).indexOf("<head>");
            html = head >= 0 ? html.substring(0, head + 6) + tag + html.substring(head + 6) : tag + html;
        }
        url = base == null ? "about:blank" : base;
        htmlLoaded = true;
        Native.webHtml(id, html);
    }
    public void evaluateJavascript(String js, ValueCallback<String> cb) {
        if (!shown) { if (cb != null) post(() -> cb.onReceiveValue("null")); return; }
        int r = -1;
        if (cb != null) { r = nextResult++; results.put(r, cb); }
        Native.webEval(id, js, r);
    }

    // Page events from the host.
    public static void hostEvent(int id, int what, int extra, String text) {
        WebView w = OPEN.get(id);
        if (w != null) w.event(what, extra, text);
    }
    private void event(int what, int extra, String text) {
        // The blank page a web view starts with is not the app's: its first start and finish are dropped.
        if ((what == 0 || what == 1) && blank < 2 && !htmlLoaded && "about:blank".equals(text)) { blank++; return; }
        switch (what) {
            case 0 -> {
                url = text;
                if (!navigating) {
                    while (history.size() > at + 1) history.remove(history.size() - 1);
                    if (history.isEmpty() || !history.get(history.size() - 1).equals(text)) { history.add(text); at = history.size() - 1; }
                }
                navigating = false;
                progress = 10;
                client.onPageStarted(this, text, null);
                if (chrome != null) chrome.onProgressChanged(this, 10);
            }
            case 1 -> {
                url = text;
                progress = 100;
                bridge();
                client.doUpdateVisitedHistory(this, text, false);
                client.onPageFinished(this, text);
                if (chrome != null) chrome.onProgressChanged(this, 100);
            }
            case 2 -> call(text);
            case 3 -> { ValueCallback<String> cb = results.remove(extra); if (cb != null) cb.onReceiveValue(text); }
            case 4 -> other(text);
            case 5 -> { title = text; if (chrome != null) chrome.onReceivedTitle(this, text); }
            default -> {}
        }
    }
    /** A link to another app (tel:, intent:, market:, ...): the app's client decides, else the system. */
    private void other(String u) {
        Uri uri = Uri.parse(u);
        WebResourceRequest r = new WebResourceRequest() {
            public Uri getUrl() { return uri; }
            public boolean isForMainFrame() { return true; }
            public boolean isRedirect() { return false; }
            public boolean hasGesture() { return true; }
            public String getMethod() { return "GET"; }
            public Map<String, String> getRequestHeaders() { return new HashMap<>(); }
        };
        if (client.shouldOverrideUrlLoading(this, r)) return;
        try { getContext().startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (RuntimeException e) { android.util.Log.w("droine", "web view: no app for " + u); }
    }

    // Java objects for pages.
    public void addJavascriptInterface(Object o, String name) { if (o != null && name != null) { bridges.put(name, o); bridge(); } }
    public void removeJavascriptInterface(String name) { bridges.remove(name); if (shown) Native.webEval(id, "try{delete window['" + name.replace("'", "") + "']}catch(e){}", -1); }
    private static boolean callable(Method m) {
        for (var a : m.getAnnotations()) if (a.annotationType().getSimpleName().equals("JavascriptInterface")) return true;
        return false;
    }
    /** Defines the objects in the page; their methods send their arguments to Java. */
    private void bridge() {
        if (!shown || bridges.isEmpty()) return;
        StringBuilder js = new StringBuilder("(function(){");
        for (var e : bridges.entrySet()) {
            String n = e.getKey().replace("'", "");
            js.append("var o=window['").append(n).append("']={};");
            for (Method m : e.getValue().getClass().getMethods()) {
                if (!callable(m)) continue;
                String mn = m.getName().replace("'", "");
                js.append("o['").append(mn).append("']=function(){window.ipc.postMessage(JSON.stringify({o:'").append(n).append("',m:'").append(mn).append("',a:Array.prototype.slice.call(arguments)}));};");
            }
        }
        Native.webEval(id, js.append("})();").toString(), -1);
    }
    private void call(String message) {
        try {
            org.json.JSONObject j = new org.json.JSONObject(message);
            Object o = bridges.get(j.optString("o"));
            if (o == null) return;
            String name = j.optString("m");
            org.json.JSONArray a = j.optJSONArray("a");
            int n = a == null ? 0 : a.length();
            for (Method m : o.getClass().getMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != n || !callable(m)) continue;
                Object[] args = new Object[n];
                Class<?>[] t = m.getParameterTypes();
                for (int i = 0; i < n; i++) args[i] = convert(a.opt(i), t[i]);
                try { m.setAccessible(true); } catch (RuntimeException e) { /* public anyway */ }
                BRIDGE.execute(() -> { try { m.invoke(o, args); } catch (ReflectiveOperationException | RuntimeException e) { android.util.Log.w("droine", "web view: " + name + ": " + e); } });
                return;
            }
        } catch (org.json.JSONException e) {
            android.util.Log.w("droine", "web view message: " + e);
        }
    }
    private static Object convert(Object v, Class<?> t) {
        boolean none = v == null || v == org.json.JSONObject.NULL;
        if (t == String.class) return none ? null : String.valueOf(v);
        double d = v instanceof Number x ? x.doubleValue() : v instanceof Boolean b ? (b ? 1 : 0) : 0;
        if (t == int.class || t == Integer.class) return (int) d;
        if (t == long.class || t == Long.class) return (long) d;
        if (t == double.class || t == Double.class) return d;
        if (t == float.class || t == Float.class) return (float) d;
        if (t == boolean.class || t == Boolean.class) return v instanceof Boolean b ? b : d != 0;
        return none ? null : v;
    }

    // State and navigation.
    public String getUrl() { return url; }
    public String getOriginalUrl() { return history.isEmpty() ? url : history.get(0); }
    public String getTitle() { return title; }
    public int getProgress() { return progress; }
    public int getContentHeight() { return getHeight(); }
    public float getScale() { return 1; }
    public WebSettings getSettings() { return settings; }
    public void setWebViewClient(WebViewClient c) { client = c == null ? new WebViewClient() : c; }
    public WebViewClient getWebViewClient() { return client; }
    public void setWebChromeClient(WebChromeClient c) { chrome = c; }
    public WebChromeClient getWebChromeClient() { return chrome; }
    public void setDownloadListener(DownloadListener l) { downloads = l; }
    public void setFindListener(FindListener l) {}
    public static void setWebContentsDebuggingEnabled(boolean b) {}
    public static void setDataDirectorySuffix(String s) {}
    public static void enableSlowWholeDocumentDraw() {}
    public static void clearClientCertPreferences(Runnable r) { if (r != null) r.run(); }
    public static android.content.pm.PackageInfo getCurrentWebViewPackage() { return null; }
    public void reload() { if (shown) Native.webEval(id, "location.reload()", -1); }
    public void stopLoading() { if (shown) Native.webEval(id, "window.stop()", -1); }
    public boolean canGoBack() { return at > 0; }
    public boolean canGoForward() { return at >= 0 && at < history.size() - 1; }
    public boolean canGoBackOrForward(int n) { int t = at + n; return t >= 0 && t < history.size(); }
    public void goBack() { goBackOrForward(-1); }
    public void goForward() { goBackOrForward(1); }
    public void goBackOrForward(int n) {
        if (!shown || !canGoBackOrForward(n)) return;
        at += n;
        navigating = true;
        Native.webEval(id, "history.go(" + n + ")", -1);
    }
    public void clearCache(boolean d) {}
    public void clearHistory() { if (at >= 0 && at < history.size()) { String c = history.get(at); history.clear(); history.add(c); at = 0; } }
    public void clearFormData() {}
    public void clearView() {}
    public void onPause() {}
    public void onResume() {}
    public void pauseTimers() {}
    public void resumeTimers() {}
    public void destroy() {
        if (!shown || !OPEN.containsKey(id)) return;
        OPEN.remove(id);
        Native.webClose(id);
    }
    public void setInitialScale(int s) {}
    public void setNetworkAvailable(boolean b) {}
    public HitTestResult getHitTestResult() { return new HitTestResult(); }
    public WebBackForwardList saveState(Bundle b) { return null; }
    public WebBackForwardList restoreState(Bundle b) { return null; }
    public WebBackForwardList copyBackForwardList() { return null; }
}

package android.webkit;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Stand-in: pages are not rendered; the user can open the address in a browser instead. */
public class WebView extends FrameLayout {
    public interface FindListener { void onFindResultReceived(int a, int n, boolean d); }
    public interface PictureListener { void onNewPicture(WebView v, android.graphics.Picture p); }
    public static class HitTestResult { public static final int UNKNOWN_TYPE = 0, SRC_ANCHOR_TYPE = 7, IMAGE_TYPE = 5; public int getType() { return UNKNOWN_TYPE; } public String getExtra() { return null; } }
    public class WebViewTransport { private WebView v; public synchronized void setWebView(WebView w) { v = w; } public synchronized WebView getWebView() { return v; } }
    public abstract static class VisualStateCallback { public abstract void onComplete(long id); }
    private final TextView text;
    private final Button open;
    private final WebSettings settings = makeSettings();
    /** The class is completed, and made concrete, after this source is compiled. */
    private static WebSettings makeSettings() { try { return WebSettings.class.getDeclaredConstructor().newInstance(); } catch (ReflectiveOperationException e) { throw new AssertionError(e); } }
    private String url;
    private WebViewClient client = new WebViewClient();
    private WebChromeClient chrome;
    public WebView(Context c) { this(c, null); }
    public WebView(Context c, AttributeSet a) { this(c, a, 0); }
    public WebView(Context c, AttributeSet a, int d, boolean priv) { this(c, a, d); }
    public WebView(Context c, AttributeSet a, int d, int r) { this(c, a, d); }
    public WebView(Context c, AttributeSet a, int d) {
        super(c, a, d);
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        text = new TextView(c);
        text.setGravity(Gravity.CENTER);
        int p = (int) (24 * getResources().getDisplayMetrics().density);
        text.setPadding(p, p, p, p);
        open = new Button(c);
        open.setText("Open in browser");
        open.setVisibility(GONE);
        open.setOnClickListener(v -> getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
        l.addView(text, new LinearLayout.LayoutParams(-1, -2));
        l.addView(open, new LinearLayout.LayoutParams(-2, -2));
        super.addView(l, -1, new FrameLayout.LayoutParams(-1, -1));
        android.util.Log.w("droine", "Unsupported: android.webkit.WebView: pages are not rendered");
    }
    public void loadUrl(String u) {
        if (u == null || u.startsWith("javascript:")) return;
        url = u;
        boolean web = u.startsWith("http://") || u.startsWith("https://");
        text.setText("Web pages cannot be shown inside the app yet." + (web ? "\n\n" + Uri.parse(u).getHost() : ""));
        open.setVisibility(web ? VISIBLE : GONE);
    }
    public void loadUrl(String u, java.util.Map<String, String> h) { loadUrl(u); }
    public void postUrl(String u, byte[] b) { loadUrl(u); }
    public void loadData(String d, String m, String e) { text.setText("Web pages cannot be shown inside the app yet."); }
    public void loadDataWithBaseURL(String b, String d, String m, String e, String h) { loadData(d, m, e); }
    public void evaluateJavascript(String s, ValueCallback<String> c) { if (c != null) post(() -> c.onReceiveValue("null")); }
    public String getUrl() { return url; }
    public String getOriginalUrl() { return url; }
    public String getTitle() { return null; }
    public int getProgress() { return 100; }
    public int getContentHeight() { return 0; }
    public float getScale() { return 1; }
    public WebSettings getSettings() { return settings; }
    public void setWebViewClient(WebViewClient c) { client = c; }
    public WebViewClient getWebViewClient() { return client; }
    public void setWebChromeClient(WebChromeClient c) { chrome = c; }
    public WebChromeClient getWebChromeClient() { return chrome; }
    public void setDownloadListener(DownloadListener l) {}
    public void setFindListener(FindListener l) {}
    public void addJavascriptInterface(Object o, String n) {}
    public void removeJavascriptInterface(String n) {}
    public static void setWebContentsDebuggingEnabled(boolean b) {}
    public static void setDataDirectorySuffix(String s) {}
    public static void enableSlowWholeDocumentDraw() {}
    public static void clearClientCertPreferences(Runnable r) { if (r != null) r.run(); }
    public static android.content.pm.PackageInfo getCurrentWebViewPackage() { return null; }
    public void reload() {}
    public void stopLoading() {}
    public boolean canGoBack() { return false; }
    public boolean canGoForward() { return false; }
    public boolean canGoBackOrForward(int n) { return false; }
    public void goBack() {}
    public void goForward() {}
    public void clearCache(boolean d) {}
    public void clearHistory() {}
    public void clearFormData() {}
    public void clearView() {}
    public void onPause() {}
    public void onResume() {}
    public void pauseTimers() {}
    public void resumeTimers() {}
    public void destroy() {}
    public void setInitialScale(int s) {}
    public void setNetworkAvailable(boolean b) {}
    public HitTestResult getHitTestResult() { return new HitTestResult(); }
    public WebBackForwardList saveState(Bundle b) { return null; }
    public WebBackForwardList restoreState(Bundle b) { return null; }
    public WebBackForwardList copyBackForwardList() { return null; }
}

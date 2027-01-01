package com.dewitt.cassidychat;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebResourceError;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;
import android.webkit.JavascriptInterface;

public class MainActivity extends Activity {
    private WebView web;
    private PermissionRequest pending;
    private Uri trusted;
    private static final int MIC_REQUEST = 41;

    private boolean sameOrigin(Uri u) {
        if (u == null || trusted == null) return false;
        return java.util.Objects.equals(u.getScheme(), trusted.getScheme())
            && java.util.Objects.equals(u.getHost(), trusted.getHost())
            && u.getPort() == trusted.getPort();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        trusted = Uri.parse(BuildConfig.CHAT_URL);
        web = new WebView(this);
        web.setBackgroundColor(0xff0b1726);
        // Insets must pad a container AROUND the WebView: padding set on the
        // WebView itself does not inset the rendered page, so the header slid
        // under the status bar and the notice under the navigation bar
        // (0.2.2 defect on Chris's S25 Ultra). The root FrameLayout takes the
        // system-bar / display-cutout / IME insets as padding, shrinking the
        // WebView viewport so fixed-position notices stay fully visible
        // above the gesture bar and above the keyboard.
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(0xff0b1726);
        root.addView(web, new android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        }
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(insets.getSystemWindowInsetLeft(),
                insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),
                insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface public void retry() {
                runOnUiThread(() -> web.loadUrl(BuildConfig.CHAT_URL));
            }
        }, "CassidyChat");
        web.setWebViewClient(new WebViewClient() {
            private void showConnectionError() {
                String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                    + "<style>body{background:#0b1726;color:#e8f1fb;font-family:sans-serif;margin:0;padding:32px 24px;text-align:center}"
                    + "h1{font-size:24px}p{line-height:1.5;color:#b9cbe0}button{background:#2f7fe0;color:#fff;border:0;border-radius:10px;"
                    + "padding:14px 28px;font-size:17px;margin-top:16px}</style></head><body>"
                    + "<h1>Can\'t reach Cassidy Chat</h1>"
                    + "<p>The chat server didn\'t answer. Check your internet connection, "
                    + "then tap Try again.</p>"
                    + "<button onclick='CassidyChat.retry()'>Try again</button></body></html>";
                web.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) showConnectionError();
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame() && response.getStatusCode() >= 500) showConnectionError();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (sameOrigin(request.getUrl())) return false;
                if (request.isForMainFrame() && request.hasGesture()
                    && "https".equals(request.getUrl().getScheme())) {
                    try {
                        startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, request.getUrl()));
                    } catch (android.content.ActivityNotFoundException ignored) { }
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> {
                    boolean audio = java.util.Arrays.asList(request.getResources()).contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
                    if (!sameOrigin(request.getOrigin()) || !audio) { request.deny(); return; }
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                    } else {
                        if (pending != null) pending.deny();
                        pending = request;
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_REQUEST);
                    }
                });
            }
            @Override public void onPermissionRequestCanceled(PermissionRequest request) {
                if (pending == request) pending = null;
            }
        });
        setContentView(root);
        root.requestApplyInsets();
        web.loadUrl(BuildConfig.CHAT_URL);
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == MIC_REQUEST && pending != null) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED && sameOrigin(Uri.parse(web.getUrl() == null ? "" : web.getUrl())))
                pending.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            else pending.deny();
            pending = null;
        }
    }
    @Override protected void onPause() {
        if (web != null) web.evaluateJavascript("if(typeof leaveVoice === 'function') leaveVoice()", null);
        super.onPause();
    }
    @Override public void onBackPressed() {
        if (web != null) web.evaluateJavascript("if(typeof appBack === 'function') appBack()", value -> {
            if (!"true".equals(value)) finish();
        });
        else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if (pending != null) { pending.deny(); pending = null; }
        if (web != null) { web.stopLoading(); web.destroy(); web = null; }
        super.onDestroy();
    }
}

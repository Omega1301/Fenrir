package com.fenrir.video;

import android.app.PictureInPictureParams;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Rational;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.io.ByteArrayInputStream;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private WebView webView;
    private LinearLayout toolbar;
    private boolean isPlaying = false;
    private String lastMediaTitle = "";
    private boolean receiverRegistered = false;

    private final BroadcastReceiver mediaControlReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getStringExtra(PlaybackService.EXTRA_CONTROL);
            if (webView == null || action == null) return;
            String command = "pause".equals(action)
                    ? "document.querySelectorAll('video').forEach(v=>v.pause());"
                    : "(()=>{const v=[...document.querySelectorAll('video')].find(x=>x.readyState>=2);if(v)v.play().catch(()=>{});})();";
            webView.evaluateJavascript(command, null);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(5, 6, 7));
        getWindow().setNavigationBarColor(Color.rgb(5, 6, 7));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(5, 6, 7));

        toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(14), dp(8), dp(14), dp(8));
        toolbar.setBackgroundColor(Color.rgb(10, 12, 14));

        TextView brand = new TextView(this);
        brand.setText("FENRIR  /  VIDEO");
        brand.setTextColor(Color.rgb(183, 243, 74));
        brand.setTextSize(16);
        brand.setTypeface(null, 1);
        toolbar.addView(brand, new LinearLayout.LayoutParams(0, dp(44), 1));

        Button reels = makeButton("REELS");
        reels.setOnClickListener(v -> webView.loadUrl("https://m.facebook.com/reel/"));
        toolbar.addView(reels);

        Button videos = makeButton("VIDEOS");
        videos.setOnClickListener(v -> webView.loadUrl("https://m.facebook.com/watch/"));
        toolbar.addView(videos);

        Button reload = makeButton("↻");
        reload.setOnClickListener(v -> webView.reload());
        toolbar.addView(reload);

        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(60)));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.BLACK);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setLoadsImagesAutomatically(true);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);
        webView.addJavascriptInterface(new FenrirBridge(), "FenrirBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                return !(host.equals("facebook.com") || host.endsWith(".facebook.com")
                        || host.equals("fb.com") || host.endsWith(".fb.com")
                        || host.equals("fbcdn.net") || host.endsWith(".fbcdn.net")
                        || host.equals("fbsbx.com") || host.endsWith(".fbsbx.com"));
            }

            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String host = request.getUrl().getHost();
                if (host != null && isAdHost(host.toLowerCase(Locale.ROOT))) {
                    return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                injectAdFilter();
            }
        });

        root.addView(webView, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        IntentFilter filter = new IntentFilter(PlaybackService.ACTION_MEDIA_CONTROL);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(mediaControlReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mediaControlReceiver, filter);
        }
        receiverRegistered = true;

        webView.loadUrl("https://m.facebook.com/reel/");
    }

    private boolean isAdHost(String host) {
        return host.equals("doubleclick.net") || host.endsWith(".doubleclick.net")
                || host.equals("googlesyndication.com") || host.endsWith(".googlesyndication.com")
                || host.equals("googleadservices.com") || host.endsWith(".googleadservices.com")
                || host.equals("adservice.google.com") || host.endsWith(".adservice.google.com")
                || host.equals("adnxs.com") || host.endsWith(".adnxs.com")
                || host.equals("adsrvr.org") || host.endsWith(".adsrvr.org");
    }

    private void injectAdFilter() {
        String script = "(function(){if(window.__fenrirFilter)return;window.__fenrirFilter=true;"
                + "const rx=/^(sponsored|sponsored\\s*[·.]?|paid partnership|promoted|विज्ञापन|प्रायोजित)$/i;"
                + "function sweep(){try{document.querySelectorAll('[data-ad-preview], [data-testid*=ad]').forEach(e=>e.style.setProperty('display','none','important'));"
                + "const nodes=document.querySelectorAll('span,div,a');for(const n of nodes){if(n.children.length>3)continue;"
                + "const t=(n.innerText||n.textContent||'').trim();if(t.length>0&&t.length<45&&rx.test(t)){"
                + "let p=n.closest('[role=article],article');if(!p){p=n;for(let i=0;i<6&&p.parentElement;i++){p=p.parentElement;if((p.innerText||'').length>2500)break;}}"
                + "if(p&&p!==document.body)p.style.setProperty('display','none','important');}}}catch(e){}}"
                + "sweep();new MutationObserver(sweep).observe(document.documentElement,{childList:true,subtree:true});"
                + "function state(){const vs=[...document.querySelectorAll('video')];const v=vs.find(x=>!x.paused&&!x.ended);"
                + "if(window.FenrirBridge)window.FenrirBridge.playbackChanged(!!v,document.title||'Facebook video');}"
                + "document.addEventListener('play',state,true);document.addEventListener('pause',()=>setTimeout(state,150),true);"
                + "document.addEventListener('ended',()=>setTimeout(state,150),true);setInterval(state,2500);})();";
        webView.evaluateJavascript(script, null);
    }

    private Button makeButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(11);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(28, 32, 35)));
        return b;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private class FenrirBridge {
        @JavascriptInterface public void playbackChanged(boolean playing, String title) {
            runOnUiThread(() -> {
                String safeTitle = title == null ? "Facebook video" : title;
                if (isPlaying == playing && (!playing || safeTitle.equals(lastMediaTitle))) return;
                isPlaying = playing;
                lastMediaTitle = safeTitle;
                Intent service = new Intent(MainActivity.this, PlaybackService.class);
                service.setAction(PlaybackService.ACTION_UPDATE);
                service.putExtra(PlaybackService.EXTRA_PLAYING, playing);
                service.putExtra(PlaybackService.EXTRA_TITLE, safeTitle);
                if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(MainActivity.this, service);
                else startService(service);
            });
        }
    }

    @Override public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (isPlaying && Build.VERSION.SDK_INT >= 26 && !isInPictureInPictureMode()) {
            try {
                PictureInPictureParams.Builder params = new PictureInPictureParams.Builder()
                        .setAspectRatio(new Rational(9, 16));
                if (Build.VERSION.SDK_INT >= 31) params.setAutoEnterEnabled(true);
                enterPictureInPictureMode(params.build());
            } catch (IllegalStateException ignored) { }
        }
    }

    @Override public void onPictureInPictureModeChanged(boolean inPip, Configuration newConfig) {
        super.onPictureInPictureModeChanged(inPip, newConfig);
        if (toolbar != null) toolbar.setVisibility(inPip ? View.GONE : View.VISIBLE);
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (receiverRegistered) {
            try { unregisterReceiver(mediaControlReceiver); } catch (Exception ignored) { }
        }
        if (webView != null) {
            webView.removeJavascriptInterface("FenrirBridge");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}

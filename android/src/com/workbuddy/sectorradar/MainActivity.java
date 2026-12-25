package com.workbuddy.sectorradar;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private WebView web;
    private final ExecutorService pool = Executors.newFixedThreadPool(6);
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " SectorRadar/1.0");
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(), "NativeBridge");
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        pool.shutdownNow();
        super.onDestroy();
    }

    private class Bridge {
        @JavascriptInterface
        public void request(final String url, final String callbackId) {
            pool.execute(new Runnable() {
                @Override
                public void run() {
                    String result = null;
                    String error = null;
                    HttpURLConnection conn = null;
                    try {
                        URL u = new URL(url);
                        String host = u.getHost();
                        if (!host.endsWith(".eastmoney.com")) {
                            throw new SecurityException("host not allowed");
                        }
                        conn = (HttpURLConnection) u.openConnection();
                        conn.setRequestMethod("GET");
                        conn.setConnectTimeout(10000);
                        conn.setReadTimeout(12000);
                        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 SectorRadar/1.0");
                        conn.setRequestProperty("Referer", "https://quote.eastmoney.com/");
                        int code = conn.getResponseCode();
                        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                        ByteArrayOutputStream bos = new ByteArrayOutputStream();
                        byte[] buf = new byte[8192];
                        int n;
                        while (in != null && (n = in.read(buf)) > 0) {
                            bos.write(buf, 0, n);
                        }
                        result = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                        if (code >= 400) {
                            error = "HTTP " + code;
                        }
                    } catch (Exception e) {
                        error = e.getMessage() == null ? "网络异常" : e.getMessage();
                    } finally {
                        if (conn != null) {
                            conn.disconnect();
                        }
                    }
                    final String res = result;
                    final String err = error;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            String js = err == null
                                    ? "window.__bridgeCb(" + jsStr(callbackId) + "," + jsStr(res) + ")"
                                    : "window.__bridgeErr(" + jsStr(callbackId) + "," + jsStr(err) + ")";
                            web.evaluateJavascript(js, null);
                        }
                    });
                }
            });
        }
    }

    private static String jsStr(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '"': sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}

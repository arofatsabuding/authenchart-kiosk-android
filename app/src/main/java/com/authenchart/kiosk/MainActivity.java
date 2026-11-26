package com.authenchart.kiosk;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Message;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * AuthenChart Kiosk (Android) — เปิด webapp แบบเต็มจอ
 * - แตะด้านบนกลางจอ -> เมนูผู้ดูแล (overlay.js ไฟล์เดียวกับเวอร์ชัน Windows)
 * - bridge.js สร้าง window.pywebview.api ให้ overlay.js เรียกฟังก์ชันฝั่ง Java ได้เหมือนบน Windows
 */
public class MainActivity extends Activity {
    private static final String TAG = "AuthenChartKiosk";

    private KioskConfig cfg;
    private WebView web;
    private boolean fullscreen;
    private Dialog popupDialog;
    private volatile JSONObject lastUpdate;   // ผลเช็คอัปเดตล่าสุด (เช็คเองตอนเปิดแอป)
    private String overlayJs;
    private String bridgeJs;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cfg = new KioskConfig(this);
        fullscreen = cfg.fullscreen();

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); // kiosk: จอไม่ดับเอง
        overlayJs = readAsset("overlay.js");
        bridgeJs = readAsset("bridge.js");

        web = new WebView(this);
        web.setBackgroundColor(Color.WHITE);
        setupWebView(web);
        web.addJavascriptInterface(new Bridge(), "KioskBridge");   // เฉพาะหน้าหลัก (ไม่ใส่ใน popup)
        web.setWebViewClient(new KioskClient(true));
        web.setWebChromeClient(new KioskChrome());

        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        applyFullscreen();
        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        } else {
            web.loadUrl(cfg.url());
        }

        // เช็คอัปเดตเงียบ ๆ — ถ้ามีเวอร์ชันใหม่ จะขึ้นปุ่มอัปเดตในเมนูผู้ดูแล (ไม่เด้งให้ลูกค้าเห็น)
        new Thread(() -> {
            try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
            lastUpdate = Updater.check();
            Log.i(TAG, "update check: " + lastUpdate);
        }).start();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupWebView(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        // ✅ popup: window.open() / target=_blank เปิดเป็นหน้าต่าง popup ในแอป (onCreateWindow)
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        // หน้าเว็บ https เรียก AuthenAPI ที่ http://127.0.0.1:9333 ได้
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        applyZoom(s);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
    }

    private void applyZoom(WebSettings s) {
        boolean zoom = !cfg.zoomDisabled();
        s.setSupportZoom(zoom);
        s.setBuiltInZoomControls(zoom);
        s.setDisplayZoomControls(false);
    }

    // ---------------------------------------------------------------- เต็มจอ (immersive)

    @SuppressWarnings("deprecation")
    private void applyFullscreen() {
        View d = getWindow().getDecorView();
        if (fullscreen) {
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        } else {
            d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyFullscreen();
    }

    // ---------------------------------------------------------------- ปุ่มย้อนกลับ / lifecycle

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (web != null && web.canGoBack()) web.goBack();
            return true;   // kiosk: ไม่ออกจากแอปด้วยปุ่มย้อนกลับ
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null) web.saveState(out);
    }

    @Override
    protected void onDestroy() {
        if (popupDialog != null) popupDialog.dismiss();
        if (web != null) web.destroy();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- WebView clients

    private class KioskClient extends WebViewClient {
        private final boolean main;

        KioskClient(boolean main) { this.main = main; }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
            if (scheme.equals("http") || scheme.equals("https") || scheme.equals("about")
                    || scheme.equals("data") || scheme.equals("blob") || scheme.equals("javascript")) {
                return false;   // เปิดในแอป
            }
            // tel:, mailto:, line:, intent: ... ส่งให้แอปที่เกี่ยวข้อง
            try {
                Intent i = scheme.equals("intent")
                        ? Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                        : new Intent(Intent.ACTION_VIEW, uri);
                startActivity(i);
            } catch (Exception e) {
                Log.w(TAG, "cannot open " + uri + ": " + e);
            }
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            if (!main) return;
            try {
                JSONObject opts = new JSONObject();
                opts.put("zoom_disabled", cfg.zoomDisabled());
                view.evaluateJavascript(bridgeJs + "\n" + overlayJs.replace("__KIOSK_OPTS__", opts.toString()), null);
            } catch (Exception e) {
                Log.w(TAG, "inject overlay failed: " + e);
            }
        }
    }

    private class KioskChrome extends WebChromeClient {
        @SuppressLint("SetJavaScriptEnabled")
        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
            if (popupDialog != null) popupDialog.dismiss();

            WebView popup = new WebView(MainActivity.this);
            setupWebView(popup);
            popup.setWebViewClient(new KioskClient(false));
            popup.setWebChromeClient(new KioskChrome() {
                @Override
                public void onCloseWindow(WebView window) {
                    if (popupDialog != null) popupDialog.dismiss();
                }
            });

            Dialog dlg = new Dialog(MainActivity.this, android.R.style.Theme_Material_Light_NoActionBar);
            dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout box = new LinearLayout(MainActivity.this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(Color.WHITE);

            Button close = new Button(MainActivity.this);
            close.setText("✕  ปิดหน้าต่างนี้");
            close.setAllCaps(false);
            close.setGravity(Gravity.CENTER);
            close.setOnClickListener(v -> dlg.dismiss());
            box.addView(close, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            box.addView(popup, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            dlg.setContentView(box);
            dlg.setOnKeyListener((d, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                    if (popup.canGoBack()) popup.goBack(); else dlg.dismiss();
                    return true;
                }
                return false;
            });
            dlg.setOnDismissListener(d -> {
                popup.destroy();
                if (popupDialog == dlg) popupDialog = null;
            });
            popupDialog = dlg;
            dlg.show();
            if (dlg.getWindow() != null) {
                dlg.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            }

            WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
            transport.setWebView(popup);
            resultMsg.sendToTarget();
            return true;
        }
    }

    // ---------------------------------------------------------------- JS bridge

    /** ทำงานบน UI thread แล้วรอผล (JavascriptInterface ถูกเรียกจาก thread ของ WebView) */
    private void onUi(Runnable r) {
        CountDownLatch done = new CountDownLatch(1);
        runOnUiThread(() -> {
            try { r.run(); } finally { done.countDown(); }
        });
        try { done.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
    }

    /** ฟังก์ชันชื่อเดียวกับ KioskApi ของเวอร์ชัน Windows — overlay.js เรียกผ่าน window.pywebview.api.* */
    private class Bridge {
        @JavascriptInterface
        public String call(String name, String argsJson) {
            try {
                JSONArray args = new JSONArray(argsJson == null ? "[]" : argsJson);
                Object result = dispatch(name, args);
                // ห่อเป็น [result] แล้วตัดวงเล็บออก -> ได้ JSON ที่ถูกต้องทุกชนิด (string มี quote, bool, object)
                String arr = new JSONArray().put(result == null ? JSONObject.NULL : result).toString();
                return arr.substring(1, arr.length() - 1);
            } catch (Exception e) {
                Log.w(TAG, "bridge " + name + " failed", e);
                return JSONObject.quote("error: " + e.getMessage());
            }
        }

        private Object dispatch(String name, JSONArray args) throws Exception {
            switch (name) {
                case "get_state": {
                    JSONObject o = new JSONObject();
                    o.put("app", "AuthenChart Kiosk");
                    o.put("version", "v" + BuildConfig.VERSION_NAME);
                    o.put("fullscreen", fullscreen);
                    o.put("pin_set", !cfg.exitPin().isEmpty());
                    o.put("update", lastUpdate == null ? JSONObject.NULL : lastUpdate);
                    return o;
                }
                case "check_pin": {
                    String expected = cfg.exitPin();
                    return expected.isEmpty() || expected.equals(args.optString(0, ""));
                }
                case "get_config":
                    return cfg.toJson();
                case "save_config":
                    return saveConfig(args.optJSONObject(0));
                case "toggle_fullscreen":
                    onUi(() -> { fullscreen = !fullscreen; applyFullscreen(); });
                    return fullscreen;
                case "minimize":
                    onUi(() -> moveTaskToBack(true));
                    return true;
                case "get_home_url":
                    return cfg.url();
                case "check_update":
                    lastUpdate = Updater.check();
                    return lastUpdate;
                case "apply_update":
                    return applyUpdate();
                case "exit_app":
                    onUi(MainActivity.this::finishAndRemoveTask);
                    return true;
                default:
                    throw new IllegalArgumentException("unknown function " + name);
            }
        }
    }

    private JSONObject saveConfig(JSONObject data) throws Exception {
        JSONObject res = new JSONObject();
        if (data == null) data = new JSONObject();
        String url = data.optString("url", "").trim();
        if (!(url.toLowerCase().startsWith("http://") || url.toLowerCase().startsWith("https://"))) {
            res.put("ok", false);
            res.put("error", "URL ต้องขึ้นต้นด้วย http:// หรือ https://");
            return res;
        }
        boolean autostart = data.optBoolean("autostart", true);
        cfg.save(url, data.optString("exit_pin", "").trim(),
                data.optBoolean("fullscreen", true), data.optBoolean("zoom_disabled", true), autostart);
        onUi(() -> applyZoom(web.getSettings()));

        // ✅ Android 10+ ต้องได้สิทธิ์ "แสดงทับแอปอื่น" ถึงจะเปิดแอปเองตอนเปิดเครื่องได้
        if (autostart && Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            runOnUiThread(() -> {
                Toast.makeText(this, "กรุณาเปิดสิทธิ์ \"แสดงทับแอปอื่น\" ให้ AuthenChart Kiosk เพื่อให้เปิดเองตอนเปิดเครื่อง",
                        Toast.LENGTH_LONG).show();
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (ActivityNotFoundException ignored) {}
            });
        }
        res.put("ok", true);
        return res;
    }

    private JSONObject applyUpdate() throws Exception {
        JSONObject res = new JSONObject();
        JSONObject info = lastUpdate != null ? lastUpdate : Updater.check();
        lastUpdate = info;
        if (!info.optBoolean("has_update") || info.isNull("download_url")) {
            res.put("ok", false);
            res.put("error", info.isNull("error") ? "ใช้เวอร์ชันล่าสุดอยู่แล้ว" : info.optString("error"));
            return res;
        }
        String err = Updater.downloadAndInstall(this, info.getString("download_url"));
        res.put("ok", err == null);
        if (err != null) res.put("error", err);
        return res;
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            Log.e(TAG, "read asset " + name + " failed", e);
            return "";
        }
    }
}

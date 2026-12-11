package com.speedforce.customer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {

    private static final String START_URL = "https://tamaraapp2026.github.io/tamara-site/customer/";
    private static final String VERSION_URL = "https://tamaraapp2026.github.io/tamara-site/customer-version.json";
    private static final int FILE_REQ = 1001;
    private static final int LOC_REQ = 1002;

    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private View splash;
    private GeolocationPermissions.Callback geoCallback;
    private String geoOrigin;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 21) {
            w.setStatusBarColor(Color.parseColor("#091613"));
            w.setNavigationBarColor(Color.parseColor("#091613"));
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#091613"));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#091613"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setGeolocationEnabled(true);
        s.setUserAgentString(s.getUserAgentString() + " SFDApp/1.1");
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return handleUrl(r.getUrl());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return handleUrl(Uri.parse(url));
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                hideSplash();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try {
                    startActivityForResult(params.createIntent(), FILE_REQ);
                    return true;
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                if (Build.VERSION.SDK_INT >= 23 &&
                        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    geoCallback = callback;
                    geoOrigin = origin;
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOC_REQ);
                } else {
                    callback.invoke(origin, true, false);
                }
            }
        });

        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout sp = new FrameLayout(this);
        sp.setBackgroundColor(Color.parseColor("#091613"));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_splash);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = android.view.Gravity.CENTER;
        sp.addView(logo, lp);
        root.addView(sp, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        splash = sp;

        setContentView(root);
        web.loadUrl(START_URL);
        checkUpdate();
    }

    private boolean handleUrl(Uri u) {
        if (u == null) return false;
        String host = u.getHost();
        String scheme = u.getScheme();
        if (host != null && (host.endsWith("tamaraapp2026.github.io") || host.endsWith("supabase.co"))) {
            return false;
        }
        if ("http".equals(scheme) || "https".equals(scheme)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, u));
                return true;
            } catch (Exception e) {
                return false;
            }
        }
        return false;
    }

    private void hideSplash() {
        if (splash == null) return;
        final View sp = splash;
        splash = null;
        sp.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
            @Override
            public void run() {
                ViewGroup parent = (ViewGroup) sp.getParent();
                if (parent != null) parent.removeView(sp);
            }
        }).start();
    }

    /* ---------------- تحديث التطبيق من جوه نفسه ---------------- */

    private void checkUpdate() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(VERSION_URL + "?t=" + System.currentTimeMillis()).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    c.setRequestProperty("Cache-Control", "no-cache");
                    InputStream in = c.getInputStream();
                    StringBuilder sb = new StringBuilder();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
                    in.close();
                    c.disconnect();
                    final String body = sb.toString();
                    int remoteCode = readInt(body, "versionCode");
                    final String url = readStr(body, "url");
                    final String notes = readStr(body, "notes");
                    final String verName = readStr(body, "versionName");
                    int localCode = localVersionCode();
                    if (remoteCode > localCode && url != null && url.startsWith("https://")) {
                        ui.post(new Runnable() {
                            @Override
                            public void run() { askUpdate(url, notes, verName); }
                        });
                    }
                } catch (Exception e) {
                    Log.w("SFD", "update check failed: " + e);
                }
            }
        }).start();
    }

    private int localVersionCode() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private static int readInt(String json, String key) {
        try {
            int i = json.indexOf("\"" + key + "\"");
            if (i < 0) return 0;
            int c = json.indexOf(':', i);
            int end = c + 1;
            while (end < json.length() && " \t\r\n".indexOf(json.charAt(end)) >= 0) end++;
            int start = end;
            while (end < json.length() && Character.isDigit(json.charAt(end))) end++;
            return Integer.parseInt(json.substring(start, end));
        } catch (Exception e) {
            return 0;
        }
    }

    private static String readStr(String json, String key) {
        try {
            int i = json.indexOf("\"" + key + "\"");
            if (i < 0) return null;
            int c = json.indexOf(':', i);
            int q1 = json.indexOf('"', c + 1);
            int q2 = json.indexOf('"', q1 + 1);
            if (q1 < 0 || q2 < 0) return null;
            return json.substring(q1 + 1, q2);
        } catch (Exception e) {
            return null;
        }
    }

    private void askUpdate(final String url, final String notes, final String verName) {
        if (isFinishing()) return;
        String msg = "فيه نسخة أحدث من تطبيق SFD" + (verName != null ? " (" + verName + ")" : "") + "."
                + (notes != null && notes.length() > 0 ? "\n\n" + notes : "")
                + "\n\nالتحديث مش هيتم غير لما توافق، ومش بيأثر على أي طلب شغال.";
        new AlertDialog.Builder(this)
                .setTitle("تحديث جديد")
                .setMessage(msg)
                .setPositiveButton("تحديث الآن", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) { downloadAndInstall(url); }
                })
                .setNegativeButton("لاحقًا", null)
                .show();
    }

    private void downloadAndInstall(final String url) {
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setTitle("بننزّل التحديث");
        pd.setMessage("0%");
        pd.setCancelable(false);
        pd.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                File out = new File(getExternalFilesDir(null), "sfd-update.apk");
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.connect();
                    int total = c.getContentLength();
                    InputStream in = c.getInputStream();
                    FileOutputStream fos = new FileOutputStream(out);
                    byte[] buf = new byte[16384];
                    int n, done = 0, lastPct = -1;
                    while ((n = in.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            final int pct = (int) (done * 100L / total);
                            if (pct != lastPct && pct % 5 == 0) {
                                lastPct = pct;
                                ui.post(new Runnable() {
                                    @Override
                                    public void run() { pd.setMessage(pct + "%"); }
                                });
                            }
                        }
                    }
                    fos.close();
                    in.close();
                    c.disconnect();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            installApk(new File(getExternalFilesDir(null), "sfd-update.apk"));
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("التحديث ما نزلش")
                                    .setMessage("اتأكد من النت وجرّب تاني.")
                                    .setPositiveButton("تمام", null)
                                    .show();
                        }
                    });
                }
            }
        }).start();
    }

    private void installApk(File apk) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            Uri uri = Uri.parse("content://com.speedforce.customer.apkprovider/" + apk.getName());
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            new AlertDialog.Builder(this)
                    .setTitle("محتاج إذن التثبيت")
                    .setMessage("فعّل «تثبيت التطبيقات من المصدر ده» من إعدادات الموبايل وجرّب تاني.")
                    .setPositiveButton("تمام", null)
                    .show();
        }
    }

    /* ---------------- دورة الحياة ---------------- */

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == LOC_REQ && geoCallback != null) {
            boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            geoCallback.invoke(geoOrigin, ok, false);
            geoCallback = null;
            geoOrigin = null;
        }
        super.onRequestPermissionsResult(req, perms, res);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == FILE_REQ) {
            if (fileCallback != null) {
                fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
                fileCallback = null;
            }
            return;
        }
        super.onActivityResult(req, res, data);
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
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null) web.saveState(out);
    }

    @Override
    protected void onRestoreInstanceState(Bundle state) {
        super.onRestoreInstanceState(state);
        if (web != null) web.restoreState(state);
    }
}

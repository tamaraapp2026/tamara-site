package com.speedforce.customer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Checks customer-version.json and installs a newer APK in place. */
public final class UpdateChecker {

    private static final String VERSION_URL = "https://tamaraapp2026.github.io/tamara-site/customer-version.json";
    private final Activity activity;
    private final Handler ui = new Handler(Looper.getMainLooper());

    public UpdateChecker(Activity a) {
        this.activity = a;
    }

    public void check() {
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
                    if (remoteCode > localVersionCode() && url != null && url.startsWith("https://")) {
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
            PackageInfo pi = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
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
        if (activity.isFinishing()) return;
        String msg = "فيه نسخة أحدث من تطبيق SFD" + (verName != null ? " (" + verName + ")" : "") + "."
                + (notes != null && notes.length() > 0 ? "\n\n" + notes : "")
                + "\n\nالتحديث مش هيتم غير لما توافق، ومش بيأثر على أي طلب شغال.";
        new AlertDialog.Builder(activity)
                .setTitle("تحديث جديد")
                .setMessage(msg)
                .setPositiveButton("تحديث الآن", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) { downloadAndInstall(url); }
                })
                .setNegativeButton("لاحقًا", null)
                .show();
    }

    private void downloadAndInstall(final String url) {
        final ProgressDialog pd = new ProgressDialog(activity);
        pd.setTitle("بننزّل التحديث");
        pd.setMessage("0%");
        pd.setCancelable(false);
        pd.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File dir = new File(activity.getCacheDir(), "updates");
                    if (!dir.exists()) dir.mkdirs();
                    final File out = new File(dir, "sfd-update.apk");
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
                            install(out);
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            new AlertDialog.Builder(activity)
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

    private void install(File apk) {
        try {
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(i);
        } catch (Exception e) {
            new AlertDialog.Builder(activity)
                    .setTitle("محتاج إذن التثبيت")
                    .setMessage("فعّل «تثبيت التطبيقات من المصدر ده» من إعدادات الموبايل وجرّب تاني.")
                    .setPositiveButton("تمام", null)
                    .show();
        }
    }
}

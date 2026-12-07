package io.github.winfos.cseready;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Hosts the bundled web app and exposes a small bridge so the app can update itself from GitHub Releases. */
public class MainActivity extends Activity {
    private static final String INSTALL_ACTION = "io.github.winfos.cseready.INSTALL_RESULT";
    private WebView web;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(),
                        Math.max(in.getSystemWindowInsetBottom(), in.getStableInsetBottom()));
                return in;
            }
        });
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.loadUrl("file:///android_asset/index.html");

        IntentFilter f = new IntentFilter(INSTALL_ACTION);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(installResult, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(installResult, f);
    }

    /** Receives the system installer's progress: shows the one-tap confirm screen, or reports a failure to the page. */
    private final BroadcastReceiver installResult = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = (Intent) i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(confirm); }
            } else if (status != PackageInstaller.STATUS_SUCCESS) {
                String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                final String js = "window.__updFail&&window.__updFail(" + JSONObject.quote(msg == null ? "Install failed" : msg) + ")";
                web.evaluateJavascript(js, null);
            }
        }
    };

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(installResult); } catch (Exception ignored) {}
        super.onDestroy();
    }

    private void installApk(File apk) throws Exception {
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int sid = pi.createSession(sp);
        PackageInstaller.Session s = pi.openSession(sid);
        OutputStream out = s.openWrite("update", 0, apk.length());
        InputStream in = new FileInputStream(apk);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        s.fsync(out);
        out.close();
        Intent cb = new Intent(INSTALL_ACTION).setPackage(getPackageName());
        PendingIntent pend = PendingIntent.getBroadcast(this, sid, cb, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        s.commit(pend.getIntentSender());
        s.close();
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.__back&&window.__back()", new ValueCallback<String>() {
            @Override public void onReceiveValue(String v) { if (!"true".equals(v)) finish(); }
        });
    }

    private void reply(final String id, final boolean ok, final String text) {
        final String js = "window.__native(" + JSONObject.quote(id) + "," + ok + "," + JSONObject.quote(text) + ")";
        runOnUiThread(new Runnable() { @Override public void run() { web.evaluateJavascript(js, null); } });
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }

    class Bridge {
        /** "versionName|versionCode" of the installed app. */
        @JavascriptInterface
        public String appInfo() {
            try {
                PackageInfo p = getPackageManager().getPackageInfo(getPackageName(), 0);
                return p.versionName + "|" + p.versionCode;
            } catch (Exception e) { return "0|0"; }
        }

        /** Plain GET (used for the GitHub releases check). */
        @JavascriptInterface
        public void get(final String url, final String id) {
            new Thread(new Runnable() { @Override public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(20000);
                    c.setRequestProperty("User-Agent", "CSE Ready");
                    c.setRequestProperty("Accept", "application/vnd.github+json");
                    int code = c.getResponseCode();
                    String body = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
                    if (code >= 400) reply(id, false, "HTTP " + code); else reply(id, true, body);
                } catch (Exception e) { reply(id, false, "offline"); }
            } }).start();
        }

        /** Downloads the APK at url and hands it to the system installer (one tap to confirm). */
        @JavascriptInterface
        public void install(final String url, final String id) {
            new Thread(new Runnable() { @Override public void run() {
                try {
                    if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                        runOnUiThread(new Runnable() { @Override public void run() {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                        } });
                        reply(id, false, "PERMISSION");
                        return;
                    }
                    File dir = new File(getCacheDir(), "update");
                    dir.mkdirs();
                    File apk = new File(dir, "update.apk");
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", "CSE Ready");
                    int code = c.getResponseCode();
                    if (code >= 400) { reply(id, false, "Download failed (HTTP " + code + ")"); return; }
                    long total = c.getContentLengthLong(), got = 0;
                    int last = -1;
                    InputStream in = c.getInputStream();
                    FileOutputStream out = new FileOutputStream(apk);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        final int pct = total > 0 ? (int) (got * 100 / total) : -1;
                        if (pct != last) {
                            last = pct;
                            final String js = "window.__updProgress&&window.__updProgress(" + pct + ")";
                            runOnUiThread(new Runnable() { @Override public void run() { web.evaluateJavascript(js, null); } });
                        }
                    }
                    out.close();
                    in.close();
                    installApk(apk);
                    reply(id, true, "started");
                } catch (Exception e) { reply(id, false, "Update failed: " + e.getMessage()); }
            } }).start();
        }
    }
}

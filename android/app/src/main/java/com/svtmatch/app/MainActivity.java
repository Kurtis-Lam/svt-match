package com.svtmatch.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

public class MainActivity extends Activity {
    private static final String GAME_URL = "https://svt-match.web.app/game";
    private static final int BG_DARK = Color.parseColor("#0F1422");
    private static final int SURFACE = Color.parseColor("#182036");
    private static final int ROSE = Color.parseColor("#F7CAC9");
    private static final int SERENITY = Color.parseColor("#91A8D0");
    private static final int TEXT = Color.parseColor("#F4F6FB");
    private static final int MUTED = Color.parseColor("#9BA7C0");
    private static final int BORDER = Color.parseColor("#29344E");
    private static final int SUCCESS = Color.parseColor("#6EE7B7");
    private static final int DANGER = Color.parseColor("#FCA5A5");

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static MainActivity current;
    private static Updater.Release pendingUpdate;
    private static boolean checkingUpdate;
    private static boolean downloadingUpdate;
    private static long lastUpToDateCheckMs;

    private WebView webView;
    private LinearLayout errorOverlay;
    private TextView errorText;
    private AlertDialog updateDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG_DARK);

        webView = new WebView(this);
        webView.setBackgroundColor(BG_DARK);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String host = uri.getHost();
                if (host != null && (host.endsWith("svt-match.web.app")
                        || host.endsWith("svt-match.firebaseapp.com")
                        || host.endsWith("svt-match.vercel.app")
                        || host.endsWith("firebaseapp.com")
                        || host.endsWith("googleapis.com"))) {
                    return false;
                }
                openUrl(uri.toString());
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                errorOverlay.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    errorText.setText("Unable to load SVT MATCH.\nCheck your connection and try again.");
                    errorOverlay.setVisibility(View.VISIBLE);
                }
            }
        });

        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        errorOverlay = buildErrorOverlay();
        errorOverlay.setVisibility(View.GONE);
        root.addView(errorOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(GAME_URL);
        }
    }

    private LinearLayout buildErrorOverlay() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(BG_DARK);
        box.setPadding(dp(28), dp(28), dp(28), dp(28));

        TextView title = new TextView(this);
        title.setText("SVT MATCH");
        title.setTextColor(ROSE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(title);

        errorText = new TextView(this);
        errorText.setTextColor(MUTED);
        errorText.setTextSize(14);
        errorText.setGravity(Gravity.CENTER);
        errorText.setPadding(0, dp(12), 0, dp(20));
        box.addView(errorText);

        Button retry = styledButton("Retry", ROSE, BG_DARK);
        retry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                errorOverlay.setVisibility(View.GONE);
                webView.loadUrl(GAME_URL);
            }
        });
        box.addView(retry, new LinearLayout.LayoutParams(dp(180), ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        webView.saveState(outState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        current = this;
        if (pendingUpdate != null && Updater.isUpdateRequired(appVersion(), pendingUpdate.version)) {
            showForcedUpdateDialog(pendingUpdate);
        } else {
            pendingUpdate = null;
            checkForUpdate(false);
        }
    }

    @Override
    protected void onDestroy() {
        if (updateDialog != null && updateDialog.isShowing()) {
            updateDialog.dismiss();
        }
        updateDialog = null;
        if (current == this) current = null;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    private String appVersion() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionName != null ? info.versionName : "0.0.0";
        } catch (Exception e) {
            return "0.0.0";
        }
    }

    private void checkForUpdate(final boolean manual) {
        if (checkingUpdate || downloadingUpdate) return;
        if (!manual && System.currentTimeMillis() - lastUpToDateCheckMs < 30000L) return;
        checkingUpdate = true;
        new Thread(new Runnable() {
            public void run() {
                Updater.Release found = null;
                String failure = null;
                try {
                    found = Updater.fetchLatest(Updater.NETWORK);
                } catch (Exception e) {
                    failure = e.getMessage();
                }
                final Updater.Release release = found;
                final String error = failure;
                MAIN.post(new Runnable() {
                    public void run() {
                        checkingUpdate = false;
                        if (current == null || current.isFinishing() || current.isDestroyed()) return;
                        if (error != null || release == null) {
                            if (manual) current.toast("Could not check for updates: " + (error != null ? error : "unknown error"));
                            return;
                        }
                        if (Updater.isUpdateRequired(current.appVersion(), release.version)) {
                            pendingUpdate = release;
                            current.showForcedUpdateDialog(release);
                        } else {
                            pendingUpdate = null;
                            lastUpToDateCheckMs = System.currentTimeMillis();
                            if (manual) current.toast("Latest version (v" + current.appVersion() + ")");
                        }
                    }
                });
            }
        }).start();
    }

    private void showForcedUpdateDialog(final Updater.Release release) {
        if (isFinishing() || isDestroyed()) return;
        if (updateDialog != null && updateDialog.isShowing()) return;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(SURFACE);
        box.setPadding(dp(20), dp(20), dp(20), dp(18));

        TextView heading = new TextView(this);
        heading.setText("Update required");
        heading.setTextColor(TEXT);
        heading.setTextSize(18);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(heading);

        String verLine = "v" + appVersion() + " → v" + release.version;
        String sizeStr = Updater.formatBytes(release.sizeBytes);
        if (sizeStr.length() > 0) verLine += " · " + sizeStr;
        TextView verView = new TextView(this);
        verView.setText(verLine);
        verView.setTextColor(ROSE);
        verView.setTextSize(13);
        verView.setPadding(0, dp(4), 0, 0);
        box.addView(verView);

        TextView msg = new TextView(this);
        msg.setText("A newer version of SVT MATCH is available on GitHub Releases. Please update to continue playing.");
        msg.setTextColor(MUTED);
        msg.setTextSize(13);
        msg.setPadding(0, dp(10), 0, 0);
        box.addView(msg);

        if (release.notes != null && release.notes.length() > 0) {
            ScrollView notesScroll = new ScrollView(this);
            GradientDrawable notesBg = new GradientDrawable();
            notesBg.setColor(BG_DARK);
            notesBg.setStroke(dp(1), BORDER);
            notesBg.setCornerRadius(dp(10));
            notesScroll.setBackground(notesBg);

            TextView notesView = new TextView(this);
            notesView.setText(release.notes);
            notesView.setTextColor(MUTED);
            notesView.setTextSize(12);
            notesView.setPadding(dp(12), dp(10), dp(12), dp(10));
            notesScroll.addView(notesView);

            LinearLayout.LayoutParams nsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(120));
            nsLp.topMargin = dp(12);
            box.addView(notesScroll, nsLp);
        }

        final TextView status = new TextView(this);
        status.setTextSize(12);
        status.setPadding(0, dp(10), 0, dp(4));
        status.setVisibility(View.GONE);
        box.addView(status);

        final ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(ROSE));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(BORDER));
        progress.setVisibility(View.GONE);
        box.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final boolean hasApk = release.apkUrl != null && release.apkUrl.length() > 0;
        final Button updateBtn = styledButton(hasApk ? "Update now" : "Open GitHub Release", ROSE, BG_DARK);
        LinearLayout.LayoutParams ubLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ubLp.topMargin = dp(14);
        box.addView(updateBtn, ubLp);

        final Button browserBtn = styledButton("Open in browser", BORDER, TEXT);
        LinearLayout.LayoutParams bbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbLp.topMargin = dp(8);
        browserBtn.setVisibility(hasApk ? View.GONE : View.VISIBLE);
        browserBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openUrl(release.pageUrl);
            }
        });
        if (hasApk) box.addView(browserBtn, bbLp);

        updateBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!hasApk) {
                    openUrl(release.pageUrl);
                    return;
                }
                if (downloadingUpdate) return;
                if (!getPackageManager().canRequestPackageInstalls()) {
                    status.setVisibility(View.VISIBLE);
                    status.setTextColor(SERENITY);
                    status.setText("Allow \"Install unknown apps\" for SVT MATCH, then tap Update now again.");
                    try {
                        Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        startActivity(perm);
                    } catch (Exception e) {
                        openUrl(release.pageUrl);
                    }
                    return;
                }
                downloadingUpdate = true;
                updateBtn.setEnabled(false);
                updateBtn.setText("Downloading…");
                status.setVisibility(View.VISIBLE);
                status.setTextColor(MUTED);
                status.setText("Starting download…");
                progress.setVisibility(View.VISIBLE);
                progress.setIndeterminate(release.sizeBytes <= 0);
                progress.setProgress(0);
                final File dest = new File(ApkFileProvider.updatesDir(MainActivity.this), "SVTMatch-v" + release.version + ".apk");
                new Thread(new Runnable() {
                    public void run() {
                        try {
                            Updater.downloadApk(release.apkUrl, dest, new Updater.ProgressListener() {
                                public void onProgress(final int pct, final long done, final long total) {
                                    MAIN.post(new Runnable() {
                                        public void run() {
                                            if (current != MainActivity.this || isFinishing()) return;
                                            if (pct >= 0) {
                                                progress.setIndeterminate(false);
                                                progress.setProgress(pct);
                                                status.setText("Downloading " + pct + "% (" + Updater.formatBytes(done)
                                                        + " / " + Updater.formatBytes(total) + ")");
                                            } else {
                                                progress.setIndeterminate(true);
                                                status.setText("Downloading " + Updater.formatBytes(done) + "…");
                                            }
                                        }
                                    });
                                }
                            });
                            MAIN.post(new Runnable() {
                                public void run() {
                                    downloadingUpdate = false;
                                    if (current != MainActivity.this || isFinishing()) return;
                                    updateBtn.setEnabled(true);
                                    updateBtn.setText("Install update");
                                    progress.setIndeterminate(false);
                                    progress.setProgress(100);
                                    status.setTextColor(SUCCESS);
                                    status.setText("Download complete. Opening installer…");
                                    installApk(dest);
                                }
                            });
                        } catch (final Exception e) {
                            MAIN.post(new Runnable() {
                                public void run() {
                                    downloadingUpdate = false;
                                    if (current != MainActivity.this || isFinishing()) return;
                                    updateBtn.setEnabled(true);
                                    updateBtn.setText("Retry update");
                                    progress.setVisibility(View.GONE);
                                    status.setTextColor(DANGER);
                                    status.setText("Download failed: " + e.getMessage());
                                    browserBtn.setVisibility(View.VISIBLE);
                                }
                            });
                        }
                    }
                }).start();
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(box)
                .setCancelable(false)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
            public boolean onKey(DialogInterface d, int keyCode, KeyEvent event) {
                return keyCode == KeyEvent.KEYCODE_BACK;
            }
        });
        updateDialog = dialog;
        dialog.show();
    }

    private Button styledButton(String label, int bgColor, int textColor) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setAllCaps(false);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(12));
        btn.setBackground(bg);
        btn.setPadding(dp(16), dp(12), dp(16), dp(12));
        return btn;
    }

    private void installApk(File apk) {
        try {
            Uri uri = ApkFileProvider.uriFor(apk);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            toast("Could not start installer: " + e.getMessage());
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("Could not open browser: " + e.getMessage());
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

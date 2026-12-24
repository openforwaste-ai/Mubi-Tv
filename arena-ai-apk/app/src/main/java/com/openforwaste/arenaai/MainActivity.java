package com.openforwaste.arenaai;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Arena AI shell: one full-screen WebView pointed at arena.ai, with uploads,
 * downloads, a slim toolbar and an error screen. Login cookies live in the
 * WebView profile, so signing in once is enough across launches.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_FILE_CHOOSER = 1001;

    private static final int MENU_RELOAD = 1;
    private static final int MENU_HOME = 2;
    private static final int MENU_SHARE = 3;
    private static final int MENU_BROWSER = 4;
    private static final int MENU_DESKTOP = 5;
    private static final int MENU_SETTINGS = 6;

    private WebView webView;
    private ProgressBar progressBar;
    private LinearLayout toolbar;
    private LinearLayout errorView;
    private TextView errorMessage;
    private String defaultUserAgent;
    private String settingsSignature = "";
    private ValueCallback<Uri[]> filePathCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF070B14);

        toolbar = buildToolbar();
        root.addView(toolbar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        FrameLayout webContainer = new FrameLayout(this);
        webView = new WebView(this);
        webContainer.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        errorView = buildErrorView();
        webContainer.addView(errorView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(webContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        applyWindowInsets(root);
        configureWebView();

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(Prefs.homeUrl(this));
        }
        settingsSignature = currentSignature();
        webView.requestFocus();
    }

    // ------------------------------------------------------------------ setup

    private void configureWebView() {
        WebSettings settings = webView.getSettings();
        defaultUserAgent = settings.getUserAgentString();
        settings.setJavaScriptEnabled(Prefs.javaScriptEnabled(this));
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        applyUserAgent(settings);

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handleNavigation(view, request.getUrl().toString());
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                hideError();
                progressBar.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progressBar.setVisibility(View.GONE);
                progressBar.setProgress(0);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request.isForMainFrame()) {
                    showError("Could not load the page. Check your internet connection and try again.\n\n"
                            + error.getDescription());
                }
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                            WebResourceResponse errorResponse) {
                if (request.isForMainFrame() && errorResponse.getStatusCode() >= 500) {
                    showError("Arena AI returned an error (HTTP "
                            + errorResponse.getStatusCode() + "). Please try again.");
                }
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, android.net.http.SslError error) {
                handler.cancel();
                showError("The secure connection to Arena AI could not be verified.");
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                               FileChooserParams fileChooserParams) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                Intent intent = fileChooserParams != null
                        ? fileChooserParams.createIntent()
                        : new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE);
                try {
                    startActivityForResult(intent, REQUEST_FILE_CHOOSER);
                } catch (ActivityNotFoundException e) {
                    filePathCallback = null;
                    Toast.makeText(MainActivity.this, "No file picker available", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }
        });

        webView.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String userAgent, String contentDisposition,
                                        String mimeType, long contentLength) {
                openDownload(url, mimeType);
            }
        });
    }

    private void applyUserAgent(WebSettings settings) {
        if (Prefs.desktopMode(this)) {
            settings.setUserAgentString(Prefs.DESKTOP_USER_AGENT);
        } else {
            settings.setUserAgentString(defaultUserAgent);
        }
    }

    /** http(s) stays in the WebView (keeps the Arena session); deep links go out. */
    private boolean handleNavigation(WebView view, String url) {
        if (url == null) {
            return false;
        }
        if (url.startsWith("http://") || url.startsWith("https://")
                || url.startsWith("about:") || url.startsWith("blob:")) {
            return false;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private void openDownload(String url, String mimeType) {
        if (url == null || url.startsWith("blob:")) {
            Toast.makeText(this, "This download needs the browser - use 'Open in browser' in the menu",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(Uri.parse(url), mimeType != null ? mimeType : "*/*");
        view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(view);
            return;
        } catch (ActivityNotFoundException ignored) {
            // fall through to the plain browser intent below
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app can open this download", Toast.LENGTH_SHORT).show();
        }
    }

    // -------------------------------------------------------------------- UI

    private LinearLayout buildToolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xF2101828);
        bar.setPadding(dp(4), dp(2), dp(4), dp(2));

        bar.addView(toolbarButton("\u2039", "Back", v -> {
            if (webView.canGoBack()) webView.goBack();
        }));
        bar.addView(toolbarButton("\u203A", "Forward", v -> {
            if (webView.canGoForward()) webView.goForward();
        }));
        bar.addView(toolbarButton("\u21BB", "Reload", v -> webView.reload()));
        bar.addView(toolbarButton("\u2302", "Home", v -> {
            hideError();
            webView.loadUrl(Prefs.homeUrl(MainActivity.this));
        }));
        bar.addView(toolbarButton("Share", "Share page", v -> sharePage()));
        bar.addView(toolbarButton("\u2699", "Settings", v ->
                startActivity(new Intent(MainActivity.this, SettingsActivity.class))));

        bar.setVisibility(Prefs.showToolbar(this) ? View.VISIBLE : View.GONE);
        return bar;
    }

    private Button toolbarButton(String label, String description, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setContentDescription(description);
        button.setTextSize(15);
        button.setTextColor(0xFFF1F5F9);
        button.setAllCaps(false);
        button.setBackgroundColor(0x00000000);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(2), dp(6), dp(2), dp(6));
        button.setOnClickListener(listener);
        button.setFocusable(true);
        return button;
    }

    private LinearLayout.LayoutParams equalWeightParams() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** targetSdk 35 enforces edge-to-edge: keep the toolbar below the status bar. */
    private void applyWindowInsets(View root) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars =
                        insets.getInsets(android.view.WindowInsets.Type.systemBars());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
    }

    private LinearLayout buildErrorView() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(28), dp(28), dp(28), dp(28));
        view.setBackgroundColor(0xFF070B14);

        TextView title = new TextView(this);
        title.setText("Arena AI");
        title.setTextSize(26);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setTextColor(0xFFF1F5F9);
        title.setGravity(Gravity.CENTER);
        view.addView(title);

        errorMessage = new TextView(this);
        errorMessage.setTextSize(15);
        errorMessage.setTextColor(0xFF94A3B8);
        errorMessage.setGravity(Gravity.CENTER);
        view.addView(errorMessage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button retry = new Button(this);
        retry.setText("Retry");
        retry.setAllCaps(false);
        retry.setTextColor(Color.WHITE);
        retry.setBackgroundColor(0xFF0E7490);
        retry.setOnClickListener(v -> {
            hideError();
            webView.loadUrl(Prefs.homeUrl(MainActivity.this));
        });
        LinearLayout.LayoutParams retryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        retryParams.setMargins(0, dp(20), 0, 0);
        view.addView(retry, retryParams);

        Button browser = new Button(this);
        browser.setText("Open in browser");
        browser.setAllCaps(false);
        browser.setTextColor(0xFFF1F5F9);
        browser.setBackgroundColor(0x00000000);
        browser.setOnClickListener(v -> openInBrowser(currentPageUrl()));
        view.addView(browser);

        view.setVisibility(View.GONE);
        return view;
    }

    private void showError(String message) {
        errorMessage.setText(message);
        errorView.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.GONE);
    }

    private void hideError() {
        if (errorView != null) {
            errorView.setVisibility(View.GONE);
        }
    }

    // ---------------------------------------------------------------- actions

    private String currentPageUrl() {
        String url = webView != null ? webView.getUrl() : null;
        return url != null ? url : Prefs.homeUrl(this);
    }

    private void sharePage() {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, currentPageUrl());
        startActivity(Intent.createChooser(intent, "Share page"));
    }

    private void openInBrowser(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show();
        }
    }

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    // -------------------------------------------------------------------- menu

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(Menu.NONE, MENU_RELOAD, 1, "Reload");
        menu.add(Menu.NONE, MENU_HOME, 2, "Home");
        menu.add(Menu.NONE, MENU_SHARE, 3, "Share page");
        menu.add(Menu.NONE, MENU_BROWSER, 4, "Open in browser");
        MenuItem desktop = menu.add(Menu.NONE, MENU_DESKTOP, 5, "Desktop mode");
        desktop.setCheckable(true);
        desktop.setChecked(Prefs.desktopMode(this));
        menu.add(Menu.NONE, MENU_SETTINGS, 6, "Settings");
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case MENU_RELOAD:
                webView.reload();
                return true;
            case MENU_HOME:
                hideError();
                webView.loadUrl(Prefs.homeUrl(this));
                return true;
            case MENU_SHARE:
                sharePage();
                return true;
            case MENU_BROWSER:
                openInBrowser(currentPageUrl());
                return true;
            case MENU_DESKTOP: {
                boolean enabled = !Prefs.desktopMode(this);
                Prefs.setDesktopMode(this, enabled);
                item.setChecked(enabled);
                applyUserAgent(webView.getSettings());
                settingsSignature = currentSignature();
                webView.reload();
                return true;
            }
            case MENU_SETTINGS:
                openSettings();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    // --------------------------------------------------------------- lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            applySettingsIfChanged();
        }
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) {
            webView.saveState(outState);
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) {
                parent.removeView(webView);
            }
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (errorView != null && errorView.getVisibility() == View.VISIBLE) {
            hideError();
            return;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_FILE_CHOOSER || filePathCallback == null) {
            return;
        }
        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            ClipData clipData = data.getClipData();
            if (clipData != null) {
                results = new Uri[clipData.getItemCount()];
                for (int i = 0; i < clipData.getItemCount(); i++) {
                    results[i] = clipData.getItemAt(i).getUri();
                }
            } else if (data.getData() != null) {
                results = new Uri[]{data.getData()};
            }
        }
        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    // ----------------------------------------------------------------- helpers

    private String currentSignature() {
        return Prefs.homeUrl(this) + '|' + Prefs.desktopMode(this) + '|'
                + Prefs.showToolbar(this) + '|' + Prefs.javaScriptEnabled(this);
    }

    private void applySettingsIfChanged() {
        String now = currentSignature();
        if (now.equals(settingsSignature)) {
            return;
        }
        String previousHome = settingsSignature.split("\\|", -1)[0];
        String home = Prefs.homeUrl(this);
        settingsSignature = now;

        toolbar.setVisibility(Prefs.showToolbar(this) ? View.VISIBLE : View.GONE);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(Prefs.javaScriptEnabled(this));
        applyUserAgent(settings);
        if (!home.equals(previousHome)) {
            hideError();
            webView.loadUrl(home);
        } else {
            webView.reload();
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

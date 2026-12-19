package app.rympocket.companion;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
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
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final String HOST = "rateyourmusic.com";
    private static final Uri HOME = Uri.parse("https://" + HOST + "/");
    private static final int BASE = 0xff101716;
    private static final int PANEL = 0xff192524;
    private static final int LINE = 0xff546f66;
    private static final int TEXT = 0xfff0f6f0;
    private static final int MUTED = 0xffb8cbc3;
    private static final int MINT = 0xffbdfebd;
    private static final int INK = 0xff10251a;
    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final int[] ZOOM_LEVELS = {0, 100, 125, 150, 175, 200};

    private SharedPreferences settings;
    private String readingScript = "";
    private FrameLayout root;
    private LinearLayout webScreen;
    private FrameLayout webContainer;
    private LinearLayout issuePanel;
    private TextView issueText;
    private ProgressBar progress;
    private WebView web;
    private Uri currentPage = HOME;
    private boolean pageHasHttpError;
    private boolean slowPagePending;
    private final Runnable slowPageNotice = () -> {
        slowPagePending = false;
        WebView active = web;
        if (active == null || pageHasHttpError) return;
        active.evaluateJavascript("Boolean(document.getElementById('page_body'))", result -> {
            if (active == web && !pageHasHttpError && !"true".equals(result)) {
                displayIssue(getText(R.string.slow_page));
            }
        });
    };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        settings = getSharedPreferences("reading", MODE_PRIVATE);
        readingScript = readAsset("reading.js");
        root = new FrameLayout(this);
        root.setBackgroundColor(BASE);
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) configureInsets();

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::navigateBack);
        }
        ensureWeb();
        if (state == null) web.loadUrl(HOME.toString());
        else restorePage(state);
    }

    private void configureInsets() {
        getWindow().setDecorFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
    }

    private void makeWebScreen() {
        webScreen = column();
        if (Build.VERSION.SDK_INT >= 28) webScreen.setAccessibilityPaneTitle(getText(R.string.web_content));
        LinearLayout toolbar = row();
        toolbar.setPadding(dp(8), dp(3), dp(8), dp(3));
        toolbar.setBackgroundColor(PANEL);
        Button back = button(R.string.back, false, this::navigateBack);
        Button read = button(R.string.reading, false, this::showReading);
        Button more = button(R.string.more, false, this::showPageTools);
        for (Button button : new Button[]{back, read, more}) {
            button.setPadding(dp(3), dp(8), dp(3), dp(8));
            button.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, WRAP, 1);
            slot.setMarginStart(dp(2));
            slot.setMarginEnd(dp(2));
            toolbar.addView(button, slot);
        }
        webScreen.addView(toolbar, new LinearLayout.LayoutParams(MATCH, WRAP));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(MINT));
        progress.setContentDescription(getText(R.string.loading));
        progress.setVisibility(View.GONE);
        webScreen.addView(progress, new LinearLayout.LayoutParams(MATCH, dp(3)));

        issuePanel = column();
        issuePanel.setPadding(dp(12), dp(8), dp(12), dp(8));
        issuePanel.setBackgroundColor(PANEL);
        issuePanel.setVisibility(View.GONE);
        issueText = label("", 14, TEXT, false);
        issueText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(issuePanel, issueText, 0);
        LinearLayout actions = row();
        actions.addView(button(R.string.retry, false, this::reloadPage),
                new LinearLayout.LayoutParams(0, WRAP, 1));
        LinearLayout.LayoutParams browserSlot = new LinearLayout.LayoutParams(0, WRAP, 2);
        browserSlot.setMarginStart(dp(6));
        actions.addView(button(R.string.browser, true, () -> openBrowser(currentPage, true)), browserSlot);
        add(issuePanel, actions, 6);
        webScreen.addView(issuePanel, new LinearLayout.LayoutParams(MATCH, WRAP));

        webContainer = new FrameLayout(this);
        webContainer.setBackgroundColor(BASE);
        webScreen.addView(webContainer, new LinearLayout.LayoutParams(MATCH, 0, 1));
        root.addView(webScreen, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private void ensureWeb() {
        if (webScreen == null) makeWebScreen();
        if (web != null) return;
        web = new WebView(this);
        web.setBackgroundColor(BASE);
        WebSettings options = web.getSettings();
        options.setJavaScriptEnabled(true);
        options.setDomStorageEnabled(true);
        options.setAllowFileAccess(false);
        options.setAllowContentAccess(false);
        options.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        options.setJavaScriptCanOpenWindowsAutomatically(false);
        options.setSupportZoom(true);
        options.setBuiltInZoomControls(true);
        options.setDisplayZoomControls(false);
        options.setUseWideViewPort(true);
        options.setMediaPlaybackRequiresUserGesture(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new RymClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int percent) {
                if (view != web) return;
                progress.setProgress(percent);
                progress.setVisibility(percent < 100 && !pageHasHttpError ? View.VISIBLE : View.GONE);
            }
        });
        applyReadingSettings();
        webContainer.addView(web, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private void navigateBack() {
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }
    @Override @SuppressWarnings("deprecation") public void onBackPressed() { navigateBack(); }

    private void showPageTools() {
        new AlertDialog.Builder(this).setTitle(R.string.page_tools)
                .setItems(new CharSequence[]{getText(R.string.reload), getText(R.string.browser)},
                        (dialog, selection) -> {
                            if (selection == 0) reloadPage();
                            else openBrowser(currentPage, true);
                        }).show();
    }

    private void reloadPage() {
        ensureWeb();
        if (web.getUrl() == null || pageHasHttpError) web.loadUrl(currentPage.toString());
        else web.reload();
    }

    private boolean openBrowser(Uri page, boolean useTab) {
        Intent intent = new Intent(Intent.ACTION_VIEW, page).addCategory(Intent.CATEGORY_BROWSABLE);
        if (useTab) {
            Bundle tab = new Bundle();
            tab.putBinder("android.support.customtabs.extra.SESSION", null);
            tab.putInt("android.support.customtabs.extra.TOOLBAR_COLOR", PANEL);
            intent.putExtras(tab);
        }
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException missing) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void showIssue(CharSequence message) {
        pageHasHttpError = true;
        displayIssue(message);
        progress.setVisibility(View.GONE);
    }

    private void displayIssue(CharSequence message) {
        issueText.setText(message);
        issuePanel.setVisibility(View.VISIBLE);
    }

    private static final String[] AD_HOSTS = {
        "intergient.com", "doubleclick.net", "googlesyndication.com",
        "googleadservices.com", "adthrive.com", "raptive.com", "pubmatic.com",
        "rubiconproject.com", "openx.net", "adnxs.com", "criteo.com", "criteo.net",
        "amazon-adsystem.com", "adsrvr.org", "33across.com", "indexww.com"
    };

    private class RymClient extends WebViewClient {
        @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            if (request.isForMainFrame()) return null;
            String host = request.getUrl().getHost();
            if (host == null) return null;
            host = host.toLowerCase(Locale.ROOT);
            if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
            for (String adHost : AD_HOSTS) {
                if (host.equals(adHost) || host.endsWith("." + adHost)) {
                    return new WebResourceResponse("text/plain", "UTF-8",
                            new ByteArrayInputStream(new byte[0]));
                }
            }
            return null;
        }

        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (!request.isForMainFrame()) return false;
            Uri uri = request.getUrl();
            if (isRym(uri)) return false;
            String scheme = uri.getScheme();
            if (request.hasGesture() && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && uri.getHost() != null) openBrowser(uri, false);
            return true;
        }

        @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
            Uri uri = Uri.parse(url);
            if (!isRym(uri)) {
                view.stopLoading();
                showIssue(getText(R.string.connection_issue));
                return;
            }
            updatePage(uri);
            pageHasHttpError = false;
            issuePanel.setVisibility(View.GONE);
            if (!slowPagePending) {
                slowPagePending = true;
                root.postDelayed(slowPageNotice, 12000);
            }
        }

        @Override public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
            if (url != null) updatePage(Uri.parse(url));
        }

        @Override public void onPageFinished(WebView view, String url) {
            if (view != web || pageHasHttpError) return;
            applyReadingSettings();
            view.evaluateJavascript("Boolean(document.getElementById('page_body'))", result -> {
                if (view != web || !"true".equals(result) || pageHasHttpError) return;
                root.removeCallbacks(slowPageNotice);
                slowPagePending = false;
                issuePanel.setVisibility(View.GONE);
            });
        }

        @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) showIssue(getText(R.string.connection_issue));
        }

        @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
            if (!request.isForMainFrame()) return;
            int code = response.getStatusCode();
            showIssue(code == 403 || code == 429 || code == 503
                    ? getText(R.string.site_issue) : getString(R.string.http_error, code));
        }

        @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            webContainer.removeView(view);
            view.destroy();
            web = null;
            showIssue(getText(R.string.connection_issue));
            return true;
        }
    }

    private static boolean isRym(Uri uri) {
        if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
        String authority = uri.getEncodedAuthority();
        return HOST.equalsIgnoreCase(authority) || ("www." + HOST).equalsIgnoreCase(authority);
    }

    private void updatePage(Uri uri) {
        String path = uri.getPath();
        if (isRym(uri) && (path == null || !path.startsWith("/cdn-cgi/"))) {
            currentPage = withoutChallengeQuery(uri);
        }
    }

    private static Uri withoutChallengeQuery(Uri uri) {
        if (uri.getEncodedQuery() == null) return uri;
        StringBuilder query = new StringBuilder();
        boolean changed = false;
        for (String item : uri.getEncodedQuery().split("&")) {
            String key = Uri.decode(item.split("=", 2)[0]);
            if (key.startsWith("_wl_challenge_") || key.startsWith("__cf_chl")) {
                changed = true;
                continue;
            }
            if (query.length() != 0) query.append('&');
            query.append(item);
        }
        return changed ? uri.buildUpon().encodedQuery(query.length() == 0 ? null : query.toString()).build() : uri;
    }

    private void showReading() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = column();
        body.setPadding(dp(20), dp(8), dp(20), dp(14));
        scroll.addView(body, new ScrollView.LayoutParams(MATCH, WRAP));
        add(body, label(getText(R.string.page_text_size), 14, MUTED, false), 0);
        Button size = styledButton(R.string.system_size, false);
        showZoom(size, settings.getInt("zoom", 0));
        size.setOnClickListener(view -> chooseZoom(size));
        add(body, size, 5);

        Switch underlines = new Switch(this);
        underlines.setText(R.string.underline_links);
        underlines.setTextSize(16);
        underlines.setMinHeight(dp(52));
        underlines.setSwitchPadding(dp(10));
        underlines.setChecked(settings.getBoolean("underlines", true));
        underlines.setOnCheckedChangeListener((view, enabled) -> {
            settings.edit().putBoolean("underlines", enabled).apply();
            applyReadingSettings();
        });
        add(body, underlines, 7);

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.reading_settings)
                .setView(scroll).setPositiveButton(R.string.done, null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setMinHeight(dp(48));
    }

    private void chooseZoom(Button size) {
        String[] rows = new String[ZOOM_LEVELS.length];
        int chosen = 0;
        int current = settings.getInt("zoom", 0);
        for (int i = 0; i < rows.length; i++) {
            rows[i] = zoomName(ZOOM_LEVELS[i]);
            if (ZOOM_LEVELS[i] == current) chosen = i;
        }
        new AlertDialog.Builder(this).setTitle(R.string.page_text_size)
                .setSingleChoiceItems(rows, chosen, (dialog, index) -> {
                    int zoom = ZOOM_LEVELS[index];
                    settings.edit().putInt("zoom", zoom).apply();
                    showZoom(size, zoom);
                    applyReadingSettings();
                    dialog.dismiss();
                }).show();
    }

    private String zoomName(int zoom) {
        return zoom == 0 ? getString(R.string.system_size)
                : NumberFormat.getPercentInstance().format(zoom / 100.0);
    }

    private void showZoom(Button button, int zoom) {
        String value = zoomName(zoom);
        button.setText(value);
        button.setContentDescription(getString(R.string.page_text_size_value, value));
    }

    private void applyReadingSettings() {
        if (web == null) return;
        int zoom = settings.getInt("zoom", 0);
        web.getSettings().setTextZoom(zoom == 0
                ? Math.round(getResources().getConfiguration().fontScale * 100) : zoom);
        String url = web.getUrl();
        if (!pageHasHttpError && url != null && isRym(Uri.parse(url)) && !readingScript.isEmpty()) {
            web.evaluateJavascript(readingScript + "(" + settings.getBoolean("underlines", true) + ");", null);
        }
    }

    private String readAsset(String name) {
        try (InputStream input = getAssets().open(name); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            return "";
        }
    }

    private void restorePage(Bundle state) {
        Uri saved = Uri.parse(state.getString("page", HOME.toString()));
        currentPage = isRym(saved) ? saved : HOME;
        ensureWeb();
        Bundle history = state.getBundle("web_history");
        if (history == null || web.restoreState(history) == null) web.loadUrl(currentPage.toString());
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("page", currentPage.toString());
        if (web != null && !pageHasHttpError) {
            Bundle history = new Bundle();
            web.saveState(history);
            android.os.Parcel parcel = android.os.Parcel.obtain();
            try {
                parcel.writeBundle(history);
                if (parcel.dataSize() <= 128 * 1024) outState.putBundle("web_history", history);
            } finally {
                parcel.recycle();
            }
        }
    }

    @Override protected void onPause() {
        super.onPause();
        if (web != null) {
            web.onPause();
            CookieManager.getInstance().flush();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override protected void onDestroy() {
        root.removeCallbacks(slowPageNotice);
        if (web != null) {
            webContainer.removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }

    private void add(LinearLayout parent, View view, int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.topMargin = dp(marginTop);
        parent.addView(view, params);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setBaselineAligned(false);
        return layout;
    }

    private TextView label(CharSequence value, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return label;
    }

    private Button button(int label, boolean primary, Runnable action) {
        Button button = styledButton(label, primary);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private Button styledButton(int label, boolean primary) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(primary ? INK : TEXT);
        button.setMinimumHeight(dp(48));
        button.setMinHeight(dp(48));
        button.setMinimumWidth(dp(48));
        button.setMinWidth(dp(48));
        button.setPadding(dp(11), dp(8), dp(11), dp(8));
        button.setBackgroundTintList(null);
        button.setStateListAnimator(null);
        button.setBackground(controlBackground(primary ? MINT : PANEL, primary ? MINT : LINE, 11));
        return button;
    }

    private RippleDrawable controlBackground(int fill, int border, int radius) {
        StateListDrawable content = new StateListDrawable();
        content.addState(new int[]{android.R.attr.state_focused},
                shape(fill == MINT ? 0xff9be3a3 : 0xff2a3e38, MINT, radius));
        content.addState(new int[0], shape(fill, border, radius));
        return new RippleDrawable(ColorStateList.valueOf(0x3370ad85), content, shape(Color.WHITE, 0, radius));
    }

    private GradientDrawable shape(int fill, int border, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (border != 0) shape.setStroke(dp(1), border);
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

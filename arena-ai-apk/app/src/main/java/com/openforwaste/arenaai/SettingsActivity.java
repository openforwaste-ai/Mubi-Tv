package com.openforwaste.arenaai;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewDatabase;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Settings for the Arena AI shell: start URL, desktop mode, toolbar and
 * JavaScript toggles, plus cache/cookie clearing and reset.
 */
public class SettingsActivity extends Activity {

    private EditText homeUrlEdit;
    private Switch desktopSwitch;
    private Switch toolbarSwitch;
    private Switch javaScriptSwitch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(24));
        page.setBackgroundColor(0xFF070B14);

        TextView title = new TextView(this);
        title.setText("Arena AI Settings");
        title.setTextSize(24);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setTextColor(0xFFF1F5F9);
        page.addView(title, matchWrap());

        TextView intro = label(
                "These settings apply the next time you return to the Arena AI screen.\n"
                        + "Your Arena sign-in is stored by the app's WebView and survives restarts.");
        page.addView(intro, matchWrapDp(8, 0, 20, 0));

        homeUrlEdit = new EditText(this);
        homeUrlEdit.setSingleLine(true);
        homeUrlEdit.setHint(Prefs.DEFAULT_HOME_URL);
        homeUrlEdit.setText(Prefs.homeUrl(this));
        homeUrlEdit.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        homeUrlEdit.setTextColor(0xFFF1F5F9);
        homeUrlEdit.setHintTextColor(0xFF64748B);
        page.addView(label("Home page URL"), matchWrapDp(20, 0, 4, 0));
        page.addView(homeUrlEdit, matchWrap());

        desktopSwitch = switchRow("Desktop mode (desktop browser look)");
        desktopSwitch.setChecked(Prefs.desktopMode(this));
        page.addView(desktopSwitch, matchWrapDp(16, 0, 0, 0));

        toolbarSwitch = switchRow("Show toolbar");
        toolbarSwitch.setChecked(Prefs.showToolbar(this));
        page.addView(toolbarSwitch, matchWrapDp(8, 0, 0, 0));

        javaScriptSwitch = switchRow("Enable JavaScript (keep on for Arena AI)");
        javaScriptSwitch.setChecked(Prefs.javaScriptEnabled(this));
        page.addView(javaScriptSwitch, matchWrapDp(8, 0, 0, 0));

        Button saveButton = actionButton("Save settings", 0xFF0E7490);
        saveButton.setOnClickListener(v -> saveAndFinish());
        page.addView(saveButton, matchWrapDp(28, 0, 0, 0));

        Button clearButton = actionButton("Clear cookies & cache", 0xFF1E293B);
        clearButton.setOnClickListener(v -> clearAppData());
        page.addView(clearButton, matchWrapDp(12, 0, 0, 0));

        Button resetButton = actionButton("Reset all defaults", 0xFF1E293B);
        resetButton.setOnClickListener(v -> {
            Prefs.resetAll(SettingsActivity.this);
            Toast.makeText(SettingsActivity.this, "Defaults restored", Toast.LENGTH_SHORT).show();
            finish();
        });
        page.addView(resetButton, matchWrapDp(12, 0, 0, 0));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF070B14);
        scroll.addView(page, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
    }

    private void saveAndFinish() {
        String url = homeUrlEdit.getText().toString().trim();
        if (url.isEmpty()) {
            url = Prefs.DEFAULT_HOME_URL;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        Prefs.setHomeUrl(this, url);
        Prefs.setDesktopMode(this, desktopSwitch.isChecked());
        Prefs.setShowToolbar(this, toolbarSwitch.isChecked());
        Prefs.setJavaScriptEnabled(this, javaScriptSwitch.isChecked());
        Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
        finish();
    }

    private void clearAppData() {
        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.removeAllCookies(null);
        cookieManager.flush();
        WebStorage.getInstance().deleteAllData();
        WebViewDatabase database = WebViewDatabase.getInstance(this);
        database.clearFormData();
        database.clearHttpAuthUsernamePassword();

        // A throwaway WebView shares this app's HTTP cache; clearing through
        // it empties the cache without touching the visible WebView.
        WebView throwaway = new WebView(this);
        throwaway.clearCache(true);
        throwaway.destroy();

        Toast.makeText(
                this,
                "Cookies and cache cleared. You may need to sign in to Arena again.",
                Toast.LENGTH_LONG).show();
    }

    private TextView label(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(15);
        view.setTextColor(0xFF94A3B8);
        return view;
    }

    private Switch switchRow(String text) {
        Switch view = new Switch(this);
        view.setText(text);
        view.setTextSize(16);
        view.setTextColor(0xFFF1F5F9);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private Button actionButton(String text, int backgroundColor) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(16);
        button.setTextColor(Color.WHITE);
        button.setAllCaps(false);
        button.setBackgroundColor(backgroundColor);
        button.setPadding(0, dp(6), 0, dp(6));
        return button;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams matchWrapDp(int top, int right, int bottom, int left) {
        LinearLayout.LayoutParams params = matchWrap();
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

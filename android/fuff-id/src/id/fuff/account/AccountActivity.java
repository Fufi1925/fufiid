package id.fuff.account;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

public final class AccountActivity extends Activity {
    private static final String HOST = "fufi.eu.pythonanywhere.com";
    private static final String ROOT = "https://" + HOST;
    private static final int FACTORS = BiometricManager.Authenticators.BIOMETRIC_STRONG
            | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private WebView web;
    private LinearLayout shell, toolbar, tabs;
    private Button lockSetting;
    private TextView heading;
    private String start;
    private boolean started, unlocked, prompting;
    private CancellationSignal signal;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        Uri link = getIntent().getData();
        start = trusted(link) && "/authorize/".equals(link.getEncodedPath())
                ? link.toString() : ROOT + "/account/";
        shell = column();
        shell.setBackgroundColor(0xff09090b);
        toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(16), 0, dp(12), 0);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.mark);
        toolbar.addView(mark, dp(36), dp(36));
        heading = new TextView(this);
        heading.setText("  Fuff ID");
        heading.setTextSize(21);
        heading.setTextColor(-1);
        toolbar.addView(heading);
        shell.addView(toolbar, -1, dp(60));
        web = new WebView(this);
        web.setBackgroundColor(0xff09090b);
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString(settings.getUserAgentString() + " FuffIDAndroid/1");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            WebSettingsCompat.setWebAuthenticationSupport(settings, WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP);
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest req) {
                Uri uri = req.getUrl();
                if (trusted(uri)) return false;
                if (req.isForMainFrame() && ("https".equals(uri.getScheme()) ||
                        ("fuschid".equals(uri.getScheme()) && "login".equals(uri.getHost()) &&
                         "/callback".equals(uri.getPath()) && req.hasGesture()))) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    catch (ActivityNotFoundException e) { toast("Keine passende App installiert."); }
                }
                return true;
            }
            @Override public void onPageFinished(WebView w, String url) { updateChrome(url); }
        });
        shell.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        lockSetting = button("", v -> confirmDevice(true));
        shell.addView(lockSetting);
        tabs = new LinearLayout(this);
        String[] names = {"Übersicht", "Profil", "Einstellungen"};
        String[] paths = {"/account/", "/account/profil/", "/account/einstellungen/"};
        for (int i = 0; i < names.length; i++) {
            final String path = paths[i];
            Button b = button(names[i], v -> web.loadUrl(ROOT + path));
            b.setTextSize(14);
            b.setPadding(0,0,0,0);
            tabs.addView(b, new LinearLayout.LayoutParams(0, dp(56), 1));
        }
        shell.addView(tabs);
        updateChrome("");
    }
    private boolean trusted(Uri uri) {
        return uri != null && "https".equals(uri.getScheme()) && HOST.equals(uri.getEncodedAuthority());
    }
    private void updateChrome(String url) {
        Uri uri = Uri.parse(url);
        String path = trusted(uri) ? uri.getPath() : "";
        boolean account = path != null && path.startsWith("/account/");
        tabs.setVisibility(account ? View.VISIBLE : View.GONE);
        lockSetting.setVisibility("/account/einstellungen/".equals(path) ? View.VISIBLE : View.GONE);
        lockSetting.setText("App-Sperre " + (lockedSetting() ? "ausschalten" : "einschalten"));
        int active = "/account/profil/".equals(path) ? 1 : "/account/einstellungen/".equals(path) ? 2 : 0;
        for (int i = 0; i < tabs.getChildCount(); i++) {
            Button b = (Button)tabs.getChildAt(i);
            b.setSelected(i == active);
            b.setTextColor(i == active ? -1 : 0xffaaaab0);
            b.setBackgroundColor(i == active ? 0xff29292e : 0xff141416);
        }
    }
    private boolean lockedSetting() { return getPreferences(MODE_PRIVATE).getBoolean("lock", false); }
    private void showAccount() {
        setContentView(shell);
        if (!started) { started = true; web.loadUrl(start); }
    }
    private void cover() {
        LinearLayout cover = column();
        cover.setGravity(Gravity.CENTER);
        cover.setPadding(dp(24),0,dp(24),0);
        cover.setBackgroundColor(0xff09090b);
        TextView title = new TextView(this);
        title.setText("Fuff ID entsperren");
        title.setTextSize(28);
        cover.addView(title);
        cover.addView(button("Mit Gerätesperre bestätigen", v -> confirmDevice(false)));
        setContentView(cover);
    }
    private void confirmDevice(boolean change) {
        if (prompting) return;
        if (getSystemService(BiometricManager.class).canAuthenticate(FACTORS) != BiometricManager.BIOMETRIC_SUCCESS) {
            toast("Richte zuerst eine sichere Android-Gerätesperre ein."); return;
        }
        prompting = true;
        signal = new CancellationSignal();
        new BiometricPrompt.Builder(this).setTitle(change ? "App-Sperre ändern" : "Fuff ID entsperren")
            .setAllowedAuthenticators(FACTORS).build().authenticate(signal, getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        prompting = false;
                        if (change) getPreferences(MODE_PRIVATE).edit().putBoolean("lock", !lockedSetting()).apply();
                        unlocked = true;
                        showAccount(); updateChrome(web.getUrl() == null ? "" : web.getUrl());
                    }
                    @Override public void onAuthenticationError(int code, CharSequence message) {
                        prompting = false; toast(message.toString());
                    }
                });
    }
    @Override protected void onResume() {
        super.onResume();
        if (lockedSetting() && !unlocked) { cover(); confirmDevice(false); }
        else showAccount();
    }
    @Override protected void onStop() {
        super.onStop();
        if (lockedSetting()) { unlocked = false; cover(); }
    }
    @Override protected void onDestroy() {
        if (signal != null) signal.cancel();
        shell.removeView(web); web.destroy(); super.onDestroy();
    }
    @Override public void onBackPressed() {
        if ((!lockedSetting() || unlocked) && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
    private Button button(String text, View.OnClickListener action) {
        Button b = new Button(this); b.setText(text); b.setAllCaps(false); b.setOnClickListener(action); return b;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}

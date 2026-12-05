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
    private LinearLayout shell;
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
        getWindow().setStatusBarColor(0xff050505);
        getWindow().setNavigationBarColor(0xff090909);
        web = new WebView(this);
        web.setBackgroundColor(0xff09090b);
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUserAgentString(settings.getUserAgentString() + " FuffIDAndroid/2");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            WebSettingsCompat.setWebAuthenticationSupport(settings, WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP);
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                updateLockLabel();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest req) {
                Uri uri = req.getUrl();
                if (trusted(uri) && "/android/device-lock/".equals(uri.getPath())) {
                    if (req.isForMainFrame() && req.hasGesture()) {
                        new android.app.AlertDialog.Builder(AccountActivity.this)
                            .setTitle("App-Sperre")
                            .setMessage(lockedSetting() ? "Die App-Sperre ist eingeschaltet." : "Die App-Sperre ist ausgeschaltet.")
                            .setPositiveButton(lockedSetting() ? "Ausschalten" : "Einschalten", (dialog, which) -> confirmDevice(true))
                            .setNegativeButton("Abbrechen", null).show();
                    }
                    return true;
                }
                if (trusted(uri)) return false;
                if (req.isForMainFrame() && ("https".equals(uri.getScheme()) ||
                        ("fuschid".equals(uri.getScheme()) && "login".equals(uri.getHost()) &&
                         "/callback".equals(uri.getPath()) && req.hasGesture()))) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    catch (ActivityNotFoundException e) { toast("Keine passende App installiert."); }
                }
                return true;
            }
        });
        shell.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));

    }
    private void updateLockLabel() {
        Uri uri = Uri.parse(web.getUrl() == null ? "" : web.getUrl());
        if (trusted(uri) && "/account/einstellungen/".equals(uri.getPath())) {
            String label = lockedSetting() ? "Aktiv · Gerätesperre beim Öffnen" : "Aus · App ohne Gerätesperre öffnen";
            web.evaluateJavascript("document.querySelector('[data-lock-state]')?.replaceChildren("
                    + org.json.JSONObject.quote(label) + ")", null);
        }
    }
    private boolean trusted(Uri uri) {
        return uri != null && "https".equals(uri.getScheme()) && HOST.equals(uri.getEncodedAuthority());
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
                        showAccount();
                        updateLockLabel();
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
        CookieManager.getInstance().flush();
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

package id.fuff.account;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.ScrollView;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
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
    private static final int FACTORS = BiometricManager.Authenticators.BIOMETRIC_WEAK
            | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private static final int CONFIRM_CREDENTIAL = 401;
    private WebView web;
    private FrameLayout shell;
    private View startup;
    private String start;
    private boolean started, unlocked, prompting, showingLockSettings, configuringBiometrics;
    private TextView lockMessage;
    private CancellationSignal signal;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        Uri link = getIntent().getData();
        start = trusted(link) && "/authorize/".equals(link.getEncodedPath())
                ? link.toString() : ROOT + "/account/";
        shell = new FrameLayout(this);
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
            @Override public void onPageCommitVisible(WebView view, String url) {
                if (startup != null) startup.postDelayed(AccountActivity.this::finishStartup, 180);
            }
            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                updateLockLabel();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest req) {
                Uri uri = req.getUrl();
                if (trusted(uri) && "/android/device-lock/".equals(uri.getPath())) {
                    if (req.isForMainFrame() && req.hasGesture()) {
                        showLockSettings();
                    }
                    return true;
                }
                if (trusted(uri) && "/android/biometrics/".equals(uri.getPath())) {
                    if (req.isForMainFrame() && req.hasGesture()) {
                        showBiometricSettings();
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
        shell.addView(web, new FrameLayout.LayoutParams(-1, -1));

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
        if (!started) {
            started = true;
            if (!lockedSetting() && ValueAnimator.areAnimatorsEnabled()) showStartup();
            web.loadUrl(start);
        }
    }
    private void showStartup() {
        LinearLayout splash = column();
        splash.setBackgroundColor(0xff050505);
        splash.setGravity(Gravity.CENTER);
        splash.setClickable(true);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.mark);
        mark.setBackground(rounded(0xff151518, 18));
        mark.setClipToOutline(true);
        splash.addView(mark, dp(68), dp(68));
        TextView title = new TextView(this);
        title.setText("Fuff ID");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(0xfffafafa);
        title.setPadding(0, dp(16), 0, 0);
        splash.addView(title);
        startup = splash;
        shell.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        mark.setScaleX(.88f);
        mark.setScaleY(.88f);
        mark.animate().scaleX(1f).scaleY(1f).setDuration(240).start();
        splash.postDelayed(this::finishStartup, 1100);
    }
    private void finishStartup() {
        View splash = startup;
        if (splash == null) return;
        startup = null;
        splash.animate().alpha(0f).setDuration(180).withEndAction(() -> shell.removeView(splash)).start();
    }
    private LinearLayout protectionScreen(String title, String description) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xff050505);
        LinearLayout page = column();
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(24), dp(24), dp(24), dp(24));
        scroll.addView(page);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.mark);
        mark.setBackground(rounded(0xff171717, 18));
        mark.setClipToOutline(true);
        page.addView(mark, dp(64), dp(64));
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(28);
        heading.setTextColor(0xfffafafa);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, dp(20), 0, dp(8));
        page.addView(heading);
        lockMessage = new TextView(this);
        lockMessage.setText(description);
        lockMessage.setTextSize(16);
        lockMessage.setTextColor(0xffb7b7ba);
        lockMessage.setGravity(Gravity.CENTER);
        lockMessage.setPadding(0, 0, 0, dp(22));
        lockMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(lockMessage);
        setContentView(scroll);
        return page;
    }
    private void cover() {
        LinearLayout page = protectionScreen("Fuff ID ist gesperrt",
                "Entsperre dein Konto mit Fingerabdruck, Gesicht oder deinem Gerätecode.");
        if (hasDeviceCredential()) {
            addProtectionAction(page, "Mit Biometrie entsperren", true, view -> confirmDevice(false));
            addProtectionAction(page, "Mit Geräte-PIN entsperren", false, view -> confirmCredential());
        } else {
            lockMessage.setText("Richte zuerst eine Geräte-PIN ein, um Fuff ID zu entsperren.");
            addProtectionAction(page, "Geräte-PIN einrichten", true,
                    view -> openSettings(new Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)));
        }
    }
    private void showLockSettings() {
        showingLockSettings = true;
        boolean active = lockedSetting();
        LinearLayout page = protectionScreen("App-Sperre", active
                ? "Aktiv · Fuff ID wird beim Verlassen gesperrt."
                : "Aus · Schütze Fuff ID mit deiner Android-Gerätesperre.");
        addProtectionAction(page, active ? "App-Sperre ausschalten" : "App-Sperre einschalten",
                true, view -> confirmDevice(true));
        addProtectionAction(page, "Zurück zu Einstellungen", false, view -> {
            showingLockSettings = false;
            configuringBiometrics = false;
            showAccount();
        });
    }
    private boolean hasDeviceCredential() {
        return getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    private void showBiometricSettings() {
        showingLockSettings = true;
        configuringBiometrics = true;
        boolean secured = hasDeviceCredential();
        LinearLayout page = protectionScreen("Entsperrmethoden",
                secured ? "Deine Android-Bildschirmsperre dient als Rückfall. Fingerabdruck und Gesicht sind optional."
                        : "Richte zuerst eine Geräte-PIN als Rückfall ein. Danach kannst du Biometrie hinzufügen.");
        addProtectionAction(page, secured ? "Geräte-PIN verwalten" : "Geräte-PIN einrichten", true,
                view -> openSettings(new Intent(secured ? Settings.ACTION_SECURITY_SETTINGS
                        : DevicePolicyManager.ACTION_SET_NEW_PASSWORD)));
        addProtectionAction(page, "Fingerabdruck hinzufügen", false, view -> {
            if (requireDeviceCredential()) openSettings(new Intent(Settings.ACTION_FINGERPRINT_ENROLL));
        });
        addProtectionAction(page, "Gesichtsscan hinzufügen", false, view -> {
            if (requireDeviceCredential()) {
                lockMessage.setText("Auf deinem POCO: Fingerabdrücke, Gesichtsdaten und Bildschirmsperre → Gesicht entsperren.");
                openSettings(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            }
        });
        addProtectionAction(page, "Zurück zu Fuff ID", false, view -> {
            showingLockSettings = false;
            configuringBiometrics = false;
            showAccount();
        });
    }

    private boolean requireDeviceCredential() {
        if (hasDeviceCredential()) return true;
        lockMessage.setText("Richte zuerst eine Geräte-PIN in Android ein.");
        return false;
    }

    private void openSettings(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException error) {
            if (!Settings.ACTION_SECURITY_SETTINGS.equals(intent.getAction())) {
                openSettings(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            } else {
                lockMessage.setText("Suche in den Einstellungen deines Handys nach PIN, Gesichtserkennung oder Fingerabdruck.");
            }
        }
    }

    private void confirmCredential() {
        if (prompting || !requireDeviceCredential()) return;
        Intent confirmation = getSystemService(KeyguardManager.class)
                .createConfirmDeviceCredentialIntent("Fuff ID entsperren", "Bestätige deine Android-Bildschirmsperre.");
        if (confirmation == null) {
            lockMessage.setText("Android konnte die Geräte-PIN-Abfrage nicht öffnen.");
            return;
        }
        try {
            prompting = true;
            startActivityForResult(confirmation, CONFIRM_CREDENTIAL);
        } catch (ActivityNotFoundException | SecurityException error) {
            prompting = false;
            lockMessage.setText("Android konnte die Geräte-PIN-Abfrage nicht öffnen.");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != CONFIRM_CREDENTIAL) return;
        prompting = false;
        if (resultCode == RESULT_OK && hasDeviceCredential()) {
            unlocked = true;
            showAccount();
        }
    }

    private void addProtectionAction(LinearLayout page, String label, boolean primary,
                                     View.OnClickListener action) {
        Button control = new Button(this);
        control.setText(label);
        control.setAllCaps(false);
        control.setTextSize(16);
        control.setTextColor(primary ? 0xff101010 : 0xffededed);
        control.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40787878),
                rounded(primary ? 0xfffafafa : 0xff202020, 12), null));
        control.setOnClickListener(action);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(8);
        control.setMinHeight(dp(52));
        page.addView(control, size);
    }
    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        return background;
    }
    private void confirmDevice(boolean change) {
        if (prompting || !requireDeviceCredential()) return;
        if (getSystemService(BiometricManager.class).canAuthenticate(FACTORS) != BiometricManager.BIOMETRIC_SUCCESS) {
            lockMessage.setText("Richte in den Android-Einstellungen eine Gerätesperre ein.");
            return;
        }
        prompting = true;
        signal = new CancellationSignal();
        new BiometricPrompt.Builder(this).setTitle(change ? "App-Sperre ändern" : "Fuff ID entsperren")
            .setSubtitle("Mit der Android-Gerätesperre bestätigen")
            .setAllowedAuthenticators(FACTORS).build().authenticate(signal, getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        prompting = false;
                        if (change) getPreferences(MODE_PRIVATE).edit().putBoolean("lock", !lockedSetting()).apply();
                        unlocked = true;
                        if (change) {
                            updateLockLabel();
                            showLockSettings();
                        } else {
                            showAccount();
                        }
                    }
                    @Override public void onAuthenticationError(int code, CharSequence message) {
                        prompting = false;
                        lockMessage.setText("Bestätigung beendet. Tippe auf die Schaltfläche, um es erneut zu versuchen.");
                    }
                });
    }
    @Override protected void onResume() {
        super.onResume();
        if (lockedSetting() && !unlocked) {
            showingLockSettings = false;
            configuringBiometrics = false;
            cover();
        } else if (configuringBiometrics) {
            showBiometricSettings();
        } else if (!showingLockSettings) {
            showAccount();
        }
    }
    @Override protected void onStop() {
        super.onStop();
        CookieManager.getInstance().flush();
        if (lockedSetting()) {
            unlocked = false;
            showingLockSettings = false;
            configuringBiometrics = false;
            // Android may open its own device-code screen while the prompt is active.
            // Keep the content covered until the authentication callback succeeds.
            cover();
        }
    }
    @Override protected void onDestroy() {
        if (signal != null) signal.cancel();
        shell.removeView(web); web.destroy(); super.onDestroy();
    }
    @Override public void onBackPressed() {
        if (showingLockSettings) {
            showingLockSettings = false;
            configuringBiometrics = false;
            showAccount();
        } else if ((!lockedSetting() || unlocked) && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private int dp(int value) { return Math.round(getResources().getDisplayMetrics().density * value); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}

package id.fuff.account;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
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
    private static final int BIOMETRY = BiometricManager.Authenticators.BIOMETRIC_WEAK;
    private static final int DEVICE_CODE = BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private static final int FACTORS = BIOMETRY | DEVICE_CODE;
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
        boolean useBiometry = biometryEnabled() && biometricStatus(BIOMETRY) == BiometricManager.BIOMETRIC_SUCCESS;
        LinearLayout page = protectionScreen("Fuff ID ist gesperrt",
                useBiometry ? "Bestätige deine Identität mit Android." : "Verwende deine Android-Bildschirmsperre.");
        if (useBiometry) {
            addProtectionAction(page, "Mit Biometrie entsperren", true,
                    view -> authenticate("Fuff ID entsperren", FACTORS, this::unlockAccount));
        }
        addProtectionAction(page, "Mit Geräte-PIN entsperren", !useBiometry,
                view -> authenticate("Fuff ID entsperren", DEVICE_CODE, this::unlockAccount));
    }

    private void unlockAccount() {
        unlocked = true;
        showAccount();
    }

    private void showLockSettings() {
        showingLockSettings = true;
        boolean active = lockedSetting();
        LinearLayout page = protectionScreen("App-Sperre", active
                ? "Aktiv · Fuff ID wird beim Verlassen gesperrt."
                : "Aus · Schütze Fuff ID mit deiner Android-Gerätesperre.");
        addProtectionAction(page, active ? "App-Sperre ausschalten" : "App-Sperre einschalten",
                true, view -> confirmDevice());
        addProtectionAction(page, "Zurück zu Einstellungen", false, view -> {
            showingLockSettings = false;
            configuringBiometrics = false;
            showAccount();
        });
    }
    private boolean hasDeviceCredential() {
        return getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    private boolean biometryEnabled() {
        return getPreferences(MODE_PRIVATE).getBoolean("biometry_enabled", true);
    }

    private void showBiometricSettings() {
        showingLockSettings = true;
        configuringBiometrics = true;
        boolean secured = hasDeviceCredential();
        boolean available = biometricStatus(BIOMETRY) == BiometricManager.BIOMETRIC_SUCCESS;
        LinearLayout page = protectionScreen("Entsperrmethoden",
                "Lege fest, was Fuff ID beim Öffnen abfragt.");
        Switch enable = new Switch(this);
        enable.setText("Biometrie verwenden");
        enable.setTextColor(0xfffafafa);
        enable.setTextSize(17);
        enable.setMinHeight(dp(52));
        enable.setPadding(dp(14), 0, dp(14), 0);
        enable.setBackground(rounded(0xff202020, 12));
        enable.setChecked(biometryEnabled());
        enable.setEnabled(secured && (available || biometryEnabled()));
        page.addView(enable, new LinearLayout.LayoutParams(-1, -2));
        enable.setOnCheckedChangeListener((control, checked) -> {
            control.setEnabled(false);
            authenticate("Entsperrmethoden ändern", DEVICE_CODE, () -> {
                getPreferences(MODE_PRIVATE).edit().putBoolean("biometry_enabled", checked).apply();
                unlocked = true;
                showBiometricSettings();
            }, this::showBiometricSettings);
        });

        addMethodSummary(page, "Fingerabdruck", "Android wählt einen eingerichteten Sensor.");
        boolean advertisesFace = getPackageManager().hasSystemFeature(PackageManager.FEATURE_FACE);
        addMethodSummary(page, "Gesichtsscan", advertisesFace
                ? "Android meldet Gesichtserkennung. Die Systemabfrage wählt die Methode."
                : "Android meldet Fuff ID keinen Gesichtssensor. Die Handy-Entsperrung kann trotzdem Gesichtserkennung anbieten.");
        addMethodSummary(page, "Geräte-PIN", secured ? "Immer als Rückfall verfügbar."
                : "Richte zuerst eine Android-Bildschirmsperre ein.");

        if (secured && available) {
            addProtectionAction(page, "Android-Biometrie testen", false, view ->
                    authenticate("Biometrie testen", BIOMETRY,
                            () -> lockMessage.setText("Android hat deine Biometrie bestätigt.")));
        }
        if (!secured || biometricStatus(BIOMETRY) == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
            addProtectionAction(page, "In Android einrichten", false, view -> openEnrollment());
        }
        addProtectionAction(page, "Zurück zu Fuff ID", false, view -> {
            showingLockSettings = false;
            configuringBiometrics = false;
            showAccount();
        });
    }

    private void addMethodSummary(LinearLayout page, String title, String detail) {
        LinearLayout row = column();
        row.setBackground(rounded(0xff151515, 12));
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(0xfffafafa);
        heading.setTextSize(16);
        row.addView(heading);
        TextView description = new TextView(this);
        description.setText(detail);
        description.setTextColor(0xffb7b7ba);
        description.setTextSize(14);
        row.addView(description);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(8);
        page.addView(row, size);
    }

    private void openEnrollment() {
        try {
            startActivity(new Intent(Settings.ACTION_BIOMETRIC_ENROLL)
                    .putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, FACTORS));
        } catch (ActivityNotFoundException | SecurityException error) {
            lockMessage.setText("Suche in den Android-Einstellungen nach Gesicht entsperren oder Fingerabdruck.");
        }
    }

    private int biometricStatus(int authenticators) {
        return getSystemService(BiometricManager.class).canAuthenticate(authenticators);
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
    private void confirmDevice() {
        if (!hasDeviceCredential()) {
            lockMessage.setText("Richte zuerst eine Geräte-PIN als Rückfall ein.");
            return;
        }
        authenticate("App-Sperre ändern", DEVICE_CODE, () -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("lock", !lockedSetting()).apply();
            unlocked = true;
            updateLockLabel();
            showLockSettings();
        });
    }

    private void authenticate(String title, int authenticators, Runnable onSuccess) {
        authenticate(title, authenticators, onSuccess, () -> {});
    }

    private void authenticate(String title, int authenticators, Runnable onSuccess, Runnable onFailure) {
        if (prompting) {
            onFailure.run();
            return;
        }
        int status = biometricStatus(authenticators);
        if (status != BiometricManager.BIOMETRIC_SUCCESS && authenticators == FACTORS
                && biometricStatus(DEVICE_CODE) == BiometricManager.BIOMETRIC_SUCCESS) {
            authenticators = DEVICE_CODE;
            status = BiometricManager.BIOMETRIC_SUCCESS;
        }
        if (status != BiometricManager.BIOMETRIC_SUCCESS) {
            onFailure.run();
            lockMessage.setText(authenticators == BIOMETRY
                    ? "Android bietet Fuff ID gerade keinen Fingerabdruck oder Gesichtsscan an."
                    : "Android bietet gerade keine Geräte-PIN oder andere Bildschirmsperre an.");
            return;
        }
        try {
            BiometricPrompt.Builder prompt = new BiometricPrompt.Builder(this)
                    .setTitle(title).setAllowedAuthenticators(authenticators);
            if (authenticators == BIOMETRY) {
                prompt.setNegativeButton("Abbrechen", getMainExecutor(), (dialog, which) -> {});
            }
            prompting = true;
            signal = new CancellationSignal();
            prompt.build().authenticate(signal, getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            prompting = false;
                            signal = null;
                            if (!isFinishing() && !isDestroyed()) onSuccess.run();
                        }

                        @Override public void onAuthenticationError(int code, CharSequence message) {
                            prompting = false;
                            signal = null;
                            if (isFinishing() || isDestroyed()) return;
                            if (!lockedSetting() || unlocked) onFailure.run();
                            lockMessage.setText(message);
                        }
                    });
        } catch (IllegalArgumentException | SecurityException error) {
            prompting = false;
            signal = null;
            onFailure.run();
            lockMessage.setText("Android konnte die Bestätigung gerade nicht öffnen.");
        }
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

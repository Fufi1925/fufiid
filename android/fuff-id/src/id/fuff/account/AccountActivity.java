package id.fuff.account;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.hardware.fingerprint.FingerprintManager;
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
    private static final int DEVICE_CODE = BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private static final String FINGERPRINT_ENABLED = "fingerprint_enabled";
    private WebView web;
    private FrameLayout shell;
    private View startup;
    private String start;
    private boolean started, unlocked, showingLockSettings;
    private TextView lockMessage;
    private CancellationSignal pinSignal;
    private CancellationSignal fingerprintSignal;
    private AlertDialog fingerprintDialog;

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
                if (trusted(uri) && ("/android/device-lock/".equals(uri.getPath())
                        || "/android/biometrics/".equals(uri.getPath()))) {
                    if (req.isForMainFrame() && req.hasGesture() && (!lockedSetting() || unlocked)) {
                        showLockSettings();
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
            String label = !lockedSetting() ? "App-Sperre aus"
                    : fingerprintEnabled() ? "Aktiv · PIN und Fingerabdruck" : "Aktiv · Nur PIN";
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
        boolean fingerprint = fingerprintEnabled();
        LinearLayout page = protectionScreen("Fuff ID ist gesperrt",
                fingerprint ? "Bestätige deinen Fingerabdruck und danach deine Geräte-PIN."
                        : "Bestätige deine Geräte-PIN, um fortzufahren.");
        if (fingerprint && fingerprintNeedsSetup()) {
            lockMessage.setText("Für die App-Sperre ist kein Fingerabdruck mehr verfügbar.");
            addProtectionAction(page, "Mit Geräte-PIN wiederherstellen", true, view ->
                    confirmPin("App-Sperre wiederherstellen", () -> {
                        getPreferences(MODE_PRIVATE).edit().putBoolean(FINGERPRINT_ENABLED, false).apply();
                        unlockAccount();
                    }));
            return;
        }
        addProtectionAction(page, "Entsperren", true, view -> {
            if (fingerprint) {
                confirmFingerprint(() -> confirmPin("Fuff ID entsperren", this::unlockAccount));
            } else {
                confirmPin("Fuff ID entsperren", this::unlockAccount);
            }
        });
    }

    private void unlockAccount() {
        unlocked = true;
        showAccount();
        updateLockLabel();
    }

    private void showLockSettings() {
        showingLockSettings = true;
        boolean active = lockedSetting();
        boolean fingerprint = active && fingerprintEnabled();
        boolean canScan = !active || !fingerprintNeedsSetup();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xff090909);
        scroll.setFillViewport(true);
        LinearLayout page = column();
        page.setPadding(dp(20), dp(12), dp(20), dp(24));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));

        Button back = new Button(this);
        back.setText("‹  Zurück");
        back.setAllCaps(false);
        back.setTextColor(0xffededed);
        back.setTextSize(15);
        back.setMinHeight(dp(48));
        back.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                rounded(0xff191919, 12), null));
        back.setOnClickListener(view -> returnToAccount());
        page.addView(back, new LinearLayout.LayoutParams(-2, -2));

        TextView heading = textLine(page, "Fingerabdruck und PIN", 29, 0xfffafafa, true);
        heading.setPadding(0, dp(18), 0, dp(6));
        heading.setAccessibilityHeading(true);
        textLine(page, "Schütze Fuff ID, sobald du die App verlässt.", 15, 0xffb8b8b8, false);

        LinearLayout master = settingsCard(page, 24);
        Switch toggle = new Switch(this);
        toggle.setText("App sperren");
        toggle.setTextColor(0xfffafafa);
        toggle.setTextSize(16);
        toggle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setMinHeight(dp(60));
        toggle.setPadding(dp(16), dp(8), dp(16), dp(8));
        toggle.setSwitchPadding(dp(12));
        toggle.setThumbTintList(checkedColors(0xfffafafa, 0xffa3a3a3));
        toggle.setTrackTintList(checkedColors(0xff777777, 0xff414141));
        toggle.setChecked(active);
        master.addView(toggle);
        // Keep the saved state visible until Android confirms the change.
        toggle.setOnClickListener(view -> {
            toggle.setChecked(active);
            confirmPin(active ? "App-Sperre ausschalten" : "App-Sperre einschalten",
                    () -> saveLock(!active, false));
        });

        String instruction = active ? "Wähle, wie du Fuff ID entsperren möchtest."
                : "Schalte die App-Sperre ein, um eine Methode zu wählen.";
        TextView section = textLine(page, "Entsperrmethode", 17, 0xfffafafa, true);
        section.setPadding(0, dp(26), 0, dp(4));
        section.setAccessibilityHeading(true);
        textLine(page, instruction, 14, 0xffb8b8b8, false);

        LinearLayout methods = settingsCard(page, 12);
        methods.setAlpha(active ? 1f : .45f);
        addUnlockChoice(methods, "Nur PIN", "Mit deiner Geräte-PIN bestätigen.",
                active && !fingerprint, active, () ->
                        confirmPin("Nur PIN verwenden", () -> saveLock(true, false)));
        View divider = new View(this);
        divider.setBackgroundColor(0xff303030);
        methods.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        addUnlockChoice(methods, "PIN und Fingerabdruck",
                canScan ? "Erst Fingerabdruck, dann Geräte-PIN."
                        : "Richte zuerst einen Fingerabdruck in Android ein.",
                fingerprint, active && canScan, () ->
                        confirmFingerprint(() -> confirmPin("Geräte-PIN bestätigen",
                                () -> saveLock(true, true))));

        lockMessage = textLine(page, "", 14, 0xffcccccc, false);
        lockMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        lockMessage.setPadding(0, dp(10), 0, 0);
        setContentView(scroll);
    }

    private void saveLock(boolean active, boolean fingerprint) {
        getPreferences(MODE_PRIVATE).edit().putBoolean("lock", active)
                .putBoolean(FINGERPRINT_ENABLED, fingerprint).apply();
        unlocked = true;
        showLockSettings();
    }

    private void returnToAccount() {
        showingLockSettings = false;
        showAccount();
        updateLockLabel();
    }

    private boolean fingerprintEnabled() {
        return getPreferences(MODE_PRIVATE).getBoolean(FINGERPRINT_ENABLED, false);
    }

    @SuppressWarnings("deprecation")
    private boolean fingerprintNeedsSetup() {
        FingerprintManager manager = getSystemService(FingerprintManager.class);
        return !getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
                || manager == null || !manager.hasEnrolledFingerprints();
    }

    private TextView textLine(LinearLayout page, String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        page.addView(view);
        return view;
    }

    private ColorStateList checkedColors(int checked, int unchecked) {
        return new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}},
                new int[] {checked, unchecked});
    }

    private LinearLayout settingsCard(LinearLayout page, int topMargin) {
        LinearLayout card = column();
        card.setBackground(rounded(0xff191919, 16));
        card.setClipToOutline(true);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(topMargin);
        page.addView(card, size);
        return card;
    }

    private void addUnlockChoice(LinearLayout card, String title, String detail,
                                 boolean selected, boolean enabled, Runnable action) {
        RadioButton choice = new RadioButton(this);
        android.text.SpannableString label = new android.text.SpannableString(title + "\n" + detail);
        label.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, title.length(), 0);
        label.setSpan(new android.text.style.RelativeSizeSpan(.875f), title.length() + 1, label.length(), 0);
        label.setSpan(new android.text.style.ForegroundColorSpan(0xffb8b8b8),
                title.length() + 1, label.length(), 0);
        choice.setText(label);
        choice.setTextColor(0xfffafafa);
        choice.setTextSize(16);
        choice.setButtonTintList(checkedColors(0xfffafafa, 0xffa3a3a3));
        choice.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), null,
                rounded(0xffffffff, 0)));
        choice.setGravity(Gravity.CENTER_VERTICAL);
        choice.setMinHeight(dp(72));
        choice.setPadding(dp(16), dp(12), dp(16), dp(12));
        choice.setCompoundDrawablePadding(dp(12));
        choice.setChecked(selected);
        choice.setEnabled(enabled);
        choice.setOnClickListener(view -> {
            choice.setChecked(selected);
            if (!selected) action.run();
        });
        card.addView(choice, new LinearLayout.LayoutParams(-1, -2));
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
    private void confirmPin(String title, Runnable onSuccess) {
        if (pinSignal != null || fingerprintSignal != null) return;
        if (!getSystemService(KeyguardManager.class).isDeviceSecure()) {
            lockMessage.setText("Richte zuerst eine Geräte-PIN in Android ein.");
            return;
        }
        CancellationSignal request = new CancellationSignal();
        pinSignal = request;
        try {
            new BiometricPrompt.Builder(this).setTitle(title).setAllowedAuthenticators(DEVICE_CODE)
                    .build().authenticate(request, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            if (pinSignal != request) return;
                            pinSignal = null;
                            if (!isFinishing() && !isDestroyed()
                                    && result.getAuthenticationType() == BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL) {
                                onSuccess.run();
                            }
                        }

                        @Override public void onAuthenticationError(int code, CharSequence message) {
                            if (pinSignal != request) return;
                            pinSignal = null;
                            if (!isFinishing() && !isDestroyed()) lockMessage.setText(message);
                        }
                    });
        } catch (IllegalArgumentException | SecurityException error) {
            pinSignal = null;
            lockMessage.setText("Android konnte die PIN-Abfrage gerade nicht öffnen.");
        }
    }

    // FingerprintManager is the Android API that requests only the fingerprint sensor.
    @SuppressWarnings("deprecation")
    private void confirmFingerprint(Runnable onSuccess) {
        if (pinSignal != null || fingerprintSignal != null) return;
        if (fingerprintNeedsSetup()) {
            lockMessage.setText("Richte zuerst einen Fingerabdruck in Android ein.");
            return;
        }
        CancellationSignal request = new CancellationSignal();
        fingerprintSignal = request;
        fingerprintDialog = new AlertDialog.Builder(this)
                .setTitle("Fingerabdruck bestätigen")
                .setMessage("Lege deinen Finger auf den Sensor.")
                .setNegativeButton("Abbrechen", (dialog, which) -> stopFingerprint())
                .setOnCancelListener(dialog -> stopFingerprint())
                .show();
        try {
            getSystemService(FingerprintManager.class).authenticate(null, request, 0,
                    new FingerprintManager.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(FingerprintManager.AuthenticationResult result) {
                            if (fingerprintSignal != request) return;
                            stopFingerprint();
                            if (!isFinishing() && !isDestroyed()) onSuccess.run();
                        }

                        @Override public void onAuthenticationFailed() {
                            if (fingerprintSignal == request) {
                                fingerprintDialog.setMessage("Fingerabdruck nicht erkannt. Versuche es erneut.");
                            }
                        }

                        @Override public void onAuthenticationError(int code, CharSequence message) {
                            if (fingerprintSignal != request) return;
                            stopFingerprint();
                            lockMessage.setText(message);
                        }
                    }, null);
        } catch (SecurityException error) {
            stopFingerprint();
            lockMessage.setText("Android konnte den Fingerabdrucksensor gerade nicht öffnen.");
        }
    }

    private void stopFingerprint() {
        CancellationSignal request = fingerprintSignal;
        fingerprintSignal = null;
        if (request != null) request.cancel();
        if (fingerprintDialog != null) {
            fingerprintDialog.dismiss();
            fingerprintDialog = null;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (lockedSetting() && !unlocked) {
            showingLockSettings = false;
            cover();
        } else if (!showingLockSettings) {
            showAccount();
        }
    }

    @Override protected void onStop() {
        super.onStop();
        CookieManager.getInstance().flush();
        stopFingerprint();
        if (lockedSetting()) {
            unlocked = false;
            showingLockSettings = false;
            // Keep account content covered while Android displays its PIN screen.
            cover();
        }
    }

    @Override protected void onDestroy() {
        CancellationSignal request = pinSignal;
        pinSignal = null;
        if (request != null) request.cancel();
        stopFingerprint();
        shell.removeView(web);
        web.destroy();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (pinSignal != null) return;
        if (showingLockSettings) {
            returnToAccount();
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

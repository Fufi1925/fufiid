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
    private boolean methodsOpenedFromLock;
    private TextView lockMessage;
    private Runnable settingsBack;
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
                        methodsOpenedFromLock = false;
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
        configuringBiometrics = false;
        LinearLayout page = settingsScreen("App-Sperre",
                "Schützt Fuff ID, wenn du die App verlässt.", this::returnToAccount);
        boolean active = lockedSetting();
        Switch toggle = new Switch(this);
        toggle.setText("App beim Verlassen sperren");
        toggle.setShowText(true);
        toggle.setTextOn("An");
        toggle.setTextOff("Aus");
        toggle.setSwitchMinWidth(dp(56));
        toggle.setSwitchPadding(dp(12));
        toggle.setChecked(active);
        toggle.setEnabled(hasDeviceCredential());
        addSection(page, "Schutz beim Verlassen");
        LinearLayout card = settingsCard(page);
        styleChoice(toggle);
        card.addView(toggle);
        toggle.setOnCheckedChangeListener((control, requested) -> {
            control.setOnCheckedChangeListener(null);
            control.setChecked(active);
            control.setEnabled(false);
            authenticate("App-Sperre ändern", DEVICE_CODE, () -> {
                getPreferences(MODE_PRIVATE).edit().putBoolean("lock", requested).apply();
                unlocked = true;
                showLockSettings();
            }, this::showLockSettings);
        });
        if (!hasDeviceCredential()) {
            addProtectionAction(page, "Android-Bildschirmsperre einrichten", false, view -> openEnrollment());
        }
        addSection(page, "Beim Entsperren");
        addSettingsRow(settingsCard(page), "Entsperrmethode ändern",
                biometryEnabled() && biometricStatus(BIOMETRY) != BiometricManager.BIOMETRIC_SUCCESS
                        ? "Derzeit nur Geräte-PIN verfügbar"
                        : biometryEnabled() ? "Biometrie mit PIN als Reserve" : "Nur Geräte-PIN",
                () -> {
                    methodsOpenedFromLock = true;
                    showBiometricSettings();
                });
    }

    private void returnToAccount() {
        showingLockSettings = false;
        configuringBiometrics = false;
        showAccount();
        updateLockLabel();
    }

    private boolean hasDeviceCredential() {
        return getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    private boolean biometryEnabled() {
        return getPreferences(MODE_PRIVATE).getBoolean("biometry_enabled", true);
    }

    private void showBiometricSettings() {
        configuringBiometrics = true;
        LinearLayout page = settingsScreen("Entsperrmethode",
                "Wähle, wie du die App-Sperre öffnest.",
                methodsOpenedFromLock ? this::showLockSettings : this::returnToAccount);
        boolean secured = hasDeviceCredential();
        boolean available = biometricStatus(BIOMETRY) == BiometricManager.BIOMETRIC_SUCCESS;

        addSection(page, "Beim Öffnen");
        LinearLayout choices = settingsCard(page);
        addUnlockChoice(choices, "Nur Geräte-PIN", "Verwendet deine Android-Bildschirmsperre.",
                false, secured);
        addDivider(choices);
        addUnlockChoice(choices, "Biometrie mit PIN als Reserve",
                available ? "Android bietet einen verfügbaren Sensor an." : "Derzeit meldet Android keine nutzbare Biometrie.",
                true, secured && available);
        if (!lockedSetting()) {
            textLine(page, "Die Auswahl greift, sobald die App-Sperre aktiv ist.", 14, 0xffb8b8c2, false)
                    .setPadding(dp(4), dp(12), dp(4), 0);
        }

        addSection(page, "Auf diesem Gerät");
        LinearLayout details = settingsCard(page);
        addSettingsRow(details, "Fingerabdruck", "Einrichtung und Test", this::showFingerprintDetails);
        addDivider(details);
        addSettingsRow(details, "Gesichtserkennung", "Verfügbarkeit und Einrichtung", this::showFaceDetails);
        addDivider(details);
        addSettingsRow(details, "Geräte-PIN", secured ? "Immer verfügbar · antippen zum Prüfen" : "Zuerst in Android einrichten",
                () -> authenticate("Geräte-PIN prüfen", DEVICE_CODE,
                        () -> lockMessage.setText("Android hat deine Bildschirmsperre bestätigt.")));
        if (!secured || !available) {
            addProtectionAction(page, "In Android einrichten", false, view -> openEnrollment());
        }
    }

    private void showFingerprintDetails() {
        configuringBiometrics = false;
        LinearLayout page = settingsScreen("Fingerabdruck",
                "Android verwaltet deine gespeicherten Fingerabdrücke.", this::showBiometricSettings);
        addSettingsRow(settingsCard(page), "Beim Entsperren",
                "Wähle „Biometrie mit PIN als Reserve“. Android entscheidet, welchen Sensor die Abfrage verwendet.",
                null);
        addProtectionAction(page, "Android-Biometrie testen", false, view ->
                authenticate("Android-Biometrie prüfen", BIOMETRY,
                        () -> lockMessage.setText("Android hat eine biometrische Methode bestätigt.")));
        addProtectionAction(page, "Fingerabdruck in Android einrichten", false, view -> {
            try {
                startActivity(new Intent(Settings.ACTION_FINGERPRINT_ENROLL));
            } catch (ActivityNotFoundException | SecurityException error) {
                lockMessage.setText("Suche in den Android-Einstellungen nach „Fingerabdruck entsperren“.");
            }
        });
    }

    private void showFaceDetails() {
        configuringBiometrics = false;
        LinearLayout page = settingsScreen("Gesichtserkennung",
                "HyperOS entscheidet, ob Apps die Gesichtserkennung nutzen dürfen.",
                this::showBiometricSettings);
        LinearLayout card = settingsCard(page);
        addSettingsRow(card, "Für Fuff ID",
                "Mit „Biometrie mit PIN als Reserve“ kann Android Gesicht anbieten, sofern es für Apps verfügbar ist.",
                null);
        addDivider(card);
        addSettingsRow(card, "Auf deinem POCO",
                "Einstellungen → Fingerabdrücke, Gesichtsdaten und Bildschirmsperre → Gesicht entsperren.",
                null);
        addProtectionAction(page, "Android-Abfrage öffnen", false, view ->
                authenticate("Android-Biometrie prüfen", BIOMETRY,
                        () -> lockMessage.setText("Android hat die Abfrage bestätigt.")));
    }

    private LinearLayout settingsScreen(String title, String subtitle, Runnable back) {
        showingLockSettings = true;
        settingsBack = back;
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xff09090b);
        scroll.setFillViewport(true);
        LinearLayout page = column();
        page.setPadding(dp(20), dp(12), dp(20), dp(24));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));

        Button backButton = new Button(this);
        backButton.setText("‹  Zurück");
        backButton.setAllCaps(false);
        backButton.setTextColor(0xfff1f1f6);
        backButton.setTextSize(15);
        backButton.setMinHeight(dp(48));
        backButton.setBackground(rounded(0xff19191e, 12));
        backButton.setOnClickListener(view -> back.run());
        page.addView(backButton, new LinearLayout.LayoutParams(-2, -2));

        TextView heading = textLine(page, title, 30, 0xfffafafa, true);
        heading.setPadding(0, dp(18), 0, dp(6));
        textLine(page, subtitle, 15, 0xffb8b8c2, false);
        lockMessage = textLine(page, "", 14, 0xffd0dbff, false);
        lockMessage.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        lockMessage.setPadding(0, dp(6), 0, 0);
        setContentView(scroll);
        return page;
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

    private void addSection(LinearLayout page, String title) {
        textLine(page, title, 14, 0xffc4c6d3, true).setPadding(dp(4), dp(18), 0, dp(8));
    }

    private LinearLayout settingsCard(LinearLayout page) {
        LinearLayout card = column();
        card.setBackground(rounded(0xff19191e, 16));
        card.setClipToOutline(true);
        page.addView(card, new LinearLayout.LayoutParams(-1, -2));
        return card;
    }

    private void addDivider(LinearLayout card) {
        View divider = new View(this);
        divider.setBackgroundColor(0xff34343b);
        card.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private void addSettingsRow(LinearLayout card, String title, String detail, Runnable action) {
        LinearLayout row = column();
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setMinimumHeight(dp(52));
        textLine(row, action == null ? title : title + "   ›", 16, 0xfffafafa, true);
        textLine(row, detail, 14, 0xffb8b8c2, false);
        if (action != null) {
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x407e91d6),
                    rounded(0xff19191e, 0), null));
            row.setFocusable(true);
            row.setOnClickListener(view -> action.run());
        }
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void styleChoice(CompoundButton control) {
        control.setTextColor(0xfffafafa);
        control.setTextSize(16);
        control.setGravity(Gravity.CENTER_VERTICAL);
        control.setMinHeight(dp(52));
        control.setPadding(dp(16), dp(10), dp(16), dp(10));
    }

    private void addUnlockChoice(LinearLayout card, String title, String detail,
                                 boolean biometric, boolean enabled) {
        boolean selected = biometryEnabled() == biometric;
        RadioButton choice = new RadioButton(this);
        styleChoice(choice);
        choice.setButtonTintList(ColorStateList.valueOf(0xffb4c5ff));
        android.text.SpannableString label = new android.text.SpannableString(title + "\n" + detail);
        label.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, title.length(), 0);
        label.setSpan(new android.text.style.RelativeSizeSpan(.875f), title.length() + 1, label.length(), 0);
        label.setSpan(new android.text.style.ForegroundColorSpan(0xffc4c6d3), title.length() + 1, label.length(), 0);
        choice.setText(label);
        choice.setCompoundDrawablePadding(dp(8));
        choice.setChecked(selected);
        choice.setEnabled(enabled);
        card.addView(choice, new LinearLayout.LayoutParams(-1, -2));
        choice.setOnClickListener(view -> {
            choice.setChecked(selected);
            if (selected || prompting) return;
            authenticate("Entsperrmethode ändern", DEVICE_CODE, () -> {
                getPreferences(MODE_PRIVATE).edit().putBoolean("biometry_enabled", biometric).apply();
                unlocked = true;
                showBiometricSettings();
            });
        });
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
            settingsBack.run();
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

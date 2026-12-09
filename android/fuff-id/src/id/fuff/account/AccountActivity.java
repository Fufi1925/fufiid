package id.fuff.account;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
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
import android.hardware.fingerprint.FingerprintManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewFeature;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

public final class AccountActivity extends Activity {
    private static final String HOST = "fufi.eu.pythonanywhere.com";
    private static final String ROOT = "https://" + HOST;
    private static final int DEVICE_CODE = BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private static final int PICK_PROFILE_IMAGE = 1;
    private static final int SAVE_RECOVERY_FILE = 2;
    private static final String RECOVERY_PATH = "/accounts/2fa/recovery-codes/reveal/";
    private static final String FUFFEL_DISABLED = "fuffel_disabled";
    private static final String FINGERPRINT_ENABLED = "fingerprint_enabled";
    private WebView web;
    private AppUpdates updates;
    private Onboarding onboarding;
    private boolean inForeground;
    private boolean refreshWeb;
    private boolean verifiedCodesRequest;
    private FrameLayout shell;
    private View startup;
    private String start;
    private boolean started, unlocked, showingLockSettings;
    private TextView lockMessage;
    private CancellationSignal pinSignal;
    private CancellationSignal fingerprintSignal;
    private boolean settingUpFingerprint;
    private ValueCallback<Uri[]> profileImagePicker;
    private byte[] recoveryFile;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        deleteSharedPreferences("widgets");
        onboarding = new Onboarding(this, getPreferences(MODE_PRIVATE));
        updates = new AppUpdates(this, ROOT, this::offerUpdate);
        Uri link = getIntent().getData();
        start = trusted(link) && "/authorize/".equals(link.getEncodedPath())
                ? link.toString() : ROOT + (ActivityNoticeJob.OPEN_ACTIVITY.equals(getIntent().getAction())
                        ? "/account/aktivitaeten/" : "/account/");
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
        settings.setUserAgentString(settings.getUserAgentString() + " FuffIDAndroid/2 FuffIDUpdater/1 FuffIDNotices/1");
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            WebSettingsCompat.setWebAuthenticationSupport(settings, WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP);
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            androidx.webkit.WebViewCompat.addWebMessageListener(web, "FuffRecoveryFile",
                    Collections.singleton(ROOT), (view, message, origin, mainFrame, reply) -> {
                        Uri page = Uri.parse(view.getUrl() == null ? "" : view.getUrl());
                        if (mainFrame && trusted(origin) && trusted(page) && RECOVERY_PATH.equals(page.getPath())
                                && inForeground && (!lockedSetting() || unlocked)) {
                            saveRecoveryFile(message.getData());
                        }
                    });
            settings.setUserAgentString(settings.getUserAgentString() + " FuffIDRecoveryFile/1");
            androidx.webkit.WebViewCompat.addWebMessageListener(web, "FuffelPreference",
                    Collections.singleton(ROOT), (view, message, origin, mainFrame, reply) -> {
                        if (!mainFrame || !trusted(origin) || !trusted(view.getUrl() == null
                                ? null : Uri.parse(view.getUrl()))) return;
                        String preference = message.getData();
                        if ("enabled".equals(preference) || "disabled".equals(preference)) {
                            getPreferences(MODE_PRIVATE).edit()
                                    .putBoolean(FUFFEL_DISABLED, "disabled".equals(preference)).apply();
                        }
                    });
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                if (url.equals(view.getUrl()) && trusted(Uri.parse(url))
                        && (!lockedSetting() || unlocked)) onboarding.show(view, start, url);
                updateLockLabel();
                refreshWebPage();
                offerUpdate();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest req) {
                Uri uri = req.getUrl();
                if (trusted(uri) && Onboarding.COMPLETE_PATH.equals(uri.getEncodedPath())) {
                    if (req.isForMainFrame() && trusted(Uri.parse(w.getUrl() == null ? "" : w.getUrl()))
                            && (!lockedSetting() || unlocked) && onboarding.complete(w)) offerUpdate();
                    return true;
                }
                if (trusted(uri) && "/android/activity-notifications/".equals(uri.getPath())) {
                    if (req.isForMainFrame() && req.hasGesture() && (!lockedSetting() || unlocked)) {
                        notificationOptions();
                    }
                    return true;
                }
                if (trusted(uri) && ("/android/device-lock/".equals(uri.getPath())
                        || "/android/biometrics/".equals(uri.getPath()))) {
                    if (req.isForMainFrame() && req.hasGesture() && (!lockedSetting() || unlocked)) {
                        showLockSettings();
                    }
                    return true;
                }
                if (trusted(uri) && "/android/check-update/".equals(uri.getPath())) {
                    if (req.isForMainFrame() && req.hasGesture() && (!lockedSetting() || unlocked)) {
                        updates.check(AccountActivity.this::onWebRelease);
                        updates.offerInstallation(true);
                    }
                    return true;
                }
                if (req.isForMainFrame() && req.hasGesture() && "fuffcodes".equals(uri.getScheme())
                        && "login".equals(uri.getEncodedAuthority()) && "/callback".equals(uri.getEncodedPath())) {
                    Uri current = w.getUrl() == null ? null : Uri.parse(w.getUrl());
                    if (trusted(current) && "/fuff-codes/callback/".equals(current.getEncodedPath())
                            && (!lockedSetting() || unlocked)) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, uri).setPackage("id.fuff.authenticator"));
                        } catch (ActivityNotFoundException e) {
                            showNotice("Fuff Codes ist nicht installiert.");
                        }
                    }
                    return true;
                }
                if (trusted(uri)) return false;
                if (req.isForMainFrame() && ("https".equals(uri.getScheme()) ||
                        ("fuschid".equals(uri.getScheme()) && "login".equals(uri.getHost()) &&
                         "/callback".equals(uri.getPath()) && req.hasGesture()))) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                    catch (ActivityNotFoundException e) { showNotice("Keine passende App installiert."); }
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> result,
                                                        FileChooserParams params) {
                Uri page = Uri.parse(view.getUrl() == null ? "" : view.getUrl());
                if (!trusted(page) || !"/account/profil/".equals(page.getPath())
                        || profileImagePicker != null || (lockedSetting() && !unlocked)) {
                    result.onReceiveValue(null);
                    return true;
                }
                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
                try {
                    profileImagePicker = result;
                    startActivityForResult(picker, PICK_PROFILE_IMAGE);
                } catch (ActivityNotFoundException error) {
                    profileImagePicker = null;
                    result.onReceiveValue(null);
                    showNotice("Kein Dateiauswahldialog verfügbar.");
                }
                return true;
            }
        });
        verifiedCodesRequest = isVerifiedCodesRequest(link);
        shell.addView(web, new FrameLayout.LayoutParams(-1, -1));
        if (verifiedCodesRequest) {
            web.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest req) {
                    if (!req.isForMainFrame()) return true;
                    Uri uri = req.getUrl();
                    if (!trusted(uri)) return true;
                    if (!"/fuff-codes/callback/".equals(uri.getEncodedPath())) return false;
                    setResult(RESULT_OK, new Intent().setData(uri));
                    finish();
                    return true;
                }

                @Override public void onPageFinished(WebView view, String url) {
                    CookieManager.getInstance().flush();
                    Uri page = Uri.parse(url);
                    if (url.equals(view.getUrl()) && trusted(page) && "/authorize/".equals(page.getPath())) {
                        showVerifiedConsentBadge(view);
                    }
                }
            });
        }

    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SAVE_RECOVERY_FILE) {
            byte[] contents = recoveryFile;
            recoveryFile = null;
            Uri file = resultCode == RESULT_OK && data != null ? data.getData() : null;
            if (contents != null && file != null && "content".equals(file.getScheme())) {
                try (OutputStream output = getContentResolver().openOutputStream(file, "wt")) {
                    if (output == null) throw new IOException("Missing recovery file stream");
                    output.write(contents);
                    showNotice("Wiederherstellungscodes gespeichert.");
                } catch (IOException | SecurityException error) {
                    showNotice("Die Textdatei konnte nicht gespeichert werden.");
                }
            }
            return;
        }
        if (requestCode == PICK_PROFILE_IMAGE && profileImagePicker != null) {
            ValueCallback<Uri[]> picker = profileImagePicker;
            profileImagePicker = null;
            Uri image = resultCode == RESULT_OK && data != null ? data.getData() : null;
            picker.onReceiveValue(image != null && "content".equals(image.getScheme())
                    ? new Uri[] {image} : null);
        }
    }

    private void saveRecoveryFile(String codes) {
        if (recoveryFile != null || codes == null || codes.length() > 4096
                || !codes.matches("[0-9A-Za-z-]{4,64}(\\n[0-9A-Za-z-]{4,64}){0,31}")) return;
        recoveryFile = ("Fuff ID · Wiederherstellungscodes\n"
                + "PRIVATE — NICHT TEILEN / DO NOT SHARE\n"
                + "Jeder Code gilt einmal. Neue Codes ersetzen alle bisherigen.\n\n"
                + codes + "\n").getBytes(StandardCharsets.UTF_8);
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "Fuff-ID-Wiederherstellungscodes.txt");
        try {
            startActivityForResult(picker, SAVE_RECOVERY_FILE);
        } catch (ActivityNotFoundException error) {
            recoveryFile = null;
            showNotice("Android konnte die Dateiauswahl nicht öffnen.");
        }
    }

    private static final int NOTICE_PERMISSION = 24;

    private void notificationOptions() {
        ActivityNoticeJob.channel(this);
        boolean enabled = ActivityNoticeJob.prefs(this).getBoolean("enabled", false);
        String description = "Android prüft regelmäßig auf neue Anmeldungen und Sicherheitsänderungen.";
        if (enabled && !ActivityNoticeJob.permitted(this)) {
            description = "Die Prüfung ist aktiv. Android hat die Anzeige der Hinweise gesperrt.";
        }
        new CardDialog(this, "Kontoaktivität", description, "Schließen",
                enabled ? "Hinweise ausschalten" : "Hinweise einschalten", () -> {
            if (enabled) {
                ActivityNoticeJob.disable(this);
                showNotice("Benachrichtigungen ausgeschaltet.");
            } else if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                    android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, NOTICE_PERMISSION);
            } else {
                enableNotices();
            }
        }).show();
    }

    private void enableNotices() {
        if (ActivityNoticeJob.permitted(this)) {
            showNotice(ActivityNoticeJob.enable(this) ? "Benachrichtigungen eingeschaltet."
                    : "Die Prüfung konnte nicht geplant werden. Versuche es erneut.");
        } else {
            new CardDialog(this, "Benachrichtigungen erlauben",
                    "Erlaube Hinweise in Android und schalte sie anschließend hier ein.",
                    "Schließen", "Android-Einstellungen", () -> startActivity(
                    new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()))).show();
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == NOTICE_PERMISSION && results.length > 0) enableNotices();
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
    private void showVerifiedConsentBadge(WebView view) {
        view.evaluateJavascript("(function(){"
                + "const sheet=document.querySelector('.consent-panel[data-fuff-codes-consent]');"
                + "const heading=sheet?.querySelector('.clientmark + h1');"
                + "if(!heading||sheet.querySelector('.verified-app-status'))return;"
                + "const status=document.createElement('p');"
                + "status.className='verified-app-status';"
                + "const badge=document.createElement('strong');"
                + "badge.textContent='✓ Offizielle Fuff-App';"
                + "const description=document.createElement('span');"
                + "description.textContent='Vertrauensstatus: bestätigt';"
                + "status.append(badge,description);heading.after(status);"
                + "})()", null);
    }

    private boolean isVerifiedCodesRequest(Uri uri) {
        String caller = getCallingPackage();
        if (!"id.fuff.authenticator".equals(caller)
                || getPackageManager().checkSignatures(getPackageName(), caller)
                        != android.content.pm.PackageManager.SIGNATURE_MATCH
                || !trusted(uri) || !"/authorize/".equals(uri.getEncodedPath())) return false;
        return uri.getQueryParameters("client_id").equals(Collections.singletonList("fuff-codes-android"))
                && uri.getQueryParameters("redirect_uri").equals(Collections.singletonList(ROOT + "/fuff-codes/callback/"))
                && uri.getQueryParameters("response_type").equals(Collections.singletonList("code"))
                && uri.getQueryParameters("code_challenge_method").equals(Collections.singletonList("S256"));
    }

    private boolean trusted(Uri uri) {
        return uri != null && "https".equals(uri.getScheme()) && HOST.equals(uri.getEncodedAuthority());
    }
    private boolean lockedSetting() { return getPreferences(MODE_PRIVATE).getBoolean("lock", false); }
    private void showAccount() {
        setContentView(shell);
        if (!started) {
            started = true;
            if (!verifiedCodesRequest && !lockedSetting() && ValueAnimator.areAnimatorsEnabled()
                    && !getPreferences(MODE_PRIVATE).getBoolean(FUFFEL_DISABLED, false)) showStartup();
            web.loadUrl(start);
        } else {
            refreshWebPage();
        }
        offerUpdate();
    }

    private void onWebRelease(String release) {
        String previous = getPreferences(MODE_PRIVATE).getString("web_release", "");
        if (release.isEmpty() || release.equals(previous)) return;
        getPreferences(MODE_PRIVATE).edit().putString("web_release", release).apply();
        web.clearCache(false);
        refreshWeb = true;
        refreshWebPage();
    }

    private void refreshWebPage() {
        if (!refreshWeb || !inForeground || (lockedSetting() && !unlocked)
                || showingLockSettings || web.getUrl() == null) return;
        Uri page = Uri.parse(web.getUrl());
        String path = page.getPath();
        if (!trusted(page) || page.getEncodedQuery() != null || path == null) return;
        if (path.matches("/account/(profil/|einstellungen/|apps/|geraete/)?")) {
            refreshWeb = false;
            web.loadUrl(page.toString());
        }
    }

    private void offerUpdate() {
        if (verifiedCodesRequest) return;
        if (!inForeground || onboarding.isShowing(web) || showingLockSettings || (lockedSetting() && !unlocked)
                || profileImagePicker != null || pinSignal != null) return;
        Uri page = web.getUrl() == null ? Uri.parse(start) : Uri.parse(web.getUrl());
        if (!trusted(page) || page.getQuery() != null || page.getPath() == null
                || !page.getPath().matches("/account/(profil/|einstellungen/|apps/|geraete/)?")) return;
        updates.offerInstallation(false);
    }
    private void showStartup() {
        FrameLayout splash = new FrameLayout(this);
        splash.setBackgroundColor(0xff050505);
        splash.setClickable(true);

        TextView title = new TextView(this);
        title.setText("Fuff ID");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(0xfffafafa);
        splash.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        title.setAlpha(0f);

        View trail = new View(this);
        GradientDrawable exhaust = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xeaf0e7ff, 0x997b42be, 0x001d0e35});
        exhaust.setCornerRadius(dp(18));
        trail.setBackground(exhaust);
        splash.addView(trail, new FrameLayout.LayoutParams(dp(26), dp(100), Gravity.CENTER));
        trail.setAlpha(0f);

        ImageView mark = new ImageView(this);
        try (java.io.InputStream art = getAssets().open("onboarding/point.webp")) {
            mark.setImageBitmap(android.graphics.BitmapFactory.decodeStream(art));
        } catch (IOException ignored) { mark.setImageResource(R.drawable.mark); }
        splash.addView(mark, new FrameLayout.LayoutParams(dp(136), dp(98), Gravity.CENTER));
        mark.setAlpha(0f);

        startup = splash;
        shell.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        splash.post(() -> {
            if (startup != splash) return;
            float launchPad = Math.max(dp(48), splash.getHeight() / 2f - dp(80));
            float offscreen = -splash.getHeight() / 2f - dp(150);
            mark.setTranslationY(launchPad + dp(45));
            mark.setAlpha(1f);
            trail.setTranslationY(launchPad + dp(58));

            AnimatorSet charge = new AnimatorSet();
            charge.playTogether(
                    ObjectAnimator.ofFloat(mark, View.TRANSLATION_Y, launchPad + dp(45), launchPad, launchPad + dp(8)),
                    ObjectAnimator.ofFloat(mark, View.SCALE_X, .93f, 1f, 1.16f),
                    ObjectAnimator.ofFloat(mark, View.SCALE_Y, .93f, 1f, .76f),
                    ObjectAnimator.ofFloat(trail, View.ALPHA, 0f, .16f, .7f));
            charge.setDuration(300);
            charge.setInterpolator(new DecelerateInterpolator());

            AnimatorSet launch = new AnimatorSet();
            launch.playTogether(
                    ObjectAnimator.ofFloat(mark, View.TRANSLATION_Y, launchPad + dp(8), offscreen),
                    ObjectAnimator.ofFloat(mark, View.SCALE_X, 1.16f, .85f, .95f),
                    ObjectAnimator.ofFloat(mark, View.SCALE_Y, .76f, 1.24f, 1.08f),
                    ObjectAnimator.ofFloat(trail, View.TRANSLATION_Y, launchPad + dp(58), offscreen + dp(70)),
                    ObjectAnimator.ofFloat(trail, View.SCALE_Y, 1f, 2.45f),
                    ObjectAnimator.ofFloat(trail, View.ALPHA, .7f, .8f, 0f),
                    ObjectAnimator.ofFloat(title, View.ALPHA, 0f, 1f));
            launch.setDuration(470);
            launch.setInterpolator(new AccelerateInterpolator(1.35f));

            AnimatorSet animation = new AnimatorSet();
            animation.playSequentially(charge, launch);
            animation.start();
        });
        splash.postDelayed(this::finishStartup, 1050);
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
    private void cover(boolean scanOnOpen) {
        boolean fingerprint = fingerprintEnabled();
        boolean canScan = fingerprint && !fingerprintNeedsSetup();
        LinearLayout page = protectionScreen(fingerprint ? "Fingerabdruck" : "Fuff ID ist gesperrt",
                canScan ? "Lege deinen Finger auf den Sensor."
                        : fingerprint ? "Der Fingerabdrucksensor ist nicht verfügbar."
                        : "Bestätige deine Geräte-PIN, um fortzufahren.");
        if (canScan) {
            addProtectionAction(page, "Fingerabdruck erneut prüfen", false,
                    view -> confirmFingerprint(this::unlockAccount));
        }
        addProtectionAction(page, fingerprint ? "Stattdessen PIN verwenden" : "Mit PIN entsperren", !canScan,
                view -> {
                    stopFingerprint();
                    confirmPin("Fuff ID entsperren", this::unlockAccount);
                });
        if (scanOnOpen && canScan && pinSignal == null) {
            TextView status = lockMessage;
            page.post(() -> {
                if (lockMessage == status && page.isShown() && !unlocked) {
                    confirmFingerprint(this::unlockAccount);
                }
            });
        }
    }

    private void showFingerprintSetup() {
        settingUpFingerprint = true;
        LinearLayout page = protectionScreen("Fingerabdruck", "Lege deinen Finger auf den Sensor.");
        addProtectionAction(page, "Erneut versuchen", true,
                view -> confirmFingerprint(this::confirmFingerprintSetupPin));
        addProtectionAction(page, "Zurück", false, view -> cancelFingerprintSetup());
        confirmFingerprint(this::confirmFingerprintSetupPin);
    }

    private void confirmFingerprintSetupPin() {
        lockMessage.setText("Bestätige jetzt einmal deine Geräte-PIN.");
        confirmPin("Geräte-PIN bestätigen", () -> saveLock(true, true));
    }

    private void cancelFingerprintSetup() {
        stopFingerprint();
        showLockSettings();
    }

    private void unlockAccount() {
        unlocked = true;
        showAccount();
        updateLockLabel();
    }

    private void showLockSettings() {
        settingUpFingerprint = false;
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
                canScan ? "Fingerabdruck zuerst. PIN als Alternative."
                        : "Richte zuerst einen Fingerabdruck in Android ein.",
                fingerprint, active && canScan, this::showFingerprintSetup);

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
        lockMessage.setText("Lege deinen Finger auf den Sensor.");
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
                                lockMessage.setText("Fingerabdruck nicht erkannt. Versuche es erneut.");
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
    }

    @Override protected void onStart() {
        super.onStart();
        inForeground = true;
        updates.check(this::onWebRelease);
    }

    @Override protected void onResume() {
        super.onResume();
        if (lockedSetting() && !unlocked) {
            showingLockSettings = false;
            cover(true);
        } else if (!showingLockSettings) {
            showAccount();
        }
    }

    @Override protected void onStop() {
        super.onStop();
        inForeground = false;
        updates.hideOffer();
        CookieManager.getInstance().flush();
        stopFingerprint();
        if (lockedSetting()) {
            unlocked = false;
            showingLockSettings = false;
            // Keep account content covered while Android displays its PIN screen.
            settingUpFingerprint = false;
            cover(false);
        }
    }

    @Override protected void onDestroy() {
        updates.close();
        if (profileImagePicker != null) {
            profileImagePicker.onReceiveValue(null);
            profileImagePicker = null;
        }
        CancellationSignal request = pinSignal;
        pinSignal = null;
        if (request != null) request.cancel();
        stopFingerprint();
        if (web.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) web.getParent()).removeView(web);
        }
        web.destroy();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (pinSignal != null) return;
        if (settingUpFingerprint) {
            cancelFingerprintSetup();
        } else if (showingLockSettings) {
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
    private void showNotice(String message) {
        if (inForeground && !isFinishing() && (!lockedSetting() || unlocked)) {
            new CardDialog(this, "Fuff ID", message, "Schließen", null, null).show();
        }
    }
}

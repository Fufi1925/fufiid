package id.fuff.authenticator;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int EXPORT = 10, IMPORT = 11, CAMERA = 12;
    private static final int WHITE = 0xfffafafa, GRAY = 0xffbdbdc4, DARK = 0xff09090b, CARD = 0xff1a1a1e;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Map<Entry, TextView> codeViews = new LinkedHashMap<>();
    private final Map<Entry, TextView> timeViews = new LinkedHashMap<>();
    private Vault vault;
    private SharedPreferences preferences;
    private List<Entry> entries = new ArrayList<>();
    private LinearLayout shell, page, codeList;
    private boolean settings, unlocked, authenticating, busy, loadFailed;
    private String search = "";
    private String celebration;
    private Scanner scanner;
    private AlertDialog popup;
    private CancellationSignal unlockSignal;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateCodes();
            timer.postDelayed(this, 250);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(DARK);
        getWindow().setNavigationBarColor(DARK);
        preferences = getSharedPreferences("settings", MODE_PRIVATE);
        vault = new Vault(this);
        if (!locked()) unlock();
        else lockScreen();
    }

    @Override protected void onResume() {
        super.onResume();
        timer.removeCallbacks(tick);
        timer.post(tick);
    }

    @Override protected void onStop() {
        timer.removeCallbacks(tick);
        if (scanner != null) scanner.dismiss();
        if (locked() && !authenticating) {
            if (popup != null) popup.dismiss();
            lockScreen();
        }
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (unlockSignal != null) unlockSignal.cancel();
        worker.shutdownNow();
        super.onDestroy();
    }

    private boolean locked() { return preferences.getBoolean("lock", false); }

    private void unlock() {
        unlocked = true;
        try {
            entries = vault.load();
            loadFailed = false;
        } catch (Exception error) {
            loadFailed = true;
        }
        render();
    }

    private void lockScreen() {
        unlocked = false;
        entries.clear();
        frame("App gesperrt");
        note(page, "Entsperre deinen Tresor, um auf deine Codes zuzugreifen.");
        action(page, "Entsperren", true, () -> authenticate(this::unlock));
    }

    private void authenticate(Runnable next) {
        if (authenticating) return;
        int methods = BiometricManager.Authenticators.BIOMETRIC_STRONG
                | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        if (getSystemService(BiometricManager.class).canAuthenticate(methods) != BiometricManager.BIOMETRIC_SUCCESS) {
            notice("Richte zuerst eine Android-Gerätesperre ein.");
            return;
        }
        authenticating = true;
        unlockSignal = new CancellationSignal();
        new BiometricPrompt.Builder(this).setTitle("Fuff Authenticator entsperren")
                .setAllowedAuthenticators(methods).build().authenticate(unlockSignal, getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        authenticating = false;
                        next.run();
                    }
                    @Override public void onAuthenticationError(int code, CharSequence error) {
                        authenticating = false;
                    }
                });
    }

    private void render() {
        if (!unlocked) return;
        frame(settings ? "Einstellungen" : "Codes");
        if (loadFailed) {
            note(page, "Der Tresor konnte nicht geöffnet werden. Vorhandene Daten bleiben erhalten.");
            action(page, "Erneut versuchen", true, this::unlock);
            return;
        }
        if (celebration != null) {
            presentFuffel("fuffel-done.webp");
            TextView success = text(page, celebration, 15, WHITE, true);
            success.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            celebration = null;
        }
        if (settings) {
            note(page, "Deine Schlüssel bleiben auf diesem Gerät.");
            action(page, locked() ? "App-Sperre ausschalten" : "App-Sperre einschalten", false,
                    () -> authenticate(() -> {
                        preferences.edit().putBoolean("lock", !locked()).apply();
                        render();
                    }));
            action(page, "Backup exportieren", false, () -> chooseFile(EXPORT));
            action(page, "Backup importieren", false, () -> chooseFile(IMPORT));
            boolean cloud = preferences.getBoolean("fuffel", true);
            action(page, cloud ? "Fuffel ausblenden" : "Fuffel anzeigen", false, () -> {
                preferences.edit().putBoolean("fuffel", !cloud).apply();
                render();
            });
        } else {
            if (entries.isEmpty()) {
                presentFuffel("fuffel.webp");
                note(page, "Füge deinen ersten Code hinzu. Deine Einmalcodes funktionieren auch offline.");
            }
            action(page, "Code hinzufügen", true, this::addMenu);
            if (!entries.isEmpty()) {
                field(page, "Konten suchen", search, false).addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                        search = value.toString();
                        fillCodes();
                    }
                    @Override public void afterTextChanged(Editable value) {}
                });
                codeList = column();
                page.addView(codeList);
                fillCodes();
            }
        }
        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(16), dp(6), dp(16), dp(8));
        for (String label : new String[]{"Codes", "Einstellungen"}) {
            boolean target = label.equals("Einstellungen");
            Button button = button(label, settings == target, () -> {
                if (settings == target) return;
                settings = target;
                render();
                if (ValueAnimator.areAnimatorsEnabled()) {
                    page.setAlpha(.65f);
                    page.animate().alpha(1).setDuration(150).start();
                }
            });
            button.setSelected(settings == target);
            nav.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        shell.addView(nav);
    }

    private void fillCodes() {
        codeList.removeAllViews();
        codeViews.clear();
        timeViews.clear();
        List<Entry> ordered = new ArrayList<>(entries);
        ordered.sort((first, second) -> Boolean.compare(second.favorite, first.favorite));
        String query = search.trim().toLowerCase(Locale.ROOT);
        for (Entry entry : ordered) {
            if (!(entry.service + " " + entry.account).toLowerCase(Locale.ROOT).contains(query)) continue;
            LinearLayout row = column();
            row.setPadding(dp(14), dp(12), dp(14), dp(8));
            row.setBackground(background(CARD, 18));
            LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
            spacing.topMargin = dp(8);
            codeList.addView(row, spacing);
            text(row, (entry.favorite ? "★  " : "") + entry.service, 17, WHITE, true);
            if (!entry.account.isEmpty()) text(row, entry.account, 14, GRAY, false);
            TextView code = text(row, "", 29, WHITE, true);
            code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            code.setMinHeight(dp(48));
            code.setGravity(Gravity.CENTER_VERTICAL);
            code.setFocusable(true);
            code.setOnClickListener(view -> copy(entry));
            codeViews.put(entry, code);
            timeViews.put(entry, text(row, "", 13, GRAY, false));
            action(row, "Eintrag bearbeiten", false, () -> edit(entry, true));
        }
        if (codeViews.isEmpty()) note(codeList, "Keine passenden Einträge.");
        updateCodes();
    }

    private void updateCodes() {
        long seconds = System.currentTimeMillis() / 1000;
        for (Map.Entry<Entry, TextView> item : codeViews.entrySet()) {
            Entry entry = item.getKey();
            String remaining = "Noch " + (entry.period - seconds % entry.period) + " Sekunden";
            TextView time = timeViews.get(entry);
            if (remaining.contentEquals(time.getText())) continue;
            time.setText(remaining);
            String code = entry.code(seconds);
            if (!code.contentEquals(item.getValue().getText())) item.getValue().setText(code);
        }
    }

    private void copy(Entry entry) {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        ClipData data = ClipData.newPlainText("Einmalcode", entry.code(System.currentTimeMillis() / 1000));
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
        data.getDescription().setExtras(extras);
        clipboard.setPrimaryClip(data);
        ClipDescription description = clipboard.getPrimaryClipDescription();
        long timestamp = description == null ? 0 : description.getTimestamp();
        timer.postDelayed(() -> {
            ClipDescription current = clipboard.getPrimaryClipDescription();
            if (timestamp != 0 && current != null && current.getTimestamp() == timestamp) {
                clipboard.clearPrimaryClip();
            }
        }, 30000);
        notice("Code kopiert.");
    }

    private void addMenu() {
        show(new AlertDialog.Builder(this).setTitle("Code hinzufügen")
                .setItems(new String[]{"QR-Code scannen", "Schlüssel eingeben"}, (dialog, option) -> {
                    if (option == 0) askCamera();
                    else edit(null, false);
                }).setNegativeButton("Abbrechen", null));
    }

    private void askCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startScanner();
        else requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != CAMERA) return;
        if (results.length != 1 || results[0] != PackageManager.PERMISSION_GRANTED) {
            notice("Ohne Kamera kannst du den Schlüssel eingeben.");
            return;
        }
        if (unlocked) startScanner();
        else authenticate(() -> {
            unlock();
            if (!loadFailed) startScanner();
        });
    }

    private void startScanner() {
        scanner = new Scanner(this, value -> {
            try {
                edit(Entry.scan(value), false);
            } catch (IllegalArgumentException error) {
                notice("Das ist kein unterstützter Einmalcode-QR-Code.");
            }
        }, () -> notice("Kamera nicht verfügbar. Gib den Schlüssel manuell ein."));
        scanner.show();
        scanner.getWindow().setLayout(-1, -1);
    }

    private void edit(Entry entry, boolean existing) {
        LinearLayout content = column();
        content.setPadding(dp(20), 0, dp(20), 0);
        EditText service = field(content, "Dienst", entry == null ? "" : entry.service, false);
        EditText account = field(content, "Kontoname", entry == null ? "" : entry.account, false);
        ImageView cloud = entry == null && preferences.getBoolean("fuffel", true)
                ? fuffel("fuffel-privacy.png") : null;
        if (cloud != null) {
            cloud.setVisibility(View.INVISIBLE);
            content.addView(cloud, new LinearLayout.LayoutParams(dp(72), dp(50)));
        }
        EditText secret = entry == null ? field(content, "Geheimer Schlüssel", "", true) : null;
        if (cloud != null) {
            secret.setOnFocusChangeListener((view, focused) ->
                    cloud.setVisibility(focused ? View.VISIBLE : View.INVISIBLE));
        }
        CheckBox favorite = new CheckBox(this);
        favorite.setText("Als Favorit anzeigen");
        favorite.setChecked(entry != null && entry.favorite);
        content.addView(favorite);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(existing ? "Eintrag bearbeiten" : "Code hinzufügen")
                .setView(scrolling(content)).setNegativeButton("Abbrechen", null)
                .setPositiveButton("Speichern", null);
        if (existing) builder.setNeutralButton("Löschen", (dialog, action) -> confirmDelete(entry));
        AlertDialog dialog = show(builder);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                Entry saved = entry == null ? new Entry(UUID.randomUUID().toString(),
                        service.getText().toString(), account.getText().toString(), secret.getText().toString(),
                        "SHA1", 6, 30, favorite.isChecked())
                        : entry.named(service.getText().toString(), account.getText().toString(), favorite.isChecked());
                List<Entry> updated = new ArrayList<>(entries);
                if (existing) updated.set(updated.indexOf(entry), saved);
                else updated.add(saved);
                if (entries.isEmpty()) celebration = "Erster Code gespeichert.";
                if (save(updated)) {
                    dialog.dismiss();
                    notice("Code gespeichert.");
                }
            } catch (IllegalArgumentException error) {
                if (service.getText().toString().trim().isEmpty()) service.setError("Gib einen Dienst ein.");
                else if (secret != null) secret.setError("Prüfe den Base32-Schlüssel.");
                else notice("Prüfe die Namen des Eintrags.");
            }
        });
    }

    private void confirmDelete(Entry entry) {
        show(new AlertDialog.Builder(this).setTitle("Code löschen?")
                .setMessage("Dieser Eintrag wird aus deinem Tresor entfernt.")
                .setNegativeButton("Abbrechen", null).setPositiveButton("Löschen", (dialog, action) -> {
                    List<Entry> updated = new ArrayList<>(entries);
                    updated.remove(entry);
                    save(updated);
                }));
    }

    private boolean save(List<Entry> updated) {
        if (!unlocked || loadFailed || busy) {
            celebration = null;
            return false;
        }
        try {
            vault.save(updated);
            entries = updated;
            render();
            return true;
        } catch (Exception error) {
            celebration = null;
            notice("Speichern fehlgeschlagen.");
            return false;
        }
    }

    private void chooseFile(int operation) {
        if (busy) return;
        if (operation == EXPORT && entries.isEmpty()) {
            notice("Füge zuerst einen Code hinzu.");
            return;
        }
        Intent intent = new Intent(operation == EXPORT ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                .setType(operation == EXPORT ? "application/octet-stream" : "*/*");
        if (operation == EXPORT) intent.putExtra(Intent.EXTRA_TITLE, "Fuff-Authenticator.fuffbackup");
        try {
            startActivityForResult(intent, operation);
        } catch (android.content.ActivityNotFoundException error) {
            notice("Dateiauswahl nicht verfügbar.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT && request != IMPORT) return;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Runnable open = () -> passwordDialog(data.getData(), request == EXPORT);
        if (locked()) authenticate(() -> {
            if (!unlocked) unlock();
            open.run();
        });
        else open.run();
    }

    private void passwordDialog(Uri uri, boolean exporting) {
        if (!unlocked || busy) return;
        LinearLayout form = column();
        form.setPadding(dp(20), 0, dp(20), 0);
        EditText password = field(form, exporting ? "Neues Backup-Passwort" : "Backup-Passwort", "", true);
        EditText confirmation = exporting ? field(form, "Passwort wiederholen", "", true) : null;
        AlertDialog dialog = show(new AlertDialog.Builder(this)
                .setTitle(exporting ? "Backup verschlüsseln" : "Backup öffnen")
                .setMessage(exporting ? "Wähle mindestens zwölf Zeichen. Du brauchst das Passwort beim Import." : null)
                .setView(form).setNegativeButton("Abbrechen", null).setPositiveButton("Weiter", null));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = password.getText().toString();
            if (value.isEmpty() || value.length() > 256 || (exporting && value.length() < 12)) {
                password.setError("Prüfe die Passwortlänge.");
                return;
            }
            if (confirmation != null && !value.contentEquals(confirmation.getText())) {
                confirmation.setError("Die Passwörter stimmen nicht überein.");
                return;
            }
            char[] chars = value.toCharArray();
            password.setText("");
            if (confirmation != null) confirmation.setText("");
            dialog.dismiss();
            backup(uri, exporting, chars);
        });
    }

    private void backup(Uri uri, boolean exporting, char[] password) {
        busy = true;
        List<Entry> snapshot = new ArrayList<>(entries);
        worker.execute(() -> {
            try {
                if (exporting) {
                    byte[] data = Vault.backup(snapshot, password);
                    try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                        if (output == null) throw new IllegalStateException();
                        output.write(data);
                    }
                    runOnUiThread(() -> backupFinished("Verschlüsseltes Backup gespeichert."));
                } else {
                    try (InputStream input = getContentResolver().openInputStream(uri)) {
                        List<Entry> recovered = Vault.restore(input, password);
                        runOnUiThread(() -> offerImport(recovered));
                    }
                }
            } catch (Exception error) {
                runOnUiThread(() -> backupFinished(exporting ? "Backup konnte nicht gespeichert werden."
                        : "Passwort falsch oder Datei beschädigt."));
            } finally {
                Arrays.fill(password, '\0');
            }
        });
    }

    private void backupFinished(String message) {
        busy = false;
        if (!isFinishing() && !isDestroyed() && unlocked) notice(message);
    }

    private void offerImport(List<Entry> recovered) {
        busy = false;
        if (isFinishing() || isDestroyed() || !unlocked) return;
        List<Entry> updated = new ArrayList<>(entries);
        for (Entry entry : recovered) {
            if (updated.stream().noneMatch(current -> current.id.equals(entry.id)
                    || (current.key.equals(entry.key) && current.algorithm.equals(entry.algorithm)
                        && current.digits == entry.digits && current.period == entry.period))) updated.add(entry);
        }
        int count = updated.size() - entries.size();
        show(new AlertDialog.Builder(this).setTitle("Backup importieren")
                .setMessage(count + " neue Einträge · " + (recovered.size() - count) + " bereits vorhanden")
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Importieren", (dialog, action) -> {
                    if (count > 0) {
                        celebration = "Backup importiert.";
                        save(updated);
                    }
                }));
    }

    private void frame(String title) {
        codeViews.clear();
        timeViews.clear();
        shell = column();
        shell.setBackgroundColor(DARK);
        TextView brand = text(shell, "Fuff Authenticator", 17, WHITE, true);
        brand.setPadding(dp(20), dp(16), dp(20), dp(12));
        page = column();
        page.setPadding(dp(20), dp(6), dp(20), dp(20));
        shell.addView(scrolling(page), new LinearLayout.LayoutParams(-1, 0, 1));
        text(page, title, 32, WHITE, true).setAccessibilityHeading(true);
        setContentView(shell);
    }

    private void presentFuffel(String asset) {
        if (!preferences.getBoolean("fuffel", true)) return;
        ImageView image = fuffel(asset);
        if (image == null) return;
        page.addView(image, new LinearLayout.LayoutParams(dp(106), dp(76)));
        if (ValueAnimator.areAnimatorsEnabled()) {
            image.setAlpha(.65f);
            image.setTranslationY(dp(5));
            image.animate().alpha(1).translationY(0).setDuration(180).start();
        }
    }

    private ImageView fuffel(String asset) {
        try (InputStream art = getAssets().open(asset)) {
            ImageView image = new ImageView(this);
            image.setImageBitmap(BitmapFactory.decodeStream(art));
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            return image;
        } catch (java.io.IOException ignored) {
            return null;
        }
    }

    private AlertDialog show(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        popup = dialog;
        dialog.setOnDismissListener(window -> { if (popup == dialog) popup = null; });
        return dialog;
    }

    private EditText field(LinearLayout parent, String label, String value, boolean secret) {
        TextView caption = text(parent, label, 14, WHITE, true);
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        if (secret) field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setText(value);
        field.setTextSize(16);
        field.setTextColor(WHITE);
        field.setMinHeight(dp(48));
        field.setPadding(dp(12), dp(6), dp(12), dp(6));
        field.setBackground(background(CARD, 12));
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, -2);
        space.topMargin = dp(4);
        space.bottomMargin = dp(10);
        parent.addView(field, space);
        return field;
    }

    private void action(LinearLayout parent, String label, boolean primary, Runnable callback) {
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(-1, -2);
        space.topMargin = dp(8);
        parent.addView(button(label, primary, callback), space);
    }

    private Button button(String label, boolean primary, Runnable callback) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextColor(primary ? DARK : WHITE);
        button.setMinHeight(dp(48));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(primary ? 0x30000000 : 0x40ffffff),
                background(primary ? WHITE : CARD, 14), null));
        button.setOnClickListener(view -> callback.run());
        return button;
    }

    private void note(LinearLayout parent, String label) {
        text(parent, label, 15, GRAY, false).setPadding(0, dp(7), 0, dp(10));
    }

    private TextView text(LinearLayout parent, String label, int size, int color, boolean bold) {
        TextView value = new TextView(this);
        value.setText(label);
        value.setTextColor(color);
        value.setTextSize(size);
        if (bold) value.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        parent.addView(value);
        return value;
    }

    private ScrollView scrolling(LinearLayout child) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(child);
        return scroll;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private void notice(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}

package id.fuff.account;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javax.net.ssl.HttpsURLConnection;

final class AppUpdates {
    private static final long MAX_APK_SIZE = 50L * 1024 * 1024;
    private static final long MAX_METADATA_SIZE = 8192;
    private static final String LOG = "FuffIDUpdates";

    private final Activity activity;
    private final String origin;
    private final Runnable onUpdateReady;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean checking;
    private boolean closed;
    private boolean manualCheck;
    private boolean checkFailed;
    private String readyVersion;
    private String readyHash;
    private String shownHash;
    private CardDialog dialog;

    AppUpdates(Activity activity, String origin, Runnable onUpdateReady) {
        this.activity = activity;
        this.origin = origin;
        this.onUpdateReady = onUpdateReady;
    }

    void check(Consumer<String> webRelease) {
        if (checking || closed) return;
        checking = true;
        worker.execute(() -> {
            String name = null;
            String hash = null;
            boolean failed = false;
            try {
                JSONObject info = readMetadata();
                String release = info.getString("webRelease");
                activity.runOnUiThread(() -> {
                    if (!closed) webRelease.accept(release);
                });
                long version = info.getLong("versionCode");
                PackageInfo installed = activity.getPackageManager().getPackageInfo(
                        activity.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (version > installed.getLongVersionCode()) {
                    String digest = info.getString("sha256");
                    long size = info.getLong("size");
                    String label = info.getString("versionName");
                    if (!digest.matches("[a-f0-9]{64}") || size <= 0 || size > MAX_APK_SIZE
                            || !label.matches("[0-9][0-9A-Za-z.+-]{0,31}")) {
                        throw new IOException("Invalid update metadata");
                    }
                    stageApk(installed, version, label, size, digest);
                    name = label;
                    hash = digest;
                } else {
                    UpdateFileProvider.apk(activity).delete();
                }
            } catch (Exception error) {
                failed = true;
                Log.w(LOG, "Could not check or prepare app update", error);
            }
            String versionName = name;
            String sha256 = hash;
            boolean failedCheck = failed;
            activity.runOnUiThread(() -> {
                if (closed) return;
                checking = false;
                checkFailed = failedCheck;
                readyVersion = versionName;
                readyHash = sha256;
                if (manualCheck) {
                    manualCheck = false;
                    if (dialog != null) {
                        CardDialog progress = dialog;
                        dialog = null;
                        progress.dismiss();
                        offerInstallation(true);
                        return;
                    }
                }
                onUpdateReady.run();
            });
        });
    }

    private JSONObject readMetadata() throws Exception {
        HttpsURLConnection connection = connect("/android/update.json");
        try (InputStream input = openResponse(connection)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            copyAndHash(input, bytes, MAX_METADATA_SIZE);
            return new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            connection.disconnect();
        }
    }

    private void stageApk(PackageInfo installed, long version, String label, long size, String hash)
            throws Exception {
        File apk = UpdateFileProvider.apk(activity);
        if (apk.length() == size) {
            try (InputStream existing = new FileInputStream(apk)) {
                if (hash.equals(copyAndHash(existing, null, size))) {
                    verifyPackage(installed, apk, version, label);
                    return;
                }
            }
        }
        // Keep partial downloads private and publish only a completely verified APK.
        File temporary = File.createTempFile("update-", ".apk", activity.getCacheDir());
        try {
            HttpsURLConnection connection = connect("/download/fuff-id.apk");
            try (InputStream input = openResponse(connection);
                 FileOutputStream output = new FileOutputStream(temporary)) {
                if (!hash.equals(copyAndHash(input, output, size)) || temporary.length() != size) {
                    throw new IOException("Update checksum does not match");
                }
            } finally {
                connection.disconnect();
            }
            verifyPackage(installed, temporary, version, label);
            if (!temporary.renameTo(apk)) throw new IOException("Could not save verified update");
        } finally {
            temporary.delete();
        }
    }

    private void verifyPackage(PackageInfo installed, File apk, long version, String label)
            throws IOException {
        PackageInfo candidate = activity.getPackageManager().getPackageArchiveInfo(
                apk.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (candidate == null || !installed.packageName.equals(candidate.packageName)
                || candidate.getLongVersionCode() != version || !label.equals(candidate.versionName)
                || !sameSigner(installed.signingInfo, candidate.signingInfo)) {
            throw new IOException("Update package or signing certificate does not match");
        }
    }

    private boolean sameSigner(SigningInfo installed, SigningInfo candidate) {
        return installed != null && candidate != null && Arrays.equals(
                installed.getApkContentsSigners(), candidate.getApkContentsSigners());
    }

    private HttpsURLConnection connect(String path) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(origin + path).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(10000);
        return connection;
    }

    private InputStream openResponse(HttpsURLConnection connection) throws IOException {
        if (connection.getResponseCode() != 200) throw new IOException("Update request failed");
        return connection.getInputStream();
    }

    private String copyAndHash(InputStream input, OutputStream output, long limit)
            throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[16384];
        long total = 0;
        for (int count; (count = input.read(buffer)) != -1; ) {
            total += count;
            if (total > limit || Thread.currentThread().isInterrupted()) {
                throw new IOException("Update transfer exceeded its limit or was cancelled");
            }
            digest.update(buffer, 0, count);
            if (output != null) output.write(buffer, 0, count);
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte value : digest.digest()) {
            hex.append(Character.forDigit((value & 0xff) >>> 4, 16));
            hex.append(Character.forDigit(value & 15, 16));
        }
        return hex.toString();
    }

    void offerInstallation(boolean manual) {
        if (closed || dialog != null) return;
        if (readyVersion == null || checking) {
            if (manual) {
                manualCheck = checking;
                if (checking) {
                    showCard("Suche nach Updates", "Fuff ID prüft, ob eine neue Version verfügbar ist.",
                            "Schließen", null, null);
                } else if (checkFailed) {
                    showCard("Update-Prüfung fehlgeschlagen", "Prüfe deine Verbindung und versuche es erneut.",
                            "Schließen", null, null);
                } else {
                    showCard("Du bist auf dem neuesten Stand", "Fuff ID ist aktuell.",
                            "Schließen", null, null);
                }
            }
            return;
        }
        if (!manual && readyHash.equals(shownHash)) return;
        shownHash = readyHash;
        showCard("Update bereit",
                "Fuff ID " + readyVersion + " wurde geladen. Bestätige die Installation in Android.",
                "Später", "Installieren", this::install);
    }

    private void showCard(String title, String message, String cancel, String action, Runnable callback) {
        CardDialog card = new CardDialog(activity, title, message, cancel, action, callback, true);
        dialog = card;
        card.setOnDismissListener(window -> {
            if (dialog == card) dialog = null;
        });
        card.show();
    }

    private void install() {
        try {
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                showCard("Installationsfreigabe",
                        "Android benötigt die Freigabe für Fuff ID als Installationsquelle.",
                        "Später", "Android-Einstellungen", this::allowInstall);
                return;
            }
            Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE)
                    .setDataAndType(UpdateFileProvider.APK_URI, UpdateFileProvider.APK_TYPE)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(install);
        } catch (ActivityNotFoundException | SecurityException error) {
            showCard("Installation", "Android konnte den Installer nicht öffnen.", "Schließen", null, null);
        }
    }

    private void allowInstall() {
        shownHash = null;
        try {
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.fromParts("package", activity.getPackageName(), null)));
        } catch (ActivityNotFoundException | SecurityException error) {
            showCard("Installationsfreigabe", "Android konnte die Einstellungen nicht öffnen.", "Schließen", null, null);
        }
    }

    void hideOffer() {
        if (dialog != null) {
            shownHash = null;
            dialog.dismiss();
        }
    }

    void close() {
        closed = true;
        worker.shutdownNow();
        if (dialog != null) dialog.dismiss();
    }
}

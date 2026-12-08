package id.fuff.account;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;


final class Onboarding {
    static final String COMPLETE_PATH = "/android/onboarding-complete/";
    private String seenKey;
    private String companion;
    private boolean loginPending;
    private final Context context;
    private final SharedPreferences preferences;
    private String activePage;
    private String script;

    Onboarding(Context context, SharedPreferences preferences) {
        this.context = context;
        this.preferences = preferences;
    }

    void show(WebView web, String start, String page) {

        String path = android.net.Uri.parse(page).getPath();
        boolean login = "/accounts/login/".equals(path);
        boolean account = "/account/".equals(path);
        boolean factor = path != null && (path.startsWith("/accounts/2fa/authenticate/")
                || path.equals("/accounts/zwei-faktor/") || path.equals("/accounts/login/code/confirm/"));
        boolean accountArea = path != null && path.startsWith("/account/");
        if (!accountArea && !login && !factor) return;
        try {
            if (script == null) {
                script = new String(asset("tour.js"), StandardCharsets.UTF_8);
                companion = new String(asset("companion.js"), StandardCharsets.UTF_8);
                for (String pose : new String[]{"welcome", "point", "done"}) {
                    String source = "data:image/webp;base64," + Base64.encodeToString(asset(pose + ".webp"), Base64.NO_WRAP);
                    script = script.replace("POSE_" + pose, source);
                    companion = companion.replace("POSE_" + pose, source);
                }
            }
            if (login || factor) loginPending = true;
            boolean celebrate = account && loginPending;
            if (account) loginPending = false;
            web.evaluateJavascript(companion.replace("CELEBRATE_LOGIN", Boolean.toString(celebrate)), null);
            if ((!account && !login) || !start.endsWith("/account/")) return;
            seenKey = account ? "account_cloud_tour_v2" : "login_cloud_tour_v2";
            if (preferences.getBoolean(seenKey, false)) return;
            activePage = page;
            web.evaluateJavascript(script, result -> {
                if (!"true".equals(result) && page.equals(activePage)) activePage = null;
            });
        } catch (IOException error) {
            android.util.Log.w("FuffID", "Einführung konnte nicht geladen werden", error);
        }
    }

    boolean isShowing(WebView web) {
        return activePage != null && activePage.equals(web.getUrl());
    }

    boolean complete(WebView web) {
        if (!isShowing(web)) return false;
        preferences.edit().putBoolean(seenKey, true).apply();
        activePage = null;
        return true;
    }

    private byte[] asset(String name) throws IOException {
        try (InputStream input = context.getAssets().open("onboarding/" + name)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }
}

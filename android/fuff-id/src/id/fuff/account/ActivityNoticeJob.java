package id.fuff.account;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;

public final class ActivityNoticeJob extends JobService {
    static final String OPEN_ACTIVITY = "id.fuff.account.OPEN_ACTIVITY";

    private static final String ENDPOINT = "https://fufi.eu.pythonanywhere.com/android/activity-notice/";
    static final String CHANNEL = "account_activity";
    private static final int PERIODIC = 2401, INITIAL = 2402, NOTICE = 24;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.Set<JobParameters> active = new java.util.HashSet<>();

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("activity_notices", MODE_PRIVATE);
    }

    static void channel(Context context) {
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Kontoaktivität",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static boolean permitted(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled() && channel != null
                && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static boolean enable(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        ComponentName service = new ComponentName(context, ActivityNoticeJob.class);
        if (scheduler.schedule(new JobInfo.Builder(PERIODIC, service)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                .setPeriodic(15 * 60 * 1000L).build()) != JobScheduler.RESULT_SUCCESS) return false;
        prefs(context).edit().putBoolean("enabled", true).apply();
        scheduler.schedule(new JobInfo.Builder(INITIAL, service)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(0).build());
        return true;
    }

    static void disable(Context context) {
        prefs(context).edit().clear().apply();
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        scheduler.cancel(PERIODIC);
        scheduler.cancel(INITIAL);
        context.getSystemService(NotificationManager.class).cancel(NOTICE);
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!prefs(this).getBoolean("enabled", false) || !permitted(this)) return false;
        String cookie = CookieManager.getInstance().getCookie(ENDPOINT);
        if (cookie == null || cookie.isEmpty()) {
            clearCursor();
            return false;
        }
        active.add(params);
        worker.execute(() -> {
            JSONObject cursor = null;
            boolean retry = false;
            HttpsURLConnection http = null;
            try {
                http = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
                http.setInstanceFollowRedirects(false);
                http.setUseCaches(false);
                http.setConnectTimeout(5000);
                http.setReadTimeout(7000);
                http.setRequestProperty("Cookie", cookie);
                int status = http.getResponseCode();
                if (status == 200) {
                    try (BufferedReader in = new BufferedReader(new InputStreamReader(
                            http.getInputStream(), StandardCharsets.UTF_8))) {
                        cursor = new JSONObject(in.readLine());
                        cursor.getLong("latest");
                        cursor.getString("account");
                    }
                } else if (status != 401) retry = true;
            } catch (Exception e) {
                retry = true;
            } finally {
                if (http != null) http.disconnect();
            }
            final JSONObject result = cursor;
            final boolean failed = retry;
            main.post(() -> {
                if (!active.remove(params)) return;
                if (!failed && prefs(this).getBoolean("enabled", false) && permitted(this)
                        && cookie.equals(CookieManager.getInstance().getCookie(ENDPOINT))) {
                    if (result == null) clearCursor();
                    else record(result.optString("account"), result.optLong("latest"));
                }
                jobFinished(params, failed);
            });
        });
        return true;
    }

    private void clearCursor() {
        prefs(this).edit().remove("account").remove("latest").apply();
        getSystemService(NotificationManager.class).cancel(NOTICE);
    }

    private void record(String account, long latest) {
        SharedPreferences state = prefs(this);
        if (account.equals(state.getString("account", "")) && latest > state.getLong("latest", 0)) {
            Notification notice = new Notification.Builder(this, CHANNEL)
                    .setSmallIcon(R.drawable.notice_mark)
                    .setContentTitle("Neue Kontoaktivität")
                    .setContentText("Öffne Fuff ID, um die Aktivität anzusehen.")
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setContentIntent(android.app.PendingIntent.getActivity(this, 0,
                            new android.content.Intent(this, AccountActivity.class).setAction(OPEN_ACTIVITY),
                            android.app.PendingIntent.FLAG_IMMUTABLE))
                    .setAutoCancel(true).build();
            getSystemService(NotificationManager.class).notify(NOTICE, notice);
        } else if (!account.equals(state.getString("account", ""))) {
            getSystemService(NotificationManager.class).cancel(NOTICE);
        }
        state.edit().putString("account", account).putLong("latest", latest).apply();
    }

    @Override public boolean onStopJob(JobParameters params) {
        active.remove(params);
        return prefs(this).getBoolean("enabled", false);
    }

    @Override public void onDestroy() {
        active.clear();
        worker.shutdownNow();
        super.onDestroy();
    }
}

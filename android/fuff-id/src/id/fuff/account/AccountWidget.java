package id.fuff.account;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class AccountWidget extends AppWidgetProvider {
    enum Destination {
        ACCOUNT("/account/"), PROFILE("/account/profil/"), CHECK("/account/einstellungen/kontocheck/"),
        ACTIVITY("/account/aktivitaeten/"), DEVICES("/account/geraete/");

        final String path;
        Destination(String path) { this.path = path; }

        PendingIntent open(Context context) {
            Intent intent = new Intent(context, AccountActivity.class)
                    .setAction("id.fuff.account.OPEN_" + name());
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        }

        static String startPath(String action) {
            for (Destination destination : values()) {
                if (("id.fuff.account.OPEN_" + destination.name()).equals(action)) return destination.path;
            }
            return ACCOUNT.path;
        }
    }

    static final String[] MODES = {"Uhrzeit", "Datum", "Aktive Sitzungen", "Aktivität · 7 Tage"};

    static android.content.SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("widgets", Context.MODE_PRIVATE);
    }

    static void render(Context context, AppWidgetManager manager, int id) {
        android.appwidget.AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null) return;
        boolean security = SecurityWidget.class.getName().equals(info.provider.getClassName());
        int mode = prefs(context).getInt("mode_" + id, security ? 1 : 0);
        RemoteViews view = new RemoteViews(context.getPackageName(),
                security ? R.layout.widget_security : R.layout.widget_account);
        view.setTextViewText(R.id.widget_label, "Fuff ID · " + MODES[mode]);
        view.setViewVisibility(R.id.widget_clock, mode < 2 ? android.view.View.VISIBLE : android.view.View.GONE);
        view.setViewVisibility(R.id.widget_value, mode < 2 ? android.view.View.GONE : android.view.View.VISIBLE);
        view.setCharSequence(R.id.widget_clock, "setFormat12Hour", mode == 1 ? "d. MMM" : null);
        view.setCharSequence(R.id.widget_clock, "setFormat24Hour", mode == 1 ? "d. MMM" : null);
        String detail = mode == 0 ? "Ortszeit" : "Heute";
        if (mode >= 2) {
            int value = prefs(context).getInt(mode == 2 ? "devices" : "activity", -1);
            view.setTextViewText(R.id.widget_value, value < 0 ? "—" : String.valueOf(value));
            if (value < 0) detail = "Fuff ID zum Laden öffnen";
            else {
                long time = prefs(context).getLong("updated", 0);
                detail = "Stand " + android.text.format.DateFormat.getDateFormat(context).format(time)
                        + " " + android.text.format.DateFormat.getTimeFormat(context).format(time);
            }
        }
        view.setTextViewText(R.id.widget_detail, detail);
        view.setOnClickPendingIntent(R.id.widget_main, (mode == 3 ? Destination.ACTIVITY
                : mode == 2 ? Destination.DEVICES : security ? Destination.CHECK : Destination.ACCOUNT).open(context));
        Intent setup = new Intent(context, WidgetSettings.class)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        view.setOnClickPendingIntent(R.id.configure_widget,
                PendingIntent.getActivity(context, id, setup, PendingIntent.FLAG_IMMUTABLE));
        WidgetArt art = WidgetArt.selected(context, id);
        boolean showCloud = prefs(context).getBoolean("piko_" + id, true);
        view.setViewVisibility(R.id.widget_pet, showCloud ? android.view.View.VISIBLE : android.view.View.GONE);
        if (showCloud) {
            view.setImageViewResource(R.id.widget_pet,
                    art == WidgetArt.AUTO ? cloudFace(context, id) : art.image);
            view.setContentDescription(R.id.widget_pet, art == WidgetArt.AUTO
                    ? "Wolke antippen" : art.label);
            if (art == WidgetArt.AUTO) {
                Intent play = new Intent(context, security ? SecurityWidget.class : AccountWidget.class)
                        .setAction(PLAY_PIKO).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
                view.setOnClickPendingIntent(R.id.widget_pet,
                        PendingIntent.getBroadcast(context, id, play, PendingIntent.FLAG_IMMUTABLE));
            } else {
                view.setOnClickPendingIntent(R.id.widget_pet,
                        PendingIntent.getActivity(context, id, setup, PendingIntent.FLAG_IMMUTABLE));
            }
        }
        manager.updateAppWidget(id, view);
    }

    private static final String PLAY_PIKO = "id.fuff.account.PLAY_PIKO";

    private static int cloudFace(Context context, int id) {
        long today = java.time.LocalDate.now().toEpochDay();
        if (prefs(context).getLong("piko_wink_" + id, -1) == today) return R.drawable.cloud_cheer;
        int hour = java.time.LocalTime.now().getHour();
        return hour < 7 || hour >= 22 ? R.drawable.cloud_sleep : R.drawable.cloud_smile;
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!PLAY_PIKO.equals(intent.getAction())) {
            super.onReceive(context, intent);
            return;
        }
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        android.appwidget.AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null || !getClass().getName().equals(info.provider.getClassName())) return;
        long today = java.time.LocalDate.now().toEpochDay();
        String wink = "piko_wink_" + id;
        android.content.SharedPreferences state = prefs(context);
        if (state.getLong(wink, -1) == today) state.edit().remove(wink).apply();
        else state.edit().putLong(wink, today).apply();
        render(context, manager, id);
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) render(context, manager, id);
    }

    @Override public void onDeleted(Context context, int[] ids) {
        android.content.SharedPreferences.Editor editor = prefs(context).edit();
        for (int id : ids) editor.remove("mode_" + id).remove("piko_" + id).remove("piko_wink_" + id).remove("art_" + id);
        editor.apply();
    }

    static void renderAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (Class<?> provider : new Class<?>[]{AccountWidget.class, SecurityWidget.class}) {
            for (int id : manager.getAppWidgetIds(new android.content.ComponentName(context, provider))) {
                render(context, manager, id);
            }
        }
    }
}

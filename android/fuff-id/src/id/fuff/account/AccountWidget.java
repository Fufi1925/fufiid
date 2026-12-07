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
        ACTIVITY("/account/aktivitaeten/");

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

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        boolean security = this instanceof SecurityWidget;
        RemoteViews view = new RemoteViews(context.getPackageName(),
                security ? R.layout.widget_security : R.layout.widget_account);
        view.setOnClickPendingIntent(R.id.first_action,
                (security ? Destination.CHECK : Destination.ACCOUNT).open(context));
        view.setOnClickPendingIntent(R.id.second_action,
                (security ? Destination.ACTIVITY : Destination.PROFILE).open(context));
        manager.updateAppWidget(ids, view);
    }
}

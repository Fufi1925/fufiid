package id.fuff.account;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

public final class WidgetSettings extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null || !getPackageName().equals(info.provider.getPackageName())) {
            finish();
            return;
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        TextView title = new TextView(this);
        title.setText("Widget einstellen");
        title.setTextSize(26);
        title.setAccessibilityHeading(true);
        content.addView(title);
        TextView note = new TextView(this);
        note.setText("Kontozahlen sind auf dem Startbildschirm sichtbar und werden beim Öffnen von Fuff ID aktualisiert.");
        content.addView(note);
        RadioGroup choices = new RadioGroup(this);
        for (int mode = 0; mode < AccountWidget.MODES.length; mode++) {
            RadioButton row = new RadioButton(this);
            row.setId(mode + 1);
            row.setText(AccountWidget.MODES[mode]);
            row.setMinHeight(pad * 2);
            choices.addView(row);
        }
        int fallback = SecurityWidget.class.getName().equals(info.provider.getClassName()) ? 1 : 0;
        choices.check(1 + AccountWidget.prefs(this).getInt("mode_" + id, fallback));
        content.addView(choices);
        android.widget.Switch pet = new android.widget.Switch(this);
        pet.setText("Piko anzeigen");
        pet.setMinHeight(pad * 2);
        pet.setChecked(AccountWidget.prefs(this).getBoolean("piko_" + id, true));
        content.addView(pet);
        Button save = new Button(this);
        save.setText("Speichern");
        save.setOnClickListener(v -> {
            AccountWidget.prefs(this).edit().putInt("mode_" + id, choices.getCheckedRadioButtonId() - 1)
                    .putBoolean("piko_" + id, pet.isChecked()).apply();
            AccountWidget.render(this, manager, id);
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
            finish();
        });
        content.addView(save);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        setContentView(scroll);
    }
}

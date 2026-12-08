package id.fuff.account;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Spinner;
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
        pet.setText("Wolke anzeigen");
        pet.setMinHeight(pad * 2);
        pet.setChecked(AccountWidget.prefs(this).getBoolean("piko_" + id, true));
        content.addView(pet);
        TextView artLabel = new TextView(this);
        artLabel.setText("Wolkenmotiv");
        content.addView(artLabel);
        Spinner artPicker = new Spinner(this);
        artPicker.setId(android.view.View.generateViewId());
        artLabel.setLabelFor(artPicker.getId());
        artPicker.setMinimumHeight(pad * 2);
        WidgetArt[] artwork = WidgetArt.values();
        String[] labels = new String[artwork.length];
        for (int i = 0; i < artwork.length; i++) labels[i] = artwork[i].label;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        artPicker.setAdapter(adapter);
        artPicker.setSelection(WidgetArt.selected(this, id).ordinal());
        content.addView(artPicker);
        ImageView preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setImageResource(WidgetArt.selected(this, id).image);
        content.addView(preview, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, pad * 5));
        artPicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    android.view.View view, int position, long itemId) {
                preview.setImageResource(artwork[position].image);
            }

            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        pet.setOnCheckedChangeListener((button, checked) -> {
            artPicker.setEnabled(checked);
            preview.setVisibility(checked ? android.view.View.VISIBLE : android.view.View.GONE);
        });
        artPicker.setEnabled(pet.isChecked());
        preview.setVisibility(pet.isChecked() ? android.view.View.VISIBLE : android.view.View.GONE);
        Button save = new Button(this);
        save.setText("Speichern");
        save.setOnClickListener(v -> {
            AccountWidget.prefs(this).edit().putInt("mode_" + id, choices.getCheckedRadioButtonId() - 1)
                    .putBoolean("piko_" + id, pet.isChecked())
                    .putString("art_" + id, artwork[artPicker.getSelectedItemPosition()].name()).apply();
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

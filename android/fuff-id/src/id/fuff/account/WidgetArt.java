package id.fuff.account;

import android.content.Context;

enum WidgetArt {
    AUTO("Automatisch", R.drawable.cloud_smile),
    SMILE("Lächelnd", R.drawable.cloud_smile),
    GUARD("Schild bereit", R.drawable.cloud_guard),
    WAVE("Winkend", R.drawable.cloud_wave),
    SLEEP("Schlafend", R.drawable.cloud_sleep),
    CURIOUS("Neugierig", R.drawable.cloud_curious),
    SURPRISE("Überrascht", R.drawable.cloud_surprise),
    FOCUS("Konzentriert", R.drawable.cloud_focus),
    JUMP("In der Luft", R.drawable.cloud_jump),
    CHEER("Jubelnd", R.drawable.cloud_cheer),
    SAD("Traurig", R.drawable.cloud_sad),
    FLAT("Am Boden", R.drawable.cloud_flat);

    final String label;
    final int image;

    WidgetArt(String label, int image) {
        this.label = label;
        this.image = image;
    }

    static WidgetArt selected(Context context, int id) {
        String saved = AccountWidget.prefs(context).getString("art_" + id, AUTO.name());
        for (WidgetArt art : values()) {
            if (art.name().equals(saved)) return art;
        }
        return AUTO;
    }
}

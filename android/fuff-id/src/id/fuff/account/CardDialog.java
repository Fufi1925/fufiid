package id.fuff.account;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class CardDialog extends Dialog {
    private final LinearLayout card;

    CardDialog(Activity activity, String title, String detail,
               String cancel, String action, Runnable onAction) {
        this(activity, title, detail, cancel, action, onAction, false);
    }

    CardDialog(Activity activity, String title, String detail,
               String cancel, String action, Runnable onAction, boolean branded) {
        super(activity);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(14));
        card.setBackground(surface(branded ? 0xff141414 : 0xff202020,
                branded ? 24 : 16, branded ? 0xff383838 : 0xff494949));
        if (branded) {
            ImageView icon = new ImageView(activity);
            icon.setImageResource(R.drawable.mark);
            LinearLayout.LayoutParams placement = new LinearLayout.LayoutParams(dp(48), dp(48));
            placement.bottomMargin = dp(14);
            card.addView(icon, placement);
        }

        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextSize(20);
        heading.setTextColor(Color.WHITE);
        heading.setAccessibilityHeading(true);
        card.addView(heading);

        TextView description = new TextView(activity);
        description.setText(detail);
        description.setTextSize(15);
        description.setTextColor(0xffc7c7c7);
        description.setPadding(0, dp(8), 0, dp(14));
        card.addView(description);

        if (action != null) addAction(action, branded ? 0xfff4f4f4 : 0xff373737, onAction, branded);
        addAction(cancel, 0xff242424, null, false);
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(card);
        setContentView(scroll);
        setCanceledOnTouchOutside(true);
    }

    @Override public void show() {
        super.show();
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_SECURE);
        window.setDimAmount(.65f);
        int width = getContext().getResources().getDisplayMetrics().widthPixels;
        window.setLayout(Math.min(dp(380), width - dp(32)), ViewGroup.LayoutParams.WRAP_CONTENT);
        if (ValueAnimator.areAnimatorsEnabled()) {
            card.setTranslationY(dp(8));
            card.setAlpha(0f);
            card.animate().translationY(0).alpha(1).setDuration(220)
                    .setInterpolator(new PathInterpolator(.22f, 1f, .36f, 1f)).start();
        }
    }

    private void addAction(String label, int fill, Runnable action, boolean prominent) {
        Button button = new Button(getContext());
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(prominent ? 0xff141414 : Color.WHITE);
        button.setMinHeight(dp(48));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(prominent ? 0x33000000 : 0x33ffffff),
                surface(fill, 12, prominent ? fill : 0xff484848), null));
        LinearLayout.LayoutParams placement = new LinearLayout.LayoutParams(-1, -2);
        placement.topMargin = dp(7);
        card.addView(button, placement);
        button.setOnClickListener(view -> {
            dismiss();
            if (action != null) action.run();
        });
    }

    private GradientDrawable surface(int fill, int radius, int stroke) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(radius));
        background.setStroke(dp(1), stroke);
        return background;
    }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }
}

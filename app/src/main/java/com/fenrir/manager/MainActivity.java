package com.fenrir.manager;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private final int background = Color.rgb(10, 13, 18);
    private final int silver = Color.rgb(205, 214, 224);
    private final int muted = Color.rgb(128, 141, 155);

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView label(String value, float size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(42), dp(24), dp(24));
        page.setBackgroundColor(background);

        TextView mark = label("ᚠ", 42, silver);
        mark.setTypeface(Typeface.DEFAULT_BOLD);
        mark.setGravity(Gravity.CENTER);
        page.addView(mark);

        TextView title = label("FENRIR", 30, silver);
        title.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        page.addView(title);

        TextView subtitle = label("YOUR PRIVATE APP VAULT", 11, muted);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(4), 0, dp(34));
        page.addView(subtitle);

        TextView status = label("THE FORGE IS OPENING", 17, silver);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        page.addView(status);

        TextView detail = label("A clean foundation. The app catalogue, APK imports, updates and customization will be built in verified stages.", 14, muted);
        detail.setPadding(0, dp(10), 0, 0);
        page.addView(detail);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        setContentView(scroll);
    }
}

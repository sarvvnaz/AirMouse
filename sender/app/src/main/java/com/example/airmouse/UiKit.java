package com.example.airmouse;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Small, dependency-free AirMouse visual system for secondary screens. */
public final class UiKit {
    public static final int BG = 0xFF14151D, SURFACE = 0xFF262638,
        MINT = 0xFF83EBC9, TEXT = 0xFFE4DDFB, MUTED = 0xFFAAA9C4,
        OUTLINE = 0xFF45445E, WARNING = 0xFFFFAFAD;
    private UiKit() {}
    public static int dp(Activity a, int n) { return (int)(n * a.getResources().getDisplayMetrics().density + .5f); }
    public static GradientDrawable shape(Activity a, int color, int radius, boolean border) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(a, radius));
        if (border) d.setStroke(dp(a, 1), OUTLINE);
        return d;
    }
    public static LinearLayout page(Activity a) {
        ScrollView scroll = new ScrollView(a); scroll.setFillViewport(true); scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(a, 22), dp(a, 18), dp(a, 22), dp(a, 40));
        scroll.addView(root);
        a.setContentView(scroll);
        return root;
    }
    public static TextView text(Activity a, String value, int sp, int color, boolean bold) {
        TextView t = new TextView(a); t.setText(value); t.setTextColor(color); t.setTextSize(sp);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    public static LinearLayout card(Activity a) {
        LinearLayout card = new LinearLayout(a); card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(a, 19), dp(a, 18), dp(a, 19), dp(a, 18));
        card.setBackground(shape(a, SURFACE, 22, true));
        return card;
    }
    public static void add(Activity a, LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(a, top); parent.addView(child, lp);
    }
    public static TextView action(Activity a, String label, boolean primary, Runnable callback) {
        TextView b = text(a, label, 15, primary ? BG : MINT, true);
        b.setGravity(Gravity.CENTER); b.setMinHeight(dp(a, 52));
        b.setBackground(shape(a, primary ? MINT : 0xFF343449, 18, false));
        b.setClickable(true); b.setFocusable(true); b.setOnClickListener(v -> callback.run());
        return b;
    }
    public static void header(Activity a, LinearLayout root, String title, String description) {
        TextView back = text(a, "‹  Back", 15, MINT, false);
        back.setMinHeight(dp(a, 42)); back.setOnClickListener(v -> a.finish());
        add(a, root, back, 0);
        add(a, root, text(a, title, 27, TEXT, true), 10);
        add(a, root, text(a, description, 14, MUTED, false), 6);
    }
}

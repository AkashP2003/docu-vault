package com.docuvault.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.docuvault.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

/** Small building blocks shared by screens that are created in code. */
public final class Ui {
    private Ui() { }

    public static int dp(Context context, int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density + .5f);
    }

    public static int color(Context context, int resource) { return ContextCompat.getColor(context, resource); }

    public static TextView text(Context context, String value, int sp, boolean bold, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color(context, color));
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    public static TextView centered(TextView view) { view.setGravity(Gravity.CENTER); return view; }

    public static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    /** Full width, with a gap above. */
    public static LinearLayout.LayoutParams below(Context context, int gapDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(context, gapDp);
        return params;
    }

    public static MaterialButton primaryButton(Context context, String label) {
        MaterialButton button = new MaterialButton(context);
        button.setText(label);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setCornerRadius(dp(context, 16));
        button.setMinHeight(dp(context, 52));
        button.setBackgroundTintList(ColorStateList.valueOf(color(context, R.color.navy)));
        button.setTextColor(color(context, R.color.surface));
        return button;
    }

    public static Chip chip(Context context, String label, boolean selected) {
        Chip chip = new Chip(context);
        chip.setText(label);
        chip.setTextSize(14);
        chip.setCheckable(false);
        chip.setChipMinHeight(dp(context, 40));
        chip.setChipCornerRadius(dp(context, 20));
        chip.setChipStrokeWidth(dp(context, 1));
        chip.setChipStrokeColor(ColorStateList.valueOf(color(context, selected ? R.color.navy : R.color.line)));
        style(context, chip, selected);
        return chip;
    }

    public static void style(Context context, Chip chip, boolean selected) {
        chip.setSelected(selected);
        chip.setChipBackgroundColor(ColorStateList.valueOf(color(context, selected ? R.color.navy : R.color.surface)));
        chip.setTextColor(color(context, selected ? R.color.surface : R.color.ink));
    }
}

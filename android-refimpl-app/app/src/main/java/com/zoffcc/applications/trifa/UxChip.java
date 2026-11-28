/**
 * [TRIfA-Suite] Status chip used on the Pine info screens (contact and group):
 * a pill (@drawable/tg_status_pill) whose text and leading dot take the state
 * colour, e.g. green "online", amber "connecting", red "error".
 */
package com.zoffcc.applications.trifa;

import android.graphics.drawable.GradientDrawable;
import android.widget.TextView;

public final class UxChip
{
    private UxChip()
    {
    }

    public static void apply(TextView chip, CharSequence text, int color_res)
    {
        if (chip == null)
        {
            return;
        }
        final int color = chip.getResources().getColor(color_res);
        chip.setText(text);
        chip.setTextColor(color);
        final GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        final int d = (int) (8 * chip.getResources().getDisplayMetrics().density);
        dot.setSize(d, d);
        chip.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
    }
}

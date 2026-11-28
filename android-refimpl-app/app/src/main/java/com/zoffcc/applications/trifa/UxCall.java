package com.zoffcc.applications.trifa;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;

/**
 * [TRIfA-Suite] "Pine" call screen buttons.
 * <p>
 * The call screens used to draw Iconics font glyphs in indigo, green or
 * translucent red straight onto the black background. They now use round
 * buttons with a line icon, in the way people know from phone dialers:
 * <ul>
 * <li>accept: green disc, white handset</li>
 * <li>decline / hang up: red disc, white "call end" handset</li>
 * <li>toggles (mic, camera, ...): translucent white disc, white icon; while
 * a toggle is ON (for example the microphone is muted) the disc turns solid
 * white with a dark icon</li>
 * </ul>
 * The old code changed the glyph colour while a finger was down; that is
 * kept as a slightly brighter disc ({@code pressed}).
 */
public final class UxCall
{
    public static final int KIND_TOGGLE = 0;
    public static final int KIND_TOGGLE_ON = 1;
    public static final int KIND_ACCEPT = 2;
    public static final int KIND_DECLINE = 3;

    private static final int COLOR_ACCEPT = 0xFF1FAF6B;
    private static final int COLOR_DECLINE = 0xFFE5484D;
    private static final int COLOR_DARK_ICON = 0xFF13302C;

    private UxCall()
    {
    }

    /**
     * Maps the old Iconics glyph names used in the call screens onto the
     * new vector icons.
     */
    static int icon_for(String gmd_name)
    {
        switch (gmd_name)
        {
            case "mic":
                return R.drawable.ic_call_mic;
            case "mic_off":
                return R.drawable.ic_call_mic_off;
            case "camera_front":
            case "camera_rear":
                return R.drawable.ic_call_flip;
            case "highlight_off":
                return R.drawable.ic_call_end;
            case "check_circle":
                return R.drawable.ic_call_accept;
            case "headset":
                return R.drawable.ic_call_headset;
            case "bluetooth_audio":
                return R.drawable.ic_call_bluetooth;
            default:
                return R.drawable.ic_call_ping;
        }
    }

    static int kind_for(String gmd_name)
    {
        switch (gmd_name)
        {
            case "highlight_off":
                return KIND_DECLINE;
            case "check_circle":
                return KIND_ACCEPT;
            case "mic_off":
                return KIND_TOGGLE_ON;
            default:
                return KIND_TOGGLE;
        }
    }

    /** A round call button for the given old glyph name. */
    public static Drawable button(Context c, String gmd_name, boolean pressed)
    {
        return button(c, icon_for(gmd_name), kind_for(gmd_name), pressed);
    }

    public static Drawable button(Context c, int icon_res, int kind, boolean pressed)
    {
        int disc;
        int icon_color = Color.WHITE;
        switch (kind)
        {
            case KIND_ACCEPT:
                disc = pressed ? 0xFF35C584 : COLOR_ACCEPT;
                break;
            case KIND_DECLINE:
                disc = pressed ? 0xFFF26A6E : COLOR_DECLINE;
                break;
            case KIND_TOGGLE_ON:
                disc = pressed ? 0xFFD8E4E1 : Color.WHITE;
                icon_color = COLOR_DARK_ICON;
                break;
            default:
                disc = pressed ? 0x59FFFFFF : 0x2EFFFFFF;
                break;
        }

        final GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(disc);
        final int size = dp(c, 64);
        bg.setSize(size, size);

        final Drawable icon = tinted(c, icon_res, icon_color);
        final LayerDrawable ld = new LayerDrawable(new Drawable[]{bg, icon});
        final int inset = dp(c, 19);
        ld.setLayerInset(1, inset, inset, inset, inset);
        return ld;
    }

    /**
     * [TRIfA-Suite] accept / cancel buttons on a file-transfer bubble. They
     * were a 50 dp green check glyph and a translucent red "x" glyph; now a
     * small accent disc with a download arrow and a quiet disc with an "x".
     */
    public static Drawable ft_button(Context c, boolean accept)
    {
        final GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(ContextCompat.getColor(c, accept ? R.color.tg_accent : R.color.tg_pressed));
        final int size = dp(c, 44);
        bg.setSize(size, size);
        final Drawable icon = tinted(c, accept ? R.drawable.ic_ft_accept : R.drawable.ic_ft_close,
                                     ContextCompat.getColor(c, accept ? R.color.tg_surface : R.color.tg_text_secondary));
        final LayerDrawable ld = new LayerDrawable(new Drawable[]{bg, icon});
        final int inset = dp(c, 11);
        ld.setLayerInset(1, inset, inset, inset, inset);
        return ld;
    }

    /** A plain (no disc) icon, used for the audio device indicator. */
    public static Drawable plain(Context c, String gmd_name)
    {
        return tinted(c, icon_for(gmd_name), 0xCCFFFFFF);
    }

    static Drawable tinted(Context c, int res, int color)
    {
        final Drawable d = DrawableCompat.wrap(ContextCompat.getDrawable(c, res).mutate());
        DrawableCompat.setTint(d, color);
        return d;
    }

    static int dp(Context c, int v)
    {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}

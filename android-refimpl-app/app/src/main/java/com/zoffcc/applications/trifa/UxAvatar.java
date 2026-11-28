/**
 * [TRIfA-Suite] Telegram-style placeholder avatar: a solid circle in one of
 * seven avatar colours (chosen stably from the contact key) with a white
 * person glyph. Replaces the old dark "lock" glyph that was shown whenever a
 * contact had no avatar picture yet.
 *
 * Rendered to a bitmap on purpose: CircleImageView rasterises drawables at
 * their intrinsic size, so a 24dp vector would be blurry when shown larger.
 */
package com.zoffcc.applications.trifa;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import androidx.core.content.ContextCompat;

public final class UxAvatar
{
    // TRIfA "Pine" avatar palette: coral, amber, plum, leaf, teal, slate, rose
    private static final int[] COLORS = {0xFFD9705F, 0xFFD3913A, 0xFF9A6FB0, 0xFF4E9E5F, 0xFF2E9C8C, 0xFF4F7FB3, 0xFFC8668A};
    private static final int SIZE_PX = 192;

    private UxAvatar()
    {
    }

    public static int color_for_key(String key)
    {
        if ((key == null) || (key.length() == 0))
        {
            return COLORS[5];
        }
        return COLORS[(key.hashCode() & 0x7fffffff) % COLORS.length];
    }

    public static Drawable placeholder(Context context, String key)
    {
        return placeholder(context, key, R.drawable.ic_tg_person);
    }

    public static Drawable placeholder(Context context, String key, int glyph_res)
    {
        final Bitmap b = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888);
        final Canvas c = new Canvas(b);

        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color_for_key(key));
        c.drawCircle(SIZE_PX / 2f, SIZE_PX / 2f, SIZE_PX / 2f, p);

        final Drawable glyph = ContextCompat.getDrawable(context, glyph_res);
        if (glyph != null)
        {
            final Drawable g = glyph.mutate();
            g.setTint(0xFFFFFFFF);
            final int inset = SIZE_PX / 5;
            g.setBounds(inset, inset, SIZE_PX - inset, SIZE_PX - inset);
            g.draw(c);
        }

        return new BitmapDrawable(context.getResources(), b);
    }
}

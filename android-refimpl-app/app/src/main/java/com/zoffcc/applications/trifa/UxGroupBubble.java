package com.zoffcc.applications.trifa;

import android.content.Context;
import android.graphics.PorterDuff;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.luseen.autolinklibrary.EmojiTextViewLinks;

import androidx.core.content.ContextCompat;

/**
 * [trifa-ng] Pine styling for incoming group and conference messages.
 *
 * Upstream paints every peer's bubble in its own colour, draws a smiley as the
 * avatar and marks the delivery path with coloured dots and count badges. Here
 * all incoming bubbles use the same neutral bubble as 1:1 chats; the peer is
 * told apart by the avatar colour and the coloured name, and the delivery path
 * is a small line icon next to the time.
 */
public final class UxGroupBubble
{
    private UxGroupBubble()
    {
    }

    /** Bubble background plus text, link and peer-name colours. */
    public static void apply_colors(Context c, View container, EmojiTextViewLinks tv, TextView peer_name, String peer_key, boolean is_system)
    {
        container.setBackgroundResource(is_system ? R.drawable.rounded_date_bg : R.drawable.rounded_orange_bg);
        final int text = ContextCompat.getColor(c, is_system ? R.color.scroll_date_header_color : R.color.tg_bubble_text);
        final int link = ContextCompat.getColor(c, is_system ? R.color.scroll_date_header_color : R.color.tg_text_link);
        tv.setTextColor(text);
        tv.setMentionModeColor(link);
        tv.setHashtagModeColor(link);
        tv.setUrlModeColor(link);
        tv.setPhoneModeColor(link);
        tv.setEmailModeColor(link);
        tv.setCustomModeColor(link);
        tv.setLinkTextColor(link);
        if (peer_name != null)
        {
            if (is_system || peer_key == null)
            {
                peer_name.setTextColor(ContextCompat.getColor(c, R.color.tg_accent));
            }
            else
            {
                peer_name.setTextColor(UxAvatar.color_for_key(peer_key));
            }
        }
    }

    /**
     * Delivery path. Received directly: no icon. Synced from other group
     * peers: sync icon. Synced from ToxProxy: relay icon. The number of peers
     * that confirmed the message is added after the time.
     */
    public static void apply_status(ImageView icon, TextView date_time, boolean was_synced, boolean via_peers, int confirmations)
    {
        if (!was_synced)
        {
            icon.setImageDrawable(null);
            icon.setVisibility(View.GONE);
            return;
        }
        icon.setImageResource(via_peers ? R.drawable.ic_sync_black_24dp : R.drawable.ic_dr_relay);
        icon.setColorFilter(ContextCompat.getColor(icon.getContext(), R.color.tg_text_secondary), PorterDuff.Mode.SRC_IN);
        icon.setVisibility(View.VISIBLE);
        if ((confirmations > 0) && (date_time != null))
        {
            final String n = (confirmations > 9) ? "9+" : ("" + confirmations);
            date_time.setText(date_time.getText() + " \u00B7 " + n);
        }
    }
}

/**
 * [TRIfA-Suite] Shared, Telegram-style formatting for list metadata.
 *
 * One place that decides how a time stamp looks in a list row, so the friend,
 * conference and group rows cannot drift apart again:
 *   today          -> "14:02"           (locale 12/24h)
 *   last 6 days    -> "Tue"
 *   this year      -> "Mar 4"
 *   older          -> "04.03.23"        (locale short date)
 */
package com.zoffcc.applications.trifa;

import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;

import java.util.Calendar;

public final class UxFormat
{
    private UxFormat()
    {
    }

    public static String short_time(Context context, long timestamp_ms)
    {
        if (timestamp_ms <= 0)
        {
            return "";
        }

        final Calendar now = Calendar.getInstance();
        final Calendar then = Calendar.getInstance();
        then.setTimeInMillis(timestamp_ms);

        if (DateUtils.isToday(timestamp_ms))
        {
            return DateFormat.getTimeFormat(context).format(then.getTime());
        }

        final long age_ms = now.getTimeInMillis() - timestamp_ms;
        if ((age_ms >= 0) && (age_ms < 6L * DateUtils.DAY_IN_MILLIS))
        {
            return DateUtils.formatDateTime(context, timestamp_ms,
                                            DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY);
        }

        if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR))
        {
            return DateUtils.formatDateTime(context, timestamp_ms,
                                            DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_NO_YEAR |
                                            DateUtils.FORMAT_ABBREV_MONTH);
        }

        return DateFormat.getDateFormat(context).format(then.getTime());
    }

    /** "1 message" / "12 messages" from a count that may be an error string */
    public static String count(Context context, int plurals_res, String count_str)
    {
        try
        {
            final int n = Integer.parseInt(count_str.trim());
            return context.getResources().getQuantityString(plurals_res, n, n);
        }
        catch (Exception e)
        {
            return count_str;
        }
    }

    /** [TRIfA-Suite] time shown inside a chat bubble: "14:02" (device 12/24h setting). */
    public static String bubble_time(Context context, long timestamp_ms)
    {
        if (timestamp_ms <= 0)
        {
            return "";
        }
        try
        {
            return DateFormat.getTimeFormat(context).format(new java.util.Date(timestamp_ms));
        }
        catch (Exception e)
        {
            return "";
        }
    }

    /**
     * [TRIfA-Suite] bubble time plus a second time stamp when it differs by more
     * than a minute, e.g. "14:05 \u00B7 sent 13:50". Replaces the two-line
     * "\u2190 2024-01-01 13:50:00 / \uD83D\uDCF2 2024-01-01 14:05:00" text.
     */
    public static String bubble_time_pair(Context context, long main_ms, long other_ms, int label_res)
    {
        final String main = bubble_time(context, main_ms);
        if ((other_ms <= 0) || (main_ms <= 0) || (Math.abs(main_ms - other_ms) <= 60 * 1000))
        {
            return main;
        }
        String other = bubble_time(context, other_ms);
        if (!DateUtils.isToday(other_ms) || !DateUtils.isToday(main_ms))
        {
            other = short_time(context, other_ms) + " " + other;
        }
        return main + " \u00B7 " + context.getString(label_res, other);
    }
}

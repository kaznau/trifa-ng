/**
 * [TRIfA], Java part of Tox Reference Implementation for Android
 * Copyright (C) 2026 Zoff <zoff@zoff.cc>
 * <p>
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the
 * Free Software Foundation, Inc., 51 Franklin Street, Fifth Floor,
 * Boston, MA  02110-1301, USA.
 */

package com.zoffcc.applications.trifa;

import android.util.Log;

import com.zoffcc.applications.sorm.OrmaDatabase;
import com.zoffcc.applications.sorm.RelayListDB;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.zoffcc.applications.trifa.TrifaToxService.orma;

/*
 * Bulk lookups for the friend list, so that a list rebuild needs a handful of
 * queries instead of one (or two) queries per friend / conference / group row.
 * All methods here hit the DB and must NOT be called on the UI thread.
 */
final class FriendListPrecompute
{
    private static final String TAG = "trifa.FLPrecompute";

    private FriendListPrecompute()
    {
    }

    /*
     * returns key -> number of rows with is_new=true, for one message table.
     * same semantics as "selectFromXXX().keyEq(key).is_newEq(true).count()" for every key at once.
     * keys that have no new messages are not in the map.
     * returns null on error (callers then fall back to the per-row count).
     */
    static Map<String, Integer> unread_counts(final String table, final String key_column)
    {
        final Map<String, Integer> result = new HashMap<>();
        PreparedStatement statement = null;
        try
        {
            statement = OrmaDatabase.getSqldb().prepareStatement(
                    "SELECT " + key_column + ", COUNT(*) FROM " + table + " WHERE is_new=? GROUP BY " + key_column);
            // bind exactly like the generated "is_newEq(true)" does
            statement.setBoolean(1, true);
            final ResultSet rs = statement.executeQuery();
            while (rs.next())
            {
                final String key = rs.getString(1);
                if (key != null)
                {
                    result.put(key, rs.getInt(2));
                }
            }
            rs.close();
            return result;
        }
        catch (Exception e)
        {
            Log.i(TAG, "unread_counts:EE:" + table + ":" + e.getMessage());
            return null;
        }
        finally
        {
            try
            {
                if (statement != null)
                {
                    statement.close();
                }
            }
            catch (Exception ignored)
            {
            }
        }
    }

    /*
     * returns friend pubkey -> relay pubkey, same result as HelperRelay.get_relay_for_friend() per friend.
     * returns null on error.
     */
    static Map<String, String> relay_map()
    {
        try
        {
            final Map<String, String> result = new HashMap<>();
            final List<RelayListDB> rl = orma.selectFromRelayListDB().own_relayEq(false).toList();
            if (rl != null)
            {
                for (RelayListDB r : rl)
                {
                    // get_relay_for_friend() uses the first matching row -> keep the first one
                    if ((r.tox_public_key_string_of_owner != null) &&
                        (!result.containsKey(r.tox_public_key_string_of_owner)))
                    {
                        result.put(r.tox_public_key_string_of_owner, r.tox_public_key_string);
                    }
                }
            }
            return result;
        }
        catch (Exception e)
        {
            Log.i(TAG, "relay_map:EE:" + e.getMessage());
            return null;
        }
    }

    static int count_or_zero(final Map<String, Integer> counts, final String key)
    {
        if ((counts == null) || (key == null))
        {
            return 0;
        }
        final Integer c = counts.get(key);
        return (c == null) ? 0 : c;
    }
}

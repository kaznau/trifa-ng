/**
 * [TRIfA-Suite] Read-only member list of an NGC group for the group Info
 * screen (Telegram puts members in the chat's info page, not in a drawer).
 *
 * Uses the same two sources as the peer drawer in GroupMessageListActivity:
 *  - the NGCMID middleware snapshot (PREF__X_persistent_peerlist). That
 *    snapshot is not tagged with a group id; it always belongs to the group
 *    chat that is currently open, so it is only used when that is this group.
 *  - otherwise toxcore directly (tox_group_get_peerlist & friends).
 *
 * Ordering matches the drawer: self first, then online, then role, then name.
 */
package com.zoffcc.applications.trifa;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import static com.zoffcc.applications.trifa.HelperGroup.tox_group_by_groupid__wrapper;
import static com.zoffcc.applications.trifa.MainActivity.PREF__X_persistent_peerlist;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_get_peerlist;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_peer_count;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_peer_get_connection_status;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_peer_get_name;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_peer_get_public_key;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_peer_get_role;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_self_get_public_key;

public final class GroupMembers
{
    public static final class Member
    {
        public String pubkey;
        public String name;
        public int role;               // ToxVars.Tox_Group_Role
        public int connection_status;  // 0 none, 1 tcp, 2 udp
        public boolean self;
    }

    private GroupMembers()
    {
    }

    public static List<Member> load(String group_id)
    {
        final List<Member> out = new ArrayList<>();
        if (group_id == null)
        {
            return out;
        }

        final long group_num = tox_group_by_groupid__wrapper(group_id);
        String self_pubkey = "";
        try
        {
            final String s = tox_group_self_get_public_key(group_num);
            if (s != null)
            {
                self_pubkey = s;
            }
        }
        catch (Exception ignored)
        {
        }

        boolean from_snapshot = false;
        if (PREF__X_persistent_peerlist && group_id.equalsIgnoreCase(GroupMessageListActivity.group_id))
        {
            final List<MainActivity.MidPeerEntry> snap = MainActivity.get_mid_peer_list_snapshot();
            if ((snap != null) && (!snap.isEmpty()))
            {
                from_snapshot = true;
                for (MainActivity.MidPeerEntry e : snap)
                {
                    if (e.is_left())
                    {
                        continue;
                    }
                    final Member m = new Member();
                    m.pubkey = e.identity_key_hex;
                    m.name = (e.nickname != null) ? e.nickname : "";
                    m.role = e.role;
                    m.connection_status = e.connection_status;
                    m.self = (m.pubkey != null) && m.pubkey.equalsIgnoreCase(self_pubkey);
                    out.add(m);
                }
            }
        }

        if (!from_snapshot)
        {
            try
            {
                final long count = tox_group_peer_count(group_num);
                final long[] peers = (count > 0) ? tox_group_get_peerlist(group_num) : null;
                if (peers != null)
                {
                    for (long peer_id : peers)
                    {
                        try
                        {
                            final Member m = new Member();
                            m.pubkey = tox_group_peer_get_public_key(group_num, peer_id);
                            m.name = tox_group_peer_get_name(group_num, peer_id);
                            if (m.name == null)
                            {
                                m.name = "";
                            }
                            m.role = tox_group_peer_get_role(group_num, peer_id);
                            m.connection_status = tox_group_peer_get_connection_status(group_num, peer_id);
                            m.self = (m.pubkey != null) && m.pubkey.equalsIgnoreCase(self_pubkey);
                            out.add(m);
                        }
                        catch (Exception ignored)
                        {
                        }
                    }
                }
            }
            catch (Exception ignored)
            {
            }

            // toxcore's peer list does not contain ourselves; add "you" on top
            if ((self_pubkey.length() > 0) && !contains(out, self_pubkey))
            {
                final Member me = new Member();
                me.pubkey = self_pubkey;
                me.self = true;
                me.connection_status = 2;
                me.role = ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_USER.value;
                try
                {
                    me.role = MainActivity.tox_group_self_get_role(group_num);
                    me.name = tox_group_peer_get_name(group_num, MainActivity.tox_group_self_get_peer_id(group_num));
                }
                catch (Exception ignored)
                {
                }
                if (me.name == null)
                {
                    me.name = "";
                }
                out.add(me);
            }
        }

        Collections.sort(out, new Comparator<Member>()
        {
            @Override
            public int compare(Member a, Member b)
            {
                if (a.self != b.self)
                {
                    return a.self ? -1 : 1;
                }
                final boolean ao = a.connection_status != 0;
                final boolean bo = b.connection_status != 0;
                if (ao != bo)
                {
                    return ao ? -1 : 1;
                }
                if (a.role != b.role)
                {
                    return Integer.compare(a.role, b.role);
                }
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return out;
    }

    private static boolean contains(List<Member> list, String pubkey)
    {
        for (Member m : list)
        {
            if ((m.pubkey != null) && m.pubkey.equalsIgnoreCase(pubkey))
            {
                return true;
            }
        }
        return false;
    }
}

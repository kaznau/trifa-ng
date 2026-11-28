/**
 * [TRIfA-Suite] Read-only member list of a legacy conference for the
 * Conference info screen. Same two toxcore loops the conference peer drawer
 * uses (online peers, then saved offline peers); nothing is cached here.
 */
package com.zoffcc.applications.trifa;

import java.util.ArrayList;
import java.util.List;

import static com.zoffcc.applications.trifa.HelperConference.is_conference_active;
import static com.zoffcc.applications.trifa.HelperConference.tox_conference_by_confid__wrapper;
import static com.zoffcc.applications.trifa.MainActivity.tox_conference_offline_peer_count;
import static com.zoffcc.applications.trifa.MainActivity.tox_conference_offline_peer_get_name;
import static com.zoffcc.applications.trifa.MainActivity.tox_conference_offline_peer_get_public_key;
import static com.zoffcc.applications.trifa.MainActivity.tox_conference_peer_count;
import static com.zoffcc.applications.trifa.MainActivity.tox_conference_peer_get_name;
import static com.zoffcc.applications.trifa.MainActivity.tox_conference_peer_get_public_key;
import static com.zoffcc.applications.trifa.MainActivity.tox_conference_peer_number_is_ours;

public final class ConferenceMembers
{
    public static final class Member
    {
        public String pubkey;
        public String name;
        public boolean offline;
        public boolean self;
    }

    private ConferenceMembers()
    {
    }

    public static List<Member> load(String conf_id)
    {
        final List<Member> out = new ArrayList<>();
        try
        {
            if ((conf_id == null) || (!is_conference_active(conf_id)))
            {
                return out;
            }
            final long num = tox_conference_by_confid__wrapper(conf_id);

            final long online = tox_conference_peer_count(num);
            for (long i = 0; i < online; i++)
            {
                try
                {
                    final Member m = new Member();
                    m.pubkey = tox_conference_peer_get_public_key(num, i);
                    m.name = tox_conference_peer_get_name(num, i);
                    m.offline = false;
                    m.self = (tox_conference_peer_number_is_ours(num, i) == 1);
                    out.add(m);
                }
                catch (Exception ignored)
                {
                }
            }

            final long offline = tox_conference_offline_peer_count(num);
            for (long i = 0; i < offline; i++)
            {
                try
                {
                    final Member m = new Member();
                    m.pubkey = tox_conference_offline_peer_get_public_key(num, i);
                    m.name = tox_conference_offline_peer_get_name(num, i);
                    m.offline = true;
                    out.add(m);
                }
                catch (Exception ignored)
                {
                }
            }
        }
        catch (Exception ignored)
        {
        }

        for (Member m : out)
        {
            if (m.name == null)
            {
                m.name = "";
            }
        }
        // self first, then online, keeping toxcore order inside each block
        final List<Member> sorted = new ArrayList<>();
        for (Member m : out)
        {
            if (m.self)
            {
                sorted.add(m);
            }
        }
        for (Member m : out)
        {
            if (!m.self && !m.offline)
            {
                sorted.add(m);
            }
        }
        for (Member m : out)
        {
            if (!m.self && m.offline)
            {
                sorted.add(m);
            }
        }
        return sorted;
    }
}

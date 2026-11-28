/**
 * [TRIfA], Java part of Tox Reference Implementation for Android
 * Copyright (C) 2017 Zoff <zoff@zoff.cc>
 * <p>
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * version 2 as published by the Free Software Foundation.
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

import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import static com.zoffcc.applications.trifa.HelperConference.tox_conference_by_confid__wrapper;
import static com.zoffcc.applications.trifa.HelperGeneric.update_savedata_file_wrapper;
import static com.zoffcc.applications.trifa.MainActivity.main_handler_s;
import static com.zoffcc.applications.trifa.MainActivity.tox_conference_set_title;
import static com.zoffcc.applications.trifa.TRIFAGlobals.TRIFA_SYSTEM_MESSAGE_PEER_PUBKEY;
import static com.zoffcc.applications.trifa.TrifaToxService.orma;

public class ConferenceInfoActivity extends AppCompatActivity
{
    static final String TAG = "trifa.ConfInfoActy";
    TextView this_conf_id = null;
    EditText this_title = null;
    String conf_id = "-1";
    TextView conf_num_msgs_text = null;
    TextView conf_num_system_msgs_text = null;

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_conferenceinfo);

        Intent intent = getIntent();
        conf_id = intent.getStringExtra("conf_id");

        this_conf_id = (TextView) findViewById(R.id.conf_id_text);
        this_title = (EditText) findViewById(R.id.conf_name_text);
        conf_num_msgs_text = (TextView) findViewById(R.id.conf_num_msgs_text);
        conf_num_system_msgs_text = (TextView) findViewById(R.id.conf_num_system_msgs_text);

        Toolbar toolbar = (Toolbar) findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        // [TRIfA-Suite] Telegram-like up arrow; same as the system back button
        if (getSupportActionBar() != null)
        {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.tg_conf_info);
        }

        if ((conf_id == null) || (conf_id.equals("-1")))
        {
            this_conf_id.setText("*error*");
        }
        else
        {
            this_conf_id.setText(conf_id.toLowerCase());
        }
        this_title.setText("*error*");

        try
        {
            this_title.setText(orma.selectFromConferenceDB().
                    conference_identifierEq(conf_id.toLowerCase()).
                    toList().get(0).name);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        fill_hero(-1);
    }

    // [TRIfA-Suite] hero + members (Pine design) ---------------------------
    private void fill_hero(int member_count)
    {
        try
        {
            boolean av = false;
            boolean active = false;
            try
            {
                final com.zoffcc.applications.sorm.ConferenceDB c = orma.selectFromConferenceDB().
                        conference_identifierEq(conf_id.toLowerCase()).toList().get(0);
                av = (c.kind == ToxVars.TOX_CONFERENCE_TYPE.TOX_CONFERENCE_TYPE_AV.value);
                active = HelperConference.is_conference_active(conf_id);
            }
            catch (Exception ignored)
            {
            }
            final de.hdodenhof.circleimageview.CircleImageView avatar = findViewById(R.id.conf_info_avatar);
            if (avatar.getDrawable() == null)
            {
                avatar.setImageDrawable(UxAvatar.placeholder(this, conf_id, R.drawable.ic_tg_group));
            }
            ((TextView) findViewById(R.id.conf_info_title)).setText(this_title.getText());
            String sub = getString(av ? R.string.tg_conf_av : R.string.tg_conf_text);
            if (member_count >= 0)
            {
                sub = sub + getString(R.string.tg_subtitle_sep) + getResources().getQuantityString(
                        R.plurals.tg_members_count, member_count, member_count);
            }
            ((TextView) findViewById(R.id.conf_info_subtitle)).setText(sub);
            UxChip.apply((TextView) findViewById(R.id.conf_info_status_chip),
                         getString(active ? R.string.tg_conf_active : R.string.tg_conf_inactive),
                         active ? R.color.tg_online : R.color.tg_offline);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }

    private void load_members()
    {
        final String cid = conf_id;
        new Thread()
        {
            @Override
            public void run()
            {
                final java.util.List<ConferenceMembers.Member> members = ConferenceMembers.load(cid);
                runOnUiThread(new Runnable()
                {
                    @Override
                    public void run()
                    {
                        show_members(members);
                    }
                });
            }
        }.start();
    }

    private void show_members(java.util.List<ConferenceMembers.Member> members)
    {
        final android.widget.LinearLayout list = findViewById(R.id.conf_members_list);
        if ((list == null) || isFinishing())
        {
            return;
        }
        list.removeAllViews();
        ((TextView) findViewById(R.id.conf_members_header)).setText(
                getResources().getQuantityString(R.plurals.tg_members_count, members.size(), members.size()));
        findViewById(R.id.conf_members_empty).setVisibility(members.isEmpty() ? android.view.View.VISIBLE : android.view.View.GONE);
        fill_hero(members.size());

        final android.view.LayoutInflater inflater = android.view.LayoutInflater.from(this);
        int shown = 0;
        for (final ConferenceMembers.Member m : members)
        {
            if (shown++ >= 300)
            {
                break;
            }
            final android.view.View row = inflater.inflate(R.layout.group_member_row, list, false);
            ((TextView) row.findViewById(R.id.member_name)).setText(
                    (m.name.length() > 0) ? m.name : ((m.pubkey != null && m.pubkey.length() >= 8) ? m.pubkey.substring(0, 8) : "?"));
            final TextView st = row.findViewById(R.id.member_status);
            st.setText(getString(m.self ? R.string.tg_member_you : (m.offline ? R.string.tg_status_offline : R.string.tg_status_online)));
            st.setTextColor(getResources().getColor((!m.offline && !m.self) ? R.color.tg_accent : R.color.tg_text_secondary));
            ((android.widget.ImageView) row.findViewById(R.id.member_online_dot_inner)).setColorFilter(
                    getResources().getColor(m.offline ? R.color.tg_offline : R.color.tg_online),
                    android.graphics.PorterDuff.Mode.SRC_IN);
            ((de.hdodenhof.circleimageview.CircleImageView) row.findViewById(R.id.member_avatar)).setImageDrawable(
                    UxAvatar.placeholder(this, m.pubkey));
            // same target as the old drawer entry
            row.setOnClickListener(new android.view.View.OnClickListener()
            {
                @Override
                public void onClick(android.view.View v)
                {
                    try
                    {
                        Intent intent = new Intent(ConferenceInfoActivity.this, ConferencePeerInfoActivity.class);
                        intent.putExtra("peer_pubkey", m.pubkey);
                        intent.putExtra("conf_id", conf_id);
                        intent.putExtra("offline", m.offline);
                        startActivity(intent);
                    }
                    catch (Exception e)
                    {
                        e.printStackTrace();
                    }
                }
            });
            list.addView(row);
        }
        if (list.getChildCount() > 0)
        {
            final android.view.View last_div = list.getChildAt(list.getChildCount() - 1).findViewById(R.id.member_divider);
            if (last_div != null)
            {
                last_div.setVisibility(android.view.View.GONE);
            }
        }
    }

    @Override
    protected void onResume()
    {
        super.onResume();
        load_members();

        Thread t = new Thread()
        {
            @Override
            public void run()
            {
                String num_str1 = "*ERROR*";
                String num_str2 = "*ERROR*";
                try
                {
                    num_str1 = "" + orma.selectFromConferenceMessage().
                            conference_identifierEq(conf_id.toLowerCase()).
                            tox_peerpubkeyNotEq(TRIFA_SYSTEM_MESSAGE_PEER_PUBKEY).count();
                }
                catch (Exception e)
                {
                    e.printStackTrace();
                }

                try
                {
                    num_str2 = "" + orma.selectFromConferenceMessage().
                            conference_identifierEq(conf_id.toLowerCase()).
                            tox_peerpubkeyEq(TRIFA_SYSTEM_MESSAGE_PEER_PUBKEY).count();
                }
                catch (Exception e)
                {
                    e.printStackTrace();
                }

                final String num_str_1 = num_str1;
                final String num_str_2 = num_str2;

                Runnable myRunnable = new Runnable()
                {
                    @Override
                    public void run()
                    {
                        try
                        {
                            conf_num_msgs_text.setText(UxFormat.count(ConferenceInfoActivity.this, R.plurals.tg_msgs_normal, num_str_1));
                            conf_num_system_msgs_text.setText(UxFormat.count(ConferenceInfoActivity.this, R.plurals.tg_msgs_system, num_str_2));
                        }
                        catch (Exception e)
                        {
                            e.printStackTrace();
                        }
                    }
                };

                if (main_handler_s != null)
                {
                    main_handler_s.post(myRunnable);
                }
            }
        };
        t.start();
    }

    @Override
    protected void onPause()
    {
        super.onPause();
        // TODO dirty hack, just write "conf title"

        try
        {
            String new_conf_title = this_title.getText().toString();
            if (new_conf_title != null)
            {
                if (new_conf_title.length() > 0)
                {
                    int res = tox_conference_set_title(tox_conference_by_confid__wrapper(conf_id), new_conf_title);
                    if (res == 1)
                    {
                        update_savedata_file_wrapper(); // after changing conference title
                        orma.updateConferenceDB().
                                conference_identifierEq(conf_id.toLowerCase()).
                                name(new_conf_title).execute();
                    }
                }
            }
        }
        catch (Exception ignored)
        {
        }
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }
}

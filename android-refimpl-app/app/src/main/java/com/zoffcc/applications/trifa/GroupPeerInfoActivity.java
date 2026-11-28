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
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.TextView;

import com.mikepenz.google_material_typeface_library.GoogleMaterial;
import com.mikepenz.iconics.IconicsDrawable;
import com.zoffcc.applications.sorm.GroupMessage;
import com.zoffcc.applications.sorm.GroupPeerDB;

import java.util.Random;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.AppCompatSpinner;
import androidx.appcompat.widget.Toolbar;

import static com.zoffcc.applications.trifa.HelperGeneric.dp2px;
import static com.zoffcc.applications.trifa.HelperGeneric.fourbytes_of_long_to_hex;
import static com.zoffcc.applications.trifa.HelperGeneric.hash_to_bucket;
import static com.zoffcc.applications.trifa.HelperGeneric.display_toast;
import static com.zoffcc.applications.trifa.HelperGeneric.long_date_time_format;
import static com.zoffcc.applications.trifa.HelperGeneric.update_savedata_file_wrapper;
import static com.zoffcc.applications.trifa.HelperGroup.get_group_peernum_from_peer_pubkey;
import static com.zoffcc.applications.trifa.HelperGroup.group_notification_silent_peer_get;
import static com.zoffcc.applications.trifa.HelperGroup.group_notification_silent_peer_set;
import static com.zoffcc.applications.trifa.HelperGroup.insert_into_group_message_db;
import static com.zoffcc.applications.trifa.HelperGroup.tox_group_by_groupid__wrapper;
import static com.zoffcc.applications.trifa.HelperGroup.tox_group_peer_get_name__wrapper;
import static com.zoffcc.applications.trifa.HelperGroup.update_group_in_groupmessagelist;
import static com.zoffcc.applications.trifa.HelperGroup.update_group_peer_in_db;
import static com.zoffcc.applications.trifa.MainActivity.context_s;
import static com.zoffcc.applications.trifa.MainActivity.group_message_list_activity;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_mod_kick_peer;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_mod_set_role;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_peer_get_role;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_self_get_public_key;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_send_custom_private_packet;
import static com.zoffcc.applications.trifa.MainActivity.tox_group_send_private_message_by_peerpubkey;
import static com.zoffcc.applications.trifa.TRIFAGlobals.TRIFA_MSG_TYPE.TRIFA_MSG_TYPE_TEXT;
import static com.zoffcc.applications.trifa.TrifaToxService.orma;

public class GroupPeerInfoActivity extends AppCompatActivity
{
    static final String TAG = "trifa.GrpPeerInfoActy";
    de.hdodenhof.circleimageview.CircleImageView profile_icon = null;
    TextView peer_toxid = null;
    TextView peer_name = null;
    EditText group_send_private_message = null;
    String peer_pubkey = null;
    TextView group_peerrole_text = null;
    TextView peer_first_join_text = null;
    AppCompatButton group_kickpeer_button = null;
    AppCompatButton group_notification_silent_button = null;
    AppCompatSpinner group_peerrole_select = null;
    String group_id = null;
    private String[] tox_ngc_group_role_items;
    private AppCompatButton group_peerrole_set_button = null;

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_group_peer_info);

        Intent intent = getIntent();
        peer_pubkey = intent.getStringExtra("peer_pubkey");
        group_id = intent.getStringExtra("group_id");
        final long group_num = tox_group_by_groupid__wrapper(group_id);

        profile_icon = (de.hdodenhof.circleimageview.CircleImageView) findViewById(R.id.pi_profile_icon);
        peer_toxid = (TextView) findViewById(R.id.pi_toxprvkey_textview);
        peer_name = (TextView) findViewById(R.id.pi_nick_text);
        group_peerrole_text = (TextView) findViewById(R.id.group_peerrole_text);
        group_send_private_message = (EditText) findViewById(R.id.group_send_private_message);
        group_kickpeer_button = findViewById(R.id.group_kickpeer_button);
        group_notification_silent_button = findViewById(R.id.group_notification_silent_button);
        group_peerrole_select = findViewById(R.id.group_peerrole_select);
        group_peerrole_set_button = findViewById(R.id.group_peerrole_set_button);
        peer_first_join_text = findViewById(R.id.peer_first_join_text);
        findViewById(R.id.pi_send_private_button).setOnClickListener(new View.OnClickListener()
        {
            @Override
            public void onClick(View v)
            {
                send_private_message(true);
            }
        });

        // [TRIfA-Suite] readable labels; positions 0..3 are what the code relies on
        this.tox_ngc_group_role_items = new String[]{getString(R.string.tg_voice_unset), getString(
                R.string.tg_role_moderator), getString(R.string.tg_role_member), getString(R.string.tg_role_observer)};
        ArrayAdapter<CharSequence> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                                                                tox_ngc_group_role_items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        group_peerrole_select.setAdapter(adapter);

        group_peerrole_select.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener()
        {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id)
            {
                Log.i(TAG, "selected_new_role:" + parent.getItemAtPosition(position));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent)
            {

            }
        });

        group_peerrole_set_button.setOnClickListener(new View.OnClickListener()
        {
            @Override
            public void onClick(View view)
            {
                try
                {
                    final int pos = group_peerrole_select.getSelectedItemPosition();
                    int new_role = ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_USER.value;
                    if (pos == 1)
                    {
                        new_role = ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_MODERATOR.value;
                    }
                    else if (pos == 2)
                    {
                        new_role = ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_USER.value;
                    }
                    else if (pos == 3)
                    {
                        new_role = ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_OBSERVER.value;
                    }
                    else
                    {
                        // nothing valid selected
                        return;
                    }

                    int result = tox_group_mod_set_role(group_num,
                                                        get_group_peernum_from_peer_pubkey(group_id, peer_pubkey),
                                                        new_role);
                    Log.i(TAG, "setting new role to: " + new_role + " result=" + result);
                    update_savedata_file_wrapper();

                    if (result == 1)
                    {
                        update_group_peer_in_db(group_num, group_id,
                                                get_group_peernum_from_peer_pubkey(group_id, peer_pubkey),
                                                peer_pubkey, new_role);
                        update_group_in_groupmessagelist(group_id);
                        group_peerrole_text.setText(role_label(new_role));
                    }
                    display_toast(getString((result == 1) ? R.string.tg_role_set_ok : R.string.tg_role_set_failed), false, 0);
                }
                catch (Exception ignored)
                {
                }
            }
        });

        boolean notification_silent = group_notification_silent_peer_get(group_id, peer_pubkey);
        if (notification_silent) {
            group_notification_silent_button.setText(R.string.tg_unmute_member);
        } else {
            group_notification_silent_button.setText(R.string.tg_mute_member);
        }
        group_notification_silent_button.setOnClickListener(new View.OnClickListener()
        {
            @Override
            public void onClick(View view)
            {
                try
                {
                    boolean notification_silent1 = group_notification_silent_peer_get(group_id, peer_pubkey);
                    group_notification_silent_peer_set(group_id, peer_pubkey, !notification_silent1);
                    if (!notification_silent1) {
                        group_notification_silent_button.setText(R.string.tg_unmute_member);
                    } else {
                        group_notification_silent_button.setText(R.string.tg_mute_member);
                    }
                }
                catch (Exception e)
                {
                    e.printStackTrace();
                }
            }
        });


        group_kickpeer_button.setOnClickListener(new View.OnClickListener()
        {
            @Override
            public void onClick(View view)
            {
                // [TRIfA-Suite] destructive: confirm before kicking
                new androidx.appcompat.app.AlertDialog.Builder(GroupPeerInfoActivity.this).
                        setTitle(getString(R.string.tg_remove_member_q, peer_name.getText())).
                        setMessage(R.string.tg_remove_member_body).
                        setNegativeButton(android.R.string.cancel, null).
                        setPositiveButton(R.string.tg_remove, new android.content.DialogInterface.OnClickListener()
                        {
                            @Override
                            public void onClick(android.content.DialogInterface d, int which)
                            {
                                kick_peer(group_num);
                            }
                        }).show();
            }
        });

        setup_rest(group_num);
    }

    private void kick_peer(final long group_num)
    {
        {
            {
                try
                {
                    int result = tox_group_mod_kick_peer(group_num,
                                                         get_group_peernum_from_peer_pubkey(group_id, peer_pubkey));
                    Log.i(TAG, "kicking peer. result=" + result);
                    update_savedata_file_wrapper();
                    if (result == 1)
                    {
                        update_group_peer_in_db(group_num, group_id,
                                                get_group_peernum_from_peer_pubkey(group_id, peer_pubkey),
                                                peer_pubkey, ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_OBSERVER.value);
                        update_group_in_groupmessagelist(group_id);
                        display_toast(getString(R.string.tg_member_removed), false, 0);
                        finish();
                    }
                    else
                    {
                        display_toast(getString(R.string.tg_role_set_failed), false, 0);
                    }
                }
                catch (Exception ignored)
                {
                }
            }
        }
    }

    private void setup_rest(final long group_num)
    {
        Toolbar toolbar = (Toolbar) findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        // [TRIfA-Suite] Telegram-like up arrow; same as the system back button
        if (getSupportActionBar() != null)
        {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.tg_member_info);
        }

        // [TRIfA-Suite] same avatar as in the group's Members list
        final Drawable d1 = UxAvatar.placeholder(this, peer_pubkey);
        profile_icon.setImageDrawable(d1);

        String peer_name_txt = tox_group_peer_get_name__wrapper(group_id, peer_pubkey);

        if ((peer_name_txt == null) || (peer_name_txt.equals("")) || (peer_name_txt.equals("-1")))
        {
            peer_name_txt = getString(R.string.tg_unknown);
        }

        peer_toxid.setText(peer_pubkey);
        peer_name.setText(peer_name_txt);

        peer_first_join_text.setText(R.string.tg_unknown);
        try
        {
           GroupPeerDB peer_from_db = (GroupPeerDB) orma.selectFromGroupPeerDB().group_identifierEq(group_id).
                    tox_group_peer_pubkeyEq(peer_pubkey).toList().get(0);
            peer_first_join_text.setText(UxFormat.short_time(this, peer_from_db.first_join_timestamp) + "  \u00B7  " + long_date_time_format(peer_from_db.first_join_timestamp));
        }
        catch (Exception e)
        {
        }

        try
        {
            final int peerrole = tox_group_peer_get_role(group_num,
                                                         get_group_peernum_from_peer_pubkey(group_id, peer_pubkey));
            group_peerrole_text.setText(role_label(peerrole));
            update_presence_and_permissions(group_num);
            if (peerrole == 1)
            {
                group_peerrole_select.setSelection(1);
            }
            else if (peerrole == 2)
            {
                group_peerrole_select.setSelection(2);
            }
            else if (peerrole == 3)
            {
                group_peerrole_select.setSelection(3);
            }
            else
            {
                group_peerrole_select.setSelection(0);
            }
        }
        catch (Exception e)
        {
            e.printStackTrace();
            try
            {
                group_peerrole_select.setSelection(0);
            }
            catch (Exception e2)
            {
            }
        }

        try
        {
            profile_icon.setImageDrawable(UxAvatar.placeholder(this, peer_pubkey));
            // we need to do the rounded corner background manually here, to change the color ---------------

        }
        catch (Exception e2)
        {
            e2.printStackTrace();
        }
    }

    @Override
    protected void onPause()
    {
        super.onPause();
        send_private_message(false);
    }

    // [TRIfA-Suite] sends the typed private message and clears the field, so the
    // onPause fallback never sends it twice
    private void send_private_message(boolean feedback)
    {
        try
        {
            String private_message_text = group_send_private_message.getText().toString();
            if (private_message_text != null)
            {
                if (private_message_text.length() > 0)
                {
                    long res = tox_group_send_private_message_by_peerpubkey(tox_group_by_groupid__wrapper(group_id),
                                                                           peer_pubkey, 0, private_message_text);
                    Log.i(TAG, "onPause:tox_group_send_private_message_by_peerpubkey:res=" + res);

                    if (res >= 0)
                    {
                        GroupMessage m = new GroupMessage();
                        m.is_new = false; // own messages are always "not new"
                        m.tox_group_peer_pubkey = tox_group_self_get_public_key(
                                tox_group_by_groupid__wrapper(group_id)).toUpperCase();
                        m.direction = 1; // msg sent
                        m.TOX_MESSAGE_TYPE = 0;
                        m.read = true; // !!!! there is not "read status" with conferences in Tox !!!!
                        m.tox_group_peername = null;
                        m.sent_privately_to_tox_group_peer_pubkey = peer_pubkey;
                        m.private_message = 1;
                        m.group_identifier = group_id;
                        m.TRIFA_MESSAGE_TYPE = TRIFA_MSG_TYPE_TEXT.value;
                        m.sent_timestamp = System.currentTimeMillis();
                        m.rcvd_timestamp = System.currentTimeMillis(); // since we do not have anything better assume "now"
                        m.text = private_message_text;
                        m.was_synced = false;
                        m.message_id_tox = fourbytes_of_long_to_hex(res);
                        m.TRIFA_SYNC_TYPE = TRIFAGlobals.TRIFA_SYNC_TYPE.TRIFA_SYNC_TYPE_NONE.value;

                        insert_into_group_message_db(m, true);
                        group_send_private_message.setText("");
                        if (feedback)
                        {
                            display_toast(getString(R.string.tg_private_message_sent), false, 0);
                        }
                    }
                    else if (feedback)
                    {
                        display_toast(getString(R.string.tg_private_message_failed), false, 0);
                    }
                }
            }
        }
        catch (Exception ignored)
        {
        }
    }

    @Override
    protected void onResume()
    {
        super.onResume();
    }

    String role_label(int role)
    {
        int res = R.string.tg_role_member;
        if (role == ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_FOUNDER.value)
        {
            res = R.string.tg_role_founder;
        }
        else if (role == ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_MODERATOR.value)
        {
            res = R.string.tg_role_moderator;
        }
        else if (role == ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_OBSERVER.value)
        {
            res = R.string.tg_role_observer;
        }
        final String t = getString(res);
        return t.substring(0, 1).toUpperCase() + t.substring(1);
    }

    // presence chip + show "Manage" only to owner/admins, hide self-only nonsense
    private void update_presence_and_permissions(long group_num)
    {
        try
        {
            final String self_key = tox_group_self_get_public_key(group_num);
            final boolean is_self = (self_key != null) && self_key.equalsIgnoreCase(peer_pubkey);
            final TextView chip = findViewById(R.id.pi_presence_chip);
            if (is_self)
            {
                UxChip.apply(chip, getString(R.string.tg_member_you), R.color.tg_accent);
            }
            else
            {
                int conn = 0;
                try
                {
                    conn = MainActivity.tox_group_peer_get_connection_status(group_num,
                                                                            get_group_peernum_from_peer_pubkey(group_id, peer_pubkey));
                }
                catch (Exception ignored)
                {
                }
                if (conn > 0)
                {
                    UxChip.apply(chip, getString(R.string.tg_status_online), R.color.tg_online);
                }
                else
                {
                    UxChip.apply(chip, getString(R.string.tg_status_offline), R.color.tg_offline);
                }
            }

            final int my_role = MainActivity.tox_group_self_get_role(group_num);
            final boolean can_manage = !is_self && (
                    (my_role == ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_FOUNDER.value) ||
                    (my_role == ToxVars.Tox_Group_Role.TOX_GROUP_ROLE_MODERATOR.value));
            findViewById(R.id.pi_manage_card).setVisibility(can_manage ? View.VISIBLE : View.GONE);
            findViewById(R.id.pi_private_card).setVisibility(is_self ? View.GONE : View.VISIBLE);
            group_notification_silent_button.setVisibility(is_self ? View.GONE : View.VISIBLE);
            findViewById(R.id.pi_mute_divider).setVisibility(is_self ? View.GONE : View.VISIBLE);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
    }

    @Override
    public boolean onSupportNavigateUp()
    {
        onBackPressed();
        return true;
    }
}

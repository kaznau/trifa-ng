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

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.zoffcc.applications.sorm.ConferenceDB;
import com.zoffcc.applications.sorm.FriendList;
import com.zoffcc.applications.sorm.GroupDB;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import static com.zoffcc.applications.trifa.CombinedFriendsAndConferences.COMBINED_IS_CONFERENCE;
import static com.zoffcc.applications.trifa.CombinedFriendsAndConferences.COMBINED_IS_FRIEND;
import static com.zoffcc.applications.trifa.CombinedFriendsAndConferences.COMBINED_IS_GROUP;
import static com.zoffcc.applications.trifa.CombinedFriendsAndConferences.COMBINED_IS_SEPARATOR;
import static com.zoffcc.applications.trifa.MainActivity.friend_list_fragment;
import static com.zoffcc.applications.trifa.MainActivity.main_handler_s;
import static com.zoffcc.applications.trifa.TRIFAGlobals.INTERVAL_ADD_ALL_FRIENDS_CLEAR_MS;
import static com.zoffcc.applications.trifa.TRIFAGlobals.ONE_HOUR_IN_MS;
import static com.zoffcc.applications.trifa.TRIFAGlobals.SWIPE_ICON_ANIM_MS;
import static com.zoffcc.applications.trifa.TRIFAGlobals.SWIPE_ICON_ARMED_SCALE;
import static com.zoffcc.applications.trifa.TRIFAGlobals.SWIPE_PIN_THRESHOLD;
import static com.zoffcc.applications.trifa.TRIFAGlobals.SWIPE_UNPIN_THRESHOLD;
import static com.zoffcc.applications.trifa.TrifaToxService.orma;

public class FriendListFragment extends Fragment
{
    private static final String TAG = "trifa.FriendListFrgnt";
    static final int MessageListActivity_ID = 2;
    static final int FriendInfoActivity_ID = 3;
    List<FriendList> data_values2 = new ArrayList<FriendList>();
    // FriendlistArrayAdapter a = null;
    static Boolean in_update_data = false;
    static final Boolean in_update_data_lock = false;
    //  View view1 = null;
    com.l4digital.fastscroll.FastScrollRecyclerView listingsView = null;
    static View fl_loading_progressbar = null;
    FriendlistAdapter adapter = null;
    public static Semaphore semaphore_friendlist_ui_01 = new Semaphore(1);
    private static volatile long add_all_friends_clear_last_trigger_ts = 0;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState)
    {
        super.onCreateView(inflater, container, savedInstanceState);

        Log.i(TAG, "onCreateView");
        View view1 = inflater.inflate(R.layout.friend_list_layout, container, false);
        Log.i(TAG, "onCreateView:view1=" + view1);

        // -------------------------------------------
        // -------------------------------------------
        // -------------------------------------------
        List<CombinedFriendsAndConferences> data_values = new ArrayList<CombinedFriendsAndConferences>();
        data_values.clear();

        fl_loading_progressbar = view1.findViewById(R.id.fl_loading_progressbar);
        fl_loading_progressbar.setVisibility(View.GONE);

        listingsView = (com.l4digital.fastscroll.FastScrollRecyclerView) view1.findViewById(R.id.rv_list);
        listingsView.getRecycledViewPool().clear();
        listingsView.setLayoutManager(new LinearLayoutManager(view1.getContext()));
        listingsView.setItemAnimator(new DefaultItemAnimator());
        listingsView.setHasFixedSize(true);

        adapter = new FriendlistAdapter(view1.getContext(), data_values);
        Log.i(TAG, "onCreateView:adapter=" + adapter);
        Log.i(TAG, "onCreateView:listingsView=" + listingsView);
        listingsView.setAdapter(adapter);
        listingsView.getRecycledViewPool().clear();
        adapter.clear_items(); // clears friends AND conferences!!
        adapter.notifyDataSetChanged();

        friend_list_fragment = this;
        // -------------------------------------------
        // -------------------------------------------
        // -------------------------------------------

        ItemTouchHelper.SimpleCallback simpleItemTouchCallback = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {

            // the item the user started swiping. used at commit time to check that a
            // concurrent list rebuild did not swap another item into this row.
            private CombinedFriendsAndConferences swipe_started_item = null;

            // last horizontal swipe offset seen in onChildDraw. getSwipeThreshold()
            // is not told the swipe direction, so we remember it here to pick the
            // right threshold (pin vs unpin) when the finger is released.
            private float last_swipe_dx = 0f;

            // "armed" = the swipe has passed the commit threshold for its direction.
            // while armed the reveal icon lights up and grows a little; dropping back
            // under the threshold returns it to its calm idle look. we remember the
            // state so the color/scale animation is only triggered on the crossing,
            // not on every single draw frame.
            private boolean swipe_armed = false;
            private int last_swipe_dir = 0; // -1 = left (unpin), +1 = right (pin), 0 = none

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder, RecyclerView.ViewHolder target) {
                return false;
            }

            @Override
            public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder viewHolder) {
                // unpin (left swipe) must go much farther than pin (right swipe).
                // both values are defines in TRIFAGlobals so they are easy to tweak.
                if (last_swipe_dx < 0) {
                    return SWIPE_UNPIN_THRESHOLD;
                }
                return SWIPE_PIN_THRESHOLD;
            }

            @Override
            public void onSelectedChanged(RecyclerView.ViewHolder viewHolder, int actionState) {
                super.onSelectedChanged(viewHolder, actionState);
                if ((actionState == ItemTouchHelper.ACTION_STATE_SWIPE) && (viewHolder != null)) {
                    int position = viewHolder.getBindingAdapterPosition();
                    swipe_started_item = (position == RecyclerView.NO_POSITION) ? null : adapter.getItem(position);
                }
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder viewHolder, int swipeDir) {
                int position = viewHolder.getBindingAdapterPosition();
                CombinedFriendsAndConferences cfac = (position == RecyclerView.NO_POSITION) ? null : adapter.getItem(position);

                final boolean newPinnedState = (swipeDir == ItemTouchHelper.RIGHT);
                boolean pin_write_ok = false;

                // only write if this row still shows the item the user started swiping
                if ((cfac != null) && ((swipe_started_item == null) || FriendlistAdapter.same_item(cfac, swipe_started_item))) {
                    try {
                        if (cfac.is_friend == COMBINED_IS_FRIEND) {
                            cfac.friend_item.pinned = newPinnedState;
                            orma.updateFriendList()
                                    .tox_public_key_stringEq(cfac.friend_item.tox_public_key_string)
                                    .pinned(newPinnedState).execute();
                        } else if (cfac.is_friend == COMBINED_IS_CONFERENCE) {
                            cfac.conference_item.pinned = newPinnedState;
                            orma.updateConferenceDB()
                                    .conference_identifierEq(cfac.conference_item.conference_identifier)
                                    .pinned(newPinnedState).execute();
                        } else if (cfac.is_friend == COMBINED_IS_GROUP) {
                            cfac.group_item.pinned = newPinnedState;
                            orma.updateGroupDB()
                                    .group_identifierEq(cfac.group_item.group_identifier)
                                    .pinned(newPinnedState).execute();
                        }
                        pin_write_ok = true;
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }

                // step 1: remove the swiped row. its view detaches after the remove
                // animation, which makes ItemTouchHelper reset all swipe visuals.
                // this is what prevents any swipe background from getting stuck.
                adapter.swipe_remove_visible(position);

                // step 2: rebuild. the keyed diff re-inserts the item at its new position.
                if (pin_write_ok && newPinnedState) {
                    // PIN: move it to the top
                    adapter.sort_items();
                } else {
                    // UNPIN (or aborted swipe): rebuild from the DB so the item returns
                    // to its normal position. bypass the throttle so it happens right away.
                    add_all_friends_clear_real(0);
                }
            }

            @Override
            public int getMovementFlags(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
                int position = viewHolder.getBindingAdapterPosition();
                if (position != RecyclerView.NO_POSITION) {
                    CombinedFriendsAndConferences cfac = adapter.getItem(position);
                    if (cfac != null && cfac.is_friend == COMBINED_IS_SEPARATOR) {
                        // 0, 0 means NO drag and NO swipe allowed for the separator
                        return makeMovementFlags(0, 0);
                    }
                }
                // For all other items, use the default LEFT | RIGHT we defined in the constructor
                return super.getMovementFlags(recyclerView, viewHolder);
            }

            @Override
            public void onChildDraw(Canvas c, RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder,
                                    float dX, float dY, int actionState, boolean isCurrentlyActive) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
                    // move only the card; the reveal layer behind it stays in place.
                    // do NOT call super here: it would move the whole row, reveal included.
                    last_swipe_dx = dX;
                    apply_swipe_visuals(viewHolder.itemView, dX);
                } else {
                    super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
                }
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                // always leave the row in its normal look when the swipe is over
                reset_swipe_visuals(viewHolder.itemView);
            }

            // the card is the view that carries the row background; it is the part that moves
            private View swipe_card(View row) {
                View card = row.findViewById(R.id.outside_friend_info_container);
                if (card == null) {
                    card = row.findViewById(R.id.f_conf_container_parent);
                }
                return card;
            }

            // move the card with the finger and show the matching reveal behind it:
            // right (dX > 0) = green + pin icon, left (dX < 0) = red + unpin icon.
            // once the swipe passes the commit threshold for its direction the icon
            // "arms": bright accent color + gentle grow ("release to commit").
            // going back under the threshold calms it down again.
            private void apply_swipe_visuals(View row, float dX) {
                View card = swipe_card(row);
                View reveal = row.findViewById(R.id.swipe_reveal);
                if ((card == null) || (reveal == null)) {
                    return;
                }

                card.setTranslationX(dX);

                ImageView pin_icon = (ImageView) row.findViewById(R.id.swipe_reveal_pin_icon);
                ImageView unpin_icon = (ImageView) row.findViewById(R.id.swipe_reveal_unpin_icon);

                int dir = 0;
                if (dX > 0) {
                    dir = 1;
                } else if (dX < 0) {
                    dir = -1;
                }

                if (dir == 0) {
                    reset_swipe_visuals(row);
                    return;
                }

                if (dir > 0) {
                    reveal.setBackgroundResource(R.drawable.swipe_reveal_pin_bg);
                    if (pin_icon != null) { pin_icon.setVisibility(View.VISIBLE); }
                    if (unpin_icon != null) { unpin_icon.setVisibility(View.GONE); }
                } else {
                    reveal.setBackgroundResource(R.drawable.swipe_reveal_unpin_bg);
                    if (pin_icon != null) { pin_icon.setVisibility(View.GONE); }
                    if (unpin_icon != null) { unpin_icon.setVisibility(View.VISIBLE); }
                }

                // direction changed (or first frame of this swipe)? start both icons
                // from the calm idle look so no stale armed color/scale is left over.
                if (dir != last_swipe_dir) {
                    last_swipe_dir = dir;
                    swipe_armed = false;
                    set_icon_idle(pin_icon);
                    set_icon_idle(unpin_icon);
                }

                // has the swipe crossed the commit threshold for THIS direction?
                boolean armed = false;
                if (row.getWidth() > 0) {
                    float threshold = SWIPE_PIN_THRESHOLD;
                    if (dir < 0) {
                        threshold = SWIPE_UNPIN_THRESHOLD;
                    }
                    armed = (Math.abs(dX) >= (row.getWidth() * threshold));
                }

                // only animate on the actual crossing, not on every draw frame
                if (armed != swipe_armed) {
                    swipe_armed = armed;
                    ImageView active_icon = pin_icon;
                    if (dir < 0) {
                        active_icon = unpin_icon;
                    }
                    if (active_icon != null) {
                        int color = getResources().getColor(R.color.swipe_icon_idle);
                        float scale = 1.0f;
                        if (armed) {
                            scale = SWIPE_ICON_ARMED_SCALE;
                            if (dir > 0) {
                                color = getResources().getColor(R.color.swipe_pin_icon_armed);
                            } else {
                                color = getResources().getColor(R.color.swipe_unpin_icon_armed);
                            }
                        }
                        active_icon.setColorFilter(color);
                        active_icon.animate().scaleX(scale).scaleY(scale).setDuration(SWIPE_ICON_ANIM_MS).start();
                    }
                }
            }

            // calm idle look for a reveal icon: soft white, normal size.
            // also cancels a grow/shrink animation that might still be running.
            private void set_icon_idle(ImageView icon) {
                if (icon != null) {
                    icon.animate().cancel();
                    icon.setColorFilter(getResources().getColor(R.color.swipe_icon_idle));
                    icon.setScaleX(1.0f);
                    icon.setScaleY(1.0f);
                }
            }

            // put the row back to its normal look: card in place, reveal hidden
            private void reset_swipe_visuals(View row) {
                View card = swipe_card(row);
                if (card != null) {
                    card.setTranslationX(0f);
                }
                View reveal = row.findViewById(R.id.swipe_reveal);
                if (reveal != null) {
                    reveal.setBackground(null);
                }
                ImageView pin_icon = (ImageView) row.findViewById(R.id.swipe_reveal_pin_icon);
                set_icon_idle(pin_icon);
                if (pin_icon != null) { pin_icon.setVisibility(View.GONE); }
                ImageView unpin_icon = (ImageView) row.findViewById(R.id.swipe_reveal_unpin_icon);
                set_icon_idle(unpin_icon);
                if (unpin_icon != null) { unpin_icon.setVisibility(View.GONE); }
                last_swipe_dir = 0;
                swipe_armed = false;
            }
        };
        ItemTouchHelper itemTouchHelper = new ItemTouchHelper(simpleItemTouchCallback);
        itemTouchHelper.attachToRecyclerView(listingsView);

        return view1;
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState)
    {
        super.onActivityCreated(savedInstanceState);
        Log.i(TAG, "onActivityCreated");

        friend_list_fragment = this;
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState)
    {
        super.onViewCreated(view, savedInstanceState);
        Log.i(TAG, "onViewCreated");
    }

    @Override
    public void onAttach(Context context)
    {
        super.onAttach(context);
        Log.i(TAG, "onAttach(Context)");

        in_update_data = false;
    }

    @Override
    public void onAttach(Activity activity)
    {
        super.onAttach(activity);
        Log.i(TAG, "onAttach(Activity)");
    }

    synchronized void modify_friend(final CombinedFriendsAndConferences c, int is_friend)
    {
        // Log.i(TAG, "modify_friend");

        if (is_friend == COMBINED_IS_FRIEND)
        {
            final FriendList f = c.friend_item;

            if (f == null)
            {
                Log.i(TAG, "modify_friend:EE02:" + f+ " FRIEND is NULL, this should not happen!!");
                return;
            }

            try
            {
                if (f.is_relay == true)
                {
                    // do not update anything if this is a relay
                    return;
                }
            }
            catch (Exception e)
            {
                e.printStackTrace();
                Log.i(TAG, "modify_friend:EE01:" + e.getMessage());
            }

            // Log.i(TAG, "modify_friend:start");
            Runnable myRunnable = new Runnable()
            {
                @Override
                public void run()
                {
                    try
                    {
                        final FriendList f2 = (FriendList) orma.selectFromFriendList().
                                tox_public_key_stringEq(f.tox_public_key_string).
                                toList().get(0);

                        if (f2 != null)
                        {
                            FriendList n = (FriendList) com.zoffcc.applications.sorm.FriendList.deep_copy(f2);
                            CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                            cfac.is_friend = COMBINED_IS_FRIEND;
                            cfac.friend_item = n;
                            boolean found_friend = adapter.update_item(cfac, cfac.is_friend);
                            // Log.i(TAG, "modify_friend:found_friend=" + found_friend + " n=" + n);

                            if (!found_friend)
                            {
                                adapter.add_item(cfac);
                                // Log.i(TAG, "modify_friend:add_item");
                            }
                        }
                    }
                    catch (Exception e)
                    {
                        e.printStackTrace();
                    }
                }
            };

            try
            {
                if (main_handler_s != null)
                {
                    main_handler_s.post(myRunnable);
                }
            }
            catch (Exception e)
            {
                e.printStackTrace();
                Log.i(TAG, "modify_friend:EE1:" + e.getMessage());
            }
        }
        else if (is_friend == COMBINED_IS_GROUP)
        {
            final GroupDB cc = c.group_item;

            // Log.i(TAG, "modify_friend:start");
            Runnable myRunnable = new Runnable()
            {
                @Override
                public void run()
                {
                    try
                    {
                        // who_invited__tox_public_key_stringEq(cc.who_invited__tox_public_key_string).
                        // and().
                        final GroupDB conf2 = (GroupDB) orma.selectFromGroupDB().
                                group_identifierEq(cc.group_identifier.toLowerCase()).
                                toList().get(0);

                        if (conf2 != null)
                        {
                            GroupDB n = (GroupDB) GroupDB.deep_copy(conf2);
                            CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                            cfac.is_friend = COMBINED_IS_GROUP;
                            cfac.group_item = n;
                            boolean found_friend = adapter.update_item(cfac, cfac.is_friend);
                            // Log.i(TAG, "modify_friend:found_friend=" + found_friend + " n=" + n);

                            if (!found_friend)
                            {
                                adapter.add_item(cfac);
                                // Log.i(TAG, "modify_friend:add_item");
                            }
                        }
                    }
                    catch (Exception e)
                    {
                        e.printStackTrace();
                    }
                }
            };

            try
            {
                if (main_handler_s != null)
                {
                    main_handler_s.post(myRunnable);
                }
            }
            catch (Exception e)
            {
                e.printStackTrace();
                Log.i(TAG, "modify_friend:EE1:" + e.getMessage());
            }
        }
        else // is conference -----------------------------
        {
            final ConferenceDB cc = c.conference_item;

            // Log.i(TAG, "modify_friend:start");
            Runnable myRunnable = new Runnable()
            {
                @Override
                public void run()
                {
                    try
                    {
                        // who_invited__tox_public_key_stringEq(cc.who_invited__tox_public_key_string).
                        // and().
                        final ConferenceDB conf2 = (ConferenceDB) orma.selectFromConferenceDB().
                                conference_identifierEq(cc.conference_identifier).
                                toList().get(0);

                        if (conf2 != null)
                        {
                            ConferenceDB n = (ConferenceDB) ConferenceDB.deep_copy(conf2);
                            CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                            cfac.is_friend = COMBINED_IS_CONFERENCE;
                            cfac.conference_item = n;
                            boolean found_friend = adapter.update_item(cfac, cfac.is_friend);
                            // Log.i(TAG, "modify_friend:found_friend=" + found_friend + " n=" + n);

                            if (!found_friend)
                            {
                                adapter.add_item(cfac);
                                // Log.i(TAG, "modify_friend:add_item");
                            }
                        }
                    }
                    catch (Exception e)
                    {
                        // e.printStackTrace();
                    }
                }
            };

            try
            {
                if (main_handler_s != null)
                {
                    main_handler_s.post(myRunnable);
                }
            }
            catch (Exception e)
            {
                e.printStackTrace();
                Log.i(TAG, "modify_friend:EE1:" + e.getMessage());
            }
        }
    }

    @Override
    public void onStart()
    {
        super.onStart();
        Log.i(TAG, "onStart");
    }

    @Override
    public void onResume()
    {
        super.onResume();

        Log.i(TAG, "onResume");

        // reset friend update trigger timestamp
        add_all_friends_clear_last_trigger_ts = 0;

        try
        {
            FriendListHolder.remove_progress_dialog();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        try
        {
            ConferenceListHolder.remove_progress_dialog();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        try
        {
            GroupListHolder.remove_progress_dialog();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        Log.i(TAG, "onResume");

        try
        {
            boolean SORT_CORRECTLY = true;
            if (SORT_CORRECTLY != true)
            {
                try
                {
                    // reload friendlist
                    Log.i(TAG, "onResume:AA");
                    List<com.zoffcc.applications.sorm.FriendList> fl = orma.selectFromFriendList().
                            is_relayNotEq(true).
                            orderByTOX_CONNECTION_on_offDesc().
                            orderByNotification_silentAsc().
                            orderByLast_online_timestampDesc().
                            toList();

                    if (fl != null)
                    {
                        Log.i(TAG, "onResume:fl.size=" + fl.size());
                        if (fl.size() > 0)
                        {
                            int i = 0;
                            for (i = 0; i < fl.size(); i++)
                            {
                                FriendList n = (FriendList) com.zoffcc.applications.sorm.FriendList.deep_copy(fl.get(i));
                                final CombinedFriendsAndConferences cc = new CombinedFriendsAndConferences();
                                cc.is_friend = COMBINED_IS_FRIEND;
                                cc.friend_item = n;
                                modify_friend(cc, cc.is_friend);
                                // Log.i(TAG, "onResume:modify_friend:" + n);
                            }
                        }
                    }

                    // reload conferences
                    List<com.zoffcc.applications.sorm.ConferenceDB> confs = orma.selectFromConferenceDB().
                            orderByConference_activeDesc().
                            orderByNotification_silentAsc().
                            toList();

                    if (confs != null)
                    {
                        if (confs.size() > 0)
                        {
                            int i = 0;
                            for (i = 0; i < confs.size(); i++)
                            {
                                ConferenceDB n = (ConferenceDB) ConferenceDB.deep_copy(confs.get(i));
                                CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                                cfac.is_friend = COMBINED_IS_CONFERENCE;
                                cfac.conference_item = n;
                                modify_friend(cfac, cfac.is_friend);
                                // Log.i(TAG, "onResume:modify_friend:" + n);
                            }
                        }
                    }

                    // reload groups
                    List<com.zoffcc.applications.sorm.GroupDB> groups = orma.selectFromGroupDB().
                            orderByNotification_silentAsc().
                            toList();

                    if (groups != null)
                    {
                        if (groups.size() > 0)
                        {
                            int i = 0;
                            for (i = 0; i < groups.size(); i++)
                            {
                                GroupDB n = (GroupDB) GroupDB.deep_copy(groups.get(i));
                                CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                                cfac.is_friend = COMBINED_IS_GROUP;
                                cfac.group_item = n;
                                modify_friend(cfac, cfac.is_friend);
                                // Log.i(TAG, "onResume:modify_friend:" + n);
                            }
                        }
                    }


                    Log.i(TAG, "onResume:BB");
                }
                catch (Exception e)
                {
                    e.printStackTrace();
                }
            }
            else
            {
                add_all_friends_clear(0);
            }
        }
        catch (Exception ee)
        {
            ee.printStackTrace();

            try
            {
                // reload friendlist
                Log.i(TAG, "onResume:AA");
                List<com.zoffcc.applications.sorm.FriendList> fl = orma.selectFromFriendList().
                        is_relayNotEq(true).
                        orderByTOX_CONNECTION_on_offDesc().
                        orderByNotification_silentAsc().
                        orderByLast_online_timestampDesc().
                        toList();

                if (fl != null)
                {
                    Log.i(TAG, "onResume:fl.size=" + fl.size());
                    if (fl.size() > 0)
                    {
                        int i = 0;
                        for (i = 0; i < fl.size(); i++)
                        {
                            FriendList n = (FriendList) com.zoffcc.applications.sorm.FriendList.deep_copy(fl.get(i));
                            final CombinedFriendsAndConferences cc = new CombinedFriendsAndConferences();
                            cc.is_friend = COMBINED_IS_FRIEND;
                            cc.friend_item = n;
                            modify_friend(cc, cc.is_friend);
                            // Log.i(TAG, "onResume:modify_friend:" + n);
                        }
                    }
                }

                // reload conferences
                List<com.zoffcc.applications.sorm.ConferenceDB> confs = orma.selectFromConferenceDB().
                        orderByConference_activeDesc().
                        orderByNotification_silentAsc().
                        toList();

                if (confs != null)
                {
                    if (confs.size() > 0)
                    {
                        int i = 0;
                        for (i = 0; i < confs.size(); i++)
                        {
                            ConferenceDB n = (ConferenceDB) ConferenceDB.deep_copy(confs.get(i));
                            CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                            cfac.is_friend = COMBINED_IS_CONFERENCE;
                            cfac.conference_item = n;
                            modify_friend(cfac, cfac.is_friend);
                            // Log.i(TAG, "onResume:modify_friend:" + n);
                        }
                    }
                }

                // reload groups
                List<com.zoffcc.applications.sorm.GroupDB> groups = orma.selectFromGroupDB().
                        orderByNotification_silentAsc().
                        toList();

                if (groups != null)
                {
                    if (groups.size() > 0)
                    {
                        int i = 0;
                        for (i = 0; i < groups.size(); i++)
                        {
                            GroupDB n = (GroupDB) GroupDB.deep_copy(groups.get(i));
                            CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                            cfac.is_friend = COMBINED_IS_GROUP;
                            cfac.group_item = n;
                            modify_friend(cfac, cfac.is_friend);
                            // Log.i(TAG, "onResume:modify_friend:" + n);
                        }
                    }
                }

                Log.i(TAG, "onResume:BB");
            }
            catch (Exception e)
            {
                e.printStackTrace();
            }
        }

        friend_list_fragment = this;
    }

    // ---------------------------------------------------------------------------------------------
    // friend list rebuild
    //
    // all DB work runs on ONE background thread (friendlist_rebuild_executor). the UI thread only
    // gets the finished list and applies it with one keyed diff. before this, the whole rebuild
    // (6 list queries + 1-2 unread "count()" per friend/conference/group) ran on the UI thread.
    //
    // rebuild requests are coalesced: while a rebuild is already scheduled, more requests are
    // dropped (the scheduled one reads fresh data when it runs). there is at most one rebuild per
    // INTERVAL_ADD_ALL_FRIENDS_CLEAR_MS, and a request is never lost (it is scheduled for the end
    // of the interval). before this, every throttled request started its own sleeping thread.
    // ---------------------------------------------------------------------------------------------
    private static final java.util.concurrent.ScheduledExecutorService friendlist_rebuild_executor =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "friendlist_rebuild");
                t.setDaemon(true);
                return t;
            });
    private static final java.util.concurrent.atomic.AtomicBoolean friendlist_rebuild_scheduled =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    void add_all_friends_clear_real(final int delay)
    {
        // run now (well, after "delay" ms), without the throttle
        try
        {
            friendlist_rebuild_executor.schedule(() -> rebuild_friendlist_now(), Math.max(0, delay),
                                                 java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        catch (Exception e)
        {
            Log.i(TAG, "add_all_friends_clear_real:EE:" + e.getMessage());
            e.printStackTrace();
        }
    }

    void add_all_friends_clear(final int delay)
    {
        if (!friendlist_rebuild_scheduled.compareAndSet(false, true))
        {
            // a rebuild is already pending. it has not started yet, so it will pick up this change too.
            return;
        }

        long wait_ms = (add_all_friends_clear_last_trigger_ts + INTERVAL_ADD_ALL_FRIENDS_CLEAR_MS) -
                       System.currentTimeMillis();
        if ((wait_ms < 0) || (wait_ms > INTERVAL_ADD_ALL_FRIENDS_CLEAR_MS))
        {
            wait_ms = 0;
        }
        wait_ms = Math.max(wait_ms, delay);

        try
        {
            friendlist_rebuild_executor.schedule(() -> {
                // clear the flag BEFORE reading the DB, so changes made while we run schedule another rebuild
                friendlist_rebuild_scheduled.set(false);
                add_all_friends_clear_last_trigger_ts = System.currentTimeMillis();
                rebuild_friendlist_now();
            }, wait_ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        catch (Exception e)
        {
            friendlist_rebuild_scheduled.set(false);
            Log.i(TAG, "add_all_friends_clear:EE:" + e.getMessage());
            e.printStackTrace();
        }
    }

    // runs on friendlist_rebuild_executor (never on the UI thread)
    private void rebuild_friendlist_now()
    {
        try
        {
            semaphore_friendlist_ui_01.acquire();
        }
        catch (InterruptedException e)
        {
            return;
        }

        boolean posted = false;
        try
        {
            final List<CombinedFriendsAndConferences> new_items = build_friendlist_items();
            final Runnable apply_on_ui = () -> {
                try
                {
                    // keyed bulk update: keep the old rows on screen while the new list
                    // is applied, then one minimal diff (no full wipe -> clicks survive)
                    adapter.begin_bulk_update();
                    try
                    {
                        adapter.clear_items(); // clears friends AND conferences!!
                        for (CombinedFriendsAndConferences cfac : new_items)
                        {
                            adapter.add_item(cfac);
                        }
                        // ===== SORT: pinned items to the top =====
                        adapter.sort_items();
                    }
                    finally
                    {
                        // also closes the bulk window if applying failed
                        // (idempotent: without a begin snapshot it falls back to a full refresh)
                        adapter.end_bulk_update();
                    }
                }
                catch (Exception e)
                {
                    e.printStackTrace();
                }
                finally
                {
                    semaphore_friendlist_ui_01.release();
                }
            };

            if (main_handler_s != null)
            {
                posted = main_handler_s.post(apply_on_ui);
            }
        }
        catch (Exception e)
        {
            Log.i(TAG, "rebuild_friendlist_now:EE:" + e.getMessage());
            e.printStackTrace();
        }
        finally
        {
            if (!posted)
            {
                semaphore_friendlist_ui_01.release();
            }
        }
    }

    // builds the friend list in display order (before the pinned-first sort). DB access, no UI access.
    private static List<CombinedFriendsAndConferences> build_friendlist_items()
    {
        final List<CombinedFriendsAndConferences> items = new ArrayList<>();
        final long now = System.currentTimeMillis();

        // ---- bulk lookups: 3 grouped counts + 1 relay query, instead of per-row queries ----
        final java.util.Map<String, Integer> unread_friends = FriendListPrecompute.unread_counts("Message",
                                                                                                 "tox_friendpubkey");
        final java.util.Map<String, Integer> unread_confs = FriendListPrecompute.unread_counts("ConferenceMessage",
                                                                                               "conference_identifier");
        final java.util.Map<String, Integer> unread_groups = FriendListPrecompute.unread_counts("GroupMessage",
                                                                                                "group_identifier");
        final java.util.Map<String, String> relays = FriendListPrecompute.relay_map();

        // ------------- friends that were added recently first -------------
        List<FriendList> fl_recent = null;
        try
        {
            fl_recent = orma.selectFromFriendList().
                    is_relayNotEq(true).
                    added_timestampGt(now - ONE_HOUR_IN_MS).
                    orderByTOX_CONNECTION_on_offDesc().
                    orderByNotification_silentAsc().
                    orderByLast_online_timestampDesc().
                    toList();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        // ------------- all other friends (one query, split by "has new messages" below) -------------
        List<FriendList> fl_rest = null;
        try
        {
            fl_rest = orma.selectFromFriendList().
                    is_relayNotEq(true).
                    added_timestampLe(now - ONE_HOUR_IN_MS).
                    orderByTOX_CONNECTION_on_offDesc().
                    orderByNotification_silentAsc().
                    orderByLast_online_timestampDesc().
                    toList();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        List<ConferenceDB> confs = null;
        try
        {
            confs = orma.selectFromConferenceDB().
                    orderByConference_activeDesc().
                    orderByNotification_silentAsc().
                    toList();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        List<GroupDB> groups = null;
        try
        {
            groups = orma.selectFromGroupDB().
                    orderByNotification_silentAsc().
                    toList();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        // ---- same order as before: recent friends, then everything with new messages
        //      (friends, conferences, groups), then everything without new messages ----
        if (fl_recent != null)
        {
            for (FriendList f : fl_recent)
            {
                items.add(friend_item(f, unread_friends, relays));
            }
        }

        final List<CombinedFriendsAndConferences> rest_friends_new = new ArrayList<>();
        final List<CombinedFriendsAndConferences> rest_friends_old = new ArrayList<>();
        if (fl_rest != null)
        {
            for (FriendList f : fl_rest)
            {
                final CombinedFriendsAndConferences cfac = friend_item(f, unread_friends, relays);
                if (cfac.unread_count > 0)
                {
                    rest_friends_new.add(cfac);
                }
                else
                {
                    rest_friends_old.add(cfac);
                }
            }
        }

        final List<CombinedFriendsAndConferences> confs_new = new ArrayList<>();
        final List<CombinedFriendsAndConferences> confs_old = new ArrayList<>();
        if (confs != null)
        {
            for (ConferenceDB c : confs)
            {
                final CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                cfac.is_friend = COMBINED_IS_CONFERENCE;
                cfac.conference_item = (ConferenceDB) ConferenceDB.deep_copy(c);
                cfac.precomputed = (unread_confs != null);
                cfac.unread_count = (cfac.precomputed) ? FriendListPrecompute.count_or_zero(unread_confs,
                                                                                           c.conference_identifier)
                                                       : count_conference_unread(c.conference_identifier);
                ((cfac.unread_count > 0) ? confs_new : confs_old).add(cfac);
            }
        }

        final List<CombinedFriendsAndConferences> groups_new = new ArrayList<>();
        final List<CombinedFriendsAndConferences> groups_old = new ArrayList<>();
        if (groups != null)
        {
            for (GroupDB g : groups)
            {
                final CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
                cfac.is_friend = COMBINED_IS_GROUP;
                cfac.group_item = (GroupDB) GroupDB.deep_copy(g);
                final String gid = (g.group_identifier == null) ? null : g.group_identifier.toLowerCase();
                cfac.precomputed = (unread_groups != null);
                cfac.unread_count = (cfac.precomputed) ? FriendListPrecompute.count_or_zero(unread_groups, gid)
                                                       : count_group_unread(gid);
                ((cfac.unread_count > 0) ? groups_new : groups_old).add(cfac);
            }
        }

        items.addAll(rest_friends_new);
        items.addAll(confs_new);
        items.addAll(groups_new);
        items.addAll(rest_friends_old);
        items.addAll(confs_old);
        items.addAll(groups_old);

        return items;
    }

    private static CombinedFriendsAndConferences friend_item(final FriendList f,
                                                             final java.util.Map<String, Integer> unread_friends,
                                                             final java.util.Map<String, String> relays)
    {
        final CombinedFriendsAndConferences cfac = new CombinedFriendsAndConferences();
        cfac.is_friend = COMBINED_IS_FRIEND;
        cfac.friend_item = (FriendList) FriendList.deep_copy(f);
        cfac.precomputed = (unread_friends != null) && (relays != null);
        if (cfac.precomputed)
        {
            cfac.unread_count = FriendListPrecompute.count_or_zero(unread_friends, f.tox_public_key_string);
            cfac.relay_pubkey = relays.get(f.tox_public_key_string);
        }
        else
        {
            cfac.unread_count = count_friend_unread(f.tox_public_key_string);
        }
        return cfac;
    }

    // per-row fallbacks, only used if a bulk query failed
    private static int count_friend_unread(final String pubkey)
    {
        try
        {
            return orma.selectFromMessage().tox_friendpubkeyEq(pubkey).is_newEq(true).count();
        }
        catch (Exception e)
        {
            return 0;
        }
    }

    private static int count_conference_unread(final String conference_identifier)
    {
        try
        {
            return orma.selectFromConferenceMessage().conference_identifierEq(conference_identifier).is_newEq(
                    true).count();
        }
        catch (Exception e)
        {
            return 0;
        }
    }

    private static int count_group_unread(final String group_identifier_lowercase)
    {
        try
        {
            return orma.selectFromGroupMessage().group_identifierEq(group_identifier_lowercase).is_newEq(true).count();
        }
        catch (Exception e)
        {
            return 0;
        }
    }

    // name is confusing, just update all friends!! already set to offline in DB
    public void set_all_friends_to_offline()
    {
        // Log.i(TAG, "set_all_friends_to_offline");
        add_all_friends_clear(0);
    }
}

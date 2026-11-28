/**
 * [TRIfA-Suite] Controller for the Telegram-style single chat header that the
 * 1:1, conference and NGC group screens share (layout generated from one
 * template, see the comment at the top of each chat layout's toolbar).
 *
 * Owns only header *presentation*:
 *  - subtitle line (online / last seen / member info) and the "typing..." swap
 *  - the overflow (more) menu, built from entries the activity registers
 *  - search mode: the bar is replaced by the search field; back closes it
 *
 * All actions (calls, gallery, filters, info) stay in the activities; they are
 * passed in as Runnables so no business logic moves here.
 */
package com.zoffcc.applications.trifa;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import androidx.appcompat.widget.PopupMenu;
import androidx.appcompat.widget.SearchView;

public final class ChatHeader
{
    private static final class Entry
    {
        final String title;
        final Runnable action;

        Entry(String title, Runnable action)
        {
            this.title = title;
            this.action = action;
        }
    }

    public interface TitleProvider
    {
        String title();
    }

    private static final class DynamicEntry
    {
        final TitleProvider title;
        final Runnable action;

        DynamicEntry(TitleProvider title, Runnable action)
        {
            this.title = title;
            this.action = action;
        }
    }

    private final Activity activity;
    private final View bar;
    private final View search_bar;
    private final SearchView search_view;
    private final TextView subtitle;
    private final TextView typing;
    private final List<Object> entries = new ArrayList<>();

    public ChatHeader(Activity a, SearchView sv)
    {
        activity = a;
        search_view = sv;
        bar = a.findViewById(R.id.ml_container_001);
        search_bar = a.findViewById(R.id.ml_header_search_bar);
        subtitle = a.findViewById(R.id.ml_header_subtitle);
        typing = a.findViewById(R.id.ml_friend_typing);

        // "typing..." temporarily replaces the status line, like Telegram.
        // The typing callbacks elsewhere only set/clear this view's text.
        if (typing != null)
        {
            typing.addTextChangedListener(new TextWatcher()
            {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after)
                {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count)
                {
                }

                @Override
                public void afterTextChanged(Editable s)
                {
                    apply_typing_state();
                }
            });
        }

        final View more = a.findViewById(R.id.ml_header_more);
        if (more != null)
        {
            more.setOnClickListener(new View.OnClickListener()
            {
                @Override
                public void onClick(View v)
                {
                    show_menu(v);
                }
            });
        }
    }

    public ImageView avatar()
    {
        return activity.findViewById(R.id.ml_header_avatar);
    }

    /** tap on avatar/name, e.g. open the contact or group info */
    public void set_on_profile_click(final Runnable r)
    {
        final View profile = activity.findViewById(R.id.ml_header_profile);
        if (profile != null)
        {
            profile.setOnClickListener(new View.OnClickListener()
            {
                @Override
                public void onClick(View v)
                {
                    r.run();
                }
            });
        }
    }

    public void add_menu(int title_res, Runnable action)
    {
        entries.add(new Entry(activity.getString(title_res), action));
    }

    /** an entry whose title is decided when the menu opens (toggles) */
    public void add_menu(TitleProvider title, Runnable action)
    {
        entries.add(new DynamicEntry(title, action));
    }

    public void add_search_menu_entry()
    {
        add_menu(R.string.tg_menu_search, new Runnable()
        {
            @Override
            public void run()
            {
                open_search();
            }
        });
    }

    /** status line under the name; null or empty hides it */
    public void set_subtitle(CharSequence text, boolean highlight)
    {
        if (subtitle == null)
        {
            return;
        }
        subtitle.setText(text == null ? "" : text);
        subtitle.setTextColor(activity.getResources().getColor(
                highlight ? R.color.tg_on_header : R.color.tg_on_header_secondary));
        apply_typing_state();
    }

    private void apply_typing_state()
    {
        final boolean is_typing = (typing != null) && (typing.getText() != null) && (typing.getText().length() > 0);
        if (typing != null)
        {
            typing.setVisibility(is_typing ? View.VISIBLE : View.GONE);
        }
        if (subtitle != null)
        {
            final boolean has_status = (subtitle.getText() != null) && (subtitle.getText().length() > 0);
            subtitle.setVisibility((!is_typing && has_status) ? View.VISIBLE : View.GONE);
        }
    }

    private void show_menu(View anchor)
    {
        final PopupMenu menu = new PopupMenu(activity, anchor);
        final List<Runnable> actions = new ArrayList<>();
        for (Object o : entries)
        {
            final String title;
            final Runnable action;
            if (o instanceof Entry)
            {
                title = ((Entry) o).title;
                action = ((Entry) o).action;
            }
            else
            {
                title = ((DynamicEntry) o).title.title();
                action = ((DynamicEntry) o).action;
            }
            menu.getMenu().add(Menu.NONE, actions.size(), actions.size(), title);
            actions.add(action);
        }
        menu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener()
        {
            @Override
            public boolean onMenuItemClick(android.view.MenuItem item)
            {
                final int i = item.getItemId();
                if ((i >= 0) && (i < actions.size()))
                {
                    actions.get(i).run();
                    return true;
                }
                return false;
            }
        });
        menu.show();
    }

    public boolean is_search_open()
    {
        return (search_bar != null) && (search_bar.getVisibility() == View.VISIBLE);
    }

    public void open_search()
    {
        if ((search_bar == null) || (search_view == null))
        {
            return;
        }
        bar.setVisibility(View.GONE);
        search_bar.setVisibility(View.VISIBLE);
        search_view.setIconified(false);
        search_view.requestFocus();
        try
        {
            final InputMethodManager imm = (InputMethodManager) activity.getSystemService(
                    Activity.INPUT_METHOD_SERVICE);
            final View field = search_view.findViewById(androidx.appcompat.R.id.search_src_text);
            if ((imm != null) && (field != null))
            {
                field.requestFocus();
                imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
            }
        }
        catch (Exception ignored)
        {
        }
    }

    /**
     * Leaves search mode and resets the query (the activity's query listener
     * restores the full message list on an empty query).
     *
     * @return true if search was open, so a back press was consumed
     */
    public boolean close_search()
    {
        if (!is_search_open())
        {
            return false;
        }
        try
        {
            search_view.setQuery("", false);
            search_view.clearFocus();
            final InputMethodManager imm = (InputMethodManager) activity.getSystemService(
                    Activity.INPUT_METHOD_SERVICE);
            if (imm != null)
            {
                imm.hideSoftInputFromWindow(search_view.getWindowToken(), 0);
            }
        }
        catch (Exception ignored)
        {
        }
        search_bar.setVisibility(View.GONE);
        bar.setVisibility(View.VISIBLE);
        // hand focus back to the message input, otherwise it jumps to the
        // first message row and paints a focus highlight over it
        final View input = activity.findViewById(R.id.ml_new_message);
        if (input != null)
        {
            input.requestFocus();
        }
        return true;
    }
}

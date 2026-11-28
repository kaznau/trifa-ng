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

import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;

import com.zoffcc.applications.logging.Logging;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import androidx.appcompat.app.AppCompatActivity;

import static com.zoffcc.applications.trifa.HelperGeneric.dp2px;
import static com.zoffcc.applications.trifa.HelperGeneric.get_trifa_build_str;
import static com.zoffcc.applications.trifa.MainActivity.main_activity_s;

public class Aboutpage extends AppCompatActivity implements Logging.AsyncResponse
{
    private static final String TAG = "trifa.Aboutpage";
    ProgressDialog progressDialog2 = null;

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        // [TRIfA-Suite] native "Pine" About screen (was the generic about-page
        // library layout). Same information and the same links.
        setContentView(R.layout.activity_about_tg);
        try
        {
            final androidx.appcompat.widget.Toolbar toolbar = findViewById(R.id.toolbar);
            setSupportActionBar(toolbar);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.title_activity_aboutpage);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        String abis = "??";
        try
        {
            abis = Build.SUPPORTED_ABIS[0];
        }
        catch (Exception e)
        {
            try
            {
                abis = Build.CPU_ABI;
            }
            catch (Exception e2)
            {
            }
        }

        try
        {
            ((android.widget.TextView) findViewById(R.id.about_version_chip)).setText(
                    getString(R.string.Aboutpage_5b) + " " + MainActivity.versionName);

            final android.widget.LinearLayout build = findViewById(R.id.about_build_card);
            add_row(build, getString(R.string.tg_about_build), get_trifa_build_str(), null);
            add_row(build, getString(R.string.tg_about_build_type), BuildConfig.BUILD_TYPE, null);
            add_row(build, getString(R.string.tg_about_trifa_commit), BuildConfig.GitHash,
                    "https://github.com/zoff99/ToxAndroidRefImpl/commit/" + BuildConfig.GitHash);
            add_row(build, getString(R.string.tg_about_jni_commit), MainActivity.getNativeLibGITHASH(),
                    "https://github.com/zoff99/ToxAndroidRefImpl/commit/" + MainActivity.getNativeLibGITHASH());
            add_row(build, getString(R.string.tg_about_toxcore_commit), MainActivity.getNativeLibTOXGITHASH(),
                    "https://github.com/zoff99/c-toxcore/commit/" + MainActivity.getNativeLibTOXGITHASH());
            add_row(build, getString(R.string.tg_about_android_api), "" + Build.VERSION.SDK_INT, null);
            add_row(build, getString(R.string.tg_about_cpu_abi), abis, null);

            final android.widget.LinearLayout links = findViewById(R.id.about_links_card);
            add_row(links, getString(R.string.tg_about_website), "github.com/zoff99/ToxAndroidRefImpl",
                    "https://github.com/zoff99/ToxAndroidRefImpl/blob/zoff99/dev003/README.md");
            add_row(links, getString(R.string.Aboutpage_6), "tox.zoff.cc", "https://tox.zoff.cc");

            final android.widget.LinearLayout libs = findViewById(R.id.about_libs_card);
            for (String[] l : USED_LIBS)
            {
                add_row(libs, l[0], l[1].replaceFirst("^https?://", ""), l[1]);
            }
        }
        catch (Exception e)
        {
            e.printStackTrace();
            Log.i(TAG, "onCreate:EE1:" + e.getMessage());
        }
    }

    // [TRIfA-Suite] open-source libraries shown on the About screen
    private static final String[][] USED_LIBS = {
            {"com.mikepenz:materialdrawer", "https://github.com/mikepenz/MaterialDrawer"},
            {"com.mikepenz:google-material-typeface", "https://github.com/mikepenz/Android-Iconics"},
            {"com.mikepenz:fontawesome-typeface", "https://github.com/mikepenz/Android-Iconics"},
            {"com.mikepenz:material-design-iconic-typeface", "https://github.com/mikepenz/Android-Iconics"},
            {"com.google.zxing:core", "https://github.com/zxing/zxing"},
            {"com.github.piasy:rxandroidaudio", "https://github.com/Piasy/RxAndroidAudio"},
            {"com.daimajia.swipelayout:library", "https://github.com/daimajia/AndroidSwipeLayout"},
            {"com.github.zoff99:pkgs_guardianprojectIOCipher", "https://github.com/zoff99/pkgs_guardianprojectIOCipher"},
            {"com.github.zoff99:pkgs_zoffccAndroidJDBC", "https://github.com/zoff99/pkgs_zoffccAndroidJDBC"},
            {"com.github.zoff99:pkgs_hotchemiPermissionsdispatcher", "https://github.com/zoff99/pkgs_hotchemiPermissionsdispatcher"},
            {"com.github.angads25:filepicker", "https://github.com/Angads25/android-filepicker"},
            {"io.github.l4digital:fastscroll", "https://github.com/L4Digital/FastScroll"},
            {"com.vanniktech:emoji-google", "https://github.com/vanniktech/Emoji"},
            {"com.github.bumptech.glide:glide", "https://github.com/bumptech/glide"},
            {"com.github.zoff99:pkgs_ToxAndroidRefImpl", "https://github.com/zoff99/pkgs_ToxAndroidRefImpl"},
            {"info.guardianproject.netcipher", "https://github.com/guardianproject/NetCipher"},
            {"com.google.code.gson", "https://github.com/google/gson"},
            {"com.github.medyo:android-about-page", "https://github.com/medyo/android-about-page"},
            {"de.hdodenhof:circleimageview", "https://github.com/hdodenhof/CircleImageView"},
            {"me.zhanghai.android.patternlock:library", "https://github.com/zhanghai/PatternLock"},
            {"com.github.zoff99:pkgs_armchaAutoLinkTextView", "https://github.com/zoff99/pkgs_armchaAutoLinkTextView"},
            {"com.squareup.okhttp3", "https://github.com/square/okhttp"},
            {"com.daimajia.numberprogressbar", "https://github.com/daimajia/NumberProgressBar"},
            {"com.github.lawloretienne:discreteslider", "https://github.com/lawloretienne/DiscreteSlider"},
            {"com.github.YarikSOffice:lingver", "https://github.com/YarikSOffice/lingver"},
            {"id.zelory:compressor", "https://github.com/zetbaitsu/Compressor"}
    };

    @Override
    public boolean onSupportNavigateUp()
    {
        finish();
        return true;
    }

    /**
     * [TRIfA-Suite] one two-line row in a card. With a url the row opens it and
     * the value is shown in the accent colour.
     */
    private void add_row(android.widget.LinearLayout card, String primary, String secondary, final String url)
    {
        final View row = getLayoutInflater().inflate(R.layout.tg_info_row, card, false);
        ((android.widget.TextView) row.findViewById(R.id.row_primary)).setText(primary);
        final android.widget.TextView sec = row.findViewById(R.id.row_secondary);
        sec.setText((secondary != null) ? secondary : "");
        if (url != null)
        {
            sec.setTextColor(getResources().getColor(R.color.tg_accent));
            row.setOnClickListener(new View.OnClickListener()
            {
                @Override
                public void onClick(View v)
                {
                    try
                    {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    }
                    catch (Exception e)
                    {
                        e.printStackTrace();
                    }
                }
            });
        }
        else
        {
            row.setBackground(null);
        }
        card.addView(row);
    }

    @Override
    public void processFinish(String output_part1)
    {
        String output = output_part1 + System.getProperty("line.separator") + System.getProperty("line.separator") +
                        "LastStackTrace:" + System.getProperty("line.separator") +
                        MainApplication.last_stack_trace_as_string;
        MainApplication.last_stack_trace_as_string = ""; // reset last stacktrace

        // String DATA_DEBUG_DIR = new File(getExternalFilesDir(null).getAbsolutePath() + "/crashes").toString();
        String DATA_DEBUG_DIR = new File(Environment.getExternalStorageDirectory().getAbsolutePath() +
                                         "/trifa/crashes").toString();

        String date = new SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.GERMAN).format(new Date());
        String full_file_name = DATA_DEBUG_DIR + "/crash_" + date + ".txt";
        String full_file_name_suppl = DATA_DEBUG_DIR + "/crash_single.txt";
        String feedback_text = "If there is no file attached, please attach:\n" + full_file_name +
                               "\nto this email.";

        Logging.writeToFile(output, Aboutpage.this, full_file_name);

        try
        {
            new Handler().post(new Runnable()
            {
                @Override
                public void run()
                {
                    progressDialog2.dismiss();
                }
            });
        }
        catch (Exception ee)
        {
        }

        main_activity_s.sendEmailWithAttachment(this, "feedback@zanavi.cc", getString(R.string.Aboutpage_0) + " (a:" +
                                                                            android.os.Build.VERSION.SDK + ")",
                                                feedback_text, full_file_name,
                                                full_file_name_suppl);
    }
}

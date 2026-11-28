package com.zoffcc.applications.trifa.geo

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.zoffcc.applications.trifa.MapActivity
import com.zoffcc.applications.trifa.R
import com.zoffcc.applications.trifa.geoloc.GeoPosition
import java.util.Locale

/**
 * [TRIfA-Suite] Location inside a 1:1 chat.
 *
 * The live-location engine (GeoShareEngine, LocationShareService, MapActivity)
 * already existed but was only reachable from the side drawer. This puts it
 * where people expect it, in the conversation:
 *
 *  - paperclip -> "Photo or file" / "Location" sheet
 *  - "Location" sheet for this contact:
 *      * Send my current location: one ordinary text message with an
 *        OpenStreetMap link, readable by every Tox client (one-off, nothing
 *        keeps running)
 *      * Share live location: the existing per-contact policy switch plus the
 *        existing foreground service (opt-in, visible notification, stop any time)
 *      * Open map / See <name> on the map
 *  - a banner under the chat header while either side shares live location
 *
 * No protocol change: live fixes still travel as the existing lossless packet,
 * so nothing changes for other clients.
 */
object ChatLocation {

    private const val TAG = "trifa.ChatLocation"
    const val RC_LOCATION = 7311
    private const val FIX_TIMEOUT_MS = 15_000L
    private const val FRESH_LAST_KNOWN_MS = 2 * 60_000L

    /** A friend fix older than this is not advertised in the chat banner. */
    private const val BANNER_MAX_AGE_MS = 30 * 60_000L

    /** Action waiting for the permission dialog. */
    private var pendingAfterPermission: (() -> Unit)? = null

    fun interface TextSender {
        fun send(text: String)
    }

    // ------------------------------------------------------------------
    // attach sheet
    // ------------------------------------------------------------------

    @JvmStatic
    fun showAttachSheet(
        activity: Activity,
        onPhotoOrFile: Runnable,
        friendPubkey: String,
        friendName: String,
        sender: TextSender,
    ) {
        val dialog = BottomSheetDialog(activity)
        val content = sheetContainer(activity)
        content.addView(sheetTitle(activity, activity.getString(R.string.tg_attach_title)))
        content.addView(
            actionRow(
                activity, R.drawable.ic_sheet_file,
                activity.getString(R.string.tg_attach_file),
                activity.getString(R.string.tg_attach_file_sub),
            ) {
                dialog.dismiss()
                onPhotoOrFile.run()
            },
        )
        content.addView(
            actionRow(
                activity, R.drawable.ic_tg_location,
                activity.getString(R.string.tg_attach_location),
                activity.getString(R.string.tg_attach_location_sub),
            ) {
                dialog.dismiss()
                showLocationSheet(activity, friendPubkey, friendName, sender)
            },
        )
        show(dialog, content)
    }

    // ------------------------------------------------------------------
    // location sheet
    // ------------------------------------------------------------------

    @JvmStatic
    fun showLocationSheet(activity: Activity, friendPubkey: String, friendName: String, sender: TextSender) {
        GeoShareEngine.init(activity)
        val dialog = BottomSheetDialog(activity)
        val content = sheetContainer(activity)
        content.addView(sheetTitle(activity, activity.getString(R.string.tg_loc_title)))

        // 1) one-off: current position as a normal message
        lateinit var sendRow: View
        sendRow = actionRow(
            activity, R.drawable.ic_tg_location,
            activity.getString(R.string.tg_loc_send_now),
            activity.getString(R.string.tg_loc_send_now_sub),
        ) {
            withPermission(activity) {
                setRowBusy(sendRow, true, activity.getString(R.string.tg_loc_getting_fix))
                currentFix(activity) { location ->
                    setRowBusy(sendRow, false, activity.getString(R.string.tg_loc_send_now_sub))
                    if (location == null) {
                        toast(activity, activity.getString(R.string.tg_loc_no_fix))
                    } else {
                        sender.send(locationMessage(activity, location))
                        dialog.dismiss()
                    }
                }
            }
        }
        content.addView(sendRow)

        // 2) live: the existing per-contact policy + foreground service
        content.addView(liveRow(activity, friendPubkey, friendName))

        // 3) map
        val theirFix = GeoShareEngine.store().latest(friendPubkey)
        val mapLabel = if (theirFix != null) {
            activity.getString(R.string.tg_loc_see_on_map, friendName)
        } else {
            activity.getString(R.string.tg_loc_open_map)
        }
        val mapSub = if (theirFix != null) {
            activity.getString(R.string.tg_loc_updated, age(activity, theirFix.timestampMillis))
        } else {
            activity.getString(R.string.tg_loc_open_map_sub)
        }
        content.addView(
            actionRow(activity, R.drawable.ic_sheet_map, mapLabel, mapSub) {
                dialog.dismiss()
                openMap(activity, friendPubkey)
            },
        )

        content.addView(note(activity, activity.getString(R.string.tg_loc_privacy_note)))
        show(dialog, content)
    }

    private fun liveRow(activity: Activity, friendPubkey: String, friendName: String): View {
        val policy = GeoShareEngine.policy()
        val row = baseRow(activity)
        row.addView(iconDisc(activity, R.drawable.ic_sheet_live))
        val texts = textColumn(
            activity,
            activity.getString(R.string.tg_loc_live, friendName),
            activity.getString(R.string.tg_loc_live_sub),
        )
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val toggle = SwitchCompat(activity).apply {
            isChecked = policy.isSharingEnabled(friendPubkey)
            contentDescription = activity.getString(R.string.tg_loc_live, friendName)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(color(activity, R.color.tg_accent), color(activity, R.color.tg_badge_muted)),
            )
        }
        toggle.setOnCheckedChangeListener { button, checked ->
            if (checked && !LocationShareService.hasLocationPermission(activity)) {
                button.isChecked = false
                withPermission(activity) { setLive(activity, friendPubkey, true) }
                return@setOnCheckedChangeListener
            }
            setLive(activity, friendPubkey, checked)
        }
        row.addView(toggle)
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        return row
    }

    @JvmStatic
    fun setLive(context: Context, friendPubkey: String, enabled: Boolean) {
        GeoShareEngine.init(context)
        val policy = GeoShareEngine.policy()
        policy.setSharingEnabled(friendPubkey, enabled)
        GeoShareEngine.notifySharePolicyChanged()
        if (policy.enabledFriends().isEmpty()) {
            LocationShareService.stop(context)
        } else {
            LocationShareService.start(context)
        }
    }

    @JvmStatic
    fun openMap(activity: Activity, friendPubkey: String?) {
        val intent = Intent(activity, MapActivity::class.java)
        if (friendPubkey != null) intent.putExtra(MapActivity.EXTRA_FOCUS_PUBKEY, friendPubkey)
        activity.startActivity(intent)
    }

    // ------------------------------------------------------------------
    // banner under the chat header
    // ------------------------------------------------------------------

    /**
     * Keeps the banner in sync while the chat is visible.
     * Call [attach] from onResume and [detach] from onPause.
     */
    class Banner(
        private val activity: Activity,
        private val root: View,
        private val friendPubkey: String,
        private val friendName: String,
    ) : GeoShareEngine.GeoListener {

        private val icon: ImageView = root.findViewById(R.id.tg_loc_banner_icon)
        private val title: TextView = root.findViewById(R.id.tg_loc_banner_title)
        private val sub: TextView = root.findViewById(R.id.tg_loc_banner_sub)
        private val stop: TextView = root.findViewById(R.id.tg_loc_banner_stop)
        private val ticker = Handler(Looper.getMainLooper())
        private val tick = object : Runnable {
            override fun run() {
                refresh()
                ticker.postDelayed(this, 30_000L)
            }
        }

        fun attach() {
            GeoShareEngine.init(activity)
            GeoShareEngine.addListener(this)
            root.setOnClickListener { openMap(activity, friendPubkey) }
            stop.setOnClickListener {
                setLive(activity, friendPubkey, false)
                refresh()
                toast(activity, activity.getString(R.string.tg_loc_stopped, friendName))
            }
            ticker.removeCallbacks(tick)
            tick.run()
        }

        fun detach() {
            GeoShareEngine.removeListener(this)
            ticker.removeCallbacks(tick)
        }

        fun refresh() {
            val sharing = try {
                GeoShareEngine.policy().isSharingEnabled(friendPubkey)
            } catch (e: Exception) {
                false
            }
            val theirs = GeoShareEngine.store().latest(friendPubkey)
                ?.takeIf { System.currentTimeMillis() - it.timestampMillis < BANNER_MAX_AGE_MS }

            if (!sharing && theirs == null) {
                root.visibility = View.GONE
                return
            }
            root.visibility = View.VISIBLE
            icon.setImageResource(R.drawable.ic_tg_location)
            when {
                sharing && theirs != null -> {
                    title.text = activity.getString(R.string.tg_loc_banner_both)
                    sub.text = activity.getString(R.string.tg_loc_banner_their_age, friendName, age(activity, theirs.timestampMillis))
                }
                sharing -> {
                    title.text = activity.getString(R.string.tg_loc_banner_mine)
                    sub.text = activity.getString(R.string.tg_loc_banner_mine_sub, friendName)
                }
                else -> {
                    title.text = activity.getString(R.string.tg_loc_banner_theirs, friendName)
                    sub.text = activity.getString(R.string.tg_loc_updated, age(activity, theirs!!.timestampMillis)) +
                        distanceSuffix(activity, theirs)
                }
            }
            stop.visibility = if (sharing) View.VISIBLE else View.GONE
            root.contentDescription = title.text.toString() + ". " + sub.text
        }

        override fun onFriendFix(friendPubkey: String, position: GeoPosition) {
            if (friendPubkey == this.friendPubkey) activity.runOnUiThread { refresh() }
        }

        override fun onOwnFix(position: GeoPosition) {}

        override fun onSharePolicyChanged() {
            activity.runOnUiThread { refresh() }
        }
    }

    // ------------------------------------------------------------------
    // permission
    // ------------------------------------------------------------------

    private fun withPermission(activity: Activity, action: () -> Unit) {
        if (LocationShareService.hasLocationPermission(activity)) {
            action()
            return
        }
        pendingAfterPermission = action
        ActivityCompat.requestPermissions(
            activity,
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            RC_LOCATION,
        )
    }

    /** Forward from the activity's onRequestPermissionsResult. */
    @JvmStatic
    fun onPermissionResult(activity: Activity, requestCode: Int) {
        if (requestCode != RC_LOCATION) return
        val action = pendingAfterPermission
        pendingAfterPermission = null
        if (LocationShareService.hasLocationPermission(activity)) {
            action?.invoke()
        } else {
            toast(activity, activity.getString(R.string.tg_loc_permission_denied))
        }
    }

    // ------------------------------------------------------------------
    // one fix
    // ------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private fun currentFix(context: Context, callback: (Location?) -> Unit) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) {
            callback(null)
            return
        }
        val main = Handler(Looper.getMainLooper())
        var done = false
        val finish: (Location?) -> Unit = { loc ->
            if (!done) {
                done = true
                main.post { callback(loc) }
            }
        }

        // a recent last-known fix is good enough and instant
        try {
            val recent = manager.getProviders(true)
                .mapNotNull { manager.getLastKnownLocation(it) }
                .filter { System.currentTimeMillis() - it.time < FRESH_LAST_KNOWN_MS }
                .minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
            if (recent != null) {
                finish(recent)
                return
            }
        } catch (e: SecurityException) {
            finish(null)
            return
        }

        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) {
            finish(null)
            return
        }
        val cancel = CancellationSignal()
        var pending = providers.size
        for (provider in providers) {
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager, provider, cancel, ContextCompat.getMainExecutor(context),
                ) { loc ->
                    pending--
                    if (loc != null) {
                        cancel.cancel()
                        finish(loc)
                    } else if (pending == 0) {
                        finish(null)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "getCurrentLocation($provider) failed: ${e.javaClass.simpleName}")
                pending--
            }
        }
        main.postDelayed({
            if (!done) {
                cancel.cancel()
                finish(null)
            }
        }, FIX_TIMEOUT_MS)
    }

    /** "📍 Location: https://www.openstreetmap.org/?mlat=..&mlon=.. (±12 m)" */
    @JvmStatic
    fun locationMessage(context: Context, location: Location): String {
        val lat = String.format(Locale.US, "%.5f", location.latitude)
        val lon = String.format(Locale.US, "%.5f", location.longitude)
        val url = "https://www.openstreetmap.org/?mlat=$lat&mlon=$lon#map=17/$lat/$lon"
        val accuracy = if (location.hasAccuracy()) {
            " " + context.getString(R.string.tg_loc_accuracy, Math.round(location.accuracy))
        } else {
            ""
        }
        return "📍 " + context.getString(R.string.tg_loc_message_prefix) + " " + url + accuracy
    }

    // ------------------------------------------------------------------
    // small view helpers (Pine sheet style)
    // ------------------------------------------------------------------

    private fun show(dialog: BottomSheetDialog, content: View) {
        dialog.setContentView(content)
        dialog.setOnShowListener {
            dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?.setBackgroundResource(R.drawable.tg_sheet_bg)
        }
        dialog.show()
    }

    private fun sheetContainer(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, dp(c, 8), 0, dp(c, 16))
        addView(
            View(c).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(c, 2).toFloat()
                    setColor(color(c, R.color.tg_divider))
                }
            },
            LinearLayout.LayoutParams(dp(c, 36), dp(c, 4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(c, 8)
            },
        )
    }

    private fun sheetTitle(c: Context, text: String) = TextView(c).apply {
        this.text = text
        setTextColor(color(c, R.color.tg_text))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(dp(c, 20), dp(c, 8), dp(c, 20), dp(c, 8))
    }

    private fun note(c: Context, text: String) = TextView(c).apply {
        this.text = text
        setTextColor(color(c, R.color.tg_text_secondary))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setPadding(dp(c, 20), dp(c, 10), dp(c, 20), 0)
    }

    private fun baseRow(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(c, 64)
        setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8))
        val tv = TypedValue()
        c.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        setBackgroundResource(tv.resourceId)
        isClickable = true
        isFocusable = true
    }

    private fun iconDisc(c: Context, icon: Int) = FrameLayout(c).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color(c, R.color.tg_selection))
        }
        addView(
            ImageView(c).apply {
                setImageResource(icon)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            FrameLayout.LayoutParams(dp(c, 22), dp(c, 22), Gravity.CENTER),
        )
        layoutParams = LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)).apply { marginEnd = dp(c, 16) }
    }

    private fun textColumn(c: Context, title: String, sub: String) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        addView(
            TextView(c).apply {
                text = title
                setTextColor(color(c, R.color.tg_text))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        addView(
            TextView(c).apply {
                tag = "sub"
                text = sub
                setTextColor(color(c, R.color.tg_text_secondary))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            },
        )
    }

    private fun actionRow(c: Context, icon: Int, title: String, sub: String, onClick: () -> Unit): View {
        val row = baseRow(c)
        row.addView(iconDisc(c, icon))
        row.addView(textColumn(c, title, sub), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(
            ProgressBar(c).apply {
                tag = "busy"
                visibility = View.GONE
                indeterminateTintList = ColorStateList.valueOf(color(c, R.color.tg_accent))
            },
            LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)),
        )
        row.setOnClickListener { if (row.isEnabled) onClick() }
        return row
    }

    private fun setRowBusy(row: View, busy: Boolean, sub: String) {
        row.isEnabled = !busy
        row.findViewWithTag<View>("busy")?.visibility = if (busy) View.VISIBLE else View.GONE
        row.findViewWithTag<TextView>("sub")?.text = sub
    }

    private fun distanceSuffix(c: Context, theirs: GeoPosition): String {
        val mine = GeoShareEngine.ownPosition ?: return ""
        val out = FloatArray(1)
        Location.distanceBetween(mine.latitude, mine.longitude, theirs.latitude, theirs.longitude, out)
        val m = out[0]
        val d = if (m < 1000) c.getString(R.string.tg_loc_dist_m, Math.round(m))
        else c.getString(R.string.tg_loc_dist_km, String.format(Locale.getDefault(), "%.1f", m / 1000f))
        return " · $d"
    }

    private fun age(c: Context, ts: Long): String {
        val s = ((System.currentTimeMillis() - ts) / 1000).coerceAtLeast(0)
        return when {
            s < 30 -> c.getString(R.string.geo_age_just_now)
            s < 60 -> c.getString(R.string.geo_age_seconds, s.toInt())
            s < 3600 -> c.getString(R.string.geo_age_minutes, (s / 60).toInt())
            s < 86400 -> c.getString(R.string.geo_age_hours, (s / 3600).toInt())
            else -> c.getString(R.string.geo_age_days, (s / 86400).toInt())
        }
    }

    private fun toast(c: Context, msg: String) = Toast.makeText(c, msg, Toast.LENGTH_SHORT).show()
    private fun color(c: Context, res: Int) = ContextCompat.getColor(c, res)
    private fun dp(c: Context, v: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics).toInt()
}

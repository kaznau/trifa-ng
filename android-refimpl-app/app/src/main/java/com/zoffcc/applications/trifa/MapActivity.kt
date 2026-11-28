package com.zoffcc.applications.trifa

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.zoffcc.applications.trifa.geo.GeoShareEngine
import com.zoffcc.applications.trifa.geo.LocationShareService
import com.zoffcc.applications.trifa.geoloc.GeoPosition
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.util.concurrent.Executors

/**
 * Live location screen.
 *
 * Responsibilities are deliberately small: show the map, show the privacy
 * state in one sentence, and let the user pick the contacts that may see the
 * position. Sending is owned by [LocationShareService], receiving by
 * [GeoShareEngine], so this activity only reads state. That keeps the screen
 * free of lifecycle traps: leaving it can never silently stop (or start)
 * sharing.
 */
class MapActivity : AppCompatActivity(), GeoShareEngine.GeoListener {

    private lateinit var map: MapView
    private lateinit var statusCard: MaterialCardView
    private lateinit var statusTitle: TextView
    private lateinit var statusBody: TextView
    private lateinit var statusAction: MaterialButton
    private lateinit var fabShare: FloatingActionButton
    private lateinit var fabCenter: FloatingActionButton

    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    private val friendMarkers = HashMap<String, Marker>()
    private var ownMarker: Marker? = null
    private var ownLocationListener: LocationListenerCompat? = null
    private var locationManager: LocationManager? = null
    private var lastOwnFixMillis = 0L
    private var friendRows: List<FriendRow> = emptyList()
    private var permissionAsked = false
    private var centeredOnSelf = false
    private var lastStatusClick: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GeoShareEngine.init(this)
        setContentView(R.layout.activity_map)
        bindViews()
        initMap()
        applyNightFilter()
        loadFriendsAsync { rows ->
            friendRows = rows
            refreshStatus()
            refreshFriendMarkers()
        }
        focusOnRequestedFriend()
    }

    /**
     * [TRIfA-Suite] opened from a chat ("See <name> on the map"): centre on that
     * contact's last fix and do not jump to the own position afterwards.
     */
    private fun focusOnRequestedFriend() {
        val pubkey = intent?.getStringExtra(EXTRA_FOCUS_PUBKEY) ?: return
        val fix = GeoShareEngine.store().latest(pubkey) ?: return
        centeredOnSelf = true
        map.controller.setZoom(16.0)
        map.controller.setCenter(GeoPoint(fix.latitude, fix.longitude))
    }

    // ------------------------------------------------------------------
    // lifecycle
    // ------------------------------------------------------------------

    override fun onResume() {
        super.onResume()
        GeoShareEngine.addListener(this)
        map.onResume()
        refreshStatus()
        if (LocationShareService.hasLocationPermission(this)) {
            startOwnLocationUpdates()
            // Self healing: the sharing service is START_NOT_STICKY and can be
            // gone after a process kill or a reboot while consent is still
            // stored. Opening this screen is an explicit user action, so this
            // is the right place to state "sharing is active" truthfully again.
            if (GeoShareEngine.policy().enabledFriends().isNotEmpty()) {
                LocationShareService.start(this)
            }
        } else if (!permissionAsked) {
            permissionAsked = true
            requestLocationPermission()
        }
    }

    override fun onPause() {
        super.onPause()
        GeoShareEngine.removeListener(this)
        stopOwnLocationUpdates()
        map.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        map.onDetach()
        io.shutdownNow()
    }

    // ------------------------------------------------------------------
    // ui setup
    // ------------------------------------------------------------------

    private fun bindViews() {
        val toolbar = findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.geo_toolbar)
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.setNavigationContentDescription(R.string.geo_back)
        toolbar.setNavigationOnClickListener { finish() }

        map = findViewById(R.id.geo_map)
        statusCard = findViewById(R.id.geo_status_card)
        statusTitle = findViewById(R.id.geo_status_title)
        statusBody = findViewById(R.id.geo_status_body)
        statusAction = findViewById(R.id.geo_status_action)
        fabShare = findViewById(R.id.geo_fab_share)
        fabCenter = findViewById(R.id.geo_fab_center)

        fabShare.setOnClickListener { showShareSheet() }
        fabCenter.setOnClickListener { centerOnOwnPosition() }

        // [trifa-ng] OpenStreetMap credit (tile usage policy): tap opens the copyright page
        findViewById<android.widget.TextView>(R.id.geo_map_credit)?.apply {
            contentDescription = getString(R.string.geo_map_credit_desc)
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://www.openstreetmap.org/copyright")))
                } catch (_: Exception) {
                    // no browser installed: nothing to open
                }
            }
        }
    }

    private fun initMap() {
        // osmdroid configuration (fully qualified: the name clashes with
        // android.content.res.Configuration, which is also imported here)
        val config = org.osmdroid.config.Configuration.getInstance()
        config.load(this, androidx.preference.PreferenceManager.getDefaultSharedPreferences(this))
        config.userAgentValue = packageName
        // Keep the tile cache inside the app sandbox: no storage permission
        // needed on any Android version, and the cache is removed on uninstall.
        val base = java.io.File(filesDir, "osmdroid")
        config.osmdroidBasePath = base
        config.osmdroidTileCache = java.io.File(base, "tiles")

        locationManager = getSystemService(LOCATION_SERVICE) as? LocationManager
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.controller.setZoom(15.0)
        map.controller.setCenter(GeoPoint(DEFAULT_LAT, DEFAULT_LON))
    }

    private fun applyNightFilter() {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        if (night) {
            val matrix = ColorMatrix().apply { setSaturation(0.45f) }
            map.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(matrix))
        } else {
            map.overlayManager.tilesOverlay.setColorFilter(null)
        }
    }

    // ------------------------------------------------------------------
    // permissions
    // ------------------------------------------------------------------

    private fun requestLocationPermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
            RC_LOCATION,
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != RC_LOCATION) return
        if (LocationShareService.hasLocationPermission(this)) {
            startOwnLocationUpdates()
        }
        refreshStatus()
    }

    // ------------------------------------------------------------------
    // own position
    // ------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private fun startOwnLocationUpdates() {
        if (ownLocationListener != null) return
        val manager = locationManager ?: return
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) {
                onOwnLocation(location)
            }
        }
        ownLocationListener = listener
        val request = LocationRequestCompat.Builder(MIN_TIME_MS)
            .setMinUpdateIntervalMillis(MIN_TIME_MS)
            .setMinUpdateDistanceMeters(MIN_DISTANCE_M)
            .build()
        for (provider in PROVIDERS) {
            try {
                if (manager.isProviderEnabled(provider)) {
                    LocationManagerCompat.requestLocationUpdates(
                        manager,
                        provider,
                        request,
                        listener,
                        Looper.getMainLooper(),
                    )
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "permission lost for $provider")
            } catch (e: Exception) {
                Log.w(TAG, "cannot listen to $provider: ${e.javaClass.simpleName}")
            }
        }
        currentLocation()
    }

    @SuppressLint("MissingPermission")
    private fun currentLocation() {
        val manager = locationManager ?: return
        try {
            var best: Location? = null
            for (provider in manager.getProviders(true)) {
                val candidate = manager.getLastKnownLocation(provider) ?: continue
                if (best == null || candidate.time > best.time) best = candidate
            }
            best?.let { onOwnLocation(it) }
        } catch (e: SecurityException) {
            Log.w(TAG, "last known location not readable")
        }
    }

    private fun stopOwnLocationUpdates() {
        val manager = locationManager ?: return
        val listener = ownLocationListener ?: return
        try {
            LocationManagerCompat.removeUpdates(manager, listener)
        } catch (e: Exception) {
            Log.w(TAG, "could not remove own location updates: ${e.javaClass.simpleName}")
        }
        ownLocationListener = null
    }

    private fun onOwnLocation(location: Location) {
        val position = GeoPosition(
            latitude = location.latitude,
            longitude = location.longitude,
            altitudeMeters = if (location.hasAltitude()) location.altitude.toFloat() else 0f,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy else -1f,
            timestampMillis = if (location.time > 0) location.time else System.currentTimeMillis(),
            provider = location.provider ?: GeoPosition.UNKNOWN_PROVIDER,
            bearingDegrees = if (location.hasBearing()) location.bearing else null,
            speedMetersPerSecond = if (location.hasSpeed()) location.speed else null,
        )
        if (!position.isUsable) return
        lastOwnFixMillis = System.currentTimeMillis()
        showOwnPosition(position, animate = false)
        refreshStatus()
    }

    // ------------------------------------------------------------------
    // map content
    // ------------------------------------------------------------------

    private fun showOwnPosition(position: GeoPosition, animate: Boolean) {
        val point = GeoPoint(position.latitude, position.longitude)
        val marker = ownMarker ?: Marker(map).also { m ->
            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            m.icon = ContextCompat.getDrawable(this, R.drawable.ic_geo_pin_me)
            m.title = getString(R.string.geo_you)
            m.setInfoWindow(null)
            map.overlays.add(m)
            ownMarker = m
        }
        marker.position = point
        // Center on the first own fix (and on explicit requests). Without this
        // the map would stay on the default view even though a fix is known.
        if (animate || !centeredOnSelf) {
            map.controller.animateTo(point)
            centeredOnSelf = true
        }
        map.invalidate()
    }

    private fun refreshFriendMarkers() {
        val snapshot = GeoShareEngine.store().latestSnapshot()
        // remove markers for friends that stopped sharing
        val stale = friendMarkers.keys.filter { !snapshot.containsKey(it) }
        for (pubkey in stale) {
            friendMarkers.remove(pubkey)?.let { map.overlays.remove(it) }
        }
        for ((pubkey, position) in snapshot) {
            val name = HelperFriend.get_friend_name_from_pubkey(pubkey)
            val marker = friendMarkers[pubkey] ?: Marker(map).also { m ->
                m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                m.icon = ContextCompat.getDrawable(this, R.drawable.ic_geo_pin_friend)
                map.overlays.add(m)
                friendMarkers[pubkey] = m
            }
            marker.position = GeoPoint(position.latitude, position.longitude)
            marker.title = name
            marker.snippet = formatAge(position.timestampMillis)
            marker.setOnMarkerClickListener(Marker.OnMarkerClickListener { m, _ ->
                m.showInfoWindow()
                map.controller.animateTo(m.position)
                true
            })
        }
        map.invalidate()
    }

    private fun centerOnOwnPosition() {
        GeoShareEngine.ownPosition?.let {
            map.controller.animateTo(GeoPoint(it.latitude, it.longitude))
            return
        }
        val manager = locationManager
        if (manager != null && LocationShareService.hasLocationPermission(this)) {
            try {
                val last = PROVIDERS.mapNotNull { manager.getLastKnownLocation(it) }
                    .maxByOrNull { it.time }
                if (last != null) {
                    map.controller.animateTo(GeoPoint(last.latitude, last.longitude))
                    return
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "no permission to read last known location")
            }
        }
        toast(getString(R.string.geo_waiting_fix))
    }

    // ------------------------------------------------------------------
    // status card
    // ------------------------------------------------------------------

    private fun refreshStatus() {
        val shareCount = GeoShareEngine.policy().enabledFriends().size
        val friendsKnown = friendRows.isNotEmpty()

        when {
            !LocationShareService.hasLocationPermission(this) -> setStatus(
                R.string.geo_status_perm_title,
                R.string.geo_status_perm_body,
                R.string.geo_grant,
            ) { requestLocationPermission() }

            !isAnyLocationProviderEnabled() -> setStatus(
                R.string.geo_status_location_off_title,
                R.string.geo_status_location_off_body,
                R.string.geo_open_settings,
            ) { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }

            !friendsKnown -> setStatus(
                R.string.geo_status_no_friends_title,
                R.string.geo_status_no_friends_body,
                null,
                null,
            )

            shareCount == 0 -> setStatus(
                R.string.geo_status_not_sharing_title,
                R.string.geo_status_not_sharing_body,
                R.string.geo_choose_contacts,
            ) { showShareSheet() }

            else -> {
                setStatus(0, 0, R.string.geo_manage) { showShareSheet() }
                statusTitle.text = getString(
                    R.string.geo_status_sharing_title,
                    resources.getQuantityString(R.plurals.geo_sharing_count, shareCount, shareCount),
                )
                statusBody.setText(R.string.geo_status_sharing_body)
            }
        }
        fabShare.contentDescription = getString(R.string.geo_open_share_sheet)
    }

    private fun setStatus(
        titleRes: Int,
        bodyRes: Int,
        actionRes: Int?,
        action: (() -> Unit)?,
    ) {
        if (titleRes != 0) statusTitle.setText(titleRes)
        if (bodyRes != 0) statusBody.setText(bodyRes)
        if (actionRes != null) {
            statusAction.setText(actionRes)
            statusAction.visibility = View.VISIBLE
            lastStatusClick = action
            statusAction.setOnClickListener { lastStatusClick?.invoke() }
        } else {
            statusAction.visibility = View.GONE
            lastStatusClick = null
        }
    }

    private fun isAnyLocationProviderEnabled(): Boolean {
        val manager = locationManager ?: return false
        return try {
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (e: Exception) {
            false
        }
    }

    // ------------------------------------------------------------------
    // share sheet
    // ------------------------------------------------------------------

    private fun showShareSheet() {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(12))
        }

        content.addView(titleView(getString(R.string.geo_sheet_title)))
        content.addView(
            bodyView(getString(R.string.geo_sheet_subtitle)).apply {
                setPadding(0, dp(6), 0, dp(12))
            },
        )

        if (friendRows.isEmpty()) {
            content.addView(bodyView(getString(R.string.geo_status_no_friends_body)))
        } else {
            val scroller = ScrollView(this)
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val policy = GeoShareEngine.policy()
            for (row in friendRows) {
                list.addView(buildFriendRow(row, policy.isSharingEnabled(row.pubkey)))
            }
            scroller.addView(list)
            content.addView(scroller, LinearLayout.LayoutParams(MATCH, 0, 1f))
        }

        if (GeoShareEngine.policy().enabledFriends().isNotEmpty()) {
            val stopAll = MaterialButton(
                this,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle,
            ).apply {
                setText(R.string.geo_sheet_stop_all)
                minHeight = dp(48)
                setOnClickListener {
                    GeoShareEngine.policy().disableAll()
                    GeoShareEngine.notifySharePolicyChanged()
                    LocationShareService.stop(this@MapActivity)
                    dialog.dismiss()
                    refreshStatus()
                    refreshFriendMarkers()
                }
            }
            content.addView(
                stopAll,
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) },
            )
        }

        dialog.setContentView(content)
        dialog.show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildFriendRow(row: FriendRow, enabled: Boolean): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(0, dp(8), 0, dp(8))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val name = TextView(this).apply {
            text = row.name
            textSize = 16f
        }
        val sub = TextView(this).apply {
            text = GeoShareEngine.store().latest(row.pubkey)?.let {
                formatAge(it.timestampMillis)
            } ?: getString(R.string.geo_no_fix_yet)
            textSize = 12f
            alpha = 0.7f
        }
        texts.addView(name)
        texts.addView(sub)
        container.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))

        val toggle = SwitchMaterial(this).apply {
            isChecked = enabled
            contentDescription = getString(R.string.geo_share_with, row.name)
            setOnCheckedChangeListener { _, checked ->
                GeoShareEngine.policy().setSharingEnabled(row.pubkey, checked)
                GeoShareEngine.notifySharePolicyChanged()
                if (GeoShareEngine.policy().enabledFriends().isEmpty()) {
                    LocationShareService.stop(this@MapActivity)
                } else {
                    LocationShareService.start(this@MapActivity)
                }
                refreshStatus()
            }
        }
        container.addView(toggle)
        container.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        return container
    }

    // ------------------------------------------------------------------
    // GeoShareEngine callbacks
    // ------------------------------------------------------------------

    override fun onFriendFix(friendPubkey: String, position: GeoPosition) {
        runOnUiThread {
            refreshFriendMarkers()
        }
    }

    override fun onOwnFix(position: GeoPosition) {
        runOnUiThread {
            showOwnPosition(position, animate = false)
        }
    }

    override fun onSharePolicyChanged() {
        runOnUiThread { refreshStatus() }
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private fun loadFriendsAsync(callback: (List<FriendRow>) -> Unit) {
        io.execute {
            val rows = try {
                val database = TrifaToxService.orma
                if (database == null) {
                    emptyList<FriendRow>()
                } else {
                    database.selectFromFriendList()
                        .is_relayNotEq(true)
                        .orderByNotification_silentAsc()
                        .toList()
                        .mapNotNull { friend ->
                            val pubkey = friend.tox_public_key_string ?: return@mapNotNull null
                            val name = try {
                                HelperFriend.get_friend_name_from_pubkey(pubkey)
                            } catch (t: Throwable) {
                                pubkey.take(8)
                            }
                            FriendRow(pubkey, name)
                        }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "could not load contacts: ${t.javaClass.simpleName}")
                emptyList()
            }
            ui.post { callback(rows) }
        }
    }

    private fun formatAge(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return getString(R.string.geo_no_fix_yet)
        val now = System.currentTimeMillis()
        val delta = (now - timestampMillis).coerceAtLeast(0L)
        val seconds = delta / 1000
        return when {
            seconds < 10 -> getString(R.string.geo_age_just_now)
            seconds < 60 -> getString(R.string.geo_age_seconds, seconds)
            seconds < 3600 -> getString(R.string.geo_age_minutes, seconds / 60)
            seconds < 86_400 -> getString(R.string.geo_age_hours, seconds / 3600)
            else -> getString(R.string.geo_age_days, seconds / 86_400)
        }
    }

    private fun titleView(text: String) = TextView(this).apply {
        this.text = text
        textSize = 18f
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun bodyView(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        alpha = 0.8f
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    data class FriendRow(val pubkey: String, val name: String)

    companion object {
        /** [TRIfA-Suite] pubkey of a contact to centre the map on. */
        const val EXTRA_FOCUS_PUBKEY = "focus_pubkey"
        private const val TAG = "trifa.MapActivity"
        private const val RC_LOCATION = 4711
        private const val MIN_TIME_MS = 3_000L
        private const val MIN_DISTANCE_M = 3f
        private const val DEFAULT_LAT = 51.1657
        private const val DEFAULT_LON = 10.4515
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private val PROVIDERS = arrayOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
    }
}

package com.zoffcc.applications.trifa

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton

/**
 * Read only view of the ToxProxy relay configuration of this account.
 *
 * The relay itself is a separate always-on device (see the ToxProxy project);
 * this screen only reports whether one is paired, whether it is reachable and
 * whether a push URL is configured, so that "why did I not get messages while
 * offline" becomes diagnosable without reading logcat.
 */
class RelayStatusActivity : AppCompatActivity() {

    private lateinit var pubkeyView: TextView
    private lateinit var stateView: TextView
    private lateinit var pushUrlView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_relay_status)

        val toolbar = findViewById<MaterialToolbar>(R.id.relay_toolbar)
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.setNavigationContentDescription(R.string.geo_back)
        toolbar.setNavigationOnClickListener { finish() }

        pubkeyView = findViewById(R.id.relay_pubkey)
        stateView = findViewById(R.id.relay_state)
        pushUrlView = findViewById(R.id.relay_push_url)

        findViewById<MaterialButton>(R.id.relay_refresh).setOnClickListener { refresh() }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        // The relay may have come online while the screen was in the background.
        refresh()
    }

    private fun refresh() {
        var pubkey: String? = null
        var online = false
        var hasPushUrl = false
        try {
            if (HelperRelay.have_own_relay()) {
                pubkey = HelperRelay.get_own_relay_pubkey()
                online = HelperRelay.get_own_relay_connection_status_real() != 0
                hasPushUrl = HelperRelay.have_own_pushurl()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "relay state not readable: ${t.javaClass.simpleName}")
        }

        if (pubkey.isNullOrEmpty()) {
            pubkeyView.setText(R.string.toxproxy_none)
            stateView.visibility = View.GONE
            pushUrlView.setText(R.string.toxproxy_not_set)
            return
        }

        pubkeyView.text = pubkey
        stateView.visibility = View.VISIBLE
        stateView.setText(
            if (online) R.string.toxproxy_state_online else R.string.toxproxy_state_offline,
        )
        pushUrlView.text = if (hasPushUrl) {
            // The URL contains the push token, which is a secret; only its
            // presence is reported here.
            getString(R.string.toxproxy_connection_on)
        } else {
            getString(R.string.toxproxy_not_set)
        }
    }

    companion object {
        private const val TAG = "trifa.RelayStatus"
    }
}

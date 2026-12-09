// Copyright (C) 2026 The HachimiAOSP Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.statusbar.policy

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Rect
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.TextView
import com.android.systemui.plugins.DarkIconDispatcher
import java.util.Locale

class NetworkTrafficView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : TextView(context, attrs, defStyleAttr), DarkIconDispatcher.DarkReceiver {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val connectivityManager =
        context.getSystemService(ConnectivityManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)

    private var mode = MODE_DISABLED
    private var autoHide = true
    private var useBits = false
    private var screenOn = true
    private var attached = false
    private var tracking = false

    private var lastUpdateTimeMs = 0L
    private var lastRxBytes = 0L
    private var lastTxBytes = 0L

    private val activeNetworks = mutableSetOf<Network>()

    private val settingsObserver =
        object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                loadSettings()
                updateTrackingState()
            }
        }

    private val screenReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_ON -> {
                        screenOn = true
                        updateTrackingState()
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        screenOn = false
                        updateTrackingState()
                    }
                }
            }
        }

    private val networkCallback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post {
                    activeNetworks.add(network)
                    updateTrackingState()
                }
            }

            override fun onLost(network: Network) {
                mainHandler.post {
                    activeNetworks.remove(network)
                    updateTrackingState()
                }
            }
        }

    private val pollRunnable =
        object : Runnable {
            override fun run() {
                if (!tracking) return
                sampleTraffic()
                mainHandler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }

    init {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        includeFontPadding = false
        fontFeatureSettings = "tnum"
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        visibility = GONE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (attached) return
        attached = true
        screenOn = powerManager?.isInteractive ?: true

        loadSettings()
        applyTextStyle()

        val resolver = context.contentResolver
        resolver.registerContentObserver(
            Settings.Secure.getUriFor(SETTING_MODE),
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        resolver.registerContentObserver(
            Settings.Secure.getUriFor(SETTING_AUTOHIDE),
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )
        resolver.registerContentObserver(
            Settings.Secure.getUriFor(SETTING_UNITS),
            false,
            settingsObserver,
            UserHandle.USER_ALL,
        )

        val screenFilter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
        context.registerReceiver(screenReceiver, screenFilter)

        connectivityManager?.let { cm ->
            cm.activeNetwork?.let { activeNetworks.add(it) }
            val request =
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
            cm.registerNetworkCallback(request, networkCallback)
        }

        updateTrackingState()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (!attached) return
        attached = false
        stopTracking()
        context.contentResolver.unregisterContentObserver(settingsObserver)
        try {
            context.unregisterReceiver(screenReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        try {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        activeNetworks.clear()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTextStyle()
    }

    override fun onDarkChanged(areas: ArrayList<Rect>?, darkIntensity: Float, tint: Int) {
        setTextColor(DarkIconDispatcher.getTint(areas, this, tint))
    }

    private fun loadSettings() {
        val resolver = context.contentResolver
        mode =
            Settings.Secure.getIntForUser(
                resolver,
                SETTING_MODE,
                MODE_DISABLED,
                UserHandle.USER_CURRENT,
            )
        autoHide =
            Settings.Secure.getIntForUser(
                resolver,
                SETTING_AUTOHIDE,
                1,
                UserHandle.USER_CURRENT,
            ) != 0
        useBits =
            Settings.Secure.getIntForUser(
                resolver,
                SETTING_UNITS,
                0,
                UserHandle.USER_CURRENT,
            ) != 0
        applyTextStyle()
    }

    private fun applyTextStyle() {
        if (mode == MODE_BOTH) {
            maxLines = 2
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8.5f)
            setLineSpacing(0f, 0.85f)
        } else {
            maxLines = 1
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(0f, 1.0f)
        }
    }

    private fun updateTrackingState() {
        val shouldTrack = attached && screenOn && mode != MODE_DISABLED && activeNetworks.isNotEmpty()
        if (shouldTrack) {
            if (!tracking) {
                startTracking()
            } else {
                sampleTraffic()
            }
        } else {
            stopTracking()
            visibility = GONE
        }
    }

    private fun startTracking() {
        tracking = true
        lastUpdateTimeMs = SystemClock.elapsedRealtime()
        lastRxBytes = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        lastTxBytes = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        mainHandler.removeCallbacks(pollRunnable)
        mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
        if (!autoHide) {
            renderSpeed(0L, 0L)
        }
    }

    private fun stopTracking() {
        tracking = false
        mainHandler.removeCallbacks(pollRunnable)
    }

    private fun sampleTraffic() {
        val nowMs = SystemClock.elapsedRealtime()
        val deltaMs = (nowMs - lastUpdateTimeMs).coerceAtLeast(1L)
        val currentRx = TrafficStats.getTotalRxBytes()
        val currentTx = TrafficStats.getTotalTxBytes()
        if (currentRx < 0L || currentTx < 0L) {
            visibility = GONE
            return
        }

        val rxBytesPerSec = ((currentRx - lastRxBytes).coerceAtLeast(0L) * 1000L) / deltaMs
        val txBytesPerSec = ((currentTx - lastTxBytes).coerceAtLeast(0L) * 1000L) / deltaMs

        lastUpdateTimeMs = nowMs
        lastRxBytes = currentRx
        lastTxBytes = currentTx

        renderSpeed(rxBytesPerSec, txBytesPerSec)
    }

    private fun renderSpeed(rxBytesPerSec: Long, txBytesPerSec: Long) {
        val relevantBytes =
            when (mode) {
                MODE_DOWNLOAD -> rxBytesPerSec
                MODE_UPLOAD -> txBytesPerSec
                MODE_BOTH -> maxOf(rxBytesPerSec, txBytesPerSec)
                else -> 0L
            }

        if (autoHide && relevantBytes < AUTOHIDE_THRESHOLD_BYTES) {
            visibility = GONE
            return
        }

        val formatted =
            when (mode) {
                MODE_DOWNLOAD -> formatRate(rxBytesPerSec)
                MODE_UPLOAD -> formatRate(txBytesPerSec)
                MODE_BOTH -> "↑ ${formatRate(txBytesPerSec)}\n↓ ${formatRate(rxBytesPerSec)}"
                else -> ""
            }

        if (formatted.isEmpty()) {
            visibility = GONE
        } else {
            text = formatted
            visibility = VISIBLE
        }
    }

    private fun formatRate(bytesPerSec: Long): String {
        val value = if (useBits) bytesPerSec * 8.0 else bytesPerSec.toDouble()
        val kilo = 1024.0
        val mega = kilo * 1024.0
        val giga = mega * 1024.0

        val unitSuffix = if (useBits) "b/s" else "B/s"
        return when {
            value >= giga -> String.format(Locale.US, "%.1f G%s", value / giga, unitSuffix)
            value >= mega -> {
                val mb = value / mega
                if (mb >= 100.0) {
                    String.format(Locale.US, "%.0f M%s", mb, unitSuffix)
                } else {
                    String.format(Locale.US, "%.1f M%s", mb, unitSuffix)
                }
            }
            value >= kilo -> {
                val kb = value / kilo
                if (kb >= 100.0) {
                    String.format(Locale.US, "%.0f K%s", kb, unitSuffix)
                } else {
                    String.format(Locale.US, "%.1f K%s", kb, unitSuffix)
                }
            }
            else -> String.format(Locale.US, "%.0f %s", value, unitSuffix)
        }
    }

    companion object {
        const val SETTING_MODE = "network_traffic_mode"
        const val SETTING_AUTOHIDE = "network_traffic_autohide"
        const val SETTING_UNITS = "network_traffic_units"

        const val MODE_DISABLED = 0
        const val MODE_DOWNLOAD = 1
        const val MODE_UPLOAD = 2
        const val MODE_BOTH = 3

        private const val POLL_INTERVAL_MS = 1000L
        private const val AUTOHIDE_THRESHOLD_BYTES = 1024L
    }
}

// Copyright (C) 2026 The HachimiAOSP Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.tuner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.rememberNavController
import com.android.internal.R as FrameworkR
import com.android.internal.logging.MetricsLogger
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settingslib.spa.framework.compose.localNavController
import com.android.settingslib.spa.framework.theme.SettingsTheme
import com.android.settingslib.spa.widget.preference.ListPreference
import com.android.settingslib.spa.widget.preference.ListPreferenceModel
import com.android.settingslib.spa.widget.preference.ListPreferenceOption
import com.android.settingslib.spa.widget.preference.SwitchPreference
import com.android.settingslib.spa.widget.preference.SwitchPreferenceModel
import com.android.settingslib.spa.widget.scaffold.RegularScaffold
import com.android.settingslib.spa.widget.ui.Category
import com.android.systemui.Dependency
import com.android.systemui.res.R
import com.android.systemui.statusbar.phone.ui.StatusBarIconController.ICON_HIDE_LIST
import com.android.systemui.statusbar.phone.ui.StatusBarIconController.getIconHideList
import com.android.systemui.statusbar.policy.Clock.CLOCK_SECONDS

class StatusBarTunerActivity : ComponentActivity(), TunerService.Tunable {
    private val tuner by lazy { Dependency.get(TunerService::class.java) }
    private var hiddenSlots by mutableStateOf<Set<String>>(emptySet())
    private var showSeconds by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SettingsTheme {
                CompositionLocalProvider(rememberNavController().localNavController()) {
                    IconSettings()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        tuner.addTunable(this, ICON_HIDE_LIST, CLOCK_SECONDS)
    }

    override fun onStop() {
        tuner.removeTunable(this)
        super.onStop()
    }

    override fun onTuningChanged(key: String, newValue: String?) {
        when (key) {
            ICON_HIDE_LIST -> hiddenSlots = getIconHideList(this, newValue)
            CLOCK_SECONDS -> showSeconds = TunerService.parseIntegerSwitch(newValue, false)
        }
    }

    private fun setVisible(slot: String, visible: Boolean) {
        // Merge with the current user's latest list, including slots not shown on this page.
        val hidden = getIconHideList(this, tuner.getValue(ICON_HIDE_LIST))
        val changed = if (visible) hidden.remove(slot) else hidden.add(slot)
        if (!changed) return
        tuner.setValue(ICON_HIDE_LIST, hidden.joinToString(","))
        val action =
            if (visible) MetricsEvent.TUNER_STATUS_BAR_ENABLE
            else MetricsEvent.TUNER_STATUS_BAR_DISABLE
        MetricsLogger.action(this, action, slot)
    }

    @Composable
    private fun IconSettings() {
        RegularScaffold(title = stringResource(R.string.status_bar)) {
            Category {
                ClockModePreference()
                IconSwitch(FrameworkR.string.status_bar_battery, R.string.battery)
            }
            Category {
                IconSwitch(FrameworkR.string.status_bar_wifi, R.string.quick_settings_wifi_label)
                IconSwitch(
                    FrameworkR.string.status_bar_mobile,
                    R.string.quick_settings_cellular_detail_title,
                )
                IconSwitch(FrameworkR.string.status_bar_ethernet, R.string.status_bar_ethernet)
                IconSwitch(
                    FrameworkR.string.status_bar_hotspot,
                    R.string.quick_settings_hotspot_label,
                )
                IconSwitch(
                    FrameworkR.string.status_bar_bluetooth,
                    R.string.quick_settings_bluetooth_label,
                )
                IconSwitch(FrameworkR.string.status_bar_headset, R.string.headset)
                IconSwitch(FrameworkR.string.status_bar_cast, R.string.quick_settings_cast_title)
                IconSwitch(FrameworkR.string.status_bar_airplane, R.string.status_bar_airplane)
            }
            Category {
                IconSwitch(FrameworkR.string.status_bar_zen, R.string.quick_settings_dnd_label)
                IconSwitch(FrameworkR.string.status_bar_volume, R.string.status_bar_volume_label)
                IconSwitch(FrameworkR.string.status_bar_alarm_clock, R.string.status_bar_alarm)
                IconSwitch(
                    FrameworkR.string.status_bar_rotate,
                    R.string.status_bar_settings_auto_rotation,
                )
                IconSwitch(
                    FrameworkR.string.status_bar_camera,
                    R.string.quick_settings_camera_label,
                )
                IconSwitch(FrameworkR.string.status_bar_managed_profile, R.string.status_bar_work)
            }
        }
    }

    @Composable
    private fun IconSwitch(@StringRes slotId: Int, @StringRes titleId: Int) {
        val slot = stringResource(slotId)
        val label = stringResource(titleId)
        SwitchPreference(
            object : SwitchPreferenceModel {
                override val title = label
                override val checked = { slot !in hiddenSlots }
                override val onCheckedChange = { visible: Boolean -> setVisible(slot, visible) }
            }
        )
    }

    @Composable
    private fun ClockModePreference() {
        val slot = stringResource(FrameworkR.string.status_bar_clock)
        val label = stringResource(R.string.tuner_time)
        val entries = stringArrayResource(R.array.clock_options)
        val mode =
            when {
                slot in hiddenSlots -> HIDDEN
                showSeconds -> SECONDS
                else -> HOURS_MINUTES
            }
        val selection = remember(mode) { mutableIntStateOf(mode) }
        ListPreference(
            object : ListPreferenceModel {
                override val title = label
                override val options =
                    entries.mapIndexed { id, text -> ListPreferenceOption(id, text) }
                override val selectedId = selection
                override val onIdSelected = { id: Int ->
                    tuner.setValue(CLOCK_SECONDS, if (id == SECONDS) 1 else 0)
                    setVisible(slot, id != HIDDEN)
                }
            }
        )
    }

    private companion object {
        // Indices in R.array.clock_options.
        const val SECONDS = 0
        const val HOURS_MINUTES = 1
        const val HIDDEN = 2
    }
}

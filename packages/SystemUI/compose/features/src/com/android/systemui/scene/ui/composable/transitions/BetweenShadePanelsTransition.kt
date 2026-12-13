// Copyright (C) 2026 The HachimiAOSP Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.scene.ui.composable.transitions

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.Edge
import com.android.compose.animation.scene.ElementKey
import com.android.compose.animation.scene.ThresholdSwipeDistance
import com.android.compose.animation.scene.TransitionBuilder
import com.android.compose.animation.scene.not
import com.android.compose.animation.scene.or
import com.android.systemui.notifications.ui.composable.Notifications
import com.android.systemui.scene.ui.composable.OverlayPanel
import com.android.systemui.shade.ui.composable.OverlayScrim

/** Slide both shade panels together rather than collapsing and expanding them vertically. */
fun TransitionBuilder.betweenShadePanelsTransition(
    fromPanel: ElementKey = OverlayPanel.Elements.NotificationsSlidingContent,
    toPanel: ElementKey = OverlayPanel.Elements.QuickSettingsSlidingContent,
    exitEdge: Edge = Edge.Start,
    enterEdge: Edge = Edge.End,
    isFullWidthShade: Boolean = true,
) {
    val panelSpec =
        if (isFullWidthShade) {
            tween<Float>(560, easing = CubicBezierEasing(0.22f, 1.13f, 0.04f, 0.99f))
        } else {
            tween<Float>(380, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
        }
    spec = panelSpec
    distance =
        ThresholdSwipeDistance(
            positionalThreshold = 130.dp,
            minimumFlingDistance = 0.dp,
            velocityThreshold = 0.dp,
            swipeDistance = 260.dp,
            velocityProjectionMillis = 180,
            edgeResistance = 0.18f,
            settleSpec = panelSpec,
        )
    // Children must travel with their panel, not morph between two moving containers.
    sharedElement(
        !(OverlayScrim.Elements.Scrim or OverlayPanel.Elements.Header),
        enabled = false,
    )
    if (isFullWidthShade) {
        translate(fromPanel, exitEdge)
        translate(toPanel, enterEdge)
    } else {
        // Floating panels have separate anchors, so only travel a short distance from each.
        val exitX = if (exitEdge == Edge.Left || exitEdge == Edge.Start) (-72).dp else 72.dp
        translate(fromPanel, x = exitX)
        translate(toPanel, x = -exitX)
        fractionRange(end = 0.45f) {
            fade(fromPanel)
            if (fromPanel == OverlayPanel.Elements.NotificationsSlidingContent) {
                fade(Notifications.Elements.StackPlaceholder)
            }
        }
        fractionRange(start = 0.25f) {
            fade(toPanel)
            if (toPanel == OverlayPanel.Elements.NotificationsSlidingContent) {
                fade(Notifications.Elements.StackPlaceholder)
            }
        }
    }
    sharedElement(OverlayScrim.Elements.Scrim, enabled = true)
    sharedElement(OverlayPanel.Elements.Header, enabled = true)
}

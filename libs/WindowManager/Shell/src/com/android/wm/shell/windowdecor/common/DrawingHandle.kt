/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.wm.shell.windowdecor.common

import android.animation.ValueAnimator
import android.annotation.DimenRes
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.animation.doOnEnd
import androidx.core.animation.doOnStart
import com.android.wm.shell.R
import com.android.wm.shell.common.split.SplitScreenUtils
import com.android.wm.shell.windowdecor.TabletHandleMenuMotion
import com.android.wm.shell.windowdecor.extension.getDimensionPixelSize
import kotlin.math.min

/**
 * [View] for the handle at the top of fullscreen apps. Has custom hover and press handling to grow
 * the handle on hover enter and shrink the handle on hover exit and press. Draws itself in [onDraw]
 * when animated.
 */
class DrawingHandle(context: Context?, attrs: AttributeSet?) :
    View(context, attrs), ColoredAppHandle {
    private val handleAnimator = ValueAnimator()

    private val committedLayerType = layerType

    /** Final horizontal padding for hover enter. */
    private val handleHeight = loadDimensionPixelSize(R.dimen.app_handle_height).toFloat()
    private val handleWidth = loadDimensionPixelSize(R.dimen.app_handle_width).toFloat()

    /** Final horizontal padding for hover enter. */
    private val handleHoverEnterPadding =
        loadDimensionPixelSize(
            R.dimen.desktop_mode_fullscreen_decor_caption_horizontal_padding_hovered
        ) -
            loadDimensionPixelSize(
                R.dimen.desktop_mode_fullscreen_decor_caption_horizontal_padding_default
            )

    /** Final horizontal padding for press down. */
    private val handlePressDownPadding =
        loadDimensionPixelSize(
            R.dimen.desktop_mode_fullscreen_decor_caption_horizontal_padding_touched
        ) -
            loadDimensionPixelSize(
                R.dimen.desktop_mode_fullscreen_decor_caption_horizontal_padding_default
            )

    private val handlePaint =
        Paint().apply {
            flags = Paint.ANTI_ALIAS_FLAG
            style = Paint.Style.FILL
            color = 0
        }

    private val dotsPath = Path()
    private val displayResources =
        context?.display?.let { context.createDisplayContext(it).resources } ?: resources

    // Use the display configuration so narrow splits on tablets keep the three-dot handle.
    internal val usesTabletMenuMotion: Boolean
        get() = SplitScreenUtils.isLargeScreen(displayResources)

    internal var tabletMenuAnimationOwner: TabletHandleMenuMotion? = null
    internal var tabletJoinProgress = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    /**
     * The finalized handle color. Note that this value should not set while color is still
     * animating.
     */
    var handleColor = 0
        private set

    private var currentHandleHeight = handleHeight
    private var currentHandleWidth = handleWidth
    private var tabletMorphingToMenu = false
    private var padding = 0

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!usesTabletMenuMotion) {
            val handleLeft = (width - currentHandleWidth) / 2 + padding
            val handleRight = handleLeft + currentHandleWidth - 2 * padding
            val handleCenterY = height.toFloat() / 2
            val handleTop = (handleCenterY - currentHandleHeight / 2).toInt().toFloat()
            val handleBottom = handleTop + currentHandleHeight
            val cornerRadius = currentHandleHeight / 2
            canvas.drawRoundRect(
                handleLeft,
                handleTop,
                handleRight,
                handleBottom,
                cornerRadius,
                cornerRadius,
                handlePaint,
            )
            return
        }
        if (tabletMorphingToMenu) {
            val handleLeft = (width - currentHandleWidth) / 2
            val handleRight = handleLeft + currentHandleWidth
            val handleCenterY = height.toFloat() / 2
            val handleTop = handleCenterY - currentHandleHeight / 2
            val handleBottom = handleTop + currentHandleHeight
            val cornerRadius = currentHandleHeight / 2
            canvas.drawRoundRect(
                handleLeft,
                handleTop,
                handleRight,
                handleBottom,
                cornerRadius,
                cornerRadius,
                handlePaint,
            )
            return
        }
        val density = resources.displayMetrics.density
        val dot = TabletHandleMenuMotion.DOT_SIZE * density
        val line = TabletHandleMenuMotion.LINE_WIDTH * density
        val lineHeight = TabletHandleMenuMotion.LINE_HEIGHT * density
        val drawHeight = dot + (lineHeight - dot) * tabletJoinProgress
        val startSpan = TabletHandleMenuMotion.DOT_SPACING * density
        val endSpan = min(line / 2f - dot / 2f, startSpan)
        val span = startSpan + (endSpan - startSpan) * tabletJoinProgress
        val centerWidth = dot + (line - dot) * tabletJoinProgress
        val radius = drawHeight / 2f
        val cx = width / 2f
        val top = (height - drawHeight) / 2f
        dotsPath.rewind()
        dotsPath.addRoundRect(
            cx - span - dot / 2f,
            top,
            cx - span + dot / 2f,
            top + drawHeight,
            radius,
            radius,
            Path.Direction.CW,
        )
        dotsPath.addRoundRect(
            cx - centerWidth / 2f,
            top,
            cx + centerWidth / 2f,
            top + drawHeight,
            radius,
            radius,
            Path.Direction.CW,
        )
        dotsPath.addRoundRect(
            cx + span - dot / 2f,
            top,
            cx + span + dot / 2f,
            top + drawHeight,
            radius,
            radius,
            Path.Direction.CW,
        )
        // Composite all three shapes in one fill so translucent tints do not double-blend.
        canvas.drawPath(dotsPath, handlePaint)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        invalidate()
    }

    /** Sets handle width, height and color. Does not change the layout properties */
    fun updateHandle(width: Float, height: Float, translationY: Float, @ColorInt color: Int) {
        currentHandleHeight = height
        currentHandleWidth = width
        this.translationY = translationY
        tint(color)
    }

    /** Exits the bar-to-menu capsule state while preserving [tabletJoinProgress]. */
    internal fun showTabletDotsMorph() {
        val wasMorphing = tabletMorphingToMenu
        tabletMorphingToMenu = false
        currentHandleWidth = handleWidth
        currentHandleHeight = handleHeight
        translationX = 0f
        translationY = 0f
        if (wasMorphing && handleColor != 0) handlePaint.color = handleColor
        if (wasMorphing) invalidate()
    }

    /** Updates the expanded tablet capsule while handing off to the menu pill. */
    internal fun updateTabletMenuHandle(
        width: Float,
        height: Float,
        translationX: Float,
        translationY: Float,
        @ColorInt color: Int,
    ) {
        tabletMorphingToMenu = true
        currentHandleWidth = width
        currentHandleHeight = height
        this.translationX = translationX
        this.translationY = translationY
        tint(color)
    }

    /** Restores the resting tablet handle shape and color after closing the menu. */
    internal fun resetTabletHandle() {
        tabletMorphingToMenu = false
        currentHandleWidth = handleWidth
        currentHandleHeight = handleHeight
        tabletJoinProgress = 0f
        scaleX = 1f
        scaleY = 1f
        translationX = 0f
        translationY = 0f
        if (handleColor != 0) tint(handleColor) else invalidate()
    }

    /**
     * Restores the handle layer type to the committed layer type. This can be used to reset the
     * handle layer type after an animation.
     */
    fun restoreLayerType() {
        setLayerType(committedLayerType, /* paint= */ null)
    }

    override fun onHoverChanged(hovered: Boolean) {
        super.onHoverChanged(hovered)
        when {
            hovered -> animateHandlePadding(HANDLE_HOVER_ANIM_DURATION, handleHoverEnterPadding)
            !isPressed -> animateHandlePadding(HANDLE_HOVER_ANIM_DURATION, HANDLE_DEFAULT_PADDING)
        }
    }

    override fun setPressed(pressed: Boolean) {
        if (isPressed == pressed) return
        super.setPressed(pressed)
        if (pressed) {
            animateHandlePadding(HANDLE_PRESS_ANIM_DURATION, handlePressDownPadding)
        } else {
            animateHandlePadding(HANDLE_PRESS_ANIM_DURATION, HANDLE_DEFAULT_PADDING)
        }
    }

    private fun animateHandlePadding(duration: Long, endPadding: Int) {
        if (usesTabletMenuMotion) return
        if (handleAnimator.isRunning) {
            handleAnimator.cancel()
            handleAnimator.removeAllListeners()
        }
        handleAnimator.apply {
            doOnStart { setLayerType(View.LAYER_TYPE_HARDWARE, /* paint= */ null) }
            doOnEnd { restoreLayerType() }
            this.duration = duration
            setIntValues(paddingLeft, endPadding)
            addUpdateListener { animator ->
                padding = animator.animatedValue as Int
                invalidate()
            }
            start()
        }
    }

    private fun loadDimensionPixelSize(@DimenRes resourceId: Int): Int {
        return context.resources.getDimensionPixelSize(resourceId, 0)
    }

    override fun tint(color: Int) {
        handlePaint.color = color
        invalidate()
    }

    override fun getTint(): Int {
        return handlePaint.color
    }

    override fun finalizeHandleColor(color: Int) {
        handleColor = color
        tint(color)
    }

    override fun asView(): View {
        return this
    }

    companion object {
        /** The duration of animations related to hover state. */
        private const val HANDLE_HOVER_ANIM_DURATION = 300L
        /** The duration of animations related to pressed state. */
        private const val HANDLE_PRESS_ANIM_DURATION = 200L
        /** Default horizontal padding. */
        private const val HANDLE_DEFAULT_PADDING = 0
    }
}

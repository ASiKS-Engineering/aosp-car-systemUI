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

package com.android.systemui.car.minimizedcontrols

import android.content.Context
import android.graphics.Outline
import android.util.AttributeSet
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * A custom view to display minimized media controls with dynamic responsive adaptation across:
 * - Small Bucket (< R.dimen.minimized_controls_breakpoint_medium): Circle Play/Pause button, no metadata, car_padding_1/2 spacing.
 * - Medium Bucket (R.dimen.minimized_controls_breakpoint_medium to < R.dimen.minimized_controls_breakpoint_wide): Pill Play/Pause button stretches from R.dimen.minimized_controls_pill_min_width up to R.dimen.minimized_controls_pill_max_width.
 * - Wide Bucket (>= R.dimen.minimized_controls_breakpoint_wide): Metadata block VISIBLE (flex: 1), while Pill contracts to R.dimen.minimized_controls_pill_min_width and stretches back up to R.dimen.minimized_controls_pill_max_width.
 * Paddings/margins grow proportionally using framework car_padding_* values as container expands.
 */
class MinimizedMediaControlsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val albumArtSpacer: View
    private val metadataContainer: View
    private val titleView: TextView
    private val actionButtonsContainer: View
    private val playPauseButton: ImageButton
    private val actionSpacer1: View
    private val actionSpacer2: View

    private val albumArtRadiusPx: Int
    private val layoutTokens: ResponsiveLayoutTokens

    init {
        LayoutInflater.from(context).inflate(R.layout.minimized_media_controls_view, this, true)
        layoutTokens = ResponsiveLayoutTokens.from(context.resources)

        albumArtSpacer = findViewById(R.id.album_art_spacer)
        metadataContainer = findViewById(R.id.metadata_container)
        titleView = findViewById(R.id.title)
        actionButtonsContainer = findViewById(R.id.action_buttons_container)
        playPauseButton = findViewById(R.id.play_pause_button)
        actionSpacer1 = findViewById(R.id.action_spacer_1)
        actionSpacer2 = findViewById(R.id.action_spacer_2)

        albumArtRadiusPx = context.resources.getDimensionPixelSize(R.dimen.minimized_controls_album_art_radius)

        findViewById<ImageView>(R.id.media_widget_app_icon)?.let { icon ->
            icon.outlineProvider = OvalOutlineProvider
            icon.clipToOutline = true
        }

        findViewById<ImageView>(R.id.album_art)?.let { albumArt ->
            albumArt.outlineProvider = RoundedCornerOutlineProvider(albumArtRadiusPx.toFloat())
            albumArt.clipToOutline = true
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthPx = MeasureSpec.getSize(widthMeasureSpec)
        if (widthPx < layoutTokens.smallMinPx) {
            visibility = View.INVISIBLE
            setMeasuredDimension(0, 0)
            return
        }
        if (visibility == View.INVISIBLE) {
            visibility = View.VISIBLE
        }
        applyResponsiveLayout(widthPx)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun applyResponsiveLayout(widthPx: Int) {
        val targets = ResponsiveLayoutTargets(
            metadataContainer = metadataContainer,
            avatarSpacer = albumArtSpacer,
            actionSpacer1 = actionSpacer1,
            actionSpacer2 = actionSpacer2,
            actionButtonsContainer = actionButtonsContainer,
            primaryPillButton = playPauseButton
        )
        MinimizedControlsResponsiveUtils.applyResponsiveLayout(widthPx, targets, layoutTokens)
        val bottomMarginPx = if (widthPx >= layoutTokens.wideBreakpointPx) {
            layoutTokens.padding0Px
        } else {
            0
        }
        val lp = titleView.layoutParams as? ViewGroup.MarginLayoutParams
        if (lp != null && lp.bottomMargin != bottomMarginPx) {
            lp.bottomMargin = bottomMarginPx
            titleView.layoutParams = lp
        }
    }

    private class RoundedCornerOutlineProvider(private val radiusPx: Float) : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
        }
    }

    private object OvalOutlineProvider : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setOval(0, 0, view.width, view.height)
        }
    }
}

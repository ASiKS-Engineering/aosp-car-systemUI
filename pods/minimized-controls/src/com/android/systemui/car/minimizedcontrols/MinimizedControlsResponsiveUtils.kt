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

import android.content.res.Resources
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.android.systemui.car.minimizedcontrols.R

/**
 * Immutable cached layout tokens for Minimized Controls responsive breakpoint scaling.
 */
data class ResponsiveLayoutTokens(
    val mediumBreakpointPx: Int,
    val wideBreakpointPx: Int,
    val smallMinPx: Int,
    val smallStretchThresholdPx: Int,
    val wideExpandThresholdPx: Int,
    val wideMaxPx: Int,
    val buttonSizePx: Int,
    val pillMinWidthPx: Int,
    val pillMaxWidthPx: Int,
    val avatarTotalWidthPx: Int,
    val padding0Px: Int,
    val padding1Px: Int,
    val padding2Px: Int,
    val padding3Px: Int
) {
    companion object {
        /**
         * Resolves and caches all responsive dimension tokens from [Resources].
         */
        @JvmStatic
        fun from(resources: Resources): ResponsiveLayoutTokens {
            return ResponsiveLayoutTokens(
                mediumBreakpointPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_breakpoint_medium
                ),
                wideBreakpointPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_breakpoint_wide
                ),
                smallMinPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_breakpoint_small_min
                ),
                smallStretchThresholdPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_breakpoint_small_stretch_threshold
                ),
                wideExpandThresholdPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_breakpoint_wide_expand_threshold
                ),
                wideMaxPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_breakpoint_wide_max
                ),
                buttonSizePx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_button_size
                ),
                pillMinWidthPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_pill_min_width
                ),
                pillMaxWidthPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_pill_max_width
                ),
                avatarTotalWidthPx = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_album_art_container_size
                ),
                padding0Px = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_padding_0
                ),
                padding1Px = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_padding_1
                ),
                padding2Px = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_padding_2
                ),
                padding3Px = resources.getDimensionPixelSize(
                    R.dimen.minimized_controls_padding_3
                )
            )
        }
    }
}

/**
 * Structural views participating in the Minimized Controls responsive continuum.
 */
data class ResponsiveLayoutTargets(
    val metadataContainer: View?,
    val avatarSpacer: View?,
    val actionSpacer1: View?,
    val actionSpacer2: View?,
    val actionButtonsContainer: View?,
    val primaryPillButton: View
)

/**
 * Shared responsive layout and dimension helper utilities across Minimized Control pods.
 */
object MinimizedControlsResponsiveUtils {

    /**
     * Applies responsive structural layout across Small, Medium, and Wide breakpoint buckets.
     */
    @JvmStatic
    fun applyResponsiveLayout(
        widthPx: Int,
        targets: ResponsiveLayoutTargets,
        tokens: ResponsiveLayoutTokens
    ) {
        if (widthPx < tokens.mediumBreakpointPx) {
            // Small Bucket (< mediumBreakpointPx): Circle Primary Action, No Metadata.
            targets.metadataContainer?.visibility = View.GONE
            setContainerFlex(targets.metadataContainer, weight = 0f)
            setContainerFlex(targets.avatarSpacer, weight = 0f)
            setContainerFlex(targets.actionButtonsContainer, weight = 0f)

            setViewWidth(targets.primaryPillButton, tokens.buttonSizePx)
            if (widthPx < tokens.smallStretchThresholdPx) {
                val outerGap = tokens.padding1Px + (widthPx - tokens.smallMinPx).coerceAtLeast(0)
                setViewWidth(targets.avatarSpacer, outerGap.coerceAtMost(tokens.padding3Px))
                setViewWidth(targets.actionSpacer1, tokens.padding1Px)
                setViewWidth(targets.actionSpacer2, tokens.padding1Px)
            } else {
                setViewWidth(targets.avatarSpacer, tokens.padding3Px)
                val usedFixedPx = tokens.avatarTotalWidthPx + 3 * tokens.buttonSizePx +
                    (tokens.padding3Px * 3)
                val innerGap = ((widthPx - usedFixedPx) / 2f).toInt()
                    .coerceAtLeast(tokens.padding1Px)
                setViewWidth(targets.actionSpacer1, innerGap)
                setViewWidth(targets.actionSpacer2, innerGap)
            }
            return
        }

        if (widthPx < tokens.wideBreakpointPx) {
            // Medium Bucket (mediumBreakpointPx to < wideBreakpointPx): Pill Primary Action.
            targets.metadataContainer?.visibility = View.GONE
            setContainerFlex(targets.metadataContainer, weight = 0f)
            setContainerFlex(targets.avatarSpacer, weight = 0f)
            setContainerFlex(targets.actionButtonsContainer, weight = 0f)

            setViewWidth(targets.avatarSpacer, tokens.padding2Px)

            val usedFixedPx = tokens.avatarTotalWidthPx + (2 * tokens.buttonSizePx) +
                (tokens.padding3Px * 2) + tokens.padding2Px + (tokens.padding1Px * 2)
            val availablePillWidth = widthPx - usedFixedPx
            if (availablePillWidth < tokens.pillMaxWidthPx) {
                val pillWidth = availablePillWidth.coerceIn(
                    tokens.pillMinWidthPx,
                    tokens.pillMaxWidthPx
                )
                setViewWidth(targets.primaryPillButton, pillWidth)
                setViewWidth(targets.actionSpacer1, tokens.padding1Px)
                setViewWidth(targets.actionSpacer2, tokens.padding1Px)
            } else {
                setViewWidth(targets.primaryPillButton, tokens.pillMaxWidthPx)
                val usedWithMaxPill = tokens.avatarTotalWidthPx + tokens.pillMaxWidthPx +
                    (2 * tokens.buttonSizePx) + (tokens.padding3Px * 2) + tokens.padding2Px
                val innerGap = ((widthPx - usedWithMaxPill) / 2f).toInt()
                    .coerceAtLeast(tokens.padding1Px)
                setViewWidth(targets.actionSpacer1, innerGap)
                setViewWidth(targets.actionSpacer2, innerGap)
            }
            return
        }

        // Wide Bucket (>= wideBreakpointPx): Metadata Block VISIBLE (flex: 1).
        targets.metadataContainer?.visibility = View.VISIBLE
        setContainerFlex(targets.metadataContainer, 1f)
        setContainerFlex(targets.avatarSpacer, weight = 0f)
        setContainerFlex(targets.actionButtonsContainer, weight = 0f)

        setViewWidth(targets.avatarSpacer, tokens.padding2Px)
        setMarginEnd(targets.metadataContainer, tokens.padding2Px)
        setViewWidth(targets.actionSpacer1, tokens.padding1Px)
        setViewWidth(targets.actionSpacer2, tokens.padding1Px)

        val extraWidth = widthPx - tokens.wideBreakpointPx
        val isExpanded = extraWidth >= (tokens.wideExpandThresholdPx - tokens.wideBreakpointPx)
        if (!isExpanded) {
            setViewWidth(targets.primaryPillButton, tokens.pillMinWidthPx)
        } else {
            val expandRatio = ((widthPx - tokens.wideExpandThresholdPx).toFloat() /
                (tokens.wideMaxPx - tokens.wideExpandThresholdPx)).coerceIn(0f, 1f)
            val pillWidth = (
                tokens.pillMinWidthPx + expandRatio *
                    (tokens.pillMaxWidthPx - tokens.pillMinWidthPx)
                ).toInt().coerceIn(tokens.pillMinWidthPx, tokens.pillMaxWidthPx)
            setViewWidth(targets.primaryPillButton, pillWidth)
        }
    }

    /**
     * Updates view width if modified, avoiding redundant layout invalidation.
     */
    @JvmStatic
    fun setViewWidth(view: View?, widthPx: Int) {
        val target = view ?: return
        val lp = target.layoutParams ?: return
        if (lp.width == widthPx) return
        lp.width = widthPx
        target.layoutParams = lp
    }

    /**
     * Updates end margin if modified, avoiding redundant layout invalidation.
     */
    @JvmStatic
    fun setMarginEnd(view: View?, marginPx: Int) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.marginEnd == marginPx) return
        lp.marginEnd = marginPx
        view.layoutParams = lp
    }

    /**
     * Updates linear layout weight and width if modified.
     */
    @JvmStatic
    fun setContainerFlex(container: View?, weight: Float) {
        val view = container ?: return
        val lp = view.layoutParams as? LinearLayout.LayoutParams ?: return
        if (lp.weight == weight && (weight == 0f || lp.width == 0)) return
        lp.weight = weight
        if (weight > 0f) lp.width = 0
        view.layoutParams = lp
    }
}

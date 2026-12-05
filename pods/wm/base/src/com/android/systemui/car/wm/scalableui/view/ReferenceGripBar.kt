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

package com.android.systemui.car.wm.scalableui.view

import android.content.Context
import android.graphics.drawable.LayerDrawable
import android.util.AttributeSet
import android.util.Log
import android.view.Gravity
import com.android.systemui.car.shared.R

/**
 * A reference grip bar view with customizable handle bar position
 *
 * To use this class, the grip_bar_background drawable MUST be a LayerDrawable with the handle
 * layer identified by R.id.grip_bar_handle.
 */
open class ReferenceGripBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
    defStyleRes: Int = 0
) : GripBarBase(context, attrs, defStyleAttr, defStyleRes) {

    init {
        setBackgroundResource(R.drawable.grip_bar_background)
    }

    override fun setHandlePosition(isHorizontal: Boolean, handleBarPositionString: String?) {
        val currentBackground = background as? LayerDrawable ?: run {
            throw IllegalStateException("Background is not the expected LayerDrawable: $background")
        }

        val res = context.resources
        val handleMargin = res.getDimensionPixelSize(R.dimen.panel_grip_bar_decor_top_margin)
        val decorWidth = res.getDimensionPixelSize(R.dimen.panel_grip_bar_decor_width)
        val decorHeight = res.getDimensionPixelSize(R.dimen.panel_grip_bar_decor_height)

        // Determine dimensions based on orientation
        val w = if (isHorizontal) decorHeight else decorWidth
        val h = if (isHorizontal) decorWidth else decorHeight

        // Base gravity is centered on the cross-axis
        var gravity = if (isHorizontal) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
        var left = 0; var top = 0; var right = 0; var bottom = 0

        val halfMargin = handleMargin / 2

        when (handleBarPositionString) {
            "START" -> {
                gravity = gravity or (if (isHorizontal) Gravity.LEFT else Gravity.TOP)
                if (isHorizontal) left = handleMargin else top = handleMargin
            }
            "END" -> {
                gravity = gravity or (if (isHorizontal) Gravity.RIGHT else Gravity.BOTTOM)
                if (isHorizontal) right = handleMargin else bottom = handleMargin
            }
            else -> { // Default and "CENTER"
                gravity = gravity or if (isHorizontal) {
                    Gravity.CENTER_HORIZONTAL
                } else {
                    Gravity.CENTER_VERTICAL
                }
                if (isHorizontal) {
                    left = halfMargin
                    right = halfMargin
                } else {
                    top = halfMargin
                    bottom = halfMargin
                }
            }
        }

        val mutatedDrawable = currentBackground.mutate() as LayerDrawable
        val handleIndex = mutatedDrawable.findIndexByLayerId(R.id.grip_bar_handle)

        if (handleIndex == -1) {
            Log.e(TAG, "Cannot find grip bar handle")
            return
        }

        with(mutatedDrawable) {
            setLayerGravity(handleIndex, gravity)
            setLayerWidth(handleIndex, w)
            setLayerHeight(handleIndex, h)
            setLayerInset(handleIndex, left, top, right, bottom)
        }

        background = mutatedDrawable
    }

    companion object {
        private val TAG = ReferenceGripBar::class.simpleName
    }
}

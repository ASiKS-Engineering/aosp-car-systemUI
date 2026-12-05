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
package com.android.systemui.car.wm.scalableui.view.overlay

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.android.internal.graphics.drawable.BackgroundBlurDrawable

/**
 * An overlay panel that can be used for blur effect or can be used to overlay a panel while in
 * split mode.
 */
class DefaultPanelOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ConstraintLayout(context, attrs, defStyleAttr), PanelOverlay {

    private val appIcon: ImageView
    private var panelBlurDrawable: BackgroundBlurDrawable? = null
    private var bgColor: Int = 0
    private var blurRadius: Int = 0

    init {
        LayoutInflater.from(context).inflate(R.layout.car_panel_overlay, this, true)
        appIcon = findViewById(R.id.app_icon)
        bgColor = ContextCompat.getColor(context, R.color.car_overlay_panel_background)
        blurRadius = context.resources.getInteger(R.integer.car_overlay_panel_blur_radius)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        if (blurRadius > 0) {
            val blurDrawable = viewRootImpl.createBackgroundBlurDrawable()
            blurDrawable.setBlurRadius(blurRadius)
            blurDrawable.setColor(bgColor)
            this.background = blurDrawable
            this.panelBlurDrawable = blurDrawable
        } else {
            setBackgroundColor(bgColor)
        }
    }

    /**
     * Update the icon displayed in the center.
     */
    override fun setAppIcon(drawable: Drawable?) {
        appIcon.setImageDrawable(drawable ?: context.getDrawable(R.drawable.ic_default_app))
    }

    /**
     * Update background color using a color integer.
     */
    override fun setPanelColor(color: Int) {
        bgColor = color
        panelBlurDrawable?.setColor(color) ?: setBackgroundColor(color)
    }
}

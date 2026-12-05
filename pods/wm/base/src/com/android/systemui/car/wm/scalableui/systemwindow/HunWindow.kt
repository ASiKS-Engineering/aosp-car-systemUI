/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.systemui.car.wm.scalableui.systemwindow

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.view.Gravity
import android.view.WindowManager
import com.android.car.scalableui.loader.xml.parser.HunPanelParser
import com.android.systemui.car.wm.scalableui.EventDispatcher
import com.android.systemui.car.wm.scalableui.panel.panelupdates.PanelUpdateConsumer

/**
 * An implementation of [SystemUiWindow] for Heads-Up Notifications (Huns).
 */
class HunWindow(
    context: Context,
    displayManager: DisplayManager,
    consumer: PanelUpdateConsumer,
    eventDispatcher: EventDispatcher,
    displayId: Int
) : SystemUiWindowBase(
    context,
    displayManager,
    consumer,
    eventDispatcher,
    HunPanelParser.HUN_PANEL_ID,
    displayId
) {

    /**
     * Returns the [WindowManager.LayoutParams] used for laying out the HUN window, or `null` if
     * bounds or display metrics are unavailable.
     */
    override fun getLayoutParams(): WindowManager.LayoutParams? {
        val bounds = panelUpdateConsumer.getBounds(id) ?: return null
        val metrics = displayMetrics ?: return null

        val lp = WindowManager.LayoutParams(
            bounds.width(),
            bounds.height(),
            WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        // Needed for passing touches through HUN's scrim/transparent area to application underneath.
        lp.privateFlags = WindowManager.LayoutParams.PRIVATE_FLAG_TRUSTED_OVERLAY
        lp.gravity = gravity

        val screenWidth = metrics.widthPixels
        lp.x = when (horizontalGravity(lp.gravity)) {
            Gravity.RIGHT -> screenWidth - bounds.right
            Gravity.CENTER_HORIZONTAL -> bounds.centerX() - screenWidth / 2
            else -> bounds.left
        }

        val screenHeight = metrics.heightPixels
        lp.y = when (verticalGravity(lp.gravity)) {
            Gravity.BOTTOM -> screenHeight - bounds.bottom
            Gravity.CENTER_VERTICAL -> bounds.centerY() - screenHeight / 2
            else -> bounds.top
        }

        lp.horizontalMargin = 0f
        lp.verticalMargin = 0f
        lp.windowAnimations = 0
        lp.title = WINDOW_TITLE
        return lp
    }

    /** Returns the gravity for the Hun window. */
    val gravity: Int
        get() {
            val panelGravity = panelUpdateConsumer.getGravity(id)
            return horizontalGravity(panelGravity) or verticalGravity(panelGravity)
        }

    /**
     * Returns the horizontal gravity component from [gravity], defaulting to
     * [Gravity.CENTER_HORIZONTAL] if no horizontal gravity is specified.
     */
    private fun horizontalGravity(gravity: Int): Int {
        val hGravity = gravity and Gravity.HORIZONTAL_GRAVITY_MASK
        return if (hGravity != Gravity.NO_GRAVITY) hGravity else Gravity.CENTER_HORIZONTAL
    }

    /**
     * Returns the vertical gravity component from [gravity], defaulting to [Gravity.TOP]
     * if no vertical gravity is specified.
     */
    private fun verticalGravity(gravity: Int): Int {
        val vGravity = gravity and Gravity.VERTICAL_GRAVITY_MASK
        return if (vGravity != Gravity.NO_GRAVITY) vGravity else Gravity.TOP
    }

    companion object {
        /** Title for the Heads-Up Notification window. */
        const val WINDOW_TITLE = "HeadsUpNotification"
    }
}

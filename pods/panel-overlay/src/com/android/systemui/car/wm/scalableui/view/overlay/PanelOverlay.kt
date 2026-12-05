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

import android.graphics.drawable.Drawable

/**
 * An overlay panel that can be used for blur effect or can be used to overlay a panel while in
 * split mode.
 */
interface PanelOverlay {
    /**
     * Updates the app icon with given drawable.
     * Using 'Drawable?' allows you to pass null to clear the icon.
     *
     * @param drawable The drawable to set as the app icon, or null to clear it.
     */
    fun setAppIcon(drawable: Drawable?)

    /**
     * Updates the panel background color.
     *
     * @param color The color integer to set as the panel background.
     */
    fun setPanelColor(color: Int)
}

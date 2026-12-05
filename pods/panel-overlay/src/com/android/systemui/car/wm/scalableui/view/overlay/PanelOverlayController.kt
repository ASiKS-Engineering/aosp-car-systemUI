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

import android.car.CarOccupantZoneManager
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.UserHandle
import android.util.Log
import android.view.View
import com.android.car.scalableui.loader.xml.parser.PanelControllerParser.BACKGROUND_COLOR_TAG
import com.android.car.scalableui.loader.xml.parser.PanelControllerParser.OVERLAY_PANEL_ID_TAG
import com.android.car.scalableui.manager.StateManager
import com.android.car.scalableui.model.PanelControllerMetadata
import com.android.car.scalableui.model.PanelState
import com.android.car.scalableui.panel.DecorPanelController
import com.android.systemui.car.wm.scalableui.panel.PanelUtils
import com.android.systemui.car.wm.scalableui.panel.controller.DecorPanelViewMap
import com.android.systemui.car.wm.scalableui.view.DecorPanelControllerBase
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import javax.inject.Provider

/**
 * A controller for a [PanelOverlay] view.
 *
 * This controller manages an overlay that provides a visual effect, typically a blurred
 * background and a centered app icon.
 */
class PanelOverlayController @AssistedInject constructor(
    @Assisted panelId: String,
    @Assisted metadata: PanelControllerMetadata,
    @DecorPanelViewMap decorPanelViewMap: Map<Class<*>, @JvmSuppressWildcards Provider<View>>,
    private val context: Context,
    private val panelUtils: PanelUtils
) : DecorPanelControllerBase(panelId, metadata, decorPanelViewMap),
    StateManager.PanelStateObserver {

    private var isVisible: Boolean = false
    private var panelOverlay: PanelOverlay? = null
    private var overlayPanelId: String? = null
    private var backgroundColorInt: String? = null

    init {
        init(metadata)
        isVisible = isPanelVisible()
        StateManager.getInstance().addPanelStateObserver(this, panelId)
    }

    private fun isPanelVisible(): Boolean {
        val currentVariant = panelUtils.getCurrentVariant(mPanelId)
        return currentVariant != null && currentVariant.isVisible
    }

    override fun onBeforePanelStateChanged(
        changedPanelIds: Set<String>,
        toPanelStates: Map<String, PanelState>
    ) {
        if (changedPanelIds.contains(mPanelId)) {
            val currentVis = isPanelVisible()
            if (currentVis != isVisible && currentVis) {
                (panelOverlay as? View)?.post { updateAppIcon() }
            }
            isVisible = currentVis
        }
    }

    override fun onPanelStateChanged(
        changedPanelIds: Set<String>,
        toPanelStates: Map<String, PanelState>
    ) {
        // no-op
    }

    @AssistedFactory
    interface Factory : DecorPanelController.Factory<PanelOverlayController> {
        override fun create(
            panelId: String,
            metadata: PanelControllerMetadata
        ): PanelOverlayController
    }

    override fun initView(): View {
        val view = super.initView()
        if (view is PanelOverlay) {
            panelOverlay = view
            backgroundColorInt?.toIntOrNull()?.let {
                panelOverlay?.setPanelColor(it)
            }
        } else {
            throw RuntimeException("PanelOverlayController must have a PanelOverlay view")
        }
        return view
    }

    private fun init(metadata: PanelControllerMetadata) {
        overlayPanelId = metadata.getStringConfiguration(OVERLAY_PANEL_ID_TAG)
        backgroundColorInt = metadata.getStringConfiguration(BACKGROUND_COLOR_TAG)
    }

    override fun destroy() {
        super.destroy()
        StateManager.getInstance().removePanelStateObserver(this)
    }

    private fun getAppIcon(packageName: String?, userId: Int): Drawable? {
        logIfDebuggable { "$mPanelId getAppIcon: packageName=$packageName, userId=$userId" }
        if (packageName == null) {
            logIfDebuggable{ "$mPanelId can't set app icon as package name is null." }
            return null
        }
        return try {
            if (userId != CarOccupantZoneManager.INVALID_USER_ID) {
                val userContext = context.createContextAsUser(UserHandle.of(userId), 0)
                userContext.packageManager.getApplicationIcon(packageName)
            } else {
                context.packageManager.getApplicationIcon(packageName)
            }
        } catch (e: Exception) {
            Log.e(
                TAG,
                "$mPanelId could not find app icon for package name $packageName " +
                        "for user $userId",
                e
            )
            null
        }
    }

    private fun updateAppIcon() {
        val taskPanel = panelUtils.getTaskPanel { it.panelId == overlayPanelId }
        val topTaskInfo = taskPanel?.topTaskInfo
        val icon = topTaskInfo?.let {
            getAppIcon(panelUtils.getTaskPackageName(it), it.userId)
        }
        panelOverlay?.setAppIcon(icon)
    }

    companion object {
        private val TAG = PanelOverlayController::class.java.simpleName
    }
}

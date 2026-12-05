/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.systemui.car.wm.scalableui.panel.controller

import android.annotation.SuppressLint
import android.app.ActivityManager.RunningTaskInfo
import android.car.content.pm.CarPackageManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo.RESIZE_MODE_RESIZEABLE
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.hardware.input.InputManager
import android.os.Build
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.window.WindowContainerTransaction
import com.android.car.scalableui.manager.StateManager
import com.android.car.scalableui.model.Event
import com.android.car.scalableui.panel.PanelPool
import com.android.systemui.car.CarServiceProvider
import com.android.systemui.car.displaycompat.CarDisplayCompatUtils
import com.android.systemui.car.shared.R
import com.android.systemui.car.wm.scalableui.EventDispatcher
import com.android.systemui.car.wm.scalableui.panel.TaskPanelInfoRepository
import com.android.systemui.car.wm.scalableui.panel.ui.CompatibilityToolbar
import com.android.systemui.car.wm.scalableui.panel.ui.CompatibilityToolbarState
import com.android.systemui.car.wm.scalableui.panel.ui.CompatibilityToolbarUiState
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.DEVICE_ORIENTATION_TOKEN_ID
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.ORIENTATION_LAND
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.ORIENTATION_PORT
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.SYSTEM_ENTER_IMMERSIVE_EVENT_ID
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.SYSTEM_EXIT_IMMERSIVE_EVENT_ID
import com.android.systemui.dagger.qualifiers.Main
import com.android.wm.shell.ShellTaskOrganizer
import com.android.wm.shell.automotive.AutoCaptionBarViewController
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.util.concurrent.Executor
import java.util.function.Supplier

/**
 * A controller that creates and manages a [CompatibilityToolbar] for a task window.
 *
 * This class acts as a factory for the task's caption bar (toolbar) and wires up its UI controls
 * to system-level actions. It handles:
 * - **Back Navigation**: Injects a system back key event.
 * - **Closing Task**: Uses [ShellTaskOrganizer] to remove the task.
 * - **Aspect Ratio**: Launches the per-app aspect ratio settings screen.
 * - **Fullscreen Toggle**: Dispatches an event to enter/exit immersive mode.
 *
 * It is instantiated via an [AssistedFactory] for a specific `panelId` and registers itself
 * with a [PanelUpdateConsumer] to receive updates about the panel's state.
 *
 * TODO(b/440110664): polish UI and logic
 *
 * @property context The application context.
 * @property shellTaskOrganizer The shell component for managing task windows.
 * @property eventDispatcher A dispatcher for sending system-wide events.
 * @property uiState The state holder for the toolbar UI.
 * @property taskPanelInfoRepository Repository for querying task information across panels.
 * @property carServiceProvider Provider for connecting to Car Service.
 * @property mainExecutor The executor for the main thread.
 * @property panelId The unique identifier of the panel this toolbar is associated with.
 * @see AutoCaptionBarViewController
 * @see CompatibilityToolbar
 * @see PanelUpdateConsumer
 */
@SuppressLint("MissingPermission")
class CompatibilityToolbarController
@AssistedInject
constructor(
    private val context: Context,
    private val shellTaskOrganizer: ShellTaskOrganizer,
    private val eventDispatcher: EventDispatcher,
    private val uiState: CompatibilityToolbarUiState,
    private val taskPanelInfoRepository: TaskPanelInfoRepository,
    private val carServiceProvider: CarServiceProvider,
    @Main private val mainExecutor: Executor,
    @Assisted private val panelId: String,
) : TaskToolbarController {

    private var carPackageManager: CarPackageManager? = null
    private val carServiceOnConnectedListener =
        CarServiceProvider.CarServiceOnConnectedListener { car ->
            carPackageManager = car.getCarManager(CarPackageManager::class.java)
        }

    private val taskPanelChangeListener =
        TaskPanelInfoRepository.TaskPanelChangeListener { changedPanelId, _ ->
            if (changedPanelId == panelId) {
                mainExecutor.execute { handleTopTaskChanged() }
            }
        }

    val displayId: Int =
        PanelPool.getInstance().getPanel(panelId)?.displayId ?: Display.INVALID_DISPLAY

    init {
        carServiceProvider.addListener(carServiceOnConnectedListener)
        taskPanelInfoRepository.addChangeListener(taskPanelChangeListener)
    }

    override fun onDestroy() {
        taskPanelInfoRepository.removeChangeListener(taskPanelChangeListener)
        carServiceProvider.removeListener(carServiceOnConnectedListener)
    }

    override fun createView(taskInfo: RunningTaskInfo): View {
        return createView(taskInfo, Rect())
    }

    override fun createView(taskInfo: RunningTaskInfo, captionBarBounds: Rect): View {
        val bounds = if (!captionBarBounds.isEmpty) {
            captionBarBounds
        } else {
            PanelPool.getInstance().getPanel(panelId)?.taskToolbarBounds ?: Rect()
        }
        val isVertical = bounds.height() > bounds.width()
        return CompatibilityToolbar(context, isVertical = isVertical).apply {
            // Configure aspect ratio button based on task info availability.
            updateButtonVisibility(this, taskInfo)
            setupButtonClickListener(this, taskInfo)
        }
    }

    override fun updateView(captionView: View, taskInfo: RunningTaskInfo) {
        (captionView as? CompatibilityToolbar)?.let { toolbar ->
            updateButtonVisibility(toolbar, taskInfo)
            setupButtonClickListener(toolbar, taskInfo)
        } ?: run {
            logIfDebuggable { "captionView could not be casted to CompatibilityToolbar" }
        }
    }

    private fun handleTopTaskChanged() {
        updateToolbarUiState()
        if (!isImmersive()) {
            return
        }
        val topTask = taskPanelInfoRepository.getTopVisibleTaskOnPanel(panelId)
        if (topTask != null && carPackageManager == null) {
            logIfDebuggable { "CarPackageManager not connected yet; skipping compat check" }
            return
        }
        val requiresCompat = topTask?.let { task ->
            val packageName = CarDisplayCompatUtils.getPackageName(task)
            CarDisplayCompatUtils.requiresDisplayCompat(packageName, task.userId, carPackageManager)
        } ?: false

        if (!requiresCompat) {
            val exitEvent = createImmersiveEvent(SYSTEM_EXIT_IMMERSIVE_EVENT_ID)
            eventDispatcher.executeEvent(exitEvent)
        }
    }

    private fun updateButtonVisibility(
        compatibilityToolbar: CompatibilityToolbar,
        taskInfo: RunningTaskInfo
    ) {
        val taskIsValid = taskInfo.topActivity != null
        val isActivityResizable = taskInfo.topActivityInfo?.resizeMode == RESIZE_MODE_RESIZEABLE
        val aspectRatioVisible = taskIsValid && !isActivityResizable
        compatibilityToolbar.apply {
            aspectRatioButton?.visibility = if (aspectRatioVisible) View.VISIBLE else View.GONE
            displayDensityButton?.visibility =
                if (taskIsValid) View.VISIBLE else View.GONE
        }
    }

    private fun setupButtonClickListener(
        compatibilityToolbar: CompatibilityToolbar,
        taskInfo: RunningTaskInfo
    ) {
        taskInfo.topActivity?.let { topActivityComponent ->
            compatibilityToolbar.aspectRatioButton?.setOnClickListener {
                sendAspectRatioIntent(topActivityComponent, taskInfo.userId)
            }

            compatibilityToolbar.displayDensityButton?.setOnClickListener {
                sendDisplayDensityIntent(
                    topActivityComponent,
                    taskInfo.userId,
                    taskInfo.displayId
                )
            }
        }

        // Configure other buttons using modern lambda syntax.
        compatibilityToolbar.backButton?.setOnClickListener { sendBackEvent(taskInfo.displayId) }
        compatibilityToolbar.closeButton?.setOnClickListener {
            logIfDebuggable { "Close button clicked: $taskInfo" }
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivityAsUser(homeIntent, UserHandle.of(taskInfo.userId))
            taskInfo.let { info ->
                val wct = WindowContainerTransaction().apply { removeTask(info.token) }
                shellTaskOrganizer.applyTransaction(wct)
            }
        }
        compatibilityToolbar.fullscreenButton?.setOnClickListener {
            getImmersiveEvent()?.let {
                eventDispatcher.executeEvent(
                    it
                )
            }
            shellTaskOrganizer.restartTaskProcessIfVisible(taskInfo.token)
        }
    }

    private fun updateToolbarUiState() {
        val panel = PanelPool.getInstance().getPanel(panelId)
        val panelIsVisible = panel?.isVisible == true
        val panelState = StateManager.getPanelState(panelId)
        val currentVariant = panelState?.currentVariant
        val exitImmersiveEvent =
            Event.Builder(SYSTEM_EXIT_IMMERSIVE_EVENT_ID)
                .setPanelId(panelId)
                .build()
        val hasExitTransition = panelState?.getTransition(exitImmersiveEvent) != null
        val immersiveTargetVariant = if (hasExitTransition) {
            currentVariant
        } else {
            val enterImmersiveEvent =
                Event.Builder(SYSTEM_ENTER_IMMERSIVE_EVENT_ID)
                    .setPanelId(panelId)
                    .build()
            panelState?.getTransition(enterImmersiveEvent)?.toVariant
        }

        logIfDebuggable {
            "Current variant: ${currentVariant?.idName}, " +
                    "immersiveTargetVariant: ${immersiveTargetVariant?.idName}, " +
                    "visibility: $panelIsVisible"
        }
        uiState.updateToolbarState(currentVariant, immersiveTargetVariant, panelIsVisible)
    }

    private fun isImmersive(): Boolean =
        uiState.uiState.value is CompatibilityToolbarState.Immersive

    private fun getImmersiveEvent(): Event? {
        val panel = PanelPool.getInstance().getPanel(panelId)
        if (panel == null) {
            logIfDebuggable { "Panel not found for panelId: $panelId" }
            return null
        }
        updateToolbarUiState()
        val eventId = when (uiState.uiState.value) {
            is CompatibilityToolbarState.Immersive -> {
                // If the toolbar is already immersive, the button should disable it (toggle off).
                SYSTEM_EXIT_IMMERSIVE_EVENT_ID
            }

            is CompatibilityToolbarState.NonImmersive -> {
                // If the toolbar is non-immersive, the button should enable immersive (toggle on).
                SYSTEM_ENTER_IMMERSIVE_EVENT_ID
            }
        }
        return createImmersiveEvent(eventId)
    }

    private fun createImmersiveEvent(eventId: String): Event {
        val isLandscape =
            context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val currentDeviceOrientation =
            if (isLandscape) ORIENTATION_LAND else ORIENTATION_PORT
        return Event.Builder(eventId)
            .setPanelId(panelId)
            .addToken(DEVICE_ORIENTATION_TOKEN_ID, currentDeviceOrientation)
            .build()
    }

    private fun sendAspectRatioIntent(topActivity: ComponentName, userId: Int) {
        val intent =
            Intent(ASPECT_RATIO_SHOW_DIALOG_ACTION).apply {
                `package` = getSettingsPackageName(userId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                putExtra(ASPECT_RATIO_SHOW_DIALOG_EXTRA_KEY_CMP_NAME, topActivity)
                putExtra(ASPECT_RATIO_SHOW_DIALOG_EXTRA_KEY_UID, userId)
            }
        context.startActivityAsUser(intent, UserHandle.of(userId))
        logIfDebuggable { "sendAspectRatioIntent: $intent" }
    }

    private fun sendDisplayDensityIntent(topActivity: ComponentName, userId: Int, displayId: Int) {
        val intent =
            Intent(DISPLAY_DENSITY_SHOW_DIALOG_ACTION).apply {
                `package` = getSettingsPackageName(userId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                putExtra(DISPLAY_DENSITY_SHOW_DIALOG_EXTRA_KEY_CMP_NAME, topActivity)
                putExtra(DISPLAY_DENSITY_SHOW_DIALOG_EXTRA_KEY_UID, userId)
                putExtra(DISPLAY_DENSITY_SHOW_DIALOG_EXTRA_KEY_DISPLAY_ID, displayId)
            }
        context.startActivityAsUser(intent, UserHandle.of(userId))
        logIfDebuggable { "sendDisplayDensityIntent: $intent" }
    }

    private fun sendBackEvent(displayId: Int) {
        logIfDebuggable { "sendBackEvent: $displayId" }

        val eventTime = SystemClock.uptimeMillis()
        sendKeyEvent(KeyEvent.ACTION_DOWN, displayId, eventTime - 1)
        sendKeyEvent(KeyEvent.ACTION_UP, displayId, eventTime)
    }

    private fun sendKeyEvent(action: Int, displayId: Int, eventTime: Long) {
        val keyEvent = KeyEvent(
            eventTime,
            eventTime,
            action,
            KeyEvent.KEYCODE_BACK,
            0,
            0,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            KeyEvent.FLAG_FROM_SYSTEM or KeyEvent.FLAG_VIRTUAL_HARD_KEY,
            InputDevice.SOURCE_KEYBOARD
        ).apply { this.displayId = displayId }

        context
            .getSystemService(InputManager::class.java)
            ?.injectInputEvent(keyEvent, InputManager.INJECT_INPUT_EVENT_MODE_ASYNC)
    }

    private fun getSettingsPackageName(userId: Int): String {
        val settingsIntent = Intent(Settings.ACTION_SETTINGS)
        val flags = PackageManager.MATCH_DIRECT_BOOT_AWARE or
                PackageManager.MATCH_DIRECT_BOOT_UNAWARE or
                PackageManager.MATCH_DEFAULT_ONLY

        val resolveInfo = context.packageManager
            .resolveActivityAsUser(settingsIntent, flags, userId)

        return resolveInfo?.activityInfo?.packageName
            ?: context.resources.getString(R.string.config_defaultSettingsPackage)
    }

    @AssistedFactory
    interface Factory : TaskToolbarController.Factory<CompatibilityToolbarController> {
        override fun create(panelId: String): CompatibilityToolbarController
    }

    companion object {
        private val DEBUG = Build.isDebuggable()
        const val TAG: String = "CompatibilityToolbarCtr"
        const val ASPECT_RATIO_SHOW_DIALOG_ACTION =
            "com.android.car.settings.aspectRatio.action.SHOW_DIALOG"
        const val ASPECT_RATIO_SHOW_DIALOG_EXTRA_KEY_CMP_NAME =
            "com.android.car.settings.aspectRatio.extra.COMPONENT_NAME"
        const val ASPECT_RATIO_SHOW_DIALOG_EXTRA_KEY_UID =
            "com.android.car.settings.aspectRatio.extra.USER_ID"
        const val DISPLAY_DENSITY_SHOW_DIALOG_ACTION =
            "com.android.car.settings.displayDensity.action.SHOW_DIALOG"
        const val DISPLAY_DENSITY_SHOW_DIALOG_EXTRA_KEY_CMP_NAME =
            "com.android.car.settings.displayDensity.extra.COMPONENT_NAME"
        const val DISPLAY_DENSITY_SHOW_DIALOG_EXTRA_KEY_UID =
            "com.android.car.settings.displayDensity.extra.USER_ID"
        const val DISPLAY_DENSITY_SHOW_DIALOG_EXTRA_KEY_DISPLAY_ID =
            "com.android.car.settings.displayDensity.extra.DISPLAY_ID"

        fun logIfDebuggable(msg: Supplier<String>) {
            if (DEBUG) {
                Log.d(TAG, msg.get())
            }
        }
    }
}

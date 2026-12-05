/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.systemui.car.systembar.notificationchip

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.android.car.notification.CarNotificationListener
import com.android.car.notification.PromotedNotificationModel
import com.android.car.notification.PromotedNotificationsRepository
import com.android.systemui.car.flags.Flag
import com.android.systemui.car.flags.FlagManager
import com.android.systemui.car.flexibleui.CarSystemBarElementController
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController
import com.android.systemui.car.notification.NotificationPanelViewController
import com.android.systemui.car.window.OverlayViewController
import com.android.systemui.car.wm.scalableui.ScalableUIUtils
import com.android.systemui.car.wm.scalableui.panel.TaskPanelInfoRepository
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.graphics.ImageLoader
import com.android.systemui.shared.system.TaskStackChangeListener
import com.android.systemui.shared.system.TaskStackChangeListeners
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * View controller for PromotedNotificationChipView. This controller is responsible for observing
 * changes in promoted notifications and updating the chip view accordingly.
 */
class PromotedNotificationChipViewController
@AssistedInject
constructor(
    @Assisted view: PromotedNotificationChipView,
    disableController: CarSystemBarElementStatusBarDisableController,
    stateController: CarSystemBarElementStateController,
    private val context: Context,
    @Application private val scope: CoroutineScope,
    private val imageLoader: ImageLoader,
    private val carNotificationListener: CarNotificationListener,
    private val flagManager: FlagManager,
    private val notificationPanelViewController: NotificationPanelViewController,
    private val taskPanelInfoRepository: TaskPanelInfoRepository
) : CarSystemBarElementController<PromotedNotificationChipView>(
    view,
    disableController,
    stateController
) {

    private val mutex = Mutex()
    private var job: Job? = null
    private var currentPromotedNotification: PromotedNotificationModel? = null
    private val isPanelExpanded = MutableStateFlow(false)
    private val foregroundPackageName = MutableStateFlow<String?>(null)

    private val overlayViewStateListener = object : OverlayViewController.OverlayViewStateListener {
        override fun onVisibilityChanged(isVisible: Boolean) {
            isPanelExpanded.value = isVisible
        }
    }

    @VisibleForTesting
    val taskStackChangeListener = object : TaskStackChangeListener {
        override fun onTaskMovedToFront(taskInfo: android.app.ActivityManager.RunningTaskInfo) {
            foregroundPackageName.value = taskInfo.baseActivity?.packageName
                ?: taskInfo.baseIntent?.component?.packageName
        }
    }

    @AssistedFactory
    interface Factory :
        CarSystemBarElementController.Factory<PromotedNotificationChipView,
                PromotedNotificationChipViewController>

    public override fun onViewAttached() {
        super.onViewAttached()
        if (!flagManager.isEnabled(Flag.PromotedNotifications)) {
            return
        }

        mView.setOnClickListener {
            // TODO(b/481110013): re-show the HUN on click instead of showing the entire panel
            currentPromotedNotification?.let {
                if (it.isHeadsUp) {
                    return@setOnClickListener
                }

                carNotificationListener.showHunImmediately(it.key)
            }
        }

        notificationPanelViewController.registerViewStateListener(overlayViewStateListener)
        isPanelExpanded.value = notificationPanelViewController.isPanelExpanded

        val uiStateChangeTrigger = if (ScalableUIUtils.isScalableUIEnabled(context, flagManager)) {
            callbackFlow<String?> {
                val listener = TaskPanelInfoRepository.TaskPanelChangeListener { _, _ ->
                    trySend(null)
                }
                taskPanelInfoRepository.addChangeListener(listener)
                awaitClose {
                    taskPanelInfoRepository.removeChangeListener(listener)
                }
            }.onStart { emit(null) }
        } else {
            foregroundPackageName
        }

        if (!ScalableUIUtils.isScalableUIEnabled(context, flagManager)) {
            TaskStackChangeListeners.getInstance().registerTaskStackListener(
                taskStackChangeListener
            )
        }

        val mostRecentNotificationFlow = PromotedNotificationsRepository
            .getInstance()
            .promotedNotifications
            .map { getMostRecentPromotedNotification(it) }
            .distinctUntilChanged()

        job?.cancel()
        job = scope.launch {
            combine(
                mostRecentNotificationFlow,
                isPanelExpanded,
                uiStateChangeTrigger
            ) { notification, isExpanded, triggerValue ->
                val isVisible = notification?.packageName?.let { pkg ->
                    if (ScalableUIUtils.isScalableUIEnabled(context, flagManager)) {
                        taskPanelInfoRepository.isPackageVisible(pkg)
                    } else {
                        pkg == triggerValue
                    }
                } ?: false
                Triple(notification, isExpanded, isVisible)
            }
            .distinctUntilChanged()
            .collect { (entry, isPanelExpanded, isPackageVisible) ->
                maybeShowPromotedChip(entry, isPanelExpanded, isPackageVisible)
            }
        }
    }

    public override fun onViewDetached() {
        super.onViewDetached()

        notificationPanelViewController.removePanelViewStateListener(overlayViewStateListener)
        if (!ScalableUIUtils.isScalableUIEnabled(context, flagManager)) {
            TaskStackChangeListeners.getInstance().unregisterTaskStackListener(
                taskStackChangeListener
            )
        }

        job?.cancel()
        job = null
    }

    private suspend fun maybeShowPromotedChip(
        entry: PromotedNotificationModel?,
        isPanelExpanded: Boolean,
        isPackageVisible: Boolean
    ) {
        mutex.withLock {
            val shouldHide = entry == null || isPanelExpanded || isPackageVisible

            if (shouldHide) {
                if (DEBUG) {
                    when {
                        entry == null -> Log.d(TAG, "No promoted notifications")
                        isPanelExpanded -> Log.d(TAG, "Notification shade open, hiding chip")
                        isPackageVisible -> Log.d(TAG, "Notification app is visible, hiding chip")
                    }
                }
                if (currentPromotedNotification != null) {
                    currentPromotedNotification = null
                    mView.animateOut()
                }
                return
            }

            currentPromotedNotification?.let {
                if (it == entry) {
                    return
                }
            }
            val isIconSame = currentPromotedNotification?.areIconsEqual(entry) ?: false
            currentPromotedNotification = entry
            if (DEBUG) {
                Log.d(TAG, "Changed promoted notification $currentPromotedNotification")
            }

            if (!isIconSame) {
                val icon = entry.icon
                icon?.also {
                    val drawable = imageLoader.loadDrawable(icon, context)
                    mView.updateNotificationIcon(drawable)
                } ?: run {
                    mView.updateNotificationIcon(null)
                }
            }

            mView.setPromotedInfo(entry.shortCriticalText, entry.appName)
            mView.animateIn()
        }
    }

    private fun getMostRecentPromotedNotification(
        promotedNotifications: List<PromotedNotificationModel>
    ): PromotedNotificationModel? {
        return promotedNotifications
            .filter { !it.isHeadsUp }
            .maxByOrNull { it.postTime }
    }

    private companion object {
        val DEBUG = Build.IS_ENG || Build.IS_USERDEBUG
        val TAG = PromotedNotificationChipViewController::class.java.simpleName
    }
}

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

import android.app.ActivityManager
import android.car.Car
import android.car.content.pm.CarPackageManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ActivityInfo.RESIZE_MODE_RESIZEABLE
import android.content.pm.ActivityInfo.RESIZE_MODE_UNRESIZEABLE
import android.os.UserHandle
import android.view.View
import android.window.WindowContainerTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.car.scalableui.model.Event
import com.android.systemui.CarSysuiTestCase
import com.android.systemui.car.CarServiceProvider
import com.android.systemui.car.CarSystemUiTest
import com.android.systemui.car.wm.scalableui.EventDispatcher
import com.android.systemui.car.wm.scalableui.panel.TaskPanelInfoRepository
import com.android.systemui.car.wm.scalableui.panel.ui.CompatibilityToolbar
import com.android.systemui.car.wm.scalableui.panel.ui.CompatibilityToolbarState
import com.android.systemui.car.wm.scalableui.panel.ui.CompatibilityToolbarUiState
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.SYSTEM_EXIT_IMMERSIVE_EVENT_ID
import com.android.wm.shell.ShellTaskOrganizer
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.atLeastOnce
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@CarSystemUiTest
@RunWith(AndroidJUnit4::class)
@SmallTest
class CompatibilityToolbarControllerTest : CarSysuiTestCase() {
    private val TEST_PANEL_ID = "TEST_PANEL_ID"
    private val TEST_TOP_ACTIVITY_COMPONENT = ComponentName("test.pkg", "test.class")

    private val shellTaskOrganizer = mock<ShellTaskOrganizer>()
    private val eventDispatcher = mock<EventDispatcher>()
    private val uiState = mock<CompatibilityToolbarUiState>()
    private val taskPanelInfoRepository = mock<TaskPanelInfoRepository>()
    private val carServiceProvider = mock<CarServiceProvider>()
    private val carPackageManager = mock<CarPackageManager>()
    private val car = mock<Car>()
    private val mainExecutor = Executor { it.run() }
    private val runningTaskInfo = mock<ActivityManager.RunningTaskInfo>()
    private val activityInfo = mock<ActivityInfo>()

    private lateinit var context: Context
    private lateinit var compatibilityToolbarController: CompatibilityToolbarController
    private lateinit var testCompatibilityToolbar: CompatibilityToolbar
    private lateinit var taskPanelChangeListener: TaskPanelInfoRepository.TaskPanelChangeListener
    private lateinit var carServiceOnConnectedListener:
        CarServiceProvider.CarServiceOnConnectedListener
    private val uiStateFlow =
        MutableStateFlow<CompatibilityToolbarState>(CompatibilityToolbarState.NonImmersive)

    @Before
    fun setUp() {
        runningTaskInfo.token = mock()
        context = spy(mContext)
        whenever(car.getCarManager(CarPackageManager::class.java)).thenReturn(carPackageManager)
        whenever(uiState.uiState).thenReturn(uiStateFlow)
        testCompatibilityToolbar = CompatibilityToolbar(context)
        compatibilityToolbarController =
            CompatibilityToolbarController(
                context,
                shellTaskOrganizer,
                eventDispatcher,
                uiState,
                taskPanelInfoRepository,
                carServiceProvider,
                mainExecutor,
                TEST_PANEL_ID,
            )

        val carListenerCaptor =
            argumentCaptor<CarServiceProvider.CarServiceOnConnectedListener>()
        verify(carServiceProvider).addListener(carListenerCaptor.capture())
        carServiceOnConnectedListener = carListenerCaptor.firstValue
        carServiceOnConnectedListener.onConnected(car)

        val taskPanelListenerCaptor =
            argumentCaptor<TaskPanelInfoRepository.TaskPanelChangeListener>()
        verify(taskPanelInfoRepository).addChangeListener(taskPanelListenerCaptor.capture())
        taskPanelChangeListener = taskPanelListenerCaptor.firstValue
    }

    @Test
    fun createView_topActivityNotResizable_aspectRatioButton_visible() {
        runningTaskInfo.topActivity = TEST_TOP_ACTIVITY_COMPONENT
        activityInfo.resizeMode = RESIZE_MODE_UNRESIZEABLE
        runningTaskInfo.topActivityInfo = activityInfo

        val toolbar = compatibilityToolbarController.createView(runningTaskInfo)

        assertThat(
            (toolbar as CompatibilityToolbar).aspectRatioButton?.visibility
        ).isEqualTo(View.VISIBLE)
    }

    @Test
    fun createView_topActivityResizable_aspectRatioButton_gone() {
        runningTaskInfo.topActivity = TEST_TOP_ACTIVITY_COMPONENT
        activityInfo.resizeMode = RESIZE_MODE_RESIZEABLE
        runningTaskInfo.topActivityInfo = activityInfo

        val toolbar = compatibilityToolbarController.createView(runningTaskInfo)

        assertThat(
            (toolbar as CompatibilityToolbar).aspectRatioButton?.visibility
        ).isEqualTo(View.GONE)
    }

    @Test
    fun createView_topActivityNotPresent_aspectRatioButton_gone() {
        runningTaskInfo.topActivity = null
        activityInfo.resizeMode = RESIZE_MODE_RESIZEABLE
        runningTaskInfo.topActivityInfo = activityInfo

        val toolbar = compatibilityToolbarController.createView(runningTaskInfo)

        assertThat(
            (toolbar as CompatibilityToolbar).aspectRatioButton?.visibility
        ).isEqualTo(View.GONE)
    }

    @Test
    fun createView_topActivityPresent_displayDensityButton_visible() {
        runningTaskInfo.topActivity = TEST_TOP_ACTIVITY_COMPONENT
        runningTaskInfo.topActivityInfo = activityInfo

        val toolbar = compatibilityToolbarController.createView(runningTaskInfo)

        assertThat((toolbar as CompatibilityToolbar).displayDensityButton?.visibility).isEqualTo(
            View.VISIBLE
        )
    }

    @Test
    fun createView_topActivityNotPresent_displayDensityButton_gone() {
        runningTaskInfo.topActivity = null

        val toolbar = compatibilityToolbarController.createView(runningTaskInfo)

        assertThat((toolbar as CompatibilityToolbar).displayDensityButton?.visibility).isEqualTo(
            View.GONE
        )
    }

    @Test
    fun updateView_topActivityNotResizable_aspectRatioButton_visible() {
        runningTaskInfo.topActivity = TEST_TOP_ACTIVITY_COMPONENT
        activityInfo.resizeMode = RESIZE_MODE_UNRESIZEABLE
        runningTaskInfo.topActivityInfo = activityInfo
        testCompatibilityToolbar.aspectRatioButton?.visibility = View.GONE

        compatibilityToolbarController.updateView(testCompatibilityToolbar, runningTaskInfo)

        assertThat((testCompatibilityToolbar).aspectRatioButton?.visibility).isEqualTo(View.VISIBLE)
    }

    @Test
    fun updateView_topActivityResizable_aspectRatioButton_gone() {
        runningTaskInfo.topActivity = TEST_TOP_ACTIVITY_COMPONENT
        activityInfo.resizeMode = RESIZE_MODE_RESIZEABLE
        runningTaskInfo.topActivityInfo = activityInfo
        testCompatibilityToolbar.aspectRatioButton?.visibility = View.VISIBLE

        compatibilityToolbarController.updateView(testCompatibilityToolbar, runningTaskInfo)

        assertThat((testCompatibilityToolbar).aspectRatioButton?.visibility).isEqualTo(View.GONE)
    }

    @Test
    fun updateView_topActivityNotPresent_aspectRatioButton_gone() {
        runningTaskInfo.topActivity = null
        activityInfo.resizeMode = RESIZE_MODE_RESIZEABLE
        runningTaskInfo.topActivityInfo = activityInfo
        testCompatibilityToolbar.aspectRatioButton?.visibility = View.VISIBLE

        compatibilityToolbarController.updateView(testCompatibilityToolbar, runningTaskInfo)

        assertThat((testCompatibilityToolbar).aspectRatioButton?.visibility).isEqualTo(View.GONE)
    }

    @Test
    fun updateView_topActivityPresent_displayDensityButton_visible() {
        runningTaskInfo.topActivity = TEST_TOP_ACTIVITY_COMPONENT
        runningTaskInfo.topActivityInfo = activityInfo
        testCompatibilityToolbar.displayDensityButton?.visibility = View.GONE

        compatibilityToolbarController.updateView(testCompatibilityToolbar, runningTaskInfo)

        assertThat(
            (testCompatibilityToolbar).displayDensityButton?.visibility
        ).isEqualTo(View.VISIBLE)
    }

    @Test
    fun updateView_topActivityNotPresent_displayDensityButton_gone() {
        runningTaskInfo.topActivity = null
        testCompatibilityToolbar.displayDensityButton?.visibility = View.VISIBLE

        compatibilityToolbarController.updateView(testCompatibilityToolbar, runningTaskInfo)

        assertThat((testCompatibilityToolbar).displayDensityButton?.visibility).isEqualTo(View.GONE)
    }

    @Test
    fun createView_closeButtonClicked_removesTaskAndSendsHomeIntent() {
        val testUserId = 10
        runningTaskInfo.userId = testUserId

        val toolbar = compatibilityToolbarController.createView(runningTaskInfo)
        (toolbar as CompatibilityToolbar).closeButton?.performClick()

        val intentCaptor = argumentCaptor<Intent>()
        verify(context).startActivityAsUser(
            intentCaptor.capture(),
            eq(UserHandle.of(testUserId))
        )
        assertThat(intentCaptor.firstValue.action).isEqualTo(Intent.ACTION_MAIN)
        assertThat(intentCaptor.firstValue.hasCategory(Intent.CATEGORY_HOME)).isTrue()
        assertThat(
            intentCaptor.firstValue.flags and Intent.FLAG_ACTIVITY_NEW_TASK
        ).isEqualTo(Intent.FLAG_ACTIVITY_NEW_TASK)

        val wctCaptor = argumentCaptor<WindowContainerTransaction>()
        verify(shellTaskOrganizer).applyTransaction(wctCaptor.capture())
        assertThat(wctCaptor.firstValue.isEmpty).isFalse()
    }

    @Test
    fun updateView_closeButtonClicked_removesTaskAndSendsHomeIntent() {
        val testUserId = 10
        runningTaskInfo.userId = testUserId

        compatibilityToolbarController.updateView(testCompatibilityToolbar, runningTaskInfo)
        testCompatibilityToolbar.closeButton?.performClick()

        val intentCaptor = argumentCaptor<Intent>()
        verify(context).startActivityAsUser(
            intentCaptor.capture(),
            eq(UserHandle.of(testUserId))
        )
        assertThat(intentCaptor.firstValue.action).isEqualTo(Intent.ACTION_MAIN)
        assertThat(intentCaptor.firstValue.hasCategory(Intent.CATEGORY_HOME)).isTrue()
        assertThat(
            intentCaptor.firstValue.flags and Intent.FLAG_ACTIVITY_NEW_TASK
        ).isEqualTo(Intent.FLAG_ACTIVITY_NEW_TASK)

        val wctCaptor = argumentCaptor<WindowContainerTransaction>()
        verify(shellTaskOrganizer).applyTransaction(wctCaptor.capture())
        assertThat(wctCaptor.firstValue.isEmpty).isFalse()
    }

    @Test
    fun onTopTaskChanged_inImmersive_taskBecomesNonCompat_dispatchesExitEventAndUpdatesUiState() {
        uiStateFlow.value = CompatibilityToolbarState.Immersive
        val nonCompatTask =
            ActivityManager.RunningTaskInfo().apply {
                userId = 10
                topActivity = ComponentName(
                    "com.example.noncompat", "com.example.noncompat.MainActivity")
            }
        whenever(taskPanelInfoRepository.getTopVisibleTaskOnPanel(TEST_PANEL_ID))
            .thenReturn(nonCompatTask)
        whenever(carPackageManager.requiresDisplayCompatForUser("com.example.noncompat", 10))
            .thenReturn(false)

        taskPanelChangeListener.onTopTaskOnPanelChanged(
            TEST_PANEL_ID,
            listOf(nonCompatTask.topActivity),
        )

        val eventCaptor = argumentCaptor<Event>()
        verify(eventDispatcher).executeEvent(eventCaptor.capture())
        assertThat(eventCaptor.firstValue.id).isEqualTo(SYSTEM_EXIT_IMMERSIVE_EVENT_ID)
        assertThat(eventCaptor.firstValue.panelId).isEqualTo(TEST_PANEL_ID)
        verify(uiState, atLeastOnce()).updateToolbarState(anyOrNull(), anyOrNull(), any<Boolean>())
    }

    @Test
    fun onTopTaskChanged_inImmersive_topTaskBecomesNull_dispatchesExitEvent() {
        uiStateFlow.value = CompatibilityToolbarState.Immersive
        whenever(taskPanelInfoRepository.getTopVisibleTaskOnPanel(TEST_PANEL_ID)).thenReturn(null)

        taskPanelChangeListener.onTopTaskOnPanelChanged(TEST_PANEL_ID, emptyList())

        val eventCaptor = argumentCaptor<Event>()
        verify(eventDispatcher).executeEvent(eventCaptor.capture())
        assertThat(eventCaptor.firstValue.id).isEqualTo(SYSTEM_EXIT_IMMERSIVE_EVENT_ID)
        assertThat(eventCaptor.firstValue.panelId).isEqualTo(TEST_PANEL_ID)
    }

    @Test
    fun onTopTaskChanged_inImmersive_topTaskBecomesOtherCompatTask_staysInImmersiveMode() {
        uiStateFlow.value = CompatibilityToolbarState.Immersive
        val compatTask =
            ActivityManager.RunningTaskInfo().apply {
                userId = 10
                topActivity = ComponentName("com.example.compat", "com.example.compat.MainActivity")
            }
        whenever(taskPanelInfoRepository.getTopVisibleTaskOnPanel(TEST_PANEL_ID))
            .thenReturn(compatTask)
        whenever(carPackageManager.requiresDisplayCompatForUser("com.example.compat", 10))
            .thenReturn(true)

        taskPanelChangeListener.onTopTaskOnPanelChanged(
            TEST_PANEL_ID,
            listOf(compatTask.topActivity),
        )

        verify(eventDispatcher, never()).executeEvent(any<Event>())
    }

    @Test
    fun onTopTaskChanged_inNonImmersive_topTaskBecomesNonCompat_doesNotDispatchExitEvent() {
        uiStateFlow.value = CompatibilityToolbarState.NonImmersive
        val nonCompatTask =
            ActivityManager.RunningTaskInfo().apply {
                userId = 10
                topActivity = ComponentName(
                    "com.example.noncompat", "com.example.noncompat.MainActivity")
            }
        whenever(taskPanelInfoRepository.getTopVisibleTaskOnPanel(TEST_PANEL_ID))
            .thenReturn(nonCompatTask)
        whenever(carPackageManager.requiresDisplayCompatForUser("com.example.noncompat", 10))
            .thenReturn(false)

        taskPanelChangeListener.onTopTaskOnPanelChanged(
            TEST_PANEL_ID,
            listOf(nonCompatTask.topActivity),
        )

        verify(eventDispatcher, never()).executeEvent(any<Event>())
    }

    @Test
    fun onTopTaskChanged_forDifferentPanelId_ignored() {
        uiStateFlow.value = CompatibilityToolbarState.Immersive

        taskPanelChangeListener.onTopTaskOnPanelChanged("OTHER_PANEL_ID", emptyList())

        verify(taskPanelInfoRepository, never()).getTopVisibleTaskOnPanel(any<String>())
        verify(eventDispatcher, never()).executeEvent(any<Event>())
    }

    @Test
    fun onTopTaskChanged_inImmersive_carPackageManagerNull_doesNotDispatchExitEvent() {
        val carServiceProviderUnconnected = mock<CarServiceProvider>()
        val controller =
            CompatibilityToolbarController(
                context,
                shellTaskOrganizer,
                eventDispatcher,
                uiState,
                taskPanelInfoRepository,
                carServiceProviderUnconnected,
                mainExecutor,
                TEST_PANEL_ID,
            )
        val taskPanelListenerCaptor =
            argumentCaptor<TaskPanelInfoRepository.TaskPanelChangeListener>()
        verify(taskPanelInfoRepository, atLeastOnce())
            .addChangeListener(taskPanelListenerCaptor.capture())
        val listener = taskPanelListenerCaptor.lastValue

        uiStateFlow.value = CompatibilityToolbarState.Immersive
        val task =
            ActivityManager.RunningTaskInfo().apply {
                userId = 10
                topActivity = ComponentName("com.example.compat", "com.example.compat.MainActivity")
            }
        whenever(taskPanelInfoRepository.getTopVisibleTaskOnPanel(TEST_PANEL_ID)).thenReturn(task)

        listener.onTopTaskOnPanelChanged(TEST_PANEL_ID, listOf(task.topActivity))

        verify(eventDispatcher, never()).executeEvent(any<Event>())
    }

    @Test
    fun onTopTaskChanged_inImmersive_topTaskNullAndCarPackageManagerNull_dispatchesExitEvent() {
        val carServiceProviderUnconnected = mock<CarServiceProvider>()
        val controller =
            CompatibilityToolbarController(
                context,
                shellTaskOrganizer,
                eventDispatcher,
                uiState,
                taskPanelInfoRepository,
                carServiceProviderUnconnected,
                mainExecutor,
                TEST_PANEL_ID,
            )
        val taskPanelListenerCaptor =
            argumentCaptor<TaskPanelInfoRepository.TaskPanelChangeListener>()
        verify(taskPanelInfoRepository, atLeastOnce())
            .addChangeListener(taskPanelListenerCaptor.capture())
        val listener = taskPanelListenerCaptor.lastValue

        uiStateFlow.value = CompatibilityToolbarState.Immersive
        whenever(taskPanelInfoRepository.getTopVisibleTaskOnPanel(TEST_PANEL_ID)).thenReturn(null)

        listener.onTopTaskOnPanelChanged(TEST_PANEL_ID, emptyList())

        val eventCaptor = argumentCaptor<Event>()
        verify(eventDispatcher).executeEvent(eventCaptor.capture())
        assertThat(eventCaptor.firstValue.id).isEqualTo(SYSTEM_EXIT_IMMERSIVE_EVENT_ID)
        assertThat(eventCaptor.firstValue.panelId).isEqualTo(TEST_PANEL_ID)
    }

    @Test
    fun onDestroy_unregistersListenersSuccessfully() {
        compatibilityToolbarController.onDestroy()

        verify(taskPanelInfoRepository).removeChangeListener(taskPanelChangeListener)
        verify(carServiceProvider).removeListener(carServiceOnConnectedListener)
    }
}

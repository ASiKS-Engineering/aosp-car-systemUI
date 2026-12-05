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

import android.testing.TestableLooper
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.car.scalableui.model.PanelControllerMetadata
import com.android.systemui.CarSysuiTestCase
import com.android.systemui.ShellSyncExecutor
import com.android.systemui.car.CarSystemUiTest
import com.android.systemui.lifecycle.InstantTaskExecutorRule
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import javax.inject.Provider
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations

@CarSystemUiTest
@RunWith(AndroidJUnit4::class)
@TestableLooper.RunWithLooper
@SmallTest
class BaseMinimizedControlsPanelControllerTest : CarSysuiTestCase() {

    @Mock private lateinit var view: View
    private val mainExecutor = ShellSyncExecutor()
    private lateinit var controller: TestBaseMinimizedControlsPanelController

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    // Concrete implementation of the abstract class for testing
    private inner class TestBaseMinimizedControlsPanelController(
        panelId: String,
        metadata: PanelControllerMetadata,
        decorPanelViewMap: Map<Class<*>, Provider<View>>
    ) : BaseMinimizedControlsPanelController<View>(
        panelId,
        metadata,
        decorPanelViewMap,
        mainExecutor
    ) {

        var onViewCreatedCalled = false
        var capturedView: View? = null

        override fun onViewCreated(view: View) {
            onViewCreatedCalled = true
            this.capturedView = view
        }

        // Expose protected method for testing
        fun publicResetLifecycle() {
            resetLifecycle()
        }
    }

    @Before
    fun setUp() {
        MockitoAnnotations.openMocks(this)
        val map: Map<Class<*>, Provider<View>> =
            mapOf(TestBaseMinimizedControlsPanelController::class.java to Provider { view })

        controller = TestBaseMinimizedControlsPanelController(
            "panel_id",
            PanelControllerMetadata.builder("panel_id")
                .addConfiguration(
                    "View",
                    TestBaseMinimizedControlsPanelController::class.java.name
                )
                .build(),
            map
        )
    }

    @Test
    fun testGetView_initializesLifecycleAndCallsOnViewCreated() {
        val returnedView = controller.view

        assertWithMessage("getView should return the injected view")
            .that(returnedView)
            .isEqualTo(view)
        assertWithMessage("onViewCreated should be called")
            .that(controller.onViewCreatedCalled)
            .isTrue()
        assertWithMessage("onViewCreated should receive the view")
            .that(controller.capturedView)
            .isEqualTo(view)
        assertWithMessage("Lifecycle should be RESUMED after getView")
            .that(controller.lifecycle.currentState)
            .isEqualTo(Lifecycle.State.RESUMED)
    }

    @Test
    fun testResetLifecycle_transitionsStateToCreatedTwice_cleansUpOldLifecycle() {
        // Trigger initialization
        controller.view
        assertThat(controller.lifecycle.currentState).isEqualTo(Lifecycle.State.RESUMED)

        val initialLifecycle = controller.lifecycle

        // Reset lifecycle
        controller.publicResetLifecycle()

        assertWithMessage("A new LifecycleRegistry should have been created")
            .that(controller.lifecycle)
            .isNotSameInstanceAs(initialLifecycle)
        assertWithMessage("New lifecycle should be in CREATED state")
            .that(controller.lifecycle.currentState)
            .isEqualTo(Lifecycle.State.CREATED)
        assertWithMessage("Old lifecycle should be DESTROYED")
            .that(initialLifecycle.currentState)
            .isEqualTo(Lifecycle.State.DESTROYED)
    }

    @Test
    fun testDestroy_transitionsLifecycleToDestroyed() {
        // Trigger initialization
        controller.view
        assertThat(controller.lifecycle.currentState).isEqualTo(Lifecycle.State.RESUMED)

        // Destroy the controller
        controller.destroy()

        assertWithMessage("Lifecycle should be DESTROYED after controller is destroyed")
            .that(controller.lifecycle.currentState)
            .isEqualTo(Lifecycle.State.DESTROYED)
    }
}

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

package com.android.systemui.car.keyguard.bouncer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.compose.animation.scene.OverlayKey
import com.android.compose.animation.scene.SceneKey
import com.android.keyguard.ViewMediatorCallback
import com.android.systemui.CarSysuiTestCase
import com.android.systemui.authentication.domain.interactor.AuthenticationInteractor
import com.android.systemui.authentication.shared.model.AuthenticationMethodModel
import com.android.systemui.car.CarSystemUiTest
import com.android.systemui.car.keyguard.CarKeyguardDisplayManager
import com.android.systemui.car.users.CarMUMDUserUtil
import com.android.systemui.deviceentry.domain.interactor.DeviceUnlockedInteractor
import com.android.systemui.deviceentry.shared.model.DeviceUnlockStatus
import com.android.systemui.keyguard.domain.interactor.WindowManagerLockscreenVisibilityInteractor
import com.android.systemui.keyguard.shared.DriveDreamStateFromOcclusion
import com.android.systemui.kosmos.testScope
import com.android.systemui.kosmos.useUnconfinedTestDispatcher
import com.android.systemui.scene.domain.interactor.LegacySceneInteractor
import com.android.systemui.scene.domain.interactor.SceneBackInteractor
import com.android.systemui.scene.domain.interactor.SceneInteractor
import com.android.systemui.scene.domain.interactor.SharedSceneContainerStartableInteractor
import com.android.systemui.scene.shared.logger.sceneLogger
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.testKosmos
import dagger.Lazy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.inOrder
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@CarSystemUiTest
@RunWith(AndroidJUnit4::class)
@SmallTest
class CarBouncerSceneContainerStartableTest : CarSysuiTestCase() {

    private val kosmos = testKosmos().useUnconfinedTestDispatcher()
    private val testScope = kosmos.testScope

    @Mock private lateinit var sceneInteractor: LegacySceneInteractor
    private val sceneLogger = spy(kosmos.sceneLogger)
    @Mock private lateinit var deviceUnlockedInteractor: DeviceUnlockedInteractor
    @Mock private lateinit var authenticationInteractor: AuthenticationInteractor
    @Mock private lateinit var viewMediatorCallback: ViewMediatorCallback
    @Mock
    private lateinit var sharedSceneContainerInteractor: SharedSceneContainerStartableInteractor
    @Mock private lateinit var sceneBackInteractor: SceneBackInteractor
    @Mock private lateinit var carMUMDUserUtil: CarMUMDUserUtil
    @Mock private lateinit var carKeyguardDisplayManager: CarKeyguardDisplayManager
    @Mock private lateinit var carKeyguardDisplayManagerLazy: Lazy<CarKeyguardDisplayManager>
    @Mock
    private lateinit var wmLockscreenVisibilityInteractor:
            WindowManagerLockscreenVisibilityInteractor

    private val currentSceneFlow = MutableStateFlow<SceneKey>(Scenes.Lockscreen)
    private val currentOverlaysFlow = MutableStateFlow<Set<OverlayKey>>(emptySet())
    private val authenticationMethodFlow =
        MutableStateFlow<AuthenticationMethodModel>(AuthenticationMethodModel.None)
    private val deviceUnlockStatusFlow =
        MutableStateFlow(DeviceUnlockStatus(isUnlocked = false, deviceUnlockSource = null))
    private val keyguardViewVisibilityFlow = MutableStateFlow(Pair(false, "init"))

    private lateinit var underTest: CarBouncerSceneContainerStartable
    private lateinit var openMocks: AutoCloseable

    @Before
    fun setUp() {
        openMocks = MockitoAnnotations.openMocks(this)

        whenever(carKeyguardDisplayManagerLazy.get()).thenReturn(carKeyguardDisplayManager)
        whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)
        whenever(wmLockscreenVisibilityInteractor.lockscreenVisibility)
            .thenReturn(keyguardViewVisibilityFlow)
        whenever(sceneInteractor.currentScene).thenReturn(currentSceneFlow)
        whenever(sceneInteractor.currentOverlays).thenReturn(currentOverlaysFlow)
        whenever(authenticationInteractor.authenticationMethod).thenReturn(authenticationMethodFlow)
        whenever(deviceUnlockedInteractor.deviceUnlockStatus).thenReturn(deviceUnlockStatusFlow)

        underTest =
            CarBouncerSceneContainerStartable(
                sceneInteractor,
                sceneLogger,
                deviceUnlockedInteractor,
                authenticationInteractor,
                viewMediatorCallback,
                sharedSceneContainerInteractor,
                sceneBackInteractor,
                carMUMDUserUtil,
                carKeyguardDisplayManagerLazy,
                wmLockscreenVisibilityInteractor,
                testScope.backgroundScope,
            )
    }

    @After
    fun tearDown() {
        openMocks.close()
    }

    @Test
    fun start_secondaryMUMDUser_doesNothing() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(true)

            underTest.start()
            runCurrent()

            verify(sceneLogger).logFrameworkEnabled(isEnabled = true)
            verify(carKeyguardDisplayManagerLazy, never()).get()
            verifyNoInteractions(carKeyguardDisplayManager)
            verifyNoInteractions(sharedSceneContainerInteractor)
        }

    @Test
    fun start_driverMUMD_sceneVisible_showsKeyguardDisplays() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)
            keyguardViewVisibilityFlow.value = Pair(true, "visible")

            underTest.start()
            runCurrent()

            verify(carKeyguardDisplayManager).show()
            verify(carKeyguardDisplayManager, never()).hide()
        }

    @Test
    fun start_driverMUMD_sceneInvisible_hidesKeyguardDisplays() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)
            keyguardViewVisibilityFlow.value = Pair(false, "not visible")

            underTest.start()
            runCurrent()

            verify(carKeyguardDisplayManager).hide()
            verify(carKeyguardDisplayManager, never()).show()
        }

    @Test
    fun start_driverMUMD_visibilityTransitions_reactivelyTogglesShowAndHide() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)
            keyguardViewVisibilityFlow.value = Pair(true, "visible")

            underTest.start()
            runCurrent()

            val inOrder = inOrder(carKeyguardDisplayManager)
            inOrder.verify(carKeyguardDisplayManager).show()

            keyguardViewVisibilityFlow.value = Pair(false, "not visible")
            runCurrent()

            inOrder.verify(carKeyguardDisplayManager).hide()

            keyguardViewVisibilityFlow.value = Pair(true, "visible")
            runCurrent()

            inOrder.verify(carKeyguardDisplayManager).show()
        }

    @Test
    fun start_delegatesToSharedSceneContainerStartableInteractor() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)

            underTest.start()
            runCurrent()

            verify(sharedSceneContainerInteractor).maybeShowLockscreenOnStart()
            verify(sharedSceneContainerInteractor).handleBouncerHiding(any())
            verify(sharedSceneContainerInteractor).handleRestrictedMode(any())
            verify(sharedSceneContainerInteractor).handleDeviceEntry()
            verify(sharedSceneContainerInteractor).handlePowerState(any())
            if (DriveDreamStateFromOcclusion.isEnabled) {
                verify(sharedSceneContainerInteractor).handleOcclusionAndDreaming(any())
            } else {
                verify(sharedSceneContainerInteractor).handleOcclusion(any())
            }
            verify(sharedSceneContainerInteractor).handleKeyguardEnabledness(any())
            verify(sharedSceneContainerInteractor).notifyKeyguardDismissCancelledCallbacks(any())
            verify(sharedSceneContainerInteractor).lockWhenDeviceBecomesUntrusted(any())
            verify(sharedSceneContainerInteractor).lockWhenKeyguardShowWhenAwake(any())
        }

    @Test
    fun start_deviceUnlockStatusChanges_reportsEventToSceneInteractor() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)

            underTest.start()
            runCurrent()

            verify(sceneInteractor)
                .handleEvent(SceneInteractor.Event.DeviceUnlockChange(false))

            deviceUnlockStatusFlow.value =
                DeviceUnlockStatus(isUnlocked = true, deviceUnlockSource = null)
            runCurrent()

            verify(sceneInteractor)
                .handleEvent(SceneInteractor.Event.DeviceUnlockChange(true))
        }

    @Test
    fun start_sceneChanges_notifiesSceneBackInteractor() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)

            underTest.start()
            runCurrent()

            currentSceneFlow.value = Scenes.Occluded
            runCurrent()

            verify(
                sceneBackInteractor
            ).onSceneChange(from = Scenes.Lockscreen, to = Scenes.Occluded)
        }

    @Test
    fun start_bouncerShowingAndPassword_needsInputTrue() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)
            currentOverlaysFlow.value = setOf(Overlays.Bouncer)
            authenticationMethodFlow.value = AuthenticationMethodModel.Password

            underTest.start()
            runCurrent()

            verify(viewMediatorCallback).setNeedsInput(true)
        }

    @Test
    fun start_bouncerShowingAndPin_needsInputFalse() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)
            currentOverlaysFlow.value = setOf(Overlays.Bouncer)
            authenticationMethodFlow.value = AuthenticationMethodModel.Pin

            underTest.start()
            runCurrent()

            verify(viewMediatorCallback).setNeedsInput(false)
            verify(viewMediatorCallback, never()).setNeedsInput(true)
        }

    @Test
    fun start_bouncerNotShowingAndPassword_needsInputFalse() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)
            currentOverlaysFlow.value = emptySet()
            authenticationMethodFlow.value = AuthenticationMethodModel.Password

            underTest.start()
            runCurrent()

            verify(viewMediatorCallback).setNeedsInput(false)
            verify(viewMediatorCallback, never()).setNeedsInput(true)
        }

    @Test
    fun start_needsInputTransitions_updatesViewMediatorCallback() =
        testScope.runTest {
            whenever(carMUMDUserUtil.isSecondaryMUMDSystemUI).thenReturn(false)
            currentOverlaysFlow.value = emptySet()
            authenticationMethodFlow.value = AuthenticationMethodModel.Password

            underTest.start()
            runCurrent()

            val inOrder = inOrder(viewMediatorCallback)
            inOrder.verify(viewMediatorCallback).setNeedsInput(false)

            // Bouncer shows -> needs input becomes true
            currentOverlaysFlow.value = setOf(Overlays.Bouncer)
            runCurrent()

            inOrder.verify(viewMediatorCallback).setNeedsInput(true)

            // Auth method changes to Pin -> needs input becomes false
            authenticationMethodFlow.value = AuthenticationMethodModel.Pin
            runCurrent()

            inOrder.verify(viewMediatorCallback).setNeedsInput(false)

            // Bouncer hides -> pair changes to (false, false), setNeedsInput(false) is called
            currentOverlaysFlow.value = emptySet()
            runCurrent()

            inOrder.verify(viewMediatorCallback).setNeedsInput(false)

            // Auth method changes to Pattern -> pair is still (false, false)
            authenticationMethodFlow.value = AuthenticationMethodModel.Pattern
            runCurrent()

            inOrder.verifyNoMoreInteractions()
        }
}

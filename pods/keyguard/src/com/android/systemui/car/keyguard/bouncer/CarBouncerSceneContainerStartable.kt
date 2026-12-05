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

import com.android.keyguard.ViewMediatorCallback
import com.android.systemui.CoreStartable
import com.android.systemui.authentication.domain.interactor.AuthenticationInteractor
import com.android.systemui.authentication.shared.model.AuthenticationMethodModel
import com.android.systemui.car.keyguard.CarKeyguardDisplayManager
import com.android.systemui.car.users.CarMUMDUserUtil
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.deviceentry.domain.interactor.DeviceUnlockedInteractor
import com.android.systemui.keyguard.domain.interactor.WindowManagerLockscreenVisibilityInteractor
import com.android.systemui.keyguard.shared.DriveDreamStateFromOcclusion
import com.android.systemui.scene.domain.interactor.LegacySceneInteractor
import com.android.systemui.scene.domain.interactor.SceneBackInteractor
import com.android.systemui.scene.domain.interactor.SceneInteractor
import com.android.systemui.scene.domain.interactor.SharedSceneContainerStartableInteractor
import com.android.systemui.scene.shared.flag.SceneContainerFlag
import com.android.systemui.scene.shared.logger.SceneLogger
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.util.kotlin.pairwise
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@SysUISingleton
class CarBouncerSceneContainerStartable
@Inject
constructor(
    private val sceneInteractor: LegacySceneInteractor,
    private val sceneLogger: SceneLogger,
    private val deviceUnlockedInteractor: DeviceUnlockedInteractor,
    private val authenticationInteractor: AuthenticationInteractor,
    private val viewMediatorCallback: ViewMediatorCallback,
    private val sharedSceneContainerInteractor: SharedSceneContainerStartableInteractor,
    private val sceneBackInteractor: SceneBackInteractor,
    private val carMUMDUserUtil: CarMUMDUserUtil,
    private val carKeyguardDisplayManagerLazy: Lazy<CarKeyguardDisplayManager>,
    private val wmLockscreenVisibilityInteractor: WindowManagerLockscreenVisibilityInteractor,
    @Application private val scope: CoroutineScope,
) : CoreStartable {

    override fun start() {
        if (!SceneContainerFlag.isEnabled) {
            sceneLogger.logFrameworkEnabled(isEnabled = false)
            return
        }
        sceneLogger.logFrameworkEnabled(isEnabled = true)
        scope.launch { sceneLogger.activate() }

        if (carMUMDUserUtil.isSecondaryMUMDSystemUI) {
            // Passengers have their own bouncer implementation not dependent on SceneContainer
            return
        }

        sharedSceneContainerInteractor.maybeShowLockscreenOnStart()
        hydrateVisibility()
        hydrateKeyguardDisplayManager()
        sharedSceneContainerInteractor.handleBouncerHiding(scope)
        sharedSceneContainerInteractor.handleRestrictedMode(scope)
        sharedSceneContainerInteractor.handleDeviceEntry()
        sharedSceneContainerInteractor.handlePowerState(scope)
        if (DriveDreamStateFromOcclusion.isEnabled) {
            sharedSceneContainerInteractor.handleOcclusionAndDreaming(scope)
        } else {
            sharedSceneContainerInteractor.handleOcclusion(scope)
        }
        sharedSceneContainerInteractor.handleKeyguardEnabledness(scope)
        sharedSceneContainerInteractor.notifyKeyguardDismissCancelledCallbacks(scope)
        sharedSceneContainerInteractor.lockWhenDeviceBecomesUntrusted(scope)
        sharedSceneContainerInteractor.lockWhenKeyguardShowWhenAwake(scope)
        hydrateBackStack()
        hydrateNeedsInput()
    }

    /**
     * Updates states in [SceneInteractor] that it needs to calculate the visibility of the scene
     * container.
     */
    private fun hydrateVisibility() {
        scope.reportEvents(deviceUnlockedInteractor.deviceUnlockStatus) {
            SceneInteractor.Event.DeviceUnlockChange(it.isUnlocked)
        }
    }

    private fun hydrateKeyguardDisplayManager() {
        scope.launch {
            val keyguardDisplayManager = carKeyguardDisplayManagerLazy.get()
            wmLockscreenVisibilityInteractor.lockscreenVisibility.collect { (isVisible, _) ->
                if (isVisible) {
                    keyguardDisplayManager.show()
                } else {
                    keyguardDisplayManager.hide()
                }
            }
        }
    }

    private fun hydrateBackStack() {
        scope.launch {
            sceneInteractor.currentScene.pairwise().collect { (from, to) ->
                sceneBackInteractor.onSceneChange(from = from, to = to)
            }
        }
    }

    private fun hydrateNeedsInput() {
        scope.launch {
            combine(
                sceneInteractor.currentOverlays.map { it.contains(Overlays.Bouncer) },
                authenticationInteractor.authenticationMethod.map {
                    it == AuthenticationMethodModel.Password
                },
                ::Pair
            )
                .distinctUntilChanged()
                .collect { (isBouncerShowing, isPassword) ->
                    viewMediatorCallback.setNeedsInput(isBouncerShowing && isPassword)
                }
        }
    }

    private fun <T> CoroutineScope.reportEvents(
        from: Flow<T>,
        eventBuilder: (T) -> SceneInteractor.Event,
    ) {
        launch { from.collect { sceneInteractor.handleEvent(eventBuilder(it)) } }
    }
}

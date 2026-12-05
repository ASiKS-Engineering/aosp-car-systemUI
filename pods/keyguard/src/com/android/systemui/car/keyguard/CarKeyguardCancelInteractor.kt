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

package com.android.systemui.car.keyguard

import android.car.app.CarActivityManager
import android.content.Context
import android.util.Log
import com.android.systemui.bouncer.domain.interactor.PrimaryBouncerInteractor
import com.android.systemui.car.CarServiceProvider
import com.android.systemui.car.users.CarMUMDUserUtil
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.scene.shared.flag.SceneContainerFlag
import javax.inject.Inject
import javax.inject.Provider

/**
 * Handles Car-specific keyguard cancel logic.
 */
@SysUISingleton
class CarKeyguardCancelInteractor
@Inject
constructor(
    @Application private val context: Context,
    private val carMUMDUserUtil: CarMUMDUserUtil,
    carServiceProvider: CarServiceProvider,
    private val keyguardCanceledListener: Provider<KeyguardCanceledListener>,
    private val primaryBouncerInteractor: PrimaryBouncerInteractor,
) {
    private var carActivityManager: CarActivityManager? = null

    init {
        carServiceProvider.addListener { car ->
            carActivityManager = car.getCarManager(CarActivityManager::class.java)
        }
    }

    /**
     * Executes keyguard cancel action.
     */
    fun onCancelClicked() {
        if (!SceneContainerFlag.isEnabled) {
            primaryBouncerInteractor.hide()
        }

        if (carMUMDUserUtil.isMUMDSystemUI) {
            val carAM = carActivityManager
            if (carAM != null) {
                carAM.startUserPickerOnDisplay(context.displayId)
            } else {
                Log.e(TAG, "Can't start UserPicker - CarActivityManager is null")
            }
        } else {
            keyguardCanceledListener.get().onKeyguardCanceled()
        }
    }

    companion object {
        private const val TAG = "CarKeyguardCancelInteractor"
    }
}

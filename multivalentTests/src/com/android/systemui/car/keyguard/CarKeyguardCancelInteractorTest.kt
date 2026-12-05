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

import android.car.Car
import android.car.app.CarActivityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.CarSysuiTestCase
import com.android.systemui.bouncer.domain.interactor.PrimaryBouncerInteractor
import com.android.systemui.car.CarServiceProvider
import com.android.systemui.car.CarSystemUiTest
import com.android.systemui.car.users.CarMUMDUserUtil
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mock
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.MockitoAnnotations

@CarSystemUiTest
@RunWith(AndroidJUnit4::class)
@SmallTest
class CarKeyguardCancelInteractorTest : CarSysuiTestCase() {

    @Mock private lateinit var carMUMDUserUtil: CarMUMDUserUtil
    @Mock private lateinit var carServiceProvider: CarServiceProvider
    @Mock private lateinit var keyguardCanceledListener: KeyguardCanceledListener
    @Mock private lateinit var primaryBouncerInteractor: PrimaryBouncerInteractor
    @Mock private lateinit var carActivityManager: CarActivityManager

    private lateinit var interactor: CarKeyguardCancelInteractor
    private lateinit var openMocks: AutoCloseable

    @Before
    fun setUp() {
        openMocks = MockitoAnnotations.openMocks(this)

        doAnswer { invocation ->
            val listener = invocation.getArgument<CarServiceProvider.CarServiceOnConnectedListener>(
                0
            )
            val car = org.mockito.Mockito.mock(Car::class.java)
            `when`(car.getCarManager(CarActivityManager::class.java)).thenReturn(carActivityManager)
            listener.onConnected(car)
            null
        }.`when`(carServiceProvider).addListener(any())

        interactor =
            CarKeyguardCancelInteractor(
                context,
                carMUMDUserUtil,
                carServiceProvider,
                { keyguardCanceledListener },
                primaryBouncerInteractor,
            )
    }

    @After
    fun tearDown() {
        openMocks.close()
    }

    @Test
    fun onCancelClicked_mumdUser_startsUserPicker() {
        `when`(carMUMDUserUtil.isMUMDSystemUI).thenReturn(true)

        interactor.onCancelClicked()

        verify(primaryBouncerInteractor, never()).hide()
        verify(carActivityManager).startUserPickerOnDisplay(context.displayId)
        verify(keyguardCanceledListener, never()).onKeyguardCanceled()
    }

    @Test
    fun onCancelClicked_singleUser_hidesSceneOverlayAndNotifiesListener() {
        `when`(carMUMDUserUtil.isMUMDSystemUI).thenReturn(false)

        interactor.onCancelClicked()

        verify(primaryBouncerInteractor, never()).hide()
        verify(carActivityManager, never()).startUserPickerOnDisplay(anyInt())
        verify(keyguardCanceledListener).onKeyguardCanceled()
    }
}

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

package com.android.systemui.car.statusicon.temperature;

import static android.car.VehicleAreaSeat.SEAT_UNKNOWN;
import static android.car.VehiclePropertyIds.ENV_OUTSIDE_TEMPERATURE;
import static android.car.VehiclePropertyIds.HVAC_TEMPERATURE_DISPLAY_UNITS;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.car.Car;
import android.car.VehicleUnit;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import android.content.res.Resources;
import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarServiceProvider;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.car.flexibleui.layout.CarSystemBarTextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper(setAsMainLooper = true)
@SmallTest
public class TemperatureStatusIconControllerTest extends CarSysuiTestCase {

    private static final String FORMAT_CELSIUS = "%1$.0f C";
    private static final String FORMAT_FAHRENHEIT = "%1$.0f F";
    private static final float INITIAL_TEMP_C = 20.0f;

    @Mock
    private Context mMockContext;
    @Mock
    private Resources mResources;
    @Mock
    private CarSystemBarTextView mView;
    @Mock
    private CarSystemBarElementStatusBarDisableController mDisableController;
    @Mock
    private CarSystemBarElementStateController mStateController;
    @Mock
    private CarServiceProvider mCarServiceProvider;
    @Mock
    private Car mCar;
    @Mock
    private CarPropertyManager mCarPropertyManager;

    private TemperatureStatusIconController mController;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        // Mock string resources
        when(mMockContext.getResources()).thenReturn(mResources);
        when(mResources.getString(R.string.statusicon_temperature_format_celsius))
                .thenReturn(FORMAT_CELSIUS);
        when(mResources.getString(R.string.statusicon_temperature_format_fahrenheit))
                .thenReturn(FORMAT_FAHRENHEIT);

        mController = new TemperatureStatusIconController(
                mView,
                mDisableController,
                mStateController,
                mMockContext,
                mCarServiceProvider
        );
    }

    @Test
    public void onViewAttached_registersCarServiceListener() {
        mController.onViewAttached();

        verify(mCarServiceProvider).addListener(any());
    }

    @Test
    public void onViewDetached_unregistersListeners() {
        mController.onViewAttached();
        connectCarService(); // Ensure PropertyManager is initialized

        mController.onViewDetached();

        verify(mCarServiceProvider).removeListener(any());
        verify(mCarPropertyManager).unsubscribePropertyEvents(any());
        assertThat(mController.shouldBeVisible()).isFalse();
    }

    @Test
    public void onCarServiceConnected_registersHvacPropertyEventListeners() {
        mController.onViewAttached();
        connectCarService();

        verify(mCarPropertyManager).subscribePropertyEvents(
                eq(ENV_OUTSIDE_TEMPERATURE), any());
        verify(mCarPropertyManager).subscribePropertyEvents(
                eq(HVAC_TEMPERATURE_DISPLAY_UNITS), any());
    }

    @Test
    public void onCarServiceConnected_initializesHvacProperties_setsViewText() {
        mController.onViewAttached();
        connectCarService();

        verify(mView).setText("20 C");
        assertThat(mController.shouldBeVisible()).isTrue();
    }

    @Test
    public void handleTemperaturePropertyChange_updatesTextInCelsius() {
        mController.onViewAttached();
        connectCarService();
        clearInvocations(mView);

        ArgumentCaptor<CarPropertyManager.CarPropertyEventCallback> callbackCaptor =
                ArgumentCaptor.forClass(CarPropertyManager.CarPropertyEventCallback.class);
        verify(mCarPropertyManager).subscribePropertyEvents(
                eq(ENV_OUTSIDE_TEMPERATURE), callbackCaptor.capture());

        // Simulate temperature change to 25.0 C
        CarPropertyValue<Float> newTempValue = new CarPropertyValue<>(
                ENV_OUTSIDE_TEMPERATURE, 0, 25.0f);
        callbackCaptor.getValue().onChangeEvent(newTempValue);

        verify(mView).setText("25 C");
    }

    @Test
    public void handleTemperaturePropertyChange_updatesTextInFahrenheit() {
        mController.onViewAttached();
        connectCarService();
        clearInvocations(mView);

        ArgumentCaptor<CarPropertyManager.CarPropertyEventCallback> callbackCaptor =
                ArgumentCaptor.forClass(CarPropertyManager.CarPropertyEventCallback.class);
        verify(mCarPropertyManager).subscribePropertyEvents(
                eq(HVAC_TEMPERATURE_DISPLAY_UNITS), callbackCaptor.capture());

        // Simulate unit change to Fahrenheit (20 C = 68 F)
        CarPropertyValue<Integer> newUnitValue = new CarPropertyValue<>(
                HVAC_TEMPERATURE_DISPLAY_UNITS, 0, VehicleUnit.FAHRENHEIT);
        callbackCaptor.getValue().onChangeEvent(newUnitValue);

        verify(mView).setText("68 F");
    }

    private void connectCarService() {
        ArgumentCaptor<CarServiceProvider.CarServiceOnConnectedListener> listenerCaptor =
                ArgumentCaptor.forClass(CarServiceProvider.CarServiceOnConnectedListener.class);
        verify(mCarServiceProvider).addListener(listenerCaptor.capture());

        when(mCar.getCarManager(CarPropertyManager.class)).thenReturn(mCarPropertyManager);

        // Mock Initial Temperature Setup
        when(mCarPropertyManager.getAreaId(ENV_OUTSIDE_TEMPERATURE, SEAT_UNKNOWN))
                .thenReturn(0);
        when(mCarPropertyManager.getFloatProperty(ENV_OUTSIDE_TEMPERATURE, 0))
                .thenReturn(INITIAL_TEMP_C);

        // Mock Initial Display Units Setup
        when(mCarPropertyManager.getAreaId(HVAC_TEMPERATURE_DISPLAY_UNITS, SEAT_UNKNOWN))
                .thenReturn(0);
        when(mCarPropertyManager.getIntProperty(HVAC_TEMPERATURE_DISPLAY_UNITS, 0))
                .thenReturn(VehicleUnit.CELSIUS);

        listenerCaptor.getValue().onConnected(mCar);
    }
}

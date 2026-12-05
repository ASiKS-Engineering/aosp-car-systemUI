/*
 * Copyright (C) 2021 The Android Open Source Project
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

package com.android.systemui.car.hvac.referenceui;

import static android.car.VehiclePropertyIds.HVAC_POWER_ON;
import static android.car.VehiclePropertyIds.HVAC_TEMPERATURE_CURRENT;
import static android.car.VehiclePropertyIds.HVAC_TEMPERATURE_SET;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.when;

import android.car.hardware.CarPropertyValue;
import android.testing.TestableLooper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.hvac.HvacPropertySetter;
import com.android.systemui.car.tests.baselib.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class BackgroundAdjustingTemperatureControlViewTest extends CarSysuiTestCase {
    private static final int GLOBAL_AREA_ID = 117;
    private static final int AREA_ID = 99;
    private static final int PROPERTY_ID = HVAC_TEMPERATURE_SET;

    private BackgroundAdjustingTemperatureControlView mTemperatureControlView;
    @Mock
    private HvacPropertySetter mHvacPropertySetter;
    @Mock
    private CarPropertyValue mCurrentTempCarPropertyValue;
    @Mock
    private CarPropertyValue mSetTempCarPropertyValue;
    @Mock
    private CarPropertyValue mPowerOnCarPropertyValue;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        View testView = LayoutInflater.from(getContext()).inflate(
                R.layout.background_adjusting_temperature_control_view_test, /* root= */ null);

        mTemperatureControlView = testView.findViewById(R.id.temperature_control_view);
        mTemperatureControlView.onFinishInflate();
        mTemperatureControlView.setHvacPropertySetter(mHvacPropertySetter);
    }

    @Test
    public void testDrawableState_unavailableWhenPowerOff() {
        setPowerOn(false);
        mTemperatureControlView.onPropertyChanged(mPowerOnCarPropertyValue);

        int[] drawableState = mTemperatureControlView.onCreateDrawableState(0);
        assertThat(drawableState).asList().contains(
                com.android.systemui.car.hvac.ui.R.attr.hvacStateUnavailable);
    }

    @Test
    public void testDrawableState_warmWhenTargetGreaterThanAmbient() {
        setPowerOn(true);
        mTemperatureControlView.onPropertyChanged(mPowerOnCarPropertyValue);

        setCurrentTemp(20f);
        mTemperatureControlView.onPropertyChanged(mCurrentTempCarPropertyValue);

        setSetTemp(22f);
        mTemperatureControlView.onPropertyChanged(mSetTempCarPropertyValue);

        int[] drawableState = mTemperatureControlView.onCreateDrawableState(0);
        assertThat(drawableState).asList().contains(
                com.android.systemui.car.hvac.ui.R.attr.hvacStateWarm);
    }

    @Test
    public void testDrawableState_coldWhenTargetLessThanAmbient() {
        setPowerOn(true);
        mTemperatureControlView.onPropertyChanged(mPowerOnCarPropertyValue);

        setCurrentTemp(22f);
        mTemperatureControlView.onPropertyChanged(mCurrentTempCarPropertyValue);

        setSetTemp(20f);
        mTemperatureControlView.onPropertyChanged(mSetTempCarPropertyValue);

        int[] drawableState = mTemperatureControlView.onCreateDrawableState(0);
        assertThat(drawableState).asList().contains(
                com.android.systemui.car.hvac.ui.R.attr.hvacStateCold);
    }

    @Test
    public void testDrawableState_noWarmOrColdStateWhenTargetEqualsAmbient() {
        setPowerOn(true);
        mTemperatureControlView.onPropertyChanged(mPowerOnCarPropertyValue);

        setCurrentTemp(20f);
        mTemperatureControlView.onPropertyChanged(mCurrentTempCarPropertyValue);

        setSetTemp(20f);
        mTemperatureControlView.onPropertyChanged(mSetTempCarPropertyValue);

        int[] drawableState = mTemperatureControlView.onCreateDrawableState(0);
        assertThat(drawableState).asList().doesNotContain(
                com.android.systemui.car.hvac.ui.R.attr.hvacStateWarm);
        assertThat(drawableState).asList().doesNotContain(
                com.android.systemui.car.hvac.ui.R.attr.hvacStateCold);
    }

    private void setPowerOn(boolean powerOn) {
        when(mPowerOnCarPropertyValue.getPropertyId()).thenReturn(HVAC_POWER_ON);
        when(mPowerOnCarPropertyValue.getValue()).thenReturn(powerOn);
        when(mPowerOnCarPropertyValue.getStatus()).thenReturn(CarPropertyValue.STATUS_AVAILABLE);
    }

    private void setCurrentTemp(float currentTemp) {
        when(mCurrentTempCarPropertyValue.getPropertyId()).thenReturn(HVAC_TEMPERATURE_CURRENT);
        when(mCurrentTempCarPropertyValue.getValue()).thenReturn(currentTemp);
        when(mCurrentTempCarPropertyValue.getStatus())
                .thenReturn(CarPropertyValue.STATUS_AVAILABLE);
    }

    private void setSetTemp(float setTemp) {
        when(mSetTempCarPropertyValue.getPropertyId()).thenReturn(PROPERTY_ID);
        when(mSetTempCarPropertyValue.getValue()).thenReturn(setTemp);
        when(mSetTempCarPropertyValue.getStatus()).thenReturn(CarPropertyValue.STATUS_AVAILABLE);
    }
}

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

package com.android.systemui.car.hvac;

import static android.car.VehiclePropertyIds.HVAC_AUTO_ON;
import static android.car.VehiclePropertyIds.HVAC_FAN_DIRECTION;
import static android.car.VehiclePropertyIds.HVAC_POWER_ON;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.car.hardware.CarPropertyValue;
import android.testing.AndroidTestingRunner;
import android.testing.TestableLooper;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.hvac.toggle.HvacSelectionToggleButton;
import com.android.systemui.car.tests.baselib.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidTestingRunner.class)
@TestableLooper.RunWithLooper
@SmallTest
public class FanDirectionButtonTest extends CarSysuiTestCase {
    private static final int GLOBAL_AREA_ID = 117;
    private static final int PROPERTY_ID = HVAC_FAN_DIRECTION;

    public static final int FAN_DIRECTION_FACE = 1;
    public static final int FAN_DIRECTION_FACE_FLOOR = 3;
    public static final int FAN_DIRECTION_FLOOR = 2;
    public static final int FAN_DIRECTION_FLOOR_DEFROSTER = 6;

    private ViewGroup mFanDirectionButtons;
    private HvacSelectionToggleButton mDirectionFaceButton;
    private HvacSelectionToggleButton mDirectionFaceAndFloorButton;
    private HvacSelectionToggleButton mDirectionFloorButton;
    private HvacSelectionToggleButton mDirectionDefrostButton;

    @Mock
    private CarPropertyValue mCarPropertyValue;
    @Mock
    private CarPropertyValue mHvacPowerProperty;
    @Mock
    private CarPropertyValue mHvacAutoProperty;
    @Mock
    private HvacPropertySetter mHvacPropertySetter;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        mFanDirectionButtons = LayoutInflater.from(getContext()).inflate(
                R.layout.fan_direction_buttons_test, /* root= */ null)
                .findViewById(R.id.fan_direction_buttons);

        mDirectionFaceButton = mFanDirectionButtons.findViewById(
                com.android.systemui.car.hvac.ui.R.id.direction_face);
        mDirectionFaceAndFloorButton = mFanDirectionButtons.findViewById(
                com.android.systemui.car.hvac.ui.R.id.direction_face_and_floor);
        mDirectionFloorButton = mFanDirectionButtons.findViewById(
                com.android.systemui.car.hvac.ui.R.id.direction_floor);
        mDirectionDefrostButton = mFanDirectionButtons.findViewById(
                com.android.systemui.car.hvac.ui.R.id.direction_defrost);

        setupButton(mDirectionFaceButton);
        setupButton(mDirectionFaceAndFloorButton);
        setupButton(mDirectionFloorButton);
        setupButton(mDirectionDefrostButton);
    }

    private void setupButton(HvacSelectionToggleButton button) {
        button.setHvacPropertySetter(mHvacPropertySetter);
        button.setDisableViewIfPowerOff(true);
    }

    private void pushPowerProperty(boolean value) {
        setPowerPropertyValue(value);
        mDirectionFaceButton.onPropertyChanged(mHvacPowerProperty);
        mDirectionFaceAndFloorButton.onPropertyChanged(mHvacPowerProperty);
        mDirectionFloorButton.onPropertyChanged(mHvacPowerProperty);
        mDirectionDefrostButton.onPropertyChanged(mHvacPowerProperty);
    }

    private void pushAutoProperty(boolean value) {
        setAutoPropertyValue(value);
        mDirectionFaceButton.onPropertyChanged(mHvacAutoProperty);
        mDirectionFaceAndFloorButton.onPropertyChanged(mHvacAutoProperty);
        mDirectionFloorButton.onPropertyChanged(mHvacAutoProperty);
        mDirectionDefrostButton.onPropertyChanged(mHvacAutoProperty);
    }

    private void pushDirectionProperty(Integer value) {
        setCarPropertyValue(value);
        mDirectionFaceButton.onPropertyChanged(mCarPropertyValue);
        mDirectionFaceAndFloorButton.onPropertyChanged(mCarPropertyValue);
        mDirectionFloorButton.onPropertyChanged(mCarPropertyValue);
        mDirectionDefrostButton.onPropertyChanged(mCarPropertyValue);
    }

    @Test
    public void onPropertyChanged_fanDirectionFace_faceDirectionButtonSelected() {
        pushPowerProperty(true);
        pushAutoProperty(false);

        pushDirectionProperty(FAN_DIRECTION_FACE);
        waitForIdleSync();

        assertThat(mDirectionFaceButton.isSelected()).isTrue();
    }

    @Test
    public void onPropertyChanged_fanDirectionFace_otherButtonsUnselected() {
        pushPowerProperty(true);
        pushAutoProperty(false);

        pushDirectionProperty(FAN_DIRECTION_FACE);
        waitForIdleSync();

        assertThat(mDirectionFaceAndFloorButton.isSelected()).isFalse();
        assertThat(mDirectionFloorButton.isSelected()).isFalse();
        assertThat(mDirectionDefrostButton.isSelected()).isFalse();
    }

    @Test
    public void onClickFaceDirectionButton_unselectsOthers() {
        pushPowerProperty(true);
        pushAutoProperty(false);

        // Initially select floor
        pushDirectionProperty(FAN_DIRECTION_FLOOR);
        waitForIdleSync();
        assertThat(mDirectionFloorButton.isSelected()).isTrue();

        mDirectionFaceButton.performClick();
        waitForIdleSync();

        assertThat(mDirectionFaceButton.isSelected()).isTrue();
        assertThat(mDirectionFloorButton.isSelected()).isFalse();
    }

    @Test
    public void onPropertyChanged_allFanDirections_selectsCorrectButton() {
        pushPowerProperty(true);
        pushAutoProperty(false);

        // Face & Floor
        pushDirectionProperty(FAN_DIRECTION_FACE_FLOOR);
        waitForIdleSync();
        assertThat(mDirectionFaceAndFloorButton.isSelected()).isTrue();
        assertThat(mDirectionFaceButton.isSelected()).isFalse();
        assertThat(mDirectionFloorButton.isSelected()).isFalse();
        assertThat(mDirectionDefrostButton.isSelected()).isFalse();

        // Floor
        pushDirectionProperty(FAN_DIRECTION_FLOOR);
        waitForIdleSync();
        assertThat(mDirectionFloorButton.isSelected()).isTrue();
        assertThat(mDirectionFaceAndFloorButton.isSelected()).isFalse();
        assertThat(mDirectionFaceButton.isSelected()).isFalse();
        assertThat(mDirectionDefrostButton.isSelected()).isFalse();

        // Defrost
        pushDirectionProperty(FAN_DIRECTION_FLOOR_DEFROSTER);
        waitForIdleSync();
        assertThat(mDirectionDefrostButton.isSelected()).isTrue();
        assertThat(mDirectionFloorButton.isSelected()).isFalse();
        assertThat(mDirectionFaceAndFloorButton.isSelected()).isFalse();
        assertThat(mDirectionFaceButton.isSelected()).isFalse();
    }

    @Test
    public void onClickFaceDirectionButton_allowsControl_setsFanDirectionToFace() {
        pushPowerProperty(true);
        pushAutoProperty(false);
        waitForIdleSync();

        mDirectionFaceButton.performClick();

        verify(mHvacPropertySetter).setHvacProperty(PROPERTY_ID, GLOBAL_AREA_ID,
                FAN_DIRECTION_FACE);
    }

    @Test
    public void onClick_allFanDirectionButtons_allowsControl_setsCorrectFanDirection() {
        pushPowerProperty(true);
        pushAutoProperty(false);
        waitForIdleSync();

        mDirectionFaceAndFloorButton.performClick();
        verify(mHvacPropertySetter).setHvacProperty(PROPERTY_ID, GLOBAL_AREA_ID,
                FAN_DIRECTION_FACE_FLOOR);

        mDirectionFloorButton.performClick();
        verify(mHvacPropertySetter).setHvacProperty(PROPERTY_ID, GLOBAL_AREA_ID,
                FAN_DIRECTION_FLOOR);

        mDirectionDefrostButton.performClick();
        verify(mHvacPropertySetter).setHvacProperty(PROPERTY_ID, GLOBAL_AREA_ID,
                FAN_DIRECTION_FLOOR_DEFROSTER);
    }

    @Test
    public void onClickFaceDirectionButton_doesNotAllowControl_setsPowerOn() {
        pushPowerProperty(false);
        pushAutoProperty(true);
        waitForIdleSync();

        mDirectionFaceButton.performClick();

        verify(mHvacPropertySetter).setHvacProperty(HVAC_POWER_ON, GLOBAL_AREA_ID, true);
    }

    private void setCarPropertyValue(@Nullable Integer value) {
        when(mCarPropertyValue.getAreaId()).thenReturn(GLOBAL_AREA_ID);
        when(mCarPropertyValue.getPropertyId()).thenReturn(PROPERTY_ID);
        when(mCarPropertyValue.getValue()).thenReturn(value);
    }

    private void setPowerPropertyValue(boolean value) {
        when(mHvacPowerProperty.getAreaId()).thenReturn(GLOBAL_AREA_ID);
        when(mHvacPowerProperty.getPropertyId()).thenReturn(HVAC_POWER_ON);
        when(mHvacPowerProperty.getValue()).thenReturn(value);
    }

    private void setAutoPropertyValue(boolean value) {
        when(mHvacAutoProperty.getAreaId()).thenReturn(GLOBAL_AREA_ID);
        when(mHvacAutoProperty.getPropertyId()).thenReturn(HVAC_AUTO_ON);
        when(mHvacAutoProperty.getValue()).thenReturn(value);
    }
}

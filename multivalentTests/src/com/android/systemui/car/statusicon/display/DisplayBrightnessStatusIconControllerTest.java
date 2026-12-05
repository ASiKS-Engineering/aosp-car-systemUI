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

package com.android.systemui.car.statusicon.display;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.car.statusicon.base.StatusIconView;
import com.android.systemui.settings.UserTracker;
import com.android.systemui.util.settings.SystemSettings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper(setAsMainLooper = true)
@SmallTest
public class DisplayBrightnessStatusIconControllerTest extends CarSysuiTestCase {

    private static final int TEST_USER_ID = 10;

    @Mock
    private UserTracker mUserTracker;
    @Mock
    private SystemSettings mSystemSettings;
    @Mock
    private CarSystemBarElementStatusBarDisableController mDisableController;
    @Mock
    private CarSystemBarElementStateController mStateController;

    private StatusIconView mView;
    private DisplayBrightnessStatusIconController mController;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        when(mUserTracker.getUserId()).thenReturn(TEST_USER_ID);

        mView = new StatusIconView(mContext);
        mController =
                new DisplayBrightnessStatusIconController(
                        mView,
                        mDisableController,
                        mStateController,
                        mContext,
                        mUserTracker,
                        mSystemSettings,
                        new Handler(Looper.getMainLooper()),
                        mContext.getMainExecutor(),
                        mContext.getResources());
    }

    @Test
    public void onViewAttached_registersListeners() {
        mController.onViewAttached();
        verify(mUserTracker).addCallback(any(), any());
        verify(mSystemSettings).registerContentObserverForUserSync(
                eq(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE)),
                eq(false),
                any(),
                eq(TEST_USER_ID));
        verify(mSystemSettings).registerContentObserverForUserSync(
                eq(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS)),
                eq(false),
                any(),
                eq(TEST_USER_ID));
    }

    @Test
    public void onViewDetached_unregistersListeners() {
        mController.onViewAttached();
        mController.onViewDetached();
        verify(mUserTracker).removeCallback(any());
        verify(mSystemSettings).unregisterContentObserverSync(any());
    }

    @Test
    public void updateStatus_automaticMode_setsAutoIcon() {
        when(mSystemSettings.getIntForUser(
                eq(Settings.System.SCREEN_BRIGHTNESS_MODE),
                anyInt(),
                eq(TEST_USER_ID)))
                .thenReturn(Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);

        mController.updateStatus();

        assertThat(mController.getIconDrawableToDisplay())
                .isEqualTo(mController.getBrightnessAutoDrawable());
    }

    @Test
    public void updateStatus_manualLowBrightness_setsEmptyIcon() {
        when(mSystemSettings.getIntForUser(
                eq(Settings.System.SCREEN_BRIGHTNESS_MODE),
                anyInt(),
                eq(TEST_USER_ID)))
                .thenReturn(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        when(mSystemSettings.getIntForUser(
                eq(Settings.System.SCREEN_BRIGHTNESS),
                anyInt(),
                eq(TEST_USER_ID)))
                .thenReturn(0);

        mController.updateStatus();

        assertThat(mController.getIconDrawableToDisplay())
                .isEqualTo(mController.getBrightnessEmptyDrawable());
    }

    @Test
    public void updateStatus_manualMediumBrightness_setsMediumIcon() {
        when(mSystemSettings.getIntForUser(
                eq(Settings.System.SCREEN_BRIGHTNESS_MODE),
                anyInt(),
                eq(TEST_USER_ID)))
                .thenReturn(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        when(mSystemSettings.getIntForUser(
                eq(Settings.System.SCREEN_BRIGHTNESS),
                anyInt(),
                eq(TEST_USER_ID)))
                .thenReturn(80);

        mController.updateStatus();

        assertThat(mController.getIconDrawableToDisplay())
                .isEqualTo(mController.getBrightnessMediumDrawable());
    }

    @Test
    public void updateStatus_manualHighBrightness_setsHighIcon() {
        when(mSystemSettings.getIntForUser(
                eq(Settings.System.SCREEN_BRIGHTNESS_MODE),
                anyInt(),
                eq(TEST_USER_ID)))
                .thenReturn(Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
        when(mSystemSettings.getIntForUser(
                eq(Settings.System.SCREEN_BRIGHTNESS),
                anyInt(),
                eq(TEST_USER_ID)))
                .thenReturn(220);

        mController.updateStatus();

        assertThat(mController.getIconDrawableToDisplay())
                .isEqualTo(mController.getBrightnessHighDrawable());
    }
}

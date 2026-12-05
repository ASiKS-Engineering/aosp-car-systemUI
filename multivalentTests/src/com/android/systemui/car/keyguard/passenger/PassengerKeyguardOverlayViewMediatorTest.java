/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.car.keyguard.passenger;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.trust.TrustManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.internal.widget.LockPatternUtils;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.users.CarMUMDUserUtil;
import com.android.systemui.settings.UserTracker;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@SmallTest
public class PassengerKeyguardOverlayViewMediatorTest extends CarSysuiTestCase {
    private static final int TEST_USER_ID = 1000;

    private PassengerKeyguardOverlayViewMediator mMediator;

    @Mock
    private PassengerKeyguardOverlayViewController mViewController;
    @Mock
    private UserTracker mUserTracker;
    @Mock
    private LockPatternUtils mLockPatternUtils;
    @Mock
    private TrustManager mTrustManager;
    @Mock
    private CarMUMDUserUtil mCarMUMDUserUtil;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        when(mUserTracker.getUserId()).thenReturn(TEST_USER_ID);
        when(mLockPatternUtils.isSecure(TEST_USER_ID)).thenReturn(false);
        mMediator = new PassengerKeyguardOverlayViewMediator(mViewController, mUserTracker,
                mLockPatternUtils, mTrustManager, mCarMUMDUserUtil);
    }

    @Test
    public void setupController_nonSecondaryMUMDSysUI_controllerNotInitialized() {
        when(mCarMUMDUserUtil.isSecondaryMUMDSystemUI()).thenReturn(false);

        mMediator.setUpOverlayContentViewControllers();

        verify(mViewController, never()).start();
        verify(mTrustManager, never()).reportEnabledTrustAgentsChanged(anyInt());
    }

    @Test
    public void setupController_nonSecureUser_controllerNotInitialized() {
        when(mCarMUMDUserUtil.isSecondaryMUMDSystemUI()).thenReturn(true);

        mMediator.setUpOverlayContentViewControllers();

        verify(mViewController, never()).start();
        verify(mTrustManager).reportEnabledTrustAgentsChanged(TEST_USER_ID);
    }

    @Test
    public void setupController_secureUser_controllerInitialized() {
        when(mCarMUMDUserUtil.isSecondaryMUMDSystemUI()).thenReturn(true);
        when(mLockPatternUtils.isSecure(TEST_USER_ID)).thenReturn(true);

        mMediator.setUpOverlayContentViewControllers();

        verify(mTrustManager, never()).reportEnabledTrustAgentsChanged(TEST_USER_ID);
        verify(mViewController).start();
    }
}

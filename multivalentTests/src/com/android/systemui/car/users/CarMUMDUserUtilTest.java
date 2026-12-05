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

package com.android.systemui.car.users;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import android.app.ActivityManager;
import android.os.UserHandle;
import android.os.UserManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.process.ProcessWrapper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@SmallTest
public class CarMUMDUserUtilTest extends CarSysuiTestCase {

    private final UserHandle mUserHandle = UserHandle.of(1000);
    private final int mActivityManagerTestUser = 1001;

    private CarMUMDUserUtil mCarMUMDUserUtil;

    @Mock
    private UserManager mUserManager;
    @Mock
    private ActivityManager mActivityManager;
    @Mock
    private ProcessWrapper mProcessWrapper;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        mCarMUMDUserUtil = new CarMUMDUserUtil(mUserManager, mActivityManager, mProcessWrapper);
        when(mActivityManager.isProfileForeground(any(UserHandle.class))).thenReturn(false);
        when(mActivityManager.isProfileForeground(UserHandle.of(mActivityManagerTestUser)))
                .thenReturn(true);
    }

    @Test
    public void isSecondaryMUMDSystemUI_usersOnSecondaryDisplaysNotSupported_returnsFalse() {
        when(mUserManager.isVisibleBackgroundFullUsersSupported()).thenReturn(false);

        assertThat(mCarMUMDUserUtil.isSecondaryMUMDSystemUI()).isFalse();
    }

    @Test
    public void isSecondaryMUMDSystemUI_systemUser_returnsFalse() {
        when(mUserManager.isVisibleBackgroundFullUsersSupported()).thenReturn(true);
        when(mProcessWrapper.myUserHandle()).thenReturn(UserHandle.SYSTEM);

        assertThat(mCarMUMDUserUtil.isSecondaryMUMDSystemUI()).isFalse();
    }

    @Test
    public void isSecondaryMUMDSystemUI_currentUser_returnsFalse() {
        when(mUserManager.isVisibleBackgroundFullUsersSupported()).thenReturn(true);
        when(mProcessWrapper.myUserHandle()).thenReturn(UserHandle.of(mActivityManagerTestUser));

        assertThat(mCarMUMDUserUtil.isSecondaryMUMDSystemUI()).isFalse();
    }

    @Test
    public void isSecondaryMUMDSystemUI_isSecondaryUser_returnsTrue() {
        when(mUserManager.isVisibleBackgroundFullUsersSupported()).thenReturn(true);
        when(mProcessWrapper.myUserHandle()).thenReturn(mUserHandle);

        assertThat(mCarMUMDUserUtil.isSecondaryMUMDSystemUI()).isTrue();
    }
}

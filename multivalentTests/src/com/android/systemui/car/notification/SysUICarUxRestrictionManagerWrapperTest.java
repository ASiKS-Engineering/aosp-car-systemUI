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

package com.android.systemui.car.notification;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.car.drivingstate.CarUxRestrictions;
import android.car.drivingstate.CarUxRestrictionsManager;
import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.car.notification.CarHeadsUpNotificationManager;
import com.android.car.notification.CarNotificationView;
import com.android.car.notification.PreprocessingManager;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.uxre.CarUxRestrictionsUtil;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class SysUICarUxRestrictionManagerWrapperTest extends CarSysuiTestCase {

    @Mock
    private CarUxRestrictionsUtil mCarUxRestrictionsUtil;
    @Mock
    private CarUxRestrictionsManager mCarUxRestrictionsManager;
    @Mock
    private CarUxRestrictions mCarUxRestrictions;
    @Mock
    private CarHeadsUpNotificationManager mCarHeadsUpNotificationManager;
    @Mock
    private CarNotificationView mCarNotificationView;
    @Mock
    private PreprocessingManager mPreprocessingManager;

    private SysUICarUxRestrictionManagerWrapper mWrapper;

    @Before
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        when(mCarUxRestrictionsUtil.getCurrentRestrictions()).thenReturn(mCarUxRestrictions);
        mWrapper = new SysUICarUxRestrictionManagerWrapper(mCarUxRestrictionsUtil);
        mWrapper.init();
    }

    @Test
    public void init_registersWithCarUxRestrictionsUtil() {
        verify(mCarUxRestrictionsUtil).register(mWrapper);
    }

    @Test
    public void getCurrentCarUxRestrictions_delegatesToCarUxRestrictionsUtil() {
        CarUxRestrictions restrictions = mWrapper.getCurrentCarUxRestrictions();

        verify(mCarUxRestrictionsUtil).getCurrentRestrictions();
        assertThat(restrictions).isEqualTo(mCarUxRestrictions);
    }

    @Test
    public void setCarUxRestrictionsManager_isNoOp_doesNotRegisterListener() {
        mWrapper.setCarUxRestrictionsManager(mCarUxRestrictionsManager);

        verify(mCarUxRestrictionsManager, never()).registerListener(any());
    }

    @Test
    public void setCarHeadsUpNotificationManager_deliversCurrentRestrictionsImmediately() {
        mWrapper.setCarHeadsUpNotificationManager(mCarHeadsUpNotificationManager);

        verify(mCarHeadsUpNotificationManager).onUxRestrictionsChanged(mCarUxRestrictions);
    }

    @Test
    public void setCarNotificationView_deliversCurrentRestrictionsImmediately() {
        mWrapper.setCarNotificationView(mCarNotificationView);

        verify(mCarNotificationView).onUxRestrictionsChanged(mCarUxRestrictions);
    }

    @Test
    public void setPreprocessingManager_deliversCurrentRestrictionsImmediately() {
        mWrapper.setPreprocessingManager(mPreprocessingManager);

        verify(mPreprocessingManager).onUxRestrictionsChanged(mCarUxRestrictions);
    }

    @Test
    public void onRestrictionsChanged_propagatesToHeadsUpNotificationManagerAndNotificationView() {
        mWrapper.setCarHeadsUpNotificationManager(mCarHeadsUpNotificationManager);
        mWrapper.setCarNotificationView(mCarNotificationView);
        mWrapper.setPreprocessingManager(mPreprocessingManager);
        clearInvocations(mCarHeadsUpNotificationManager, mCarNotificationView,
                mPreprocessingManager);

        mWrapper.onRestrictionsChanged(mCarUxRestrictions);

        verify(mCarHeadsUpNotificationManager).onUxRestrictionsChanged(mCarUxRestrictions);
        verify(mCarNotificationView).onUxRestrictionsChanged(mCarUxRestrictions);
        verify(mPreprocessingManager).onUxRestrictionsChanged(mCarUxRestrictions);
    }

    @Test
    public void onRestrictionsChanged_nullListeners_doesNotThrow() {
        mWrapper.onRestrictionsChanged(mCarUxRestrictions);

        verify(mCarHeadsUpNotificationManager, never()).onUxRestrictionsChanged(any());
        verify(mCarNotificationView, never()).onUxRestrictionsChanged(any());
        verify(mPreprocessingManager, never()).onUxRestrictionsChanged(any());
    }

    @Test
    public void onRestrictionsChanged_onlyHeadsUpManagerSet_propagatesCorrectly() {
        mWrapper.setCarHeadsUpNotificationManager(mCarHeadsUpNotificationManager);
        clearInvocations(mCarHeadsUpNotificationManager);

        mWrapper.onRestrictionsChanged(mCarUxRestrictions);

        verify(mCarHeadsUpNotificationManager).onUxRestrictionsChanged(mCarUxRestrictions);
        verify(mCarNotificationView, never()).onUxRestrictionsChanged(any());
        verify(mPreprocessingManager, never()).onUxRestrictionsChanged(any());
    }

    @Test
    public void cleanup_unregistersFromCarUxRestrictionsUtil() {
        mWrapper.cleanup();

        verify(mCarUxRestrictionsUtil).unregister(mWrapper);
    }
}

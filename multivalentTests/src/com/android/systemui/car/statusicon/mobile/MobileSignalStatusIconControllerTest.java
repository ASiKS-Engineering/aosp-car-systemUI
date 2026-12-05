/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.systemui.car.statusicon.mobile;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;

import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.car.statusicon.base.StatusIconView;
import com.android.systemui.statusbar.connectivity.IconState;
import com.android.systemui.statusbar.connectivity.MobileDataIndicators;
import com.android.systemui.statusbar.connectivity.NetworkController;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper(setAsMainLooper = true)
@SmallTest
public class MobileSignalStatusIconControllerTest extends CarSysuiTestCase {
    @Mock
    NetworkController mNetworkController;
    @Mock
    CarSystemBarElementStatusBarDisableController mDisableController;
    @Mock
    CarSystemBarElementStateController mStateController;

    private StatusIconView mView;
    private MobileSignalStatusIconController mMobileSignalStatusIconController;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        mView = new StatusIconView(mContext);
        mMobileSignalStatusIconController = new MobileSignalStatusIconController(mView,
                mDisableController, mStateController, mContext, mNetworkController);
    }

    @Test
    public void onAttached_registersNetworkCallback() {
        mMobileSignalStatusIconController.onViewAttached();
        verify(mNetworkController).addCallback(any());
    }

    @Test
    public void onDetached_unregistersNetworkCallback() {
        mMobileSignalStatusIconController.onViewAttached();

        mMobileSignalStatusIconController.onViewDetached();

        verify(mNetworkController).removeCallback(any());
    }

    @Test
    public void onUpdateStatus_showsMobileSignalIcon() {
        mMobileSignalStatusIconController.setMobileDataIndicators(getMobileDataIndicator());

        assertThat(mMobileSignalStatusIconController.getIconDrawableToDisplay()).isEqualTo(
                mMobileSignalStatusIconController.getMobileSignalIconDrawable());
    }

    private MobileDataIndicators getMobileDataIndicator() {
        IconState iconState = new IconState(/* visible= */ true,
                android.R.drawable.sym_def_app_icon,
                /* contentDescription= */ "");
        return new MobileDataIndicators(iconState, /* qsIcon=" */ null, /* statusType= */ 0,
                /* qsType= */ 0, /* activityIn= */ false, /* activityOut= */ false,
                /* typeContentDescription= */ "", /* typeContentDescriptionHtml= */ "",
                /* description= */ "", /* subId= */ 0, /* roaming= */ false,
                /* showTriangle= */ false);
    }
}

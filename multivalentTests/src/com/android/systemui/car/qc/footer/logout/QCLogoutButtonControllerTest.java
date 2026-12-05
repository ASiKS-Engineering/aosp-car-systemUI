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

package com.android.systemui.car.qc.footer.logout;

import static android.os.UserHandle.USER_NULL;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.AlertDialog;
import android.app.IActivityManager;
import android.content.DialogInterface;
import android.os.RemoteException;
import android.os.UserHandle;
import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.car.qc.footer.base.QCFooterView;
import com.android.systemui.car.uxre.CarUxRestrictionsUtil;
import com.android.systemui.settings.UserTracker;
import com.android.systemui.util.TestableAlertDialog;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class QCLogoutButtonControllerTest extends CarSysuiTestCase {
    @Mock
    private AlertDialog mDialog;
    @Mock
    private IActivityManager mIAm;
    @Mock
    private UserTracker mUserTracker;
    @Mock
    private CarSystemBarElementStatusBarDisableController mDisableController;
    @Mock
    private CarSystemBarElementStateController mStateController;
    @Mock
    private CarUxRestrictionsUtil mCarUxRestrictionsUtil;

    private QCFooterView mView;
    private QCLogoutButtonController mController;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        mContext = spy(mContext);
        UserHandle userHandle = UserHandle.of(1000);
        when(mUserTracker.getUserHandle()).thenReturn(userHandle);

        mView = new QCFooterView(mContext);
        mController = spy(new QCLogoutButtonController(mView, mDisableController,
                mStateController, mContext, mUserTracker, mCarUxRestrictionsUtil, mIAm));
        mController.init();
    }

    @Test
    public void onLogoutButtonClicked_showLogoutDialog() {
        TestableAlertDialog alertDialog = new TestableAlertDialog(mContext);
        doReturn(alertDialog).when(mController).createDialog();

        mView.callOnClick();

        assertThat(alertDialog.isShowing()).isTrue();
    }

    @Test
    public void onLogout_userIsNull_doesNotLogout() throws RemoteException {
        when(mUserTracker.getUserId()).thenReturn(USER_NULL);

        mController.getOnDialogClickListener()
                .onClick(mDialog, DialogInterface.BUTTON_POSITIVE);

        verify(mIAm, never()).stopUserWithDelayedLocking(anyInt(), any());
    }

    @Test
    public void onLogout_validUser_logsoutUser() throws RemoteException {
        int userId = 99;

        when(mUserTracker.getUserId()).thenReturn(userId);
        doNothing().when(mDialog).dismiss();

        mController.getOnDialogClickListener()
                .onClick(mDialog, DialogInterface.BUTTON_POSITIVE);

        verify(mIAm).stopUserWithDelayedLocking(userId, /* callback= */ null);
    }
}

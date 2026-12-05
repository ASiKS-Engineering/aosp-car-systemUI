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

package com.android.systemui.car.qc.base;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.UserHandle;
import android.os.UserManager;
import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.settings.UserTracker;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.Collections;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class SystemUIQCViewControllerTest extends CarSysuiTestCase {
    private static final int TEST_USER_ID = 10;

    @Mock
    private UserTracker mUserTracker;
    @Mock
    private UserManager mUserManager;
    @Mock
    private CarSystemBarElementStatusBarDisableController mDisableController;
    @Mock
    private CarSystemBarElementStateController mStateController;
    @Mock
    private SystemUIQCView mView;

    private Context mSpiedContext;
    private SystemUIQCViewController mController;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        mContext.addMockSystemService(UserManager.class, mUserManager);
        mSpiedContext = spy(mContext);
        when(mUserTracker.getUserId()).thenReturn(TEST_USER_ID);
        when(mUserTracker.getUserHandle()).thenReturn(UserHandle.of(TEST_USER_ID));

        mController = new SystemUIQCViewController(mView, mDisableController, mStateController,
                mSpiedContext, mUserTracker, mUserManager, Collections.emptyMap());
    }

    @Test
    public void onInit_whenUserLocked_registersReceiverAndDoesNotBind() {
        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(false);
        when(mView.getRemoteUriString()).thenReturn("content://com.android.car.qc.test/item");

        mController.onInit();

        verify(mSpiedContext).registerReceiverForAllUsers(
                any(BroadcastReceiver.class), any(IntentFilter.class),
                /* broadcastPermission= */ eq(null), /* scheduler= */ eq(null),
                /* flags= */ eq(Context.RECEIVER_NOT_EXPORTED));
    }

    @Test
    public void onInit_whenUserUnlocked_doesNotRegisterReceiver() {
        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(true);
        when(mView.getRemoteUriString()).thenReturn("content://com.android.car.qc.test/item");

        mController.onInit();

        verify(mSpiedContext, never()).registerReceiverForAllUsers(
                any(BroadcastReceiver.class), any(IntentFilter.class),
                /* broadcastPermission= */ eq(null), /* scheduler= */ eq(null),
                /* flags= */ eq(Context.RECEIVER_NOT_EXPORTED));
    }

    @Test
    public void onUserUnlockedBroadcast_unregistersReceiver() {
        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(false);
        when(mView.getRemoteUriString()).thenReturn("content://com.android.car.qc.test/item");

        mController.onInit();

        ArgumentCaptor<BroadcastReceiver> captor = ArgumentCaptor.forClass(BroadcastReceiver.class);
        verify(mSpiedContext).registerReceiverForAllUsers(captor.capture(), any(IntentFilter.class),
                /* broadcastPermission= */ eq(null), /* scheduler= */ eq(null),
                /* flags= */ eq(Context.RECEIVER_NOT_EXPORTED));

        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(true);

        Intent intent = new Intent(Intent.ACTION_USER_UNLOCKED);
        intent.putExtra(Intent.EXTRA_USER_HANDLE, TEST_USER_ID);
        captor.getValue().onReceive(mSpiedContext, intent);

        verify(mSpiedContext).unregisterReceiver(captor.getValue());
    }

    @Test
    public void destroyQCViews_unregistersReceiver() {
        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(false);
        when(mView.getRemoteUriString()).thenReturn("content://com.android.car.qc.test/item");

        mController.onInit();

        ArgumentCaptor<BroadcastReceiver> captor = ArgumentCaptor.forClass(BroadcastReceiver.class);
        verify(mSpiedContext).registerReceiverForAllUsers(captor.capture(), any(IntentFilter.class),
                /* broadcastPermission= */ eq(null), /* scheduler= */ eq(null),
                /* flags= */ eq(Context.RECEIVER_NOT_EXPORTED));

        mController.destroyQCViews();

        verify(mSpiedContext).unregisterReceiver(captor.getValue());
    }

    @Test
    public void onInit_whenUserUnlockedDuringRegistration_unregistersReceiverAndBinds() {
        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID)))
                .thenReturn(false)
                .thenReturn(true);
        when(mView.getRemoteUriString()).thenReturn("content://com.android.car.qc.test/item");

        mController.onInit();

        ArgumentCaptor<BroadcastReceiver> captor = ArgumentCaptor.forClass(BroadcastReceiver.class);
        verify(mSpiedContext).registerReceiverForAllUsers(captor.capture(), any(IntentFilter.class),
                /* broadcastPermission= */ eq(null), /* scheduler= */ eq(null),
                /* flags= */ eq(Context.RECEIVER_NOT_EXPORTED));
        verify(mSpiedContext).unregisterReceiver(captor.getValue());
    }
}

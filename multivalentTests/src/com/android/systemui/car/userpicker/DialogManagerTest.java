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
package com.android.systemui.car.userpicker;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.testing.TestableLooper;
import android.view.Display;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.car.CarSystemUiTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class DialogManagerTest extends UserPickerTestCase {
    private DialogManager mDialogManager;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        Display mockDisplay = mock(Display.class);
        when(mockDisplay.getDisplayId()).thenReturn(MAIN_DISPLAY_ID);
        mContext.setDisplay(mockDisplay);
        mDialogManager = spy(new DialogManager());
        View rootView = mInflater.inflate(
                com.android.systemui.car.tests.baselib.R.layout.test_empty_layout, null);
        mDialogManager.initContextFromView(rootView);
    }

    @After
    public void tearDown() {
        if (mDialogManager != null) {
            mDialogManager.clearAllDialogs();
        }
    }

    @Test
    public void showMaxUserLimitReachedDialog_requestShowMaxUserDialog_callShowMaxUserDialog() {
        int dialogtype = mDialogManager.DIALOG_TYPE_MAX_USER_COUNT_REACHED;
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNull();
        mDialogManager.showDialog(dialogtype);

        verify(mDialogManager).showDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNotNull();
    }

    @Test
    public void showConfirmAddUserDialog_requestShowConfirmDialog_callShowConfirmAddUserDialog() {
        int dialogtype = mDialogManager.DIALOG_TYPE_CONFIRM_ADD_USER;
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNull();
        mDialogManager.showDialog(dialogtype);

        verify(mDialogManager).showDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNotNull();
    }

    @Test
    public void showAddingDialog_requestShowAddingDialog_callShowAddingDialog() {
        int dialogtype = mDialogManager.DIALOG_TYPE_ADDING_USER;
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNull();
        mDialogManager.showDialog(dialogtype);

        verify(mDialogManager).showDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNotNull();
    }

    @Test
    public void dismissAddingDialog_requestDismissAddingDialog_callDismissAddingDialog() {
        int dialogtype = mDialogManager.DIALOG_TYPE_ADDING_USER;
        mDialogManager.showDialog(dialogtype);
        verify(mDialogManager).showDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNotNull();

        mDialogManager.dismissDialog(dialogtype);
        verify(mDialogManager).dismissDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNull();
    }

    @Test
    public void showSwitchingDialog_requestShowSwitchingDialog_callShowSwitchingDialog() {
        int dialogtype = mDialogManager.DIALOG_TYPE_SWITCHING;
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNull();
        mDialogManager.showDialog(dialogtype);

        verify(mDialogManager).showDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNotNull();
    }

    @Test
    public void dismissSwitchingDialog_requestDismissSwitchingDialog_callDismissSwitchingDialog() {
        int dialogtype = mDialogManager.DIALOG_TYPE_SWITCHING;
        mDialogManager.showDialog(dialogtype);
        verify(mDialogManager).showDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNotNull();

        mDialogManager.dismissDialog(dialogtype);
        verify(mDialogManager).dismissDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNull();
    }

    @Test
    public void showConfirmLogoutDialog_callShowConfirmLogoutDialog() {
        int dialogtype = mDialogManager.DIALOG_TYPE_CONFIRM_LOGOUT;
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNull();
        mDialogManager.showDialog(dialogtype);

        verify(mDialogManager).showDialog(eq(dialogtype));
        assertThat(mDialogManager.mUserPickerDialogs.get(dialogtype)).isNotNull();
    }
}

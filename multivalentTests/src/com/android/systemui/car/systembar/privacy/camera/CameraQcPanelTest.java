/*
 * Copyright (C) 2022 The Android Open Source Project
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

package com.android.systemui.car.systembar.privacy.camera;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.UserHandle;
import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.car.qc.QCItem;
import com.android.car.qc.QCList;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.shared.R;
import com.android.systemui.privacy.PrivacyDialogDelegate;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class CameraQcPanelTest extends CarSysuiTestCase {
    private static final String APP_LABEL_ACTIVE = "active";
    private static final String APP_LABEL_INACTIVE = "inactive";
    private static final String PACKAGE_NAME = "package";

    private CameraQcPanel mCameraQcPanel;
    private String mPhoneCallTitle;
    private String mCameraOnTitleText;
    private String mCameraOffTitleText;
    private Drawable mTestDrawable;

    @Mock private Context mUserContext;
    @Mock private CameraSensorPrivacyInfoProvider mCameraSensorInfoProvider;
    @Mock private PackageManager mPackageManager;
    @Mock private ApplicationInfo mApplicationInfo;

    @Before
    public void setUp() throws PackageManager.NameNotFoundException {
        MockitoAnnotations.initMocks(/* testClass= */ this);

        when(mPackageManager.getApplicationInfoAsUser(eq(PACKAGE_NAME), anyInt(), eq(0)))
                .thenReturn(mApplicationInfo);
        mContext.setMockPackageManager(mPackageManager);
        mContext.prepareCreateContextAsUser(UserHandle.SYSTEM, mUserContext);
        when(mUserContext.getPackageManager()).thenReturn(mPackageManager);

        mCameraQcPanel = new CameraQcPanel(mContext, mCameraSensorInfoProvider);

        mPhoneCallTitle =
                mContext.getString(
                        com.android.systemui.res.R.string.ongoing_privacy_dialog_phonecall);
        mCameraOnTitleText =
                mContext.getString(
                        com.android.systemui.car.systembar.privacy.base.R.string
                                .privacy_chip_use_sensor,
                        mCameraQcPanel.getSensorName());
        mCameraOffTitleText =
                mContext.getString(
                        com.android.systemui.car.systembar.privacy.base.R.string
                                .privacy_chip_off_content,
                        mCameraQcPanel.getSensorNameWithFirstLetterCapitalized());
        mTestDrawable = mContext.getDrawable(R.drawable.privacy_chip_active_background_pill);
    }

    @Test
    public void testGetQCItem_cameraDisabled_noPrivacyItems_returnsOnlyCameraOffRow() {
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(false);
        List<PrivacyDialogDelegate.PrivacyElement> elements = Collections.emptyList();
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(1);
        assertThat(list.getRows().get(0).getTitle()).isEqualTo(mCameraOffTitleText);
    }

    @Test
    public void testGetQCItem_cameraEnabled_noPrivacyItems_returnsOnlyCameraOffRow() {
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(true);
        List<PrivacyDialogDelegate.PrivacyElement> elements = Collections.emptyList();
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(1);
        assertThat(list.getRows().get(0).getTitle()).isEqualTo(mCameraOnTitleText);
    }

    @Test
    public void testGetQCItem_cameraEnabled_onlyOneActivePrivacyItem_firstRowCameraEnabled() {
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(true);
        List<PrivacyDialogDelegate.PrivacyElement> elements =
                List.of(getPrivacyElement(/* active= */ true, /* phoneCall= */ false));
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(2);
        assertThat(list.getRows().get(0).getTitle()).isEqualTo(mCameraOnTitleText);
    }

    @Test
    public void testGetQCItem_cameraEnabled_onlyOneActivePrivacyItem_secondRowActiveApp() {
        String expectedTitle =
                mContext.getString(
                        com.android.systemui.car.systembar.privacy.base.R.string
                                .privacy_chip_app_using_sensor_suffix,
                        APP_LABEL_ACTIVE,
                        mCameraQcPanel.getSensorShortName());
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(true);
        List<PrivacyDialogDelegate.PrivacyElement> elements =
                List.of(getPrivacyElement(/* active= */ true, /* phoneCall= */ false));
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(2);
        assertThat(list.getRows().get(1).getTitle()).isEqualTo(expectedTitle);
    }

    @Test
    public void
            testGetQCItem_cameraDisabled_onlyOneInactivePhonePrivacyItem_firstRowCameraDisabled() {
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(false);
        List<PrivacyDialogDelegate.PrivacyElement> elements =
                List.of(getPrivacyElement(/* active= */ false, /* phoneCall= */ true));
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(2);
        assertThat(list.getRows().get(0).getTitle()).isEqualTo(mCameraOffTitleText);
    }

    @Test
    public void
            testGetQCItem_cameraDisabled_onlyOneInactivePhonePrivacyItem_secondRowInactiveApp() {
        String expectedTitle =
                mContext.getString(
                        com.android.systemui.car.systembar.privacy.base.R.string
                                .privacy_chip_app_recently_used_sensor_suffix,
                        mPhoneCallTitle,
                        mCameraQcPanel.getSensorShortName());
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(false);
        List<PrivacyDialogDelegate.PrivacyElement> elements =
                List.of(getPrivacyElement(/* active= */ false, /* phoneCall= */ true));
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(2);
        assertThat(list.getRows().get(1).getTitle()).isEqualTo(expectedTitle);
    }

    @Test
    public void testGetQCItem_cameraEnabled_multiplePrivacyItems_firstRowCameraEnabled() {
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(true);
        List<PrivacyDialogDelegate.PrivacyElement> elements = new ArrayList<>();
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ true));
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ true, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ true, /* phoneCall= */ true));
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(4);
        assertThat(list.getRows().get(0).getTitle()).isEqualTo(mCameraOnTitleText);
    }

    @Test
    public void testGetQCItem_cameraEnabled_multiplePrivacyItems_secondRowActiveApp() {
        String expectedTitle =
                mContext.getString(
                        com.android.systemui.car.systembar.privacy.base.R.string
                                .privacy_chip_app_using_sensor_suffix,
                        APP_LABEL_ACTIVE,
                        mCameraQcPanel.getSensorShortName());
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(true);
        List<PrivacyDialogDelegate.PrivacyElement> elements = new ArrayList<>();
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ true));
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ true, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ true, /* phoneCall= */ true));
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(4);
        assertThat(list.getRows().get(1).getTitle()).isEqualTo(expectedTitle);
    }

    @Test
    public void testGetQCItem_cameraEnabled_multiplePrivacyItems_thirdRowActivePhone() {
        String expectedTitle =
                mContext.getString(
                        com.android.systemui.car.systembar.privacy.base.R.string
                                .privacy_chip_app_using_sensor_suffix,
                        mPhoneCallTitle,
                        mCameraQcPanel.getSensorShortName());
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(true);
        List<PrivacyDialogDelegate.PrivacyElement> elements = new ArrayList<>();
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ true));
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ true, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ true, /* phoneCall= */ true));
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(4);
        assertThat(list.getRows().get(2).getTitle()).isEqualTo(expectedTitle);
    }

    @Test
    public void testGetQCItem_cameraEnabled_multiplePrivacyItems_fourthRowInactiveApps() {
        String expectedTitle =
                mContext.getString(
                        com.android.systemui.car.systembar.privacy.base.R.string
                                .privacy_chip_apps_recently_used_sensor_suffix,
                        mPhoneCallTitle,
                        2,
                        mCameraQcPanel.getSensorShortName());
        when(mCameraSensorInfoProvider.isSensorEnabled()).thenReturn(true);
        List<PrivacyDialogDelegate.PrivacyElement> elements = new ArrayList<>();
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ true));
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ false, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ true, /* phoneCall= */ false));
        elements.add(getPrivacyElement(/* active= */ true, /* phoneCall= */ true));
        when(mCameraSensorInfoProvider.getPrivacyElements()).thenReturn(elements);

        QCList list = getQCList();

        assertThat(list.getRows().size()).isEqualTo(4);
        assertThat(list.getRows().get(3).getTitle()).isEqualTo(expectedTitle);
    }

    private QCList getQCList() {
        QCItem item = mCameraQcPanel.getQCItem();
        assertThat(item).isNotNull();
        assertThat(item instanceof QCList).isTrue();
        return (QCList) item;
    }

    private PrivacyDialogDelegate.PrivacyElement getPrivacyElement(
            boolean active, boolean phoneCall) {
        PrivacyDialogDelegate.PrivacyElement element =
                mock(PrivacyDialogDelegate.PrivacyElement.class);
        when(mApplicationInfo.loadSafeLabel(any(), anyFloat(), anyInt()))
                .thenReturn(active ? APP_LABEL_ACTIVE : APP_LABEL_INACTIVE);
        when(mPackageManager.getApplicationIcon(mApplicationInfo)).thenReturn(mTestDrawable);
        when(mPackageManager.getUserBadgedIcon(eq(mTestDrawable), any())).thenReturn(mTestDrawable);
        when(element.getPackageName()).thenReturn(PACKAGE_NAME);
        when(element.getUserId()).thenReturn(0);
        when(element.getPhoneCall()).thenReturn(phoneCall);
        when(element.getActive()).thenReturn(active);
        return element;
    }
}

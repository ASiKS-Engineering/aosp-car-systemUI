/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.systemui.car.wm.scalableui.panel.controller;

import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.DEFAULT_COMPONENT_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.DEFAULT_TASK_USER_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.PERSISTENT_ACTIVITY_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.UPDATABLE_INTENT_FILTER_TAG;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.UserHandle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.car.scalableui.model.PanelControllerMetadata;
import com.android.car.scalableui.panel.TaskPanelHandler;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.flags.Flag;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.wm.scalableui.panel.PanelUtils;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.net.URISyntaxException;
import java.util.List;
import java.util.Set;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@SmallTest
public class BaseTaskPanelControllerTest extends CarSysuiTestCase {
    private static final String TEST_PANEL_ID = "TEST_PANEL";
    private static final ComponentName DEFAULT_ACTIVITY = new ComponentName("com.example",
            "DefaultActivity");
    private static final ComponentName ACTIVITY_1 = new ComponentName("com.test",
            "Activity1");
    private static final ComponentName ACTIVITY_2 = new ComponentName("com.test", "Activity2");

    @Mock
    private Context mMockContext;
    @Mock
    private TaskPanelHandler mTaskPanelHandler;
    @Mock
    private PanelControllerMetadata mPanelControllerMetadata;
    @Mock
    private PanelUtils mPanelUtils;
    @Mock
    private FlagManager mFlagManager;

    @Before
    public void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    public void constructor_parsesDefaultComponent() {
        when(mPanelControllerMetadata.getStringConfiguration(
                DEFAULT_COMPONENT_TAG)).thenReturn(
                DEFAULT_ACTIVITY.flattenToString());
        BaseTaskPanelController controller = createBaseTaskPanelController();
        Intent defaultIntent = controller.getDefaultComponent();
        assertThat(defaultIntent).isNotNull();
        assertThat(defaultIntent.getComponent()).isEqualTo(DEFAULT_ACTIVITY);
    }

    @Test
    public void constructor_noDefaultComponent() {
        when(mPanelControllerMetadata.getStringConfiguration(
                DEFAULT_COMPONENT_TAG)).thenReturn(null);
        BaseTaskPanelController controller = createBaseTaskPanelController();
        Intent defaultIntent = controller.getDefaultComponent();
        assertThat(defaultIntent).isNull();
    }

    @Test
    public void constructor_parsesPersistentActivities() {
        when(mPanelControllerMetadata.getListConfiguration(
                PERSISTENT_ACTIVITY_TAG)).thenReturn(
                List.of(ACTIVITY_1.flattenToString(), ACTIVITY_2.flattenToString()));
        when(mPanelControllerMetadata.hasConfiguration(
                PERSISTENT_ACTIVITY_TAG)).thenReturn(true);
        BaseTaskPanelController controller = createBaseTaskPanelController();
        Set<ComponentName> persistentActivities =
                controller.getPersistentActivities(UserHandle.SYSTEM);
        assertThat(persistentActivities.size()).isEqualTo(2);
        assertThat(persistentActivities.contains(ACTIVITY_1)).isTrue();
        assertThat(persistentActivities.contains(ACTIVITY_2)).isTrue();
    }

    @Test
    public void constructor_noPersistentActivities() {
        when(mPanelControllerMetadata.getStringConfiguration(
                PERSISTENT_ACTIVITY_TAG)).thenReturn(null);
        BaseTaskPanelController controller = createBaseTaskPanelController();
        Set<ComponentName> persistentActivities =
                controller.getPersistentActivities(UserHandle.SYSTEM);
        assertThat(persistentActivities.isEmpty()).isTrue();
    }

    @Test
    public void constructor_registersReceiverForUpdateFilter() throws URISyntaxException {
        String updateFilterString = "android-app://com.example.package/path";
        when(mPanelControllerMetadata.getListConfiguration(
                UPDATABLE_INTENT_FILTER_TAG)).thenReturn(List.of(updateFilterString));
        when(mPanelControllerMetadata.hasConfiguration(
                UPDATABLE_INTENT_FILTER_TAG)).thenReturn(true);

        createBaseTaskPanelController();

        ArgumentCaptor<BroadcastReceiver> receiverCaptor = ArgumentCaptor.forClass(
                BroadcastReceiver.class);
        ArgumentCaptor<IntentFilter> filterCaptor = ArgumentCaptor.forClass(IntentFilter.class);

        verify(mMockContext, times(2)).registerReceiverAsUser(
                receiverCaptor.capture(), eq(UserHandle.ALL),
                filterCaptor.capture(), isNull(), isNull(),
                eq(Context.RECEIVER_EXPORTED));

        List<IntentFilter> filters = filterCaptor.getAllValues();
        IntentFilter packageFilter = filters.stream()
                .filter(f -> f.hasAction(Intent.ACTION_PACKAGE_ADDED))
                .findFirst().orElse(null);
        assertThat(packageFilter).isNotNull();
        assertThat(packageFilter.countActions()).isEqualTo(4);
        assertThat(packageFilter.hasAction(Intent.ACTION_PACKAGE_REMOVED)).isTrue();
        assertThat(packageFilter.hasAction(Intent.ACTION_PACKAGE_CHANGED)).isTrue();
        assertThat(packageFilter.hasAction(Intent.ACTION_PACKAGE_REPLACED)).isTrue();
        assertThat(packageFilter.getDataScheme(0)).isEqualTo("package");

        IntentFilter userFilter = filters.stream()
                .filter(f -> f.hasAction(Intent.ACTION_USER_SWITCHED))
                .findFirst().orElse(null);
        assertThat(userFilter).isNotNull();
        assertThat(userFilter.countActions()).isEqualTo(2);
        assertThat(userFilter.hasAction(Intent.ACTION_USER_UNLOCKED)).isTrue();
    }

    @Test
    public void constructor_noUpdateFilter_doesNotRegisterReceiver() {
        when(mPanelControllerMetadata.getStringConfiguration(
                UPDATABLE_INTENT_FILTER_TAG)).thenReturn(null);

        createBaseTaskPanelController();

        verify(mMockContext, never()).registerReceiver(any(BroadcastReceiver.class),
                any(IntentFilter.class), eq(Context.RECEIVER_EXPORTED));
    }

    @Test
    public void destroy_unregistersReceivers() {
        BaseTaskPanelController controller = createBaseTaskPanelController();

        ArgumentCaptor<BroadcastReceiver> receiverCaptor = ArgumentCaptor.forClass(
                BroadcastReceiver.class);
        verify(mMockContext, times(2)).registerReceiverAsUser(receiverCaptor.capture(),
                eq(UserHandle.ALL), any(IntentFilter.class), isNull(), isNull(),
                eq(Context.RECEIVER_EXPORTED));

        controller.destroy();

        for (BroadcastReceiver receiver : receiverCaptor.getAllValues()) {
            verify(mMockContext).unregisterReceiver(eq(receiver));
        }
    }



    @Test
    public void handles_returnsTrueIfPersistent() {
        mPanelControllerMetadata = PanelControllerMetadata.builder("id").addConfiguration(
                PERSISTENT_ACTIVITY_TAG,
                ACTIVITY_1.flattenToString()).build();
        BaseTaskPanelController controller = createBaseTaskPanelController();
        assertThat(controller.handles(ACTIVITY_1, UserHandle.SYSTEM)).isTrue();
    }

    @Test
    public void handles_returnsFalseIfNotPersistent() {
        mPanelControllerMetadata = PanelControllerMetadata.builder("id").addConfiguration(
                PERSISTENT_ACTIVITY_TAG,
                ACTIVITY_1.flattenToString()).build();

        BaseTaskPanelController controller = createBaseTaskPanelController();
        assertThat(controller.handles(ACTIVITY_2, UserHandle.SYSTEM)).isFalse();
    }

    @Test
    public void getDefaultComponent_returnsIntentWithDefaultComponent() {
        when(mPanelControllerMetadata.getStringConfiguration(
                DEFAULT_COMPONENT_TAG)).thenReturn(
                DEFAULT_ACTIVITY.flattenToString());
        BaseTaskPanelController controller = createBaseTaskPanelController();
        Intent intent = controller.getDefaultComponent();
        assertThat(intent).isNotNull();
        assertThat(intent.getComponent()).isEqualTo(DEFAULT_ACTIVITY);
    }

    private BaseTaskPanelController createBaseTaskPanelController() {
        BaseTaskPanelController controller = new BaseTaskPanelController(mMockContext,
                TEST_PANEL_ID, mPanelControllerMetadata, mPanelUtils, mFlagManager);
        controller.init();
        return controller;
    }

    @Test
    public void constructor_parsesDefaultTaskUser_flagEnabled_systemUser() {
        when(mFlagManager.isEnabled(Flag.RootTaskCluster)).thenReturn(true);
        when(mPanelControllerMetadata.getStringConfiguration(
                DEFAULT_TASK_USER_TAG)).thenReturn("SYSTEM");
        BaseTaskPanelController controller = createBaseTaskPanelController();
        assertThat(controller.getDefaultTaskUser()).isEqualTo(UserHandle.SYSTEM);
    }

    @Test
    public void constructor_parsesDefaultTaskUser_flagEnabled_currentUser() {
        when(mFlagManager.isEnabled(Flag.RootTaskCluster)).thenReturn(true);
        when(mPanelControllerMetadata.getStringConfiguration(
                DEFAULT_TASK_USER_TAG)).thenReturn("VISIBLE");
        BaseTaskPanelController controller = createBaseTaskPanelController();
        assertThat(controller.getDefaultTaskUser()).isEqualTo(UserHandle.CURRENT);
    }

    @Test
    public void constructor_parsesDefaultTaskUser_flagDisabled_defaultsToCurrent() {
        when(mFlagManager.isEnabled(Flag.RootTaskCluster)).thenReturn(false);
        when(mPanelControllerMetadata.getStringConfiguration(
                DEFAULT_TASK_USER_TAG)).thenReturn("SYSTEM");
        BaseTaskPanelController controller = createBaseTaskPanelController();
        assertThat(controller.getDefaultTaskUser()).isEqualTo(UserHandle.CURRENT);
    }

    @Test
    public void getPersistentActivities_resolvesMultipleUpdateFilters()
            throws URISyntaxException {
        String filter1 = "intent:#Intent;action=ACTION_1;end";
        String filter2 = "intent:#Intent;action=ACTION_2;end";
        when(mPanelControllerMetadata.hasConfiguration(
                UPDATABLE_INTENT_FILTER_TAG)).thenReturn(true);
        when(mPanelControllerMetadata.getListConfiguration(
                UPDATABLE_INTENT_FILTER_TAG))
                .thenReturn(List.of(filter1, filter2));

        when(mPanelUtils.queryIntentActivitiesFromFilters(
                argThat(filters -> filters != null && filters.size() == 2),
                eq(UserHandle.SYSTEM)))
                .thenReturn(Set.of(ACTIVITY_1, ACTIVITY_2));

        BaseTaskPanelController controller = createBaseTaskPanelController();

        Set<ComponentName> persistentActivities =
                controller.getPersistentActivities(UserHandle.SYSTEM);
        assertThat(persistentActivities.size()).isEqualTo(2);
        assertThat(persistentActivities.contains(ACTIVITY_1)).isTrue();
        assertThat(persistentActivities.contains(ACTIVITY_2)).isTrue();
    }

    @Test
    public void getPersistentActivities_withTargetUser_queriesForUser() throws URISyntaxException {
        UserHandle targetUser = UserHandle.of(10);
        String filterString = "intent:#Intent;action=ACTION_1;end";
        when(mPanelControllerMetadata.hasConfiguration(
                UPDATABLE_INTENT_FILTER_TAG)).thenReturn(true);
        when(mPanelControllerMetadata.getStringConfiguration(
                UPDATABLE_INTENT_FILTER_TAG)).thenReturn(filterString);

        when(mPanelUtils.queryIntentActivitiesFromFilters(any(), eq(targetUser)))
                .thenReturn(Set.of(ACTIVITY_1));

        BaseTaskPanelController controller = createBaseTaskPanelController();
        Set<ComponentName> persistentActivities = controller.getPersistentActivities(targetUser);

        assertThat(persistentActivities).contains(ACTIVITY_1);
        verify(mPanelUtils).queryIntentActivitiesFromFilters(any(), eq(targetUser));
    }
}

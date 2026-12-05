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

package com.android.systemui.car.wm;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.ActivityManager;
import android.car.Car;
import android.car.CarOccupantZoneManager;
import android.car.feature.Flags;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.testing.AndroidTestingRunner;
import android.window.DisplayAreaInfo;
import android.window.WindowContainerToken;
import android.window.WindowContainerTransaction;

import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarServiceProvider;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.shared.R;
import com.android.systemui.dump.DumpManager;
import com.android.wm.shell.RootTaskDisplayAreaOrganizer;
import com.android.wm.shell.ShellTaskOrganizer;
import com.android.wm.shell.automotive.AutoTaskStackController;
import com.android.wm.shell.common.ShellExecutor;
import com.android.wm.shell.common.SyncTransactionQueue;
import com.android.wm.shell.taskview.TaskViewTransitions;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.mockito.stubbing.Answer;

import java.util.Optional;

@CarSystemUiTest
@RunWith(AndroidTestingRunner.class)
@SmallTest
public class CarSystemUIProxyImplTest extends CarSysuiTestCase {

    private static final int TASK_ID = 123;
    private static final int DISPLAY_ID = 456;
    private static final int DRIVER_USER_ID = 789;
    private static final int PASSENGER_USER_ID = 222;

    private CarSystemUIProxyImpl mCarSystemUIProxyImpl;

    @Mock private Context mContext;
    @Mock private Resources mResources;
    @Mock private PackageManager mPackageManager;
    @Mock private FlagManager mFlagManager;
    @Mock private CarServiceProvider mCarServiceProvider;
    @Mock private SyncTransactionQueue mSyncQueue;
    @Mock private ShellTaskOrganizer mTaskOrganizer;
    @Mock private RootTaskDisplayAreaOrganizer mRootTaskDisplayAreaOrganizer;
    @Mock private TaskViewTransitions mTaskViewTransitions;
    @Mock private DumpManager mDumpManager;
    @Mock private ShellExecutor mMainExecutor;
    @Mock private AutoTaskStackController mAutoTaskStackController;
    @Mock private CarWMUserHelper mUserHelper;

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        when(mContext.checkCallingPermission(Car.PERMISSION_MANAGE_CAR_SYSTEM_UI))
                .thenReturn(PackageManager.PERMISSION_GRANTED);
        when(mContext.getResources()).thenReturn(mResources);
        when(mContext.getPackageManager()).thenReturn(mPackageManager);

        when(mResources.getBoolean(R.bool.config_enableScalableUI)).thenReturn(true);
        when(mPackageManager.hasSystemFeature(
                PackageManager.FEATURE_CAR_SPLITSCREEN_MULTITASKING)).thenReturn(true);

        doAnswer((Answer<Void>) invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(mMainExecutor).execute(any(Runnable.class));

        mCarSystemUIProxyImpl = new CarSystemUIProxyImpl(
                mContext,
                mFlagManager,
                mCarServiceProvider,
                mSyncQueue,
                mTaskOrganizer,
                mRootTaskDisplayAreaOrganizer,
                mTaskViewTransitions,
                mDumpManager,
                mMainExecutor,
                Optional.empty(),
                mAutoTaskStackController,
                mUserHelper
        );
    }

    @Test
    @DisableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_flagDisabled_doesNothing() {
        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        verify(mTaskOrganizer, never()).getRunningTaskInfo(anyInt());
        verify(mAutoTaskStackController, never()).moveTaskToDisplay(anyInt(), anyInt());
        verify(mSyncQueue, never()).queue(any());
    }

    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_taskNotFound_logsErrorAndReturns() {
        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(null);

        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        verify(mUserHelper, never()).getUserIdForDisplay(anyInt());
        verify(mAutoTaskStackController, never()).moveTaskToDisplay(anyInt(), anyInt());
        verify(mRootTaskDisplayAreaOrganizer, never()).registerListener(anyInt(), any());
        verify(mSyncQueue, never()).queue(any(WindowContainerTransaction.class));
    }

    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_differentUser_blocked() {
        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = TASK_ID;
        taskInfo.userId = DRIVER_USER_ID;

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(taskInfo);
        when(mUserHelper.getUserIdForDisplay(DISPLAY_ID)).thenReturn(PASSENGER_USER_ID);

        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        verify(mAutoTaskStackController, never()).moveTaskToDisplay(anyInt(), anyInt());
        verify(mRootTaskDisplayAreaOrganizer, never()).registerListener(anyInt(), any());
        verify(mSyncQueue, never()).queue(any());
    }


    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_unassignedDisplayUser_allowed() {
        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = TASK_ID;
        taskInfo.userId = DRIVER_USER_ID;

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(taskInfo);
        when(mUserHelper.getUserIdForDisplay(DISPLAY_ID))
                .thenReturn(CarOccupantZoneManager.INVALID_USER_ID);

        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        verify(mAutoTaskStackController).moveTaskToDisplay(TASK_ID, DISPLAY_ID);
    }

    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_scalableUIEnabled_delegatesToAutoTaskStackController() {
        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = TASK_ID;
        taskInfo.userId = DRIVER_USER_ID;

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(taskInfo);
        when(mUserHelper.getUserIdForDisplay(DISPLAY_ID)).thenReturn(DRIVER_USER_ID);

        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        verify(mAutoTaskStackController).moveTaskToDisplay(TASK_ID, DISPLAY_ID);
        verify(mRootTaskDisplayAreaOrganizer, never()).registerListener(anyInt(), any());
    }

    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_scalableUIDisabled_tdaAlreadyExists_reparentsImmediately() {
        when(mResources.getBoolean(R.bool.config_enableScalableUI)).thenReturn(false);

        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = TASK_ID;
        taskInfo.userId = DRIVER_USER_ID;
        WindowContainerToken taskToken = mock(WindowContainerToken.class);
        taskInfo.token = taskToken;

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(taskInfo);
        when(mUserHelper.getUserIdForDisplay(DISPLAY_ID)).thenReturn(DRIVER_USER_ID);

        WindowContainerToken daToken = mock(WindowContainerToken.class);
        DisplayAreaInfo daInfo = new DisplayAreaInfo(daToken, DISPLAY_ID, 0);
        when(mRootTaskDisplayAreaOrganizer.getDisplayAreaInfo(DISPLAY_ID)).thenReturn(daInfo);

        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        verify(mSyncQueue).queue(any(WindowContainerTransaction.class));
        verify(mRootTaskDisplayAreaOrganizer, never()).registerListener(anyInt(), any());
    }

    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_scalableUIDisabled_tdaNotReady_reparentsOnAppeared() {
        when(mResources.getBoolean(R.bool.config_enableScalableUI)).thenReturn(false);

        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = TASK_ID;
        taskInfo.userId = DRIVER_USER_ID;
        WindowContainerToken taskToken = mock(WindowContainerToken.class);
        taskInfo.token = taskToken;

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(taskInfo);
        when(mUserHelper.getUserIdForDisplay(DISPLAY_ID)).thenReturn(DRIVER_USER_ID);
        when(mRootTaskDisplayAreaOrganizer.getDisplayAreaInfo(DISPLAY_ID)).thenReturn(null);

        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        ArgumentCaptor<RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener>
                listenerCaptor = ArgumentCaptor.forClass(
                        RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener.class);
        verify(mRootTaskDisplayAreaOrganizer)
                .registerListener(eq(DISPLAY_ID), listenerCaptor.capture());

        ArgumentCaptor<Runnable> timeoutCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(mMainExecutor).executeDelayed(timeoutCaptor.capture(), eq(2000L));

        RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener listener =
                listenerCaptor.getValue();
        WindowContainerToken daToken = mock(WindowContainerToken.class);
        DisplayAreaInfo daInfo = new DisplayAreaInfo(daToken, DISPLAY_ID, 0);
        listener.onDisplayAreaAppeared(daInfo);

        verify(mSyncQueue).queue(any(WindowContainerTransaction.class));
        verify(mRootTaskDisplayAreaOrganizer).unregisterListener(eq(DISPLAY_ID), eq(listener));
        verify(mMainExecutor).removeCallbacks(eq(timeoutCaptor.getValue()));
    }

    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_scalableUIDisabled_tdaNotReady_timesOut() {
        when(mResources.getBoolean(R.bool.config_enableScalableUI)).thenReturn(false);

        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = TASK_ID;
        taskInfo.userId = DRIVER_USER_ID;
        WindowContainerToken taskToken = mock(WindowContainerToken.class);
        taskInfo.token = taskToken;

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(taskInfo);
        when(mUserHelper.getUserIdForDisplay(DISPLAY_ID)).thenReturn(DRIVER_USER_ID);
        when(mRootTaskDisplayAreaOrganizer.getDisplayAreaInfo(DISPLAY_ID)).thenReturn(null);

        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        ArgumentCaptor<RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener>
                listenerCaptor = ArgumentCaptor.forClass(
                        RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener.class);
        verify(mRootTaskDisplayAreaOrganizer)
                .registerListener(eq(DISPLAY_ID), listenerCaptor.capture());

        ArgumentCaptor<Runnable> timeoutCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(mMainExecutor).executeDelayed(timeoutCaptor.capture(), eq(2000L));

        timeoutCaptor.getValue().run();

        verify(mRootTaskDisplayAreaOrganizer)
                .unregisterListener(eq(DISPLAY_ID), eq(listenerCaptor.getValue()));
        verify(mSyncQueue, never()).queue(any());
    }

    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_scalableUIDisabled_tdaNotReady_taskVanished_cancelsMove() {
        when(mResources.getBoolean(R.bool.config_enableScalableUI)).thenReturn(false);

        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = TASK_ID;
        taskInfo.userId = DRIVER_USER_ID;
        WindowContainerToken taskToken = mock(WindowContainerToken.class);
        taskInfo.token = taskToken;

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(taskInfo);
        when(mUserHelper.getUserIdForDisplay(DISPLAY_ID)).thenReturn(DRIVER_USER_ID);
        when(mRootTaskDisplayAreaOrganizer.getDisplayAreaInfo(DISPLAY_ID)).thenReturn(null);

        mCarSystemUIProxyImpl.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        ArgumentCaptor<RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener>
                listenerCaptor = ArgumentCaptor.forClass(
                        RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener.class);
        verify(mRootTaskDisplayAreaOrganizer)
                .registerListener(eq(DISPLAY_ID), listenerCaptor.capture());

        ArgumentCaptor<Runnable> timeoutCaptor = ArgumentCaptor.forClass(Runnable.class);
        verify(mMainExecutor).executeDelayed(timeoutCaptor.capture(), eq(2000L));

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(null);

        RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener listener =
                listenerCaptor.getValue();
        WindowContainerToken daToken = mock(WindowContainerToken.class);
        DisplayAreaInfo daInfo = new DisplayAreaInfo(daToken, DISPLAY_ID, 0);
        listener.onDisplayAreaAppeared(daInfo);

        verify(mSyncQueue, never()).queue(any());
        verify(mRootTaskDisplayAreaOrganizer).unregisterListener(eq(DISPLAY_ID), eq(listener));
        verify(mMainExecutor).removeCallbacks(eq(timeoutCaptor.getValue()));
    }

    @Test
    @EnableFlags(Flags.FLAG_MOVE_TASK_TO_DISPLAY)
    public void moveTaskToDisplay_controllerNull_fallsBackToLegacy() {
        CarSystemUIProxyImpl proxyWithNullController = new CarSystemUIProxyImpl(
                mContext,
                mFlagManager,
                mCarServiceProvider,
                mSyncQueue,
                mTaskOrganizer,
                mRootTaskDisplayAreaOrganizer,
                mTaskViewTransitions,
                mDumpManager,
                mMainExecutor,
                Optional.empty(),
                null,
                mUserHelper
        );

        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.taskId = TASK_ID;
        taskInfo.userId = DRIVER_USER_ID;
        WindowContainerToken taskToken = mock(WindowContainerToken.class);
        taskInfo.token = taskToken;

        when(mTaskOrganizer.getRunningTaskInfo(TASK_ID)).thenReturn(taskInfo);
        when(mUserHelper.getUserIdForDisplay(DISPLAY_ID)).thenReturn(DRIVER_USER_ID);

        WindowContainerToken daToken = mock(WindowContainerToken.class);
        DisplayAreaInfo daInfo = new DisplayAreaInfo(daToken, DISPLAY_ID, 0);
        when(mRootTaskDisplayAreaOrganizer.getDisplayAreaInfo(DISPLAY_ID)).thenReturn(daInfo);

        proxyWithNullController.moveTaskToDisplay(TASK_ID, DISPLAY_ID);

        verify(mSyncQueue).queue(any(WindowContainerTransaction.class));
    }
}

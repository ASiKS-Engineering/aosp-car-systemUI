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
package com.android.systemui.car.wm.scalableui.panel;

import static android.car.CarOccupantZoneManager.INVALID_USER_ID;
import static android.car.app.CarActivityManager.LAUNCH_BEHAVIOR_REMAIN_IN_SOURCE_ROOT_TASK;
import static android.car.drivingstate.CarDrivingStateEvent.DRIVING_STATE_MOVING;
import static android.car.drivingstate.CarDrivingStateEvent.DRIVING_STATE_PARKED;
import static android.car.drivingstate.CarUxRestrictions.UX_RESTRICTIONS_FULLY_RESTRICTED;
import static android.car.drivingstate.CarUxRestrictions.UX_RESTRICTIONS_NO_DIALPAD;
import static android.car.drivingstate.CarUxRestrictions.UX_RESTRICTIONS_NO_VIDEO;
import static android.car.feature.Flags.FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK;

import static com.android.car.scalableui.model.Restart.RESTART_POLICY_DEFAULT;
import static com.android.car.scalableui.model.Restart.RESTART_POLICY_LAST;
import static com.android.car.scalableui.model.TaskBehavior.NEW_TASK_LAUNCH_POLICY_REMAIN_IN_SOURCE;
import static com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.SYSTEM_TASK_PANEL_EMPTY_EVENT_ID;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.car.Car;
import android.car.app.CarActivityManager;
import android.car.drivingstate.CarUxRestrictionsConfiguration;
import android.car.drivingstate.CarUxRestrictionsManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.UserHandle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.testing.TestableLooper;
import android.testing.TestableLooper.RunWithLooper;
import android.window.WindowContainerToken;
import android.window.WindowContainerTransaction;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.car.scalableui.model.Event;
import com.android.car.scalableui.model.PanelControllerMetadata;
import com.android.car.scalableui.model.PanelState;
import com.android.car.scalableui.model.Restart;
import com.android.car.scalableui.model.TaskBehavior;
import com.android.car.scalableui.model.UxRestrictionsState;
import com.android.car.scalableui.panel.PanelUpdatePublisher;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.ShellSyncExecutor;
import com.android.systemui.car.CarServiceProvider;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.Flags;
import com.android.systemui.car.flags.Flag;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.wm.CarWMUserHelper;
import com.android.systemui.car.wm.scalableui.AutoTaskStackHelper;
import com.android.systemui.car.wm.scalableui.EventDispatcher;
import com.android.systemui.car.wm.scalableui.panel.controller.PanelControllerInitializer;
import com.android.systemui.car.wm.scalableui.panel.controller.TaskToolbarController;
import com.android.wm.shell.ShellTaskOrganizer;
import com.android.wm.shell.automotive.AutoCaptionController;
import com.android.wm.shell.automotive.AutoDecorManager;
import com.android.wm.shell.automotive.AutoLayoutManager;
import com.android.wm.shell.automotive.AutoSurfaceTransaction;
import com.android.wm.shell.automotive.AutoSurfaceTransactionFactory;
import com.android.wm.shell.automotive.AutoTaskStackController;
import com.android.wm.shell.automotive.AutoTaskStackTransaction;
import com.android.wm.shell.automotive.RootTaskStack;
import com.android.wm.shell.automotive.RootTaskStackListener;
import com.android.wm.shell.common.ShellExecutor;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@RunWithLooper
@SmallTest
@SuppressLint("MissingPermission")
@EnableFlags(Flags.FLAG_SCALABLE_UI_CLEAR_BACK_STACK_ON_HOME)
public class TaskPanelTest extends CarSysuiTestCase {
    private static final String TASK_PANEL_ID = "TASK_PANEL_ID";
    private static final int TEST_DISPLAY_ID = 0;
    private static final int TEST_USER = 10;

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private TaskPanel mTaskPanel;
    private ShellExecutor mMainExecutor;
    private ShellExecutor mShellMainThread;
    private ShellExecutor mShellBgExecutor;
    private RootTaskStackListener mRootTaskStackListener;
    private TestableLooper mTestableLooper;
    private Handler mMainHandler;

    @Mock
    private AutoTaskStackController mAutoTaskStackController;
    @Mock
    private CarServiceProvider mCarServiceProvider;
    @Mock
    private CarActivityManager mCarActivityManager;
    @Mock
    private CarUxRestrictionsManager mCarUxRestrictionsManager;
    @Mock
    private AutoTaskStackHelper mAutoTaskStackHelper;
    @Mock
    private AutoCaptionController mAutoCaptionController;
    @Mock
    private ShellTaskOrganizer mShellTaskOrganizer;
    @Mock
    private TaskPanel.Factory mFactory;
    @Mock
    private RootTaskStack mRootTaskStack;
    @Mock
    private AutoDecorManager mAutoDecorManager;
    @Mock
    private PanelUtils mPanelUtils;
    @Mock
    private TaskPanelInfoRepository mTaskPanelInfoRepository;
    @Mock
    private EventDispatcher mEventDispatcher;
    @Mock
    private PanelControllerInitializer mPanelControllerInitializer;
    @Mock
    private TaskToolbarController mMockTaskToolbarController;
    @Mock
    private AutoLayoutManager mAutoLayoutManager;
    @Mock
    private AutoSurfaceTransactionFactory mAutoSurfaceTransactionFactory;
    @Mock
    private AutoSurfaceTransaction mAutoSurfaceTransaction;
    @Mock
    private PanelState mPanelState;
    @Mock
    private PanelControllerMetadata mPanelControllerMetadata;
    @Mock
    private Restart mRestart;
    @Mock
    private Context mUserContext;
    @Mock
    private ActivityManager.RunningTaskInfo mRunningTaskInfo;
    @Mock
    private PanelUpdatePublisher mPanelUpdatePublisher;
    @Mock
    private FlagManager mFlagManager;
    @Mock
    private CarWMUserHelper mCarWMUserHelper;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        when(mUserContext.createContextAsUser(any(), anyInt())).thenAnswer(invocation -> {
            UserHandle user = invocation.getArgument(0);
            Context mockUserContext = mock(Context.class);
            when(mockUserContext.getUser()).thenReturn(user);
            when(mockUserContext.getPackageName()).thenReturn("com.android.systemui.car.tests");
            return mockUserContext;
        });
        mMainExecutor = new ShellSyncExecutor();
        mShellMainThread = new ShellSyncExecutor();
        mShellBgExecutor = new ShellSyncExecutor();
        mTestableLooper = TestableLooper.get(this);
        mMainHandler = new Handler(mTestableLooper.getLooper());
        mTaskPanel = spy(
                new TaskPanel(mAutoTaskStackController, mUserContext, mCarServiceProvider,
                        mAutoTaskStackHelper, mShellTaskOrganizer, mAutoCaptionController,
                        mPanelUtils, mTaskPanelInfoRepository, mAutoDecorManager, mEventDispatcher,
                        mPanelControllerInitializer, mAutoLayoutManager,
                        mMainExecutor, mShellMainThread, mMainHandler, mShellBgExecutor,
                        mAutoSurfaceTransactionFactory, Optional.of(mPanelUpdatePublisher),
                        mFlagManager, mCarWMUserHelper,
                        TASK_PANEL_ID));
        when(mFactory.create(any())).thenReturn(mTaskPanel);
        when(mAutoSurfaceTransactionFactory.createTransaction(any())).thenReturn(
                mAutoSurfaceTransaction);

        mTaskPanel.setDisplayId(TEST_DISPLAY_ID);
        mTaskPanel.init();
        ArgumentCaptor<CarServiceProvider.CarServiceOnConnectedListener> carServiceConnectCaptor =
                ArgumentCaptor.forClass(CarServiceProvider.CarServiceOnConnectedListener.class);
        verify(mCarServiceProvider).addListener(carServiceConnectCaptor.capture());
        Car car = mock(Car.class);
        when(car.getCarManager(CarActivityManager.class)).thenReturn(mCarActivityManager);
        when(car.getCarManager(CarUxRestrictionsManager.class))
                .thenReturn(mCarUxRestrictionsManager);
        carServiceConnectCaptor.getValue().onConnected(car);
        ArgumentCaptor<RootTaskStackListener> listenerArgumentCaptor =
                ArgumentCaptor.forClass(RootTaskStackListener.class);
        verify(mAutoTaskStackController).createRootTaskStack(anyInt(), anyString(),
                listenerArgumentCaptor.capture());
        mRootTaskStackListener = listenerArgumentCaptor.getValue();
        doReturn(mPanelState).when(mTaskPanel).getPanelState();
        doReturn(false).when(mTaskPanel).isSecondaryMUMDScalableUIEnabled();
        mTaskPanel.setRootTaskStack(mRootTaskStack);
        when(mRootTaskStack.getRootTaskInfo()).thenReturn(mRunningTaskInfo);
        mRunningTaskInfo.userId = ActivityManager.getCurrentUser();
    }

    @Test
    public void testInit() {
        // init() is called in setUp, so we just verify it was called.
        verify(mAutoTaskStackController).createRootTaskStack(anyInt(), anyString(), any());
    }

    @Test
    public void testReset() {
        mTaskPanel.setVisibility(true);
        Rect bounds = new Rect(0, 0, 100, 100);
        mTaskPanel.setBounds(bounds);
        mTaskPanel.setLayer(1);
        when(mRootTaskStack.getId()).thenReturn(123);

        mTaskPanel.reset();

        verify(mAutoTaskStackController).startTransition(any(AutoTaskStackTransaction.class));
    }

    @Test
    public void testReset_onSecondarySystemUI_runShellMainHandler() {
        doReturn(true).when(mTaskPanel).isSecondaryMUMDScalableUIEnabled();
        mTaskPanel.setVisibility(true);
        Rect bounds = new Rect(0, 0, 100, 100);
        mTaskPanel.setBounds(bounds);
        mTaskPanel.setLayer(1);
        when(mRootTaskStack.getId()).thenReturn(123);

        mTaskPanel.reset();
        mTestableLooper.processAllMessages();

        verify(mAutoTaskStackController).startTransition(
                any(AutoTaskStackTransaction.class));
    }

    @Test
    public void handlePanelEmpty_withRestartEnabled_schedulesRestart() {
        doReturn(true).when(mTaskPanel).hasRestart();
        when(mPanelState.getRestart()).thenReturn(mRestart);
        when(mRestart.getMaxRetry()).thenReturn(1);
        when(mRestart.getPolicy()).thenReturn(RESTART_POLICY_DEFAULT);

        mTaskPanel.handlePanelEmpty(mRunningTaskInfo);

        // Called 2 twice due to handlePanelEmpty and delay inside scheduleRestartAttempt.
        verify(mTaskPanel, times(2)).scheduleRestartAttempt(mRunningTaskInfo);
    }

    @Test
    public void handlePanelEmpty_withRestartVisible_notReportsEmpty() {
        doReturn(false).when(mTaskPanel).hasRestart();
        mTaskPanel.setVisibility(true);
        mTaskPanel.handlePanelEmpty(mRunningTaskInfo);

        ArgumentCaptor<Event> eventCaptor = ArgumentCaptor.forClass(Event.class);
        verify(mEventDispatcher, never()).executeEvent(eventCaptor.capture());
    }

    @Test
    public void onRootTaskStackInfoChanged_whenTaskStackBecomesEmpty_handlesPanelEmpty() {
        // GIVEN the task stack has restart enabled
        doReturn(true).when(mTaskPanel).hasRestart();
        org.mockito.Mockito.doNothing().when(mTaskPanel).scheduleRestartAttempt(any());
        // GIVEN the task stack was previously not empty
        doReturn(false).when(mTaskPanel).isRootTaskEmpty();
        mRootTaskStackListener.onRootTaskStackInfoChanged(mRootTaskStack);

        // GIVEN the task stack is now empty and a last task is available
        doReturn(true).when(mTaskPanel).isRootTaskEmpty();
        when(mTaskPanelInfoRepository.getLastTopTaskOnPanel(TASK_PANEL_ID)).thenReturn(
                mRunningTaskInfo);

        // WHEN onRootTaskStackInfoChanged is called again
        mRootTaskStackListener.onRootTaskStackInfoChanged(mRootTaskStack);

        // THEN handlePanelEmpty is called
        verify(mTaskPanel).handlePanelEmpty(mRunningTaskInfo);
    }

    @Test
    public void scheduleRestartAttempt_withLastPolicy_restartsLastTask() {
        mTaskPanel.setVisibility(true);
        Intent intent = new Intent("TEST_ACTION");
        mRunningTaskInfo.baseIntent = intent;
        when(mPanelState.getRestart()).thenReturn(mRestart);
        when(mRestart.getMaxRetry()).thenReturn(1);
        when(mRestart.getPolicy()).thenReturn(RESTART_POLICY_LAST);
        when(mCarWMUserHelper.getUserIdForDisplay(TEST_DISPLAY_ID)).thenReturn(TEST_USER);

        mTaskPanel.scheduleRestartAttempt(mRunningTaskInfo);

        verify(mUserContext).startActivityAsUser(intent,
                UserHandle.of(ActivityManager.getCurrentUser()));
    }

    @Test
    public void scheduleRestartAttempt_withDefaultPolicy_restartsDefaultTask() {
        mTaskPanel.setVisibility(true);
        Intent intent = new Intent("DEFAULT_ACTION");
        doReturn(intent).when(mTaskPanel).getDefaultIntent();
        when(mPanelState.getRestart()).thenReturn(mRestart);
        when(mRestart.getMaxRetry()).thenReturn(1);
        when(mRestart.getPolicy()).thenReturn(RESTART_POLICY_DEFAULT);
        when(mCarWMUserHelper.getUserIdForDisplay(TEST_DISPLAY_ID)).thenReturn(TEST_USER);

        mTaskPanel.scheduleRestartAttempt(mRunningTaskInfo);

        verify(mUserContext).startActivityAsUser(intent,
                UserHandle.of(ActivityManager.getCurrentUser()));
    }

    @Test
    public void scheduleRestartAttempt_maxRetriesReached_sendsEmptyEvent() {
        mTaskPanel.setVisibility(true);
        when(mPanelState.getRestart()).thenReturn(mRestart);
        when(mRestart.getMaxRetry()).thenReturn(0);

        mTaskPanel.scheduleRestartAttempt(mRunningTaskInfo);

        verify(mEventDispatcher).executeEvent(any(Event.class));
    }

    @Test
    public void scheduleRestartAttempt_invalidUser_restartsLastTask_onSecondarySystemUI() {
        doReturn(true).when(mTaskPanel).isSecondaryMUMDScalableUIEnabled();
        mTaskPanel.setVisibility(true);
        Intent intent = new Intent("TEST_ACTION");
        mRunningTaskInfo.baseIntent = intent;
        when(mPanelState.getRestart()).thenReturn(mRestart);
        when(mRestart.getMaxRetry()).thenReturn(1);
        when(mRestart.getPolicy()).thenReturn(RESTART_POLICY_LAST);
        when(mCarWMUserHelper.getUserIdForDisplay(TEST_DISPLAY_ID)).thenReturn(INVALID_USER_ID);

        mTaskPanel.scheduleRestartAttempt(mRunningTaskInfo);

        verify(mUserContext).startActivityAsUser(intent, UserHandle.CURRENT);
    }

    @Test
    public void trySetRootTaskLaunchBehavior_noRootTask_doesNothing() {
        mTaskPanel.setRootTaskStack(null);

        mTaskPanel.trySetRootTaskLaunchBehavior();

        verify(mCarActivityManager, never()).setLaunchBehaviorForRootTask(any(), anyInt());
    }

    @Test
    public void trySetRootTaskLaunchBehavior_nullLaunchBehavior_doesNothing() {
        when(mPanelState.getTaskBehavior()).thenReturn(null);

        mTaskPanel.trySetRootTaskLaunchBehavior();

        verify(mCarActivityManager, never()).setLaunchBehaviorForRootTask(any(), anyInt());
    }

    @Test
    public void trySetRootTaskLaunchBehavior_setsLaunchBehavior() {
        IBinder binder = new Binder();
        WindowContainerToken wct = mock(WindowContainerToken.class);
        when(wct.asBinder()).thenReturn(binder);
        mRunningTaskInfo.token = wct;
        TaskBehavior taskBehavior = mock(TaskBehavior.class);
        when(taskBehavior.getNewTaskLaunchPolicy()).thenReturn(
                NEW_TASK_LAUNCH_POLICY_REMAIN_IN_SOURCE);
        when(mPanelState.getTaskBehavior()).thenReturn(taskBehavior);

        mTaskPanel.trySetRootTaskLaunchBehavior();

        verify(mCarActivityManager).setLaunchBehaviorForRootTask(any(),
                eq(LAUNCH_BEHAVIOR_REMAIN_IN_SOURCE_ROOT_TASK));
    }

    @Test
    public void getRootTaskToken_whenRootTaskStackIsNull_returnsNull() {
        mTaskPanel.setRootTaskStack(null);

        WindowContainerToken token = mTaskPanel.getRootTaskToken();

        assertThat(token).isNull();
    }

    @Test
    public void getRootTaskToken_whenRootTaskStackExists_returnsToken() {
        WindowContainerToken expectedToken = mock(WindowContainerToken.class);
        ActivityManager.RunningTaskInfo runningTaskInfo = new ActivityManager.RunningTaskInfo();
        runningTaskInfo.token = expectedToken;
        when(mRootTaskStack.getRootTaskInfo()).thenReturn(runningTaskInfo);

        WindowContainerToken actualToken = mTaskPanel.getRootTaskToken();

        assertThat(actualToken).isEqualTo(expectedToken);
    }

    @Test
    public void moveRootTaskToBack_reportsPanelEmpty() {
        // GIVEN a mock task info
        ActivityManager.RunningTaskInfo taskInfo = mock(ActivityManager.RunningTaskInfo.class);

        // WHEN the moveRootTaskToBack callback is invoked
        mRootTaskStackListener.moveRootTaskToBack(taskInfo);

        // THEN an event is dispatched to report the panel is empty
        ArgumentCaptor<Event> eventCaptor = ArgumentCaptor.forClass(Event.class);
        verify(mEventDispatcher).executeEvent(eventCaptor.capture());
        Event capturedEvent = eventCaptor.getValue();
        assertThat(capturedEvent.getId()).isEqualTo(SYSTEM_TASK_PANEL_EMPTY_EVENT_ID);
        assertThat(capturedEvent.getPanelId()).isEqualTo(TASK_PANEL_ID);
    }

    @Test
    public void moveRootTaskToBack_redundantCall_reportsOnlyOnce() {
        // GIVEN a mock task info
        ActivityManager.RunningTaskInfo taskInfo = mock(ActivityManager.RunningTaskInfo.class);

        // WHEN the moveRootTaskToBack callback is invoked twice
        mRootTaskStackListener.moveRootTaskToBack(taskInfo);
        mRootTaskStackListener.moveRootTaskToBack(taskInfo);

        // THEN an event is dispatched only once
        verify(mEventDispatcher, times(1)).executeEvent(any(Event.class));
    }

    @Test
    public void setBaseIntent_flagDisabled_usesCurrentUser() {
        when(mFlagManager.isEnabled(Flag.RootTaskCluster)).thenReturn(false);
        mTaskPanel.setDisplayId(TEST_DISPLAY_ID);
        when(mCarWMUserHelper.getUserIdForDisplay(TEST_DISPLAY_ID)).thenReturn(TEST_USER);
        Intent intent = new Intent("TEST");
        doReturn(intent).when(mTaskPanel).getDefaultIntent();
        when(mRootTaskStack.getRootTaskInfo()).thenReturn(mRunningTaskInfo);
        WindowContainerToken token = mock(WindowContainerToken.class);
        mRunningTaskInfo.token = token;

        mTaskPanel.setBaseIntent(new AutoTaskStackTransaction());

        verify(mUserContext).createContextAsUser(
                eq(UserHandle.of(ActivityManager.getCurrentUser())), anyInt());
    }

    @Test
    public void setBaseIntent_flagEnabled_usesDefaultTaskUser() {
        when(mFlagManager.isEnabled(Flag.RootTaskCluster)).thenReturn(true);
        com.android.car.scalableui.panel.TaskPanelController controller =
                mock(com.android.car.scalableui.panel.TaskPanelController.class);
        when(controller.getDefaultTaskUser()).thenReturn(UserHandle.SYSTEM);
        when(mPanelControllerInitializer.createTaskPanelController(anyString(), any()))
                .thenReturn(controller);
        mTaskPanel.setPanelControllerMetadata(mPanelControllerMetadata);

        Intent intent = new Intent("TEST");
        doReturn(intent).when(mTaskPanel).getDefaultIntent();
        when(mRootTaskStack.getRootTaskInfo()).thenReturn(mRunningTaskInfo);
        WindowContainerToken token = mock(WindowContainerToken.class);
        mRunningTaskInfo.token = token;

        mTaskPanel.setBaseIntent(new AutoTaskStackTransaction());

        verify(mUserContext).createContextAsUser(eq(UserHandle.SYSTEM), anyInt());
    }

    @Test
    public void setBaseIntent_nonDefaultDisplay_onSecondarySystemUI() {
        doReturn(true).when(mTaskPanel).isSecondaryMUMDScalableUIEnabled();
        int nonDefaultDisplayId = 2;
        int vbUserId = 11;
        mTaskPanel.setDisplayId(nonDefaultDisplayId);
        when(mCarWMUserHelper.getUserIdForDisplay(nonDefaultDisplayId)).thenReturn(vbUserId);

        Intent intent = new Intent("TEST");
        doReturn(intent).when(mTaskPanel).getDefaultIntent();
        when(mRootTaskStack.getRootTaskInfo()).thenReturn(mRunningTaskInfo);
        WindowContainerToken token = mock(WindowContainerToken.class);
        mRunningTaskInfo.token = token;

        mTaskPanel.setBaseIntent(new AutoTaskStackTransaction());

        verify(mUserContext).createContextAsUser(eq(UserHandle.of(vbUserId)), anyInt());
    }

    @Test
    public void update_withDisplayCompatV2Enabled_updatesTaskToolbar() {
        // GIVEN
        when(mFlagManager.isEnabled(Flag.DisplayCompatV2)).thenReturn(true);
        when(mPanelControllerInitializer.createTaskToolBarController(any(), any()))
                .thenReturn(mMockTaskToolbarController);

        mTaskPanel.setBounds(new Rect(0, 0, 1000, 1000));
        mTaskPanel.setTaskToolbarBounds(new Rect(0, 0, 1000, 100));

        AutoSurfaceTransaction autoSurfaceTransaction = mock(AutoSurfaceTransaction.class);

        // WHEN
        mTaskPanel.update(autoSurfaceTransaction, null, false);

        // THEN
        Rect expectedRelativeBounds = new Rect(0, 0, 1000, 100);
        verify(mAutoCaptionController).setCaptionRegion(
                eq(mRootTaskStack),
                eq(expectedRelativeBounds),
                any()
        );
    }

    @Test
    public void update_withDisplayCompatV2Enabled_reusesCachedController() {
        // GIVEN
        when(mFlagManager.isEnabled(Flag.DisplayCompatV2)).thenReturn(true);
        when(mPanelControllerInitializer.createTaskToolBarController(any(), any()))
                .thenReturn(mMockTaskToolbarController);

        mTaskPanel.setBounds(new Rect(0, 0, 1000, 1000));
        mTaskPanel.setTaskToolbarBounds(new Rect(0, 0, 1000, 100));

        AutoSurfaceTransaction autoSurfaceTransaction = mock(AutoSurfaceTransaction.class);

        // WHEN we update the first time
        mTaskPanel.update(autoSurfaceTransaction, null, false);

        // AND we update a second time with different bounds to trigger update again
        mTaskPanel.setTaskToolbarBounds(new Rect(0, 0, 1000, 200));
        mTaskPanel.update(autoSurfaceTransaction, null, false);

        // THEN createTaskToolBarController is only called once
        verify(mPanelControllerInitializer, times(1))
                .createTaskToolBarController(any(), any());

        // AND setCaptionRegion is called twice (once for each bounds)
        verify(mAutoCaptionController).setCaptionRegion(
                eq(mRootTaskStack),
                eq(new Rect(0, 0, 1000, 100)),
                any()
        );
        verify(mAutoCaptionController).setCaptionRegion(
                eq(mRootTaskStack),
                eq(new Rect(0, 0, 1000, 200)),
                any()
        );
    }

    @Test
    public void update_withDisplayCompatV2Enabled_redundantBounds_doesNotUpdate() {
        // GIVEN
        when(mFlagManager.isEnabled(Flag.DisplayCompatV2)).thenReturn(true);
        when(mPanelControllerInitializer.createTaskToolBarController(any(), any()))
                .thenReturn(mMockTaskToolbarController);

        mTaskPanel.setBounds(new Rect(0, 0, 1000, 1000));
        mTaskPanel.setTaskToolbarBounds(new Rect(0, 0, 1000, 100));

        AutoSurfaceTransaction autoSurfaceTransaction = mock(AutoSurfaceTransaction.class);

        // WHEN we update multiple times with same bounds
        mTaskPanel.update(autoSurfaceTransaction, null, false);
        mTaskPanel.update(autoSurfaceTransaction, null, false);

        // THEN setCaptionRegion is only called once
        verify(mAutoCaptionController, times(1)).setCaptionRegion(
                eq(mRootTaskStack),
                eq(new Rect(0, 0, 1000, 100)),
                any()
        );
    }

    @Test
    public void setPanelControllerMetadata_clearsCacheAndLastAppliedBounds() {
        // GIVEN
        when(mFlagManager.isEnabled(Flag.DisplayCompatV2)).thenReturn(true);
        when(mPanelControllerInitializer.createTaskToolBarController(any(), any()))
                .thenReturn(mMockTaskToolbarController);

        mTaskPanel.setBounds(new Rect(0, 0, 1000, 1000));
        mTaskPanel.setTaskToolbarBounds(new Rect(0, 0, 1000, 100));

        AutoSurfaceTransaction autoSurfaceTransaction = mock(AutoSurfaceTransaction.class);

        // WHEN we update the first time (caches controller and bounds)
        mTaskPanel.update(autoSurfaceTransaction, null, false);

        // AND we call setPanelControllerMetadata (should clear cache)
        PanelControllerMetadata metadata = mock(PanelControllerMetadata.class);
        mTaskPanel.setPanelControllerMetadata(metadata);

        // AND we update again with the SAME bounds
        mTaskPanel.update(autoSurfaceTransaction, null, false);

        // THEN createTaskToolBarController is called TWICE (cache was cleared)
        verify(mPanelControllerInitializer, times(2))
                .createTaskToolBarController(any(), any());

        // AND setCaptionRegion is also called TWICE (bounds match but last applied
        // bounds was cleared)
        verify(mAutoCaptionController, times(2)).setCaptionRegion(
                eq(mRootTaskStack),
                eq(new Rect(0, 0, 1000, 100)),
                any()
        );
    }

    @Test
    public void destroy_withTaskToolbarController_callsOnDestroy() {
        // GIVEN DisplayCompatV2 is enabled and TaskToolbarController is initialized via update()
        when(mFlagManager.isEnabled(Flag.DisplayCompatV2)).thenReturn(true);
        when(mPanelControllerInitializer.createTaskToolBarController(any(), any()))
                .thenReturn(mMockTaskToolbarController);

        mTaskPanel.setBounds(new Rect(0, 0, 1000, 1000));
        mTaskPanel.setTaskToolbarBounds(new Rect(0, 0, 1000, 100));
        AutoSurfaceTransaction autoSurfaceTransaction = mock(AutoSurfaceTransaction.class);
        mTaskPanel.update(autoSurfaceTransaction, null, false);

        // WHEN the panel is destroyed
        mTaskPanel.destroy();

        // THEN onDestroy is called on the TaskToolbarController
        verify(mMockTaskToolbarController).onDestroy();
    }

    @Test
    public void setPanelControllerMetadata_withExistingTaskToolbarController_callsOnDestroy() {
        // GIVEN DisplayCompatV2 is enabled and TaskToolbarController is initialized via update()
        when(mFlagManager.isEnabled(Flag.DisplayCompatV2)).thenReturn(true);
        when(mPanelControllerInitializer.createTaskToolBarController(any(), any()))
                .thenReturn(mMockTaskToolbarController);

        mTaskPanel.setBounds(new Rect(0, 0, 1000, 1000));
        mTaskPanel.setTaskToolbarBounds(new Rect(0, 0, 1000, 100));
        AutoSurfaceTransaction autoSurfaceTransaction = mock(AutoSurfaceTransaction.class);
        mTaskPanel.update(autoSurfaceTransaction, null, false);

        // WHEN setPanelControllerMetadata is called with new metadata
        PanelControllerMetadata newMetadata = mock(PanelControllerMetadata.class);
        mTaskPanel.setPanelControllerMetadata(newMetadata);

        // THEN onDestroy is called on the existing TaskToolbarController
        verify(mMockTaskToolbarController).onDestroy();
    }

    @Test
    public void isRootTaskEmptyForUser_callsRepository() {
        doReturn(false).when(mTaskPanel).isRootTaskEmpty();
        int userId = 10;
        when(mTaskPanelInfoRepository.isPanelEmptyForUser(TASK_PANEL_ID, userId)).thenReturn(true);

        assertThat(mTaskPanel.isRootTaskEmptyForUser(userId)).isTrue();

        when(mTaskPanelInfoRepository.isPanelEmptyForUser(TASK_PANEL_ID, userId)).thenReturn(false);

        assertThat(mTaskPanel.isRootTaskEmptyForUser(userId)).isFalse();
    }

    @Test
    public void getAssociatedUserId_validUser_returnsTargetUserId() {
        doReturn(UserHandle.of(11)).when(mTaskPanel).getTargetUser();

        assertThat(mTaskPanel.getAssociatedUserId()).isEqualTo(11);
    }

    @Test
    public void getAssociatedUserId_currentUser_resolvesToActivityManagerCurrentUser() {
        doReturn(UserHandle.CURRENT).when(mTaskPanel).getTargetUser();

        assertThat(mTaskPanel.getAssociatedUserId()).isEqualTo(ActivityManager.getCurrentUser());
    }

    @Test
    public void isRootTaskEmptyForTargetUser_resolvesUserAndChecksEmptiness() {
        doReturn(true).when(mTaskPanel).isSecondaryMUMDScalableUIEnabled();
        doReturn(false).when(mTaskPanel).isRootTaskEmpty();
        int targetUser = 10;
        mTaskPanel.setDisplayId(TEST_DISPLAY_ID);
        when(mCarWMUserHelper.getUserIdForDisplay(TEST_DISPLAY_ID)).thenReturn(targetUser);
        when(mTaskPanelInfoRepository.isPanelEmptyForUser(TASK_PANEL_ID, targetUser))
                .thenReturn(true);

        assertThat(mTaskPanel.isRootTaskEmptyForTargetUser()).isTrue();
        verify(mTaskPanelInfoRepository).isPanelEmptyForUser(TASK_PANEL_ID, targetUser);
    }

    @Test
    public void isRootTaskEmptyForTargetUser_invalidUser_fallsBackToCurrentUser() {
        doReturn(false).when(mTaskPanel).isRootTaskEmpty();
        mTaskPanel.setDisplayId(TEST_DISPLAY_ID);
        when(mCarWMUserHelper.getUserIdForDisplay(TEST_DISPLAY_ID)).thenReturn(INVALID_USER_ID);
        when(mTaskPanelInfoRepository.isPanelEmptyForUser(eq(TASK_PANEL_ID), anyInt()))
                .thenReturn(true);

        assertThat(mTaskPanel.isRootTaskEmptyForTargetUser()).isTrue();

        ArgumentCaptor<Integer> userCaptor = ArgumentCaptor.forClass(Integer.class);
        verify(mTaskPanelInfoRepository).isPanelEmptyForUser(
                eq(TASK_PANEL_ID), userCaptor.capture());
        assertThat(userCaptor.getValue()).isNotEqualTo(INVALID_USER_ID);
        assertThat(userCaptor.getValue()).isEqualTo(ActivityManager.getCurrentUser());
    }

    @Test
    @EnableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void handlePanelEmpty_flagEnabled_matchingUser_schedulesRestart() {
        doReturn(true).when(mTaskPanel).hasRestart();
        when(mPanelState.getRestart()).thenReturn(mRestart);
        when(mRestart.getMaxRetry()).thenReturn(1);
        when(mRestart.getPolicy()).thenReturn(RESTART_POLICY_DEFAULT);

        doReturn(11).when(mTaskPanel).getAssociatedUserId();
        mRunningTaskInfo.userId = 11;

        mTaskPanel.handlePanelEmpty(mRunningTaskInfo);

        verify(mTaskPanel, times(2)).scheduleRestartAttempt(mRunningTaskInfo);
    }

    @Test
    @EnableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void handlePanelEmpty_flagEnabled_nonMatchingUser_returnsEarly() {
        doReturn(true).when(mTaskPanel).hasRestart();

        doReturn(11).when(mTaskPanel).getAssociatedUserId();
        mRunningTaskInfo.userId = 10;

        mTaskPanel.handlePanelEmpty(mRunningTaskInfo);

        verify(mTaskPanel, never()).scheduleRestartAttempt(any());
    }

    @Test
    @EnableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void handlePanelEmpty_flagEnabled_currentUser_resolvesAndSchedulesRestart() {
        doReturn(true).when(mTaskPanel).hasRestart();
        when(mPanelState.getRestart()).thenReturn(mRestart);
        when(mRestart.getMaxRetry()).thenReturn(1);
        when(mRestart.getPolicy()).thenReturn(RESTART_POLICY_DEFAULT);

        doReturn(UserHandle.CURRENT).when(mTaskPanel).getTargetUser();
        mRunningTaskInfo.userId = ActivityManager.getCurrentUser();

        mTaskPanel.handlePanelEmpty(mRunningTaskInfo);

        verify(mTaskPanel, times(2)).scheduleRestartAttempt(mRunningTaskInfo);
    }

    private WindowContainerToken setupVisibilityBarrier() {
        TaskBehavior behavior = mock(TaskBehavior.class);
        when(behavior.getNewTaskLaunchPolicy()).thenReturn("DEFAULT");
        when(behavior.getClearBackStackOnHome()).thenReturn(true);
        when(mPanelState.getTaskBehavior()).thenReturn(behavior);
        int rootTaskId = 500;
        when(mRootTaskStack.getId()).thenReturn(rootTaskId);
        ActivityManager.RunningTaskInfo rootInfo = new ActivityManager.RunningTaskInfo();
        rootInfo.taskId = rootTaskId;
        rootInfo.token = mock(WindowContainerToken.class);
        when(rootInfo.token.asBinder()).thenReturn(mock(IBinder.class));
        when(mRootTaskStack.getRootTaskInfo()).thenReturn(rootInfo);
        WindowContainerToken barrierToken = mock(WindowContainerToken.class);
        when(mAutoTaskStackController.getRootTaskBarrierToken(rootTaskId)).thenReturn(barrierToken);
        mRootTaskStackListener.onRootTaskStackAppeared(mRootTaskStack);
        return barrierToken;
    }

    @Test
    public void testOnRootTaskStackAppeared_clearBackStackOnHomeEnabled_createsVisibilityBarrier() {
        // GIVEN & WHEN
        WindowContainerToken barrierToken = setupVisibilityBarrier();

        // THEN
        assertThat(mTaskPanel.getVisibilityBarrierToken()).isEqualTo(barrierToken);
    }

    @Test
    public void testHideTasksBelowBarrier_reordersTasksBelowBarrier() {
        // GIVEN visibility barrier token is present
        setupVisibilityBarrier();

        ActivityManager.RunningTaskInfo taskInfo1 = new ActivityManager.RunningTaskInfo();
        taskInfo1.taskId = 101;
        taskInfo1.token = mock(WindowContainerToken.class);
        when(mTaskPanelInfoRepository.getTasksOnPanel(eq(TASK_PANEL_ID)))
                .thenReturn(java.util.Collections.singletonList(taskInfo1));

        // WHEN
        mTaskPanel.hideTasksBelowBarrier();

        // THEN
        verify(mShellTaskOrganizer).applyTransaction(any(WindowContainerTransaction.class));
    }

    @Test
    public void testHideTasksBelowBarrier_clearBackStackDisabled_doesNotCreateBarrier() {
        // GIVEN
        TaskBehavior behavior = mock(TaskBehavior.class);
        when(behavior.getNewTaskLaunchPolicy()).thenReturn("DEFAULT");
        when(behavior.getClearBackStackOnHome()).thenReturn(false);
        when(mPanelState.getTaskBehavior()).thenReturn(behavior);

        // WHEN
        mTaskPanel.hideTasksBelowBarrier();

        // THEN
        verify(mShellTaskOrganizer, never()).applyTransaction(any());
        assertThat(mTaskPanel.getVisibilityBarrierToken()).isNull();
    }

    @Test
    public void testHideTasksBelowBarrier_noTasksOnPanel_doesNotApplyTransaction() {
        // GIVEN
        setupVisibilityBarrier();
        when(mTaskPanelInfoRepository.getTasksOnPanel(eq(TASK_PANEL_ID)))
                .thenReturn(java.util.Collections.emptyList());

        // WHEN
        mTaskPanel.hideTasksBelowBarrier();

        // THEN
        verify(mShellTaskOrganizer, never()).applyTransaction(any());
    }

    @Test
    public void testOnRootTaskStackDestroyed_clearsVisibilityBarrierToken() {
        // GIVEN visibility barrier token is present
        setupVisibilityBarrier();
        assertThat(mTaskPanel.getVisibilityBarrierToken()).isNotNull();

        // WHEN
        mRootTaskStackListener.onRootTaskStackDestroyed(mRootTaskStack);

        // THEN
        assertThat(mTaskPanel.getVisibilityBarrierToken()).isNull();
    }
    /**
     * Verifies that when FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK is disabled, no UX restrictions
     * configurations are dispatched to CarUxRestrictionsManager.
     */
    @Test
    @DisableFlags(FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void tryDispatchRootTaskUxRestrictions_flagDisabled_skipsDispatch() {
        UxRestrictionsState state = new UxRestrictionsState(Map.of(
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_NO_VIDEO,
                        /* requiresDistractionOptimization= */ true)
        ));
        mTaskPanel.setUxRestrictions(state);

        mTaskPanel.tryDispatchRootTaskUxRestrictions();

        verify(mCarUxRestrictionsManager, never())
                .updateRootTaskUxRestrictionsConfigurations(any(), anyList());
    }

    /**
     * Verifies that when the feature flag is enabled and setUxRestrictions is called on
     * TaskPanel, the restrictions are converted into a CarUxRestrictionsConfiguration and
     * dispatched to CarUxRestrictionsManager.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void tryDispatchRootTaskUxRestrictions_flagEnabled_dispatchesDirectProperty() {
        UxRestrictionsState state = new UxRestrictionsState(Map.of(
                DRIVING_STATE_PARKED,
                new UxRestrictionsState.DrivingStateRestrictions(
                        0,
                        /* requiresDistractionOptimization= */ false),
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_NO_VIDEO | UX_RESTRICTIONS_NO_DIALPAD,
                        /* requiresDistractionOptimization= */ true)
        ));

        mTaskPanel.setUxRestrictions(state);

        ArgumentCaptor<List<CarUxRestrictionsConfiguration>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(mCarUxRestrictionsManager).updateRootTaskUxRestrictionsConfigurations(
                any(), captor.capture());

        List<CarUxRestrictionsConfiguration> configs = captor.getValue();
        assertThat(configs).hasSize(1);
        CarUxRestrictionsConfiguration config = configs.get(0);
        assertThat(config.getRootTaskName()).isEqualTo(TASK_PANEL_ID);
        assertThat(config.getInferredDisplayId()).isEqualTo(TEST_DISPLAY_ID);
        assertThat(config.getUxRestrictions(DRIVING_STATE_MOVING, 0f)
                .isRequiresDistractionOptimization()).isTrue();
        assertThat(config.getUxRestrictions(DRIVING_STATE_MOVING, 0f).getActiveRestrictions())
                .isEqualTo(UX_RESTRICTIONS_NO_VIDEO | UX_RESTRICTIONS_NO_DIALPAD);
    }

    /**
     * Verifies that when TaskPanel.getUxRestrictions() is null, the dispatcher falls back to
     * PanelState.getUxRestrictions() to dispatch configurations.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void tryDispatchRootTaskUxRestrictions_flagEnabled_fallbackToPanelState() {
        mTaskPanel.setUxRestrictions(null);
        UxRestrictionsState state = new UxRestrictionsState(Map.of(
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_FULLY_RESTRICTED,
                        /* requiresDistractionOptimization= */ true)
        ));
        when(mPanelState.getUxRestrictions()).thenReturn(state);

        mTaskPanel.tryDispatchRootTaskUxRestrictions();

        ArgumentCaptor<List<CarUxRestrictionsConfiguration>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(mCarUxRestrictionsManager).updateRootTaskUxRestrictionsConfigurations(
                any(), captor.capture());

        List<CarUxRestrictionsConfiguration> configs = captor.getValue();
        assertThat(configs).hasSize(1);
        CarUxRestrictionsConfiguration config = configs.get(0);
        assertThat(config.getRootTaskName()).isEqualTo(TASK_PANEL_ID);
        assertThat(config.getInferredDisplayId()).isEqualTo(TEST_DISPLAY_ID);
        assertThat(config.getUxRestrictions(DRIVING_STATE_MOVING, 0f)
                .isRequiresDistractionOptimization()).isTrue();
        assertThat(config.getUxRestrictions(DRIVING_STATE_MOVING, 0f).getActiveRestrictions())
                .isEqualTo(UX_RESTRICTIONS_FULLY_RESTRICTED);
    }

    /**
     * Verifies that any exceptions thrown by CarUxRestrictionsManager during dispatch are
     * logged and caught without crashing TaskPanel.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void tryDispatchRootTaskUxRestrictions_managerThrowsException_catchesGracefully() {
        UxRestrictionsState state = new UxRestrictionsState(Map.of(
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_NO_VIDEO,
                        /* requiresDistractionOptimization= */ true)
        ));
        doThrow(new RuntimeException("Service down"))
                .when(mCarUxRestrictionsManager)
                .updateRootTaskUxRestrictionsConfigurations(any(), anyList());

        mTaskPanel.setUxRestrictions(state);
        verify(mCarUxRestrictionsManager).updateRootTaskUxRestrictionsConfigurations(
                any(), anyList());
    }

    /**
     * Verifies that when CarService connects, TaskPanel obtains CarUxRestrictionsManager and
     * triggers UX restrictions dispatch.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void onCarConnected_flagEnabled_dispatchesRestrictions() {
        UxRestrictionsState state = new UxRestrictionsState(Map.of(
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_NO_VIDEO,
                        /* requiresDistractionOptimization= */ true)
        ));
        mTaskPanel.setUxRestrictions(state);

        ArgumentCaptor<CarServiceProvider.CarServiceOnConnectedListener> carServiceConnectCaptor =
                ArgumentCaptor.forClass(CarServiceProvider.CarServiceOnConnectedListener.class);
        verify(mCarServiceProvider).addListener(carServiceConnectCaptor.capture());

        Car car = mock(Car.class);
        when(car.getCarManager(CarActivityManager.class)).thenReturn(mCarActivityManager);
        when(car.getCarManager(CarUxRestrictionsManager.class))
                .thenReturn(mCarUxRestrictionsManager);

        carServiceConnectCaptor.getValue().onConnected(car);

        verify(mCarUxRestrictionsManager, times(2))
                .updateRootTaskUxRestrictionsConfigurations(any(), anyList());
    }

    /**
     * Verifies that when an empty UxRestrictionsState is set on TaskPanel, an empty
     * CarUxRestrictionsConfiguration is dispatched to reset/clear restrictions.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void tryDispatchRootTaskUxRestrictions_emptyUxRestrictionsState_dispatchesEmptyConfig() {
        UxRestrictionsState emptyState = new UxRestrictionsState(Map.of());
        mTaskPanel.setUxRestrictions(emptyState);

        ArgumentCaptor<List<CarUxRestrictionsConfiguration>> captor =
                ArgumentCaptor.forClass(List.class);
        verify(mCarUxRestrictionsManager).updateRootTaskUxRestrictionsConfigurations(
                any(), captor.capture());

        List<CarUxRestrictionsConfiguration> configs = captor.getValue();
        assertThat(configs).hasSize(1);
        CarUxRestrictionsConfiguration config = configs.get(0);
        assertThat(config.getRootTaskName()).isEqualTo(TASK_PANEL_ID);
        assertThat(config.getInferredDisplayId()).isEqualTo(TEST_DISPLAY_ID);
    }

    /**
     * Verifies that TaskPanel passes a non-null IBinder token when dispatching restrictions.
     * Needed to ensure CarService can link a death recipient to monitor panel lifecycle.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void tryDispatchRootTaskUxRestrictions_passesNonNullToken() {
        UxRestrictionsState state = new UxRestrictionsState(Map.of(
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_NO_VIDEO,
                        /* requiresDistractionOptimization= */ true)
        ));

        mTaskPanel.setUxRestrictions(state);

        ArgumentCaptor<IBinder> tokenCaptor = ArgumentCaptor.forClass(IBinder.class);
        verify(mCarUxRestrictionsManager).updateRootTaskUxRestrictionsConfigurations(
                tokenCaptor.capture(), anyList());
        assertThat(tokenCaptor.getValue()).isNotNull();
    }

    /**
     * Verifies that repeated restriction updates from the same TaskPanel pass the same token.
     * Needed to ensure the caller lifecycle registration is reused without redundant death links.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_CAR_UXRE_PER_ROOT_TASK)
    public void tryDispatchRootTaskUxRestrictions_reusesConsistentTokenAcrossUpdates() {
        UxRestrictionsState state1 = new UxRestrictionsState(Map.of(
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_NO_VIDEO,
                        /* requiresDistractionOptimization= */ true)
        ));
        UxRestrictionsState state2 = new UxRestrictionsState(Map.of(
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_FULLY_RESTRICTED,
                        /* requiresDistractionOptimization= */ true)
        ));
        mTaskPanel.setUxRestrictions(state1);

        mTaskPanel.setUxRestrictions(state2);

        ArgumentCaptor<IBinder> tokenCaptor = ArgumentCaptor.forClass(IBinder.class);
        verify(mCarUxRestrictionsManager, times(2))
                .updateRootTaskUxRestrictionsConfigurations(tokenCaptor.capture(), anyList());
        assertThat(tokenCaptor.getAllValues().get(0))
                .isSameInstanceAs(tokenCaptor.getAllValues().get(1));
    }

    /**
     * Verifies that toString includes mUxRestrictions.
     */
    @Test
    public void toString_includesUxRestrictions() {
        UxRestrictionsState state = new UxRestrictionsState(Map.of(
                DRIVING_STATE_MOVING,
                new UxRestrictionsState.DrivingStateRestrictions(
                        UX_RESTRICTIONS_NO_VIDEO,
                        /* requiresDistractionOptimization= */ true)
        ));
        mTaskPanel.setUxRestrictions(state);

        String result = mTaskPanel.toString();

        assertThat(result).contains("mUxRestrictions=" + state);
    }

    @Test
    @EnableFlags(Flags.FLAG_SCALABLE_UI_CLEAR_BACK_STACK_ON_HOME)
    public void isClearBackStackWheneverInvisibleEnabled_flagEnabled_returnsConfiguredValue() {
        TaskBehavior behavior = mock(TaskBehavior.class);
        when(behavior.getClearBackStackWheneverInvisible()).thenReturn(true);
        when(mPanelState.getTaskBehavior()).thenReturn(behavior);

        assertThat(mTaskPanel.isClearBackStackWheneverInvisibleEnabled()).isTrue();
    }

    @Test
    @EnableFlags(Flags.FLAG_SCALABLE_UI_CLEAR_BACK_STACK_ON_HOME)
    public void isClearBackStackWheneverInvisibleEnabled_nullBehavior_returnsFalse() {
        when(mPanelState.getTaskBehavior()).thenReturn(null);

        assertThat(mTaskPanel.isClearBackStackWheneverInvisibleEnabled()).isFalse();
    }
}

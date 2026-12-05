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
package com.android.systemui.car.wm.scalableui;

import static com.android.systemui.car.wm.scalableui.PanelTransitionCoordinator.DECOR_TRANSACTION;
import static com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.SYSTEM_TASK_OPEN_EVENT_ID;
import static com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.SYSTEM_TASK_PANEL_EMPTY_EVENT_ID;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.app.WindowConfiguration;
import android.content.ComponentName;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.testing.TestableLooper;
import android.view.SurfaceControl;
import android.view.WindowManager;
import android.window.TransitionInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.car.scalableui.manager.StateManager;
import com.android.car.scalableui.model.Event;
import com.android.car.scalableui.model.PanelTransaction;
import com.android.car.scalableui.model.Transition;
import com.android.car.scalableui.model.Variant;
import com.android.dx.mockito.inline.extended.ExtendedMockito;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.ShellSyncExecutor;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.Flags;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.wm.CarWMUserHelper;
import com.android.systemui.car.wm.scalableui.panel.DecorPanel;
import com.android.systemui.car.wm.scalableui.panel.PanelUtils;
import com.android.systemui.car.wm.scalableui.panel.TaskPanel;
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants;
import com.android.wm.shell.automotive.AutoLayoutManager;
import com.android.wm.shell.automotive.AutoSurfaceTransaction;
import com.android.wm.shell.automotive.AutoSurfaceTransactionFactory;
import com.android.wm.shell.automotive.AutoTaskStackController;
import com.android.wm.shell.automotive.AutoTaskStackState;
import com.android.wm.shell.automotive.AutoTaskStackTransaction;
import com.android.wm.shell.automotive.RootTaskStack;
import com.android.wm.shell.automotive.TaskStackStateChange;
import com.android.wm.shell.common.ShellExecutor;
import com.android.wm.shell.transition.Transitions;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoSession;
import org.mockito.quality.Strictness;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class PanelTransitionCoordinatorTest extends CarSysuiTestCase {

    private static final String TEST_PANEL_1 = "test_panel_1";
    private static final String TEST_PANEL_2 = "test_panel_2";
    private static final int TEST_TASK_ID_1 = 1;
    private static final int TEST_TASK_ID_2 = 2;

    private PanelTransitionCoordinator mPanelTransitionCoordinator;
    private ShellExecutor mMainExecutor;
    private TestableLooper mTestableLooper;
    private Handler mMainHandler;

    @Mock
    private Transitions.TransitionFinishCallback mFinishCallback;
    @Mock
    private SurfaceControl.Transaction mFinishTransaction;
    @Mock
    private TransitionInfo mInfo;
    @Mock
    private AutoTaskStackController mAutoTaskStackController;
    @Mock
    private PanelUtils mPanelUtils;
    @Mock
    private AutoSurfaceTransactionFactory mAutoSurfaceTransactionFactory;
    @Mock
    private AutoSurfaceTransaction mAutoSurfaceTransaction;
    @Mock
    private AutoLayoutManager mAutoLayoutManager;
    @Mock
    private FlagManager mFlagManager;
    @Mock
    private AutoTaskStackTransaction mAutoTaskStackTransaction;
    @Mock
    private TaskPanel mTaskPanel;
    @Mock
    private CarWMUserHelper mCarWMUserHelper;

    private MockitoSession mSession;

    @Before
    public void setUp() {
        mSession = ExtendedMockito.mockitoSession()
                .initMocks(this)
                .mockStatic(StateManager.class)
                .spyStatic(ScalableUIUtils.class)
                .strictness(Strictness.LENIENT)
                .startMocking();
        mMainExecutor = spy(new ShellSyncExecutor());
        mTestableLooper = TestableLooper.get(this);
        mMainHandler = new Handler(mTestableLooper.getLooper());
        mPanelTransitionCoordinator = new PanelTransitionCoordinator(
                mAutoTaskStackController, mAutoSurfaceTransactionFactory, mPanelUtils,
                mAutoLayoutManager, mMainExecutor, mMainHandler, mFlagManager, mCarWMUserHelper);
        when(mAutoSurfaceTransactionFactory.createTransaction(anyString())).thenReturn(
                mAutoSurfaceTransaction);
    }

    @After
    public void tearDown() {
        if (mPanelTransitionCoordinator != null
                && mPanelTransitionCoordinator.isAnimationRunning()) {
            mPanelTransitionCoordinator.stopOtherAnimations(new Binder());
        }
        if (mTestableLooper != null) {
            mTestableLooper.processAllMessages();
        }
        if (mSession != null) {
            mSession.finishMocking();
        }
    }

    @Test
    public void testStartTransition_addsPendingTransaction() {
        IBinder binder = new Binder();
        Animator animator = new ValueAnimator();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(binder);
        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .addAnimator("testPanel", animator).setHasWindowChanges(true).build();

        mPanelTransitionCoordinator.startTransition(panelTransaction);

        PanelTransaction pendingTransaction =
                mPanelTransitionCoordinator.getPendingPanelTransaction(binder);
        assertThat(pendingTransaction).isNotNull();
        assertThat(pendingTransaction.getAnimators().size()).isEqualTo(1);
    }

    @Test
    public void testStartTransition_noWindowChanges_updatesPanelSurface() {
        // This test covers the scenario where a transaction does not involve window changes.
        // In this case, the panel surfaces should be updated directly without going through
        // the shell transition machinery. This path is wrapped by the Trace calls that were
        // added.
        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .setHasWindowChanges(false)
                .build();

        mPanelTransitionCoordinator.startTransition(panelTransaction);

        // Verify that a surface transaction is created and applied, which is the expected
        // behavior for a transaction with no window changes.
        verify(mAutoSurfaceTransactionFactory).createTransaction(DECOR_TRANSACTION);
        verify(mAutoSurfaceTransaction).apply();
    }

    @Test
    public void testStartTransition_onSecondarySystemUI_addsPendingTransaction() {
        clearInvocations(mAutoTaskStackController);
        clearInvocations(mMainExecutor);
        ExtendedMockito.doReturn(true)
                .when(ScalableUIUtils::isSecondaryMUMDScalableUIEnabled);
        mPanelTransitionCoordinator = new PanelTransitionCoordinator(
                mAutoTaskStackController, mAutoSurfaceTransactionFactory, mPanelUtils,
                mAutoLayoutManager, mMainExecutor, mMainHandler, mFlagManager, mCarWMUserHelper);

        IBinder binder = new Binder();
        Animator animator = new ValueAnimator();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(binder);
        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .addAnimator("testPanel", animator).setHasWindowChanges(true).build();

        mPanelTransitionCoordinator.startTransition(panelTransaction);
        mTestableLooper.processAllMessages();

        // Wait for the async call to startTransition.
        verify(mAutoTaskStackController).startTransition(any());
        verify(mMainExecutor, never()).execute(any(Runnable.class));
        PanelTransaction pendingTransaction =
                mPanelTransitionCoordinator.getPendingPanelTransaction(binder);
        assertThat(pendingTransaction).isNotNull();
        assertThat(pendingTransaction.getAnimators().size()).isEqualTo(1);

        ExtendedMockito.doReturn(false)
                .when(ScalableUIUtils::isSecondaryMUMDScalableUIEnabled);
    }

    @Test
    public void testCanStartAnimation_hasPendingPanelTransactions_returnsTrue() {
        IBinder mockBinder = mock(IBinder.class);
        PanelTransaction mockPanelTransaction = mock(PanelTransaction.class);
        Set<Map.Entry<String, Animator>> animatorSet = new HashSet<>();
        Map.Entry<String, Animator> mockEntry = mock(Map.Entry.class);
        animatorSet.add(mockEntry);
        when(mockPanelTransaction.getAnimators()).thenReturn(animatorSet);

        mPanelTransitionCoordinator.createAutoTaskStackTransaction(
                mockBinder, mockPanelTransaction);

        assertThat(mPanelTransitionCoordinator.canStartAnimation(mockBinder)).isTrue();
    }

    @Test
    public void testCanStartAnimation_animatorsListIsEmpty_returnsFalse() {
        IBinder mockBinder = mock(IBinder.class);
        PanelTransaction mockPanelTransaction = mock(PanelTransaction.class);
        when(mockPanelTransaction.getAnimators()).thenReturn(Collections.emptySet());

        mPanelTransitionCoordinator.createAutoTaskStackTransaction(
                mockBinder, mockPanelTransaction);

        assertThat(mPanelTransitionCoordinator.canStartAnimation(mockBinder)).isFalse();
    }

    @Test
    public void testCanStartAnimation_panelTransactionIsNull_returnsFalse() {
        IBinder mockBinder = mock(IBinder.class);
        assertThat(mPanelTransitionCoordinator.canStartAnimation(mockBinder)).isFalse();
    }

    @Test
    public void testPlayPendingAnimations_noTransaction_returnsFalse() {
        IBinder binder = new Binder();
        AtomicBoolean animationStarted = new AtomicBoolean(false);

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            animationStarted.set(mPanelTransitionCoordinator.playPendingAnimations(binder,
                    mFinishCallback, mFinishTransaction, Collections.emptyList()));
        });

        assertThat(animationStarted.get()).isFalse();
    }

    @Test
    public void testPlayPendingAnimations_transactionWithNoAnimators_updateSurfaceAndReturnFalse()
            {
        IBinder binder = new Binder();
        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .setHasWindowChanges(false)
                .build();
        mPanelTransitionCoordinator.createAutoTaskStackTransaction(binder, panelTransaction);

        AtomicBoolean animationStarted = new AtomicBoolean(true);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            animationStarted.set(mPanelTransitionCoordinator.playPendingAnimations(binder,
                    mFinishCallback, mFinishTransaction, Collections.emptyList()));
        });

        assertThat(animationStarted.get()).isFalse();
        verify(mAutoSurfaceTransactionFactory).createTransaction(DECOR_TRANSACTION);
        verify(mAutoSurfaceTransaction).apply();
    }

    @Test
    public void testPlayPendingAnimations() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1); // Latch for waiting
        IBinder binder = new Binder();
        ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(1000L);
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                super.onAnimationEnd(animation);
                latch.countDown();
            }
        });
        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .addAnimator("testPanel", animator).build();
        mPanelTransitionCoordinator.createAutoTaskStackTransaction(binder, panelTransaction);

        AtomicBoolean animationStarted = new AtomicBoolean(false);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            animationStarted.set(mPanelTransitionCoordinator.playPendingAnimations(binder,
                    mFinishCallback, mFinishTransaction, Collections.emptyList()));
        });

        assertThat(animationStarted.get()).isTrue();
        assertThat(latch.await(/* timeout= */ 10, TimeUnit.SECONDS)).isTrue();
        assertThat(latch.getCount()).isEqualTo(0);
        assertThat(mPanelTransitionCoordinator.isAnimationRunning()).isFalse();
        // There may be a slight delay between the Animator receiving onAnimationEnd and the
        // AnimatorSet receiving onAnimationEnd.
        verify(mFinishCallback, timeout(1000)).onTransitionFinished(null);
    }

    @Test
    public void testStopRunningAnimationsIfNeed_differentTransition_stopAnimation()
            throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1); // Latch for waiting
        IBinder binder = new Binder();
        IBinder binder2 = new Binder();
        ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(5000L);
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                super.onAnimationEnd(animation);
                latch.countDown();
            }
        });
        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .addAnimator("testPanel", animator).build();
        mPanelTransitionCoordinator.createAutoTaskStackTransaction(binder, panelTransaction);

        // Run the animation on the main looper
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            mPanelTransitionCoordinator.playPendingAnimations(binder, mFinishCallback,
                    mFinishTransaction, Collections.emptyList());
        });

        mPanelTransitionCoordinator.stopOtherAnimations(binder2);
        // onAnimationEnd should still be called when cancelled - wait for a small amount of time
        // and expect animation end callback to execute
        assertThat(latch.await(/* timeout= */ 1, TimeUnit.SECONDS)).isTrue();
        assertThat(latch.getCount()).isEqualTo(0);
        // There may be a slight delay between the Animator receiving onAnimationEnd and the
        // AnimatorSet receiving onAnimationEnd.
        verify(mFinishCallback, timeout(1000)).onTransitionFinished(null);
    }

    @Test
    public void testStartTransition_nullTransition_runsAnimationDirectly()
            throws InterruptedException {
        // This test covers the case where a transaction has window changes, but the shell
        // does not create a transition for it, so it must be animated directly.
        when(mAutoTaskStackController.startTransition(any())).thenReturn(null);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean startCallbackCalled = new AtomicBoolean(false);
        AtomicBoolean endCallbackCalled = new AtomicBoolean(false);

        Runnable startCallback = () -> startCallbackCalled.set(true);
        Runnable endCallback = () -> {
            endCallbackCalled.set(true);
            latch.countDown();
        };

        ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(100L);

        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .addAnimator("testPanel", animator)
                .setAnimationStartCallbackRunnable(startCallback)
                .setAnimationEndCallbackRunnable(endCallback)
                .setHasWindowChanges(true)
                .build();

        mPanelTransitionCoordinator.startTransition(panelTransaction);

        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            mPanelTransitionCoordinator.startTransition(panelTransaction);
        });

        assertThat(latch.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(startCallbackCalled.get()).isTrue();
        assertThat(endCallbackCalled.get()).isTrue();
    }

    @Test
    public void calculateFocusedTaskStack_taskOpenEventNoTransition_focusesPanel() {
        Event event = new Event.Builder(SYSTEM_TASK_OPEN_EVENT_ID).setPanelId(TEST_PANEL_1).build();
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);
        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .setTransactionEvents(Collections.singletonList(event))
                .build();

        mPanelTransitionCoordinator.calculateFocusedTaskStack(panelTransaction,
                mAutoTaskStackTransaction);

        verify(mAutoTaskStackTransaction).setFocusedTaskStack(TEST_TASK_ID_1);
    }

    @Test
    public void calculateFocusedTaskStack_taskOpenEventPanelBecomingVisible_focusesPanel() {
        Event event = new Event.Builder(SYSTEM_TASK_OPEN_EVENT_ID).setPanelId(TEST_PANEL_1).build();

        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ false);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);
        Transition transition = mock(Transition.class);
        Variant variant = mock(Variant.class);
        when(transition.getToVariant()).thenReturn(variant);
        when(variant.isVisible()).thenReturn(true);
        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition)
                .setTransactionEvents(Collections.singletonList(event))
                .build();

        mPanelTransitionCoordinator.calculateFocusedTaskStack(panelTransaction,
                mAutoTaskStackTransaction);

        verify(mAutoTaskStackTransaction).setFocusedTaskStack(TEST_TASK_ID_1);
    }

    private void setupTaskPanel(String panelId, int taskId, boolean isVisible) {
        when(mTaskPanel.getPanelId()).thenReturn(panelId);

        RootTaskStack rootTaskStack = mock(RootTaskStack.class);
        if (taskId == -1) {
            when(mTaskPanel.getRootStack()).thenReturn(null);

        } else {
            when(rootTaskStack.getId()).thenReturn(taskId);
            ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
            taskInfo.taskId = taskId;
            when(rootTaskStack.getRootTaskInfo()).thenReturn(taskInfo);
            when(mTaskPanel.getRootStack()).thenReturn(rootTaskStack);

        }

        when(mTaskPanel.isVisible()).thenReturn(isVisible);
        when(mTaskPanel.canFocusOnTransition()).thenReturn(true);
    }

    @Test
    public void testResetUnpreparedDecorPanel_resetsWhenDecorIsNullAndToVariantIsVisible() {
        DecorPanel decorPanel = mock(DecorPanel.class);
        when(decorPanel.getPanelId()).thenReturn(TEST_PANEL_1);
        when(decorPanel.getAutoDecor()).thenReturn(null);
        when(mPanelUtils.getDecorPanel(any())).thenReturn(decorPanel);

        Transition transition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        when(toVariant.isVisible()).thenReturn(true);
        when(transition.getToVariant()).thenReturn(toVariant);

        PanelTransaction transaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition)
                .build();

        mPanelTransitionCoordinator.resetUnpreparedDecorPanel(transaction);

        verify(decorPanel).reset();
    }

    @Test
    public void testMergeAnimation_mergesAnimationCorrectly() {
        IBinder binder = new Binder();
        IBinder mergeBinder = new Binder();
        // Setup a running animation
        ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
        animator.setDuration(1000L);
        Transition mockTransition = mock(Transition.class);
        Variant mockVariant = mock(Variant.class);
        when(mockTransition.getToVariant()).thenReturn(mockVariant);
        when(mockVariant.getIdName()).thenReturn("test_variant");
        PanelTransaction runningTransaction = new PanelTransaction.Builder()
                .addAnimator(TEST_PANEL_1, animator)
                .addPanelTransaction(TEST_PANEL_1, mockTransition)
                .build();
        mPanelTransitionCoordinator.createAutoTaskStackTransaction(binder, runningTransaction);

        // Start the animation
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            mPanelTransitionCoordinator.playPendingAnimations(binder,
                    mFinishCallback, mFinishTransaction, Collections.emptyList());
        });

        // Setup merge transaction
        PanelTransaction mergeTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, mock(Transition.class))
                .build();
        mPanelTransitionCoordinator.createAutoTaskStackTransaction(mergeBinder, mergeTransaction);

        // Perform merge
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            mPanelTransitionCoordinator.mergeAnimation(mergeBinder, binder);
        });

        assertThat(runningTransaction.shouldMergePanelAnimation(TEST_PANEL_1)).isTrue();
        assertThat(mPanelTransitionCoordinator.isAnimationRunning()).isFalse();
    }

    @Test
    public void testReconcileAutoTaskStackState_detectsConflicts_startsTransition() {
        // Setup conflict: TaskPanel visible, but AutoTaskStackState says invisible
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        AutoTaskStackState changedState = mock(AutoTaskStackState.class);
        when(changedState.isAboveBarrier()).thenReturn(false);
        when(changedState.getLayer()).thenReturn(1);
        when(changedState.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        List<TaskStackStateChange> changedTaskStacks = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, changedState));

        // Mock StateManager to capture events and return a transaction
        PanelTransaction resultingTransaction = new PanelTransaction.Builder().build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        mPanelTransitionCoordinator.reconcileAutoTaskStackState(new Binder(), changedTaskStacks,
                mInfo);

        // Verify StateManager was called with events
        ExtendedMockito.verify(() -> StateManager.handleEvents(any(), anyBoolean()));
    }

    @Test
    public void testReconcileAutoTaskStackState_detectsPanelsBecomingEmpty_startsTransition() {
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ false);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mTaskPanel.hasRestart()).thenReturn(false);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        AutoTaskStackState changedState = mock(AutoTaskStackState.class);
        when(changedState.isAboveBarrier()).thenReturn(false);
        when(changedState.getLayer()).thenReturn(1);
        when(changedState.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        List<TaskStackStateChange> changedTaskStacks = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, /* taskStackName= */ null, changedState,
                        /* isBecomingEmpty= */ true));

        PanelTransaction resultingTransaction = new PanelTransaction.Builder().build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        mPanelTransitionCoordinator.reconcileAutoTaskStackState(new Binder(), changedTaskStacks,
                mInfo);

        ArgumentCaptor<List<Event>> eventsCaptor = ArgumentCaptor.forClass(List.class);
        ExtendedMockito.verify(
                () -> StateManager.handleEvents(eventsCaptor.capture(), anyBoolean()));
        List<Event> events = eventsCaptor.getValue();
        assertThat(events).isNotEmpty();
        assertThat(events.stream().anyMatch(
                event -> event.getId().equals(SYSTEM_TASK_PANEL_EMPTY_EVENT_ID))).isTrue();
    }

    @Test
    public void testReconcileAutoTaskStackState_requestedTransitionNotApplied_detectsConflict() {
        IBinder binder = new Binder();
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ false);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        // Requested state: visible = true
        Transition requestedTransition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        when(toVariant.isVisible()).thenReturn(true);
        when(toVariant.getLayer()).thenReturn(1);
        when(toVariant.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(requestedTransition.getToVariant()).thenReturn(toVariant);

        PanelTransaction transaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, requestedTransition)
                .build();
        mPanelTransitionCoordinator.createAutoTaskStackTransaction(binder, transaction);

        // Current state: visible = false
        AutoTaskStackState currentState = mock(AutoTaskStackState.class);
        when(currentState.isAboveBarrier()).thenReturn(false);
        when(currentState.getLayer()).thenReturn(1);
        when(currentState.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mAutoTaskStackController.getTaskStackStateMap()).thenReturn(
                Collections.singletonMap(TEST_TASK_ID_1, currentState));

        PanelTransaction resultingTransaction = new PanelTransaction.Builder().build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // reconcile with NO changes reported by WM for TEST_PANEL_1
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(binder, Collections.emptyList(),
                mInfo);

        ExtendedMockito.verify(() -> StateManager.handleEvents(any(), anyBoolean()));
    }

    @Test
    public void testReconcileAutoTaskStackState_unexpectedHomeTransition_detectsConflict() {
        IBinder binder = new Binder();
        // Setup a transaction without a home event
        PanelTransaction transaction = new PanelTransaction.Builder().build();
        mPanelTransitionCoordinator.createAutoTaskStackTransaction(binder, transaction);

        // Setup TransitionInfo with a home transition
        TransitionInfo.Change homeChange = mock(TransitionInfo.Change.class);
        ActivityManager.RunningTaskInfo taskInfo = new ActivityManager.RunningTaskInfo();
        taskInfo.topActivityType = WindowConfiguration.ACTIVITY_TYPE_HOME;
        taskInfo.configuration.windowConfiguration.setActivityType(
                WindowConfiguration.ACTIVITY_TYPE_HOME);
        taskInfo.userId = 10;
        taskInfo.baseActivity = new ComponentName("com.test.launcher",
                "com.test.launcher.Launcher");
        when(homeChange.getTaskInfo()).thenReturn(taskInfo);
        when(homeChange.getMode()).thenReturn(WindowManager.TRANSIT_OPEN);
        when(mInfo.getChanges()).thenReturn(Collections.singletonList(homeChange));

        when(mCarWMUserHelper.getDisplayIdsForUser(10)).thenReturn(Collections.singletonList(0));

        // Current state for any panel to trigger reconcile logic
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);
        AutoTaskStackState changedState = mock(AutoTaskStackState.class);
        when(changedState.isAboveBarrier()).thenReturn(false); // trigger conflict
        when(changedState.getLayer()).thenReturn(1);
        when(changedState.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        List<TaskStackStateChange> changedTaskStacks = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, changedState));

        ExtendedMockito.doReturn(transaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        mPanelTransitionCoordinator.reconcileAutoTaskStackState(binder, changedTaskStacks,
                mInfo);

        ArgumentCaptor<List<Event>> eventsCaptor = ArgumentCaptor.forClass(List.class);
        ExtendedMockito.verify(
                () -> StateManager.handleEvents(eventsCaptor.capture(), anyBoolean()));
        List<Event> events = eventsCaptor.getValue();
        assertThat(events.stream().anyMatch(
                event -> event.getId().equals(
                        SystemEventConstants.SYSTEM_HOME_EVENT_ID))).isTrue();
    }

    @Test
    public void testReconcile_RedundantCalls_FiresOnlyOnce() {
        // Setup 1 panel, already invisible and empty
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ false);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mTaskPanel.hasRestart()).thenReturn(false);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        AutoTaskStackState changedState = mock(AutoTaskStackState.class);
        when(changedState.isAboveBarrier()).thenReturn(false);
        when(changedState.getLayer()).thenReturn(1);
        when(changedState.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        List<TaskStackStateChange> changedTaskStacks = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, /* taskStackName= */ null, changedState,
                        /* isBecomingEmpty= */ true));

        PanelTransaction resultingTransaction = new PanelTransaction.Builder().build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // First call: should fire empty event because isBecomingEmpty is true
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(new Binder(), changedTaskStacks,
                mInfo);

        ArgumentCaptor<List<Event>> eventsCaptor = ArgumentCaptor.forClass(List.class);
        ExtendedMockito.verify(
                () -> StateManager.handleEvents(eventsCaptor.capture(), anyBoolean()), times(1));
        List<Event> events = eventsCaptor.getValue();
        assertThat(events.stream().anyMatch(
                event -> event.getId().equals(SYSTEM_TASK_PANEL_EMPTY_EVENT_ID))).isTrue();

        // Second call: should NOT fire empty event because isBecomingEmpty is false
        List<TaskStackStateChange> changedTaskStacksSecond = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, /* taskStackName= */ null, changedState,
                        /* isBecomingEmpty= */ false));
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(
                new Binder(), changedTaskStacksSecond, mInfo);

        // Since there's no conflict and no reconciliation events, handleEvents should NOT be called
        // again
        ExtendedMockito.verify(
                () -> StateManager.handleEvents(any(), anyBoolean()), times(1));
    }

    @Test
    public void testReconcileAutoTaskStackState_canMerge_mergesTransaction() {
        IBinder ongoingBinder = new Binder();

        // 1. Setup TaskPanel (current state)
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        Rect currentBounds = new Rect(0, 0, 100, 100);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        Variant currentVariant = mock(Variant.class);
        when(currentVariant.isVisible()).thenReturn(true);
        when(currentVariant.getLayer()).thenReturn(1);
        when(currentVariant.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getCurrentVariant(TEST_PANEL_1)).thenReturn(currentVariant);

        // 2. Setup Target State (in PanelTransaction)
        Transition transition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        Rect targetBounds = new Rect(0, 0, 200, 200);
        when(toVariant.isVisible()).thenReturn(true);
        when(toVariant.getLayer()).thenReturn(2);
        when(toVariant.getBounds()).thenReturn(targetBounds);
        when(transition.getToVariant()).thenReturn(toVariant);

        PanelTransaction resultingTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition)
                .setHasWindowChanges(true)
                .build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // 3. Setup WM Changes (matching target state)
        AutoTaskStackState wmState = mock(AutoTaskStackState.class);
        when(wmState.isAboveBarrier()).thenReturn(true);
        when(wmState.getLayer()).thenReturn(2);
        when(wmState.getBounds()).thenReturn(targetBounds);
        List<TaskStackStateChange> changes = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, wmState));

        // 4. Run reconcile
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(ongoingBinder, changes, mInfo);

        // 5. Verify it merged (added to pending, not started new)
        verify(mAutoTaskStackController, never()).startTransition(any());
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(ongoingBinder))
                .isEqualTo(resultingTransaction);
    }

    @Test
    public void testReconcileAutoTaskStackState_canMerge_mergesWithExistingTransaction() {
        IBinder ongoingBinder = new Binder();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(ongoingBinder);

        // Callbacks mocks
        Runnable initialStart = mock(Runnable.class);
        Runnable initialEnd = mock(Runnable.class);
        Runnable reconStart = mock(Runnable.class);
        Runnable reconEnd = mock(Runnable.class);

        // 1. Setup initial pending transaction
        Transition initialTransition = mock(Transition.class);
        PanelTransaction initialTransaction = new PanelTransaction.Builder()
                .addPanelTransaction("initial_panel", initialTransition)
                .addLockedPanelId("locked_panel_1")
                .addLockedPanelId(TEST_PANEL_1) // Locked here, but will be transacting in recon
                .setAnimationStartCallbackRunnable(initialStart)
                .setAnimationEndCallbackRunnable(initialEnd)
                .setHasWindowChanges(true)
                .build();
        mPanelTransitionCoordinator.startTransition(initialTransaction);

        // 2. Setup TaskPanel (current state)
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        Rect currentBounds = new Rect(0, 0, 100, 100);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        Variant currentVariant = mock(Variant.class);
        when(currentVariant.isVisible()).thenReturn(true);
        when(currentVariant.getLayer()).thenReturn(1);
        when(currentVariant.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getCurrentVariant(TEST_PANEL_1)).thenReturn(currentVariant);

        // 3. Setup Target State (in PanelTransaction)
        Transition reconTransition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        Rect targetBounds = new Rect(0, 0, 200, 200);
        when(toVariant.isVisible()).thenReturn(true);
        when(toVariant.getLayer()).thenReturn(2);
        when(toVariant.getBounds()).thenReturn(targetBounds);
        when(reconTransition.getToVariant()).thenReturn(toVariant);

        PanelTransaction reconciliationTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, reconTransition)
                .setAnimationStartCallbackRunnable(reconStart)
                .setAnimationEndCallbackRunnable(reconEnd)
                .setHasWindowChanges(true)
                .build();
        ExtendedMockito.doReturn(reconciliationTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // 4. Setup WM Changes (matching target state)
        AutoTaskStackState wmState = mock(AutoTaskStackState.class);
        when(wmState.isAboveBarrier()).thenReturn(true);
        when(wmState.getLayer()).thenReturn(2);
        when(wmState.getBounds()).thenReturn(targetBounds);
        List<TaskStackStateChange> changes = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, wmState));

        // 5. Run reconcile
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(ongoingBinder, changes, mInfo);

        // 6. Verify it merged
        verify(mAutoTaskStackController, times(1)).startTransition(any());
        PanelTransaction mergedResult = mPanelTransitionCoordinator
                .getPendingPanelTransaction(ongoingBinder);
        assertThat(mergedResult).isNotNull();
        assertThat(mergedResult.getPanelTransactionState("initial_panel"))
                .isEqualTo(initialTransition);
        assertThat(mergedResult.getPanelTransactionState(TEST_PANEL_1))
                .isEqualTo(reconTransition);
        assertThat(mergedResult.hasWindowChanges()).isTrue();

        // Verify locked panels
        assertThat(mergedResult.getLockedPanelIdSet()).contains("locked_panel_1");
        assertThat(mergedResult.getLockedPanelIdSet()).doesNotContain(TEST_PANEL_1);

        // Verify callbacks are chained
        Runnable mergedStart = mergedResult.getAnimationStartCallbackRunnable();
        assertThat(mergedStart).isNotNull();
        mergedStart.run();
        verify(initialStart).run();
        verify(reconStart).run();

        Runnable mergedEnd = mergedResult.getAnimationEndCallbackRunnable();
        assertThat(mergedEnd).isNotNull();
        mergedEnd.run();
        verify(initialEnd).run();
        verify(reconEnd).run();
    }

    @Test
    public void testReconcileAutoTaskStackState_cannotMerge_startsNewTransition() {
        IBinder ongoingBinder = new Binder();
        IBinder newBinder = new Binder();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(newBinder);

        // 1. Setup TaskPanel (current state)
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        Rect currentBounds = new Rect(0, 0, 100, 100);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        Variant currentVariant = mock(Variant.class);
        when(currentVariant.isVisible()).thenReturn(true);
        when(currentVariant.getLayer()).thenReturn(1);
        when(currentVariant.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getCurrentVariant(TEST_PANEL_1)).thenReturn(currentVariant);

        // 2. Setup Target State (in PanelTransaction)
        Transition transition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        Rect targetBounds = new Rect(0, 0, 200, 200);
        when(toVariant.isVisible()).thenReturn(true);
        when(toVariant.getLayer()).thenReturn(2);
        when(toVariant.getBounds()).thenReturn(targetBounds);
        when(transition.getToVariant()).thenReturn(toVariant);

        PanelTransaction resultingTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition)
                .setHasWindowChanges(true)
                .build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // 3. Setup WM Changes (mismatching target state - bounds mismatch)
        AutoTaskStackState wmState = mock(AutoTaskStackState.class);
        when(wmState.isAboveBarrier()).thenReturn(true);
        when(wmState.getLayer()).thenReturn(2);
        when(wmState.getBounds()).thenReturn(new Rect(0, 0, 300, 300)); // Mismatch!
        List<TaskStackStateChange> changes = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, wmState));

        // 4. Run reconcile
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(ongoingBinder, changes, mInfo);

        // 5. Verify it did NOT merge (started new transition)
        verify(mAutoTaskStackController).startTransition(any());
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(ongoingBinder))
                .isNull();
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(newBinder))
                .isEqualTo(resultingTransaction);
    }

    @Test
    public void testReconcile_currentMatchesTargetButWmChangeMismatches_startsNew() {
        IBinder ongoingBinder = new Binder();
        IBinder newBinder = new Binder();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(newBinder);

        // 1. Setup TaskPanel (current state)
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        Rect currentBounds = new Rect(0, 0, 100, 100);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        Variant currentVariant = mock(Variant.class);
        when(currentVariant.isVisible()).thenReturn(true);
        when(currentVariant.getLayer()).thenReturn(1);
        when(currentVariant.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getCurrentVariant(TEST_PANEL_1)).thenReturn(currentVariant);

        // 2. Setup Target State (in PanelTransaction)
        Transition transition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        when(toVariant.isVisible()).thenReturn(true);
        when(toVariant.getLayer()).thenReturn(1);
        when(toVariant.getBounds()).thenReturn(currentBounds);
        when(transition.getToVariant()).thenReturn(toVariant);

        PanelTransaction resultingTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition)
                .setHasWindowChanges(true)
                .build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // 3. Setup WM Changes (mismatching target state - layer mismatch)
        AutoTaskStackState wmState = mock(AutoTaskStackState.class);
        when(wmState.isAboveBarrier()).thenReturn(true);
        when(wmState.getLayer()).thenReturn(2); // Mismatch!
        when(wmState.getBounds()).thenReturn(currentBounds);
        List<TaskStackStateChange> changes = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, wmState));

        // 4. Run reconcile
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(ongoingBinder, changes, mInfo);

        // 5. Verify it did NOT merge (started new transition)
        verify(mAutoTaskStackController).startTransition(any());
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(ongoingBinder))
                .isNull();
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(newBinder))
                .isEqualTo(resultingTransaction);
    }

    @Test
    public void testReconcile_canMerge_wmStateFromController_mergesTransaction() {
        IBinder ongoingBinder = new Binder();

        // 1. Setup TaskPanel (current state)
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ false);
        Rect currentBounds = new Rect(0, 0, 100, 100);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        Variant currentVariant = mock(Variant.class);
        when(currentVariant.isVisible()).thenReturn(false);
        when(currentVariant.getLayer()).thenReturn(1);
        when(currentVariant.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getCurrentVariant(TEST_PANEL_1)).thenReturn(currentVariant);

        // Setup initial pending transaction on ongoingBinder with TEST_PANEL_1 expecting invisible
        Transition initialTransition = mock(Transition.class);
        Variant initialToVariant = mock(Variant.class);
        when(initialToVariant.isVisible()).thenReturn(false);
        when(initialToVariant.getLayer()).thenReturn(1);
        when(initialToVariant.getBounds()).thenReturn(currentBounds);
        when(initialTransition.getToVariant()).thenReturn(initialToVariant);

        PanelTransaction initialTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, initialTransition)
                .setHasWindowChanges(true)
                .build();
        mPanelTransitionCoordinator.createAutoTaskStackTransaction(ongoingBinder,
                initialTransaction);

        // 2. Setup Target State (in PanelTransaction returned by StateManager)
        Transition reconTransition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        Rect targetBounds = new Rect(0, 0, 200, 200);
        when(toVariant.isVisible()).thenReturn(true);
        when(toVariant.getLayer()).thenReturn(2);
        when(toVariant.getBounds()).thenReturn(targetBounds);
        when(reconTransition.getToVariant()).thenReturn(toVariant);

        PanelTransaction resultingTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, reconTransition)
                .setHasWindowChanges(true)
                .build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // 3. Setup WM State from Controller (matching target state, but not in changedTaskStacks)
        AutoTaskStackState wmState = mock(AutoTaskStackState.class);
        when(wmState.isAboveBarrier()).thenReturn(true);
        when(wmState.getLayer()).thenReturn(2);
        when(wmState.getBounds()).thenReturn(targetBounds);
        when(mAutoTaskStackController.getTaskStackStateMap()).thenReturn(
                Collections.singletonMap(TEST_TASK_ID_1, wmState));

        // 4. Run reconcile with EMPTY changes list. A conflict will be detected between the
        // pending transaction (invisible) and the controller's task stack state (visible).
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(ongoingBinder,
                Collections.emptyList(), mInfo);

        // 5. Verify it merged (updated in pending, no new transition started)
        verify(mAutoTaskStackController, never()).startTransition(any());
        PanelTransaction mergedResult = mPanelTransitionCoordinator
                .getPendingPanelTransaction(ongoingBinder);
        assertThat(mergedResult).isNotNull();
        assertThat(mergedResult.getPanelTransactionState(TEST_PANEL_1))
                .isEqualTo(reconTransition);
    }

    @Test
    public void testReconcile_cannotMerge_nullWmState_startsNewTransition() {
        IBinder ongoingBinder = new Binder();
        IBinder newBinder = new Binder();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(newBinder);

        // 1. Setup TaskPanels (panel1 has no WM state, panel2 has conflict to trigger reconcile)
        TaskPanel panel1 = mock(TaskPanel.class);
        when(panel1.getPanelId()).thenReturn(TEST_PANEL_1);
        RootTaskStack rootStack1 = mock(RootTaskStack.class);
        when(rootStack1.getId()).thenReturn(TEST_TASK_ID_1);
        ActivityManager.RunningTaskInfo taskInfo1 = new ActivityManager.RunningTaskInfo();
        taskInfo1.taskId = TEST_TASK_ID_1;
        when(rootStack1.getRootTaskInfo()).thenReturn(taskInfo1);
        when(panel1.getRootStack()).thenReturn(rootStack1);
        when(panel1.getRootTaskId()).thenReturn(TEST_TASK_ID_1);
        when(panel1.isVisible()).thenReturn(true);
        when(panel1.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(panel1.getLayer()).thenReturn(1);
        when(panel1.canFocusOnTransition()).thenReturn(true);

        TaskPanel panel2 = mock(TaskPanel.class);
        when(panel2.getPanelId()).thenReturn(TEST_PANEL_2);
        RootTaskStack rootStack2 = mock(RootTaskStack.class);
        when(rootStack2.getId()).thenReturn(TEST_TASK_ID_2);
        ActivityManager.RunningTaskInfo taskInfo2 = new ActivityManager.RunningTaskInfo();
        taskInfo2.taskId = TEST_TASK_ID_2;
        when(rootStack2.getRootTaskInfo()).thenReturn(taskInfo2);
        when(panel2.getRootStack()).thenReturn(rootStack2);
        when(panel2.getRootTaskId()).thenReturn(TEST_TASK_ID_2);
        when(panel2.isVisible()).thenReturn(true);
        when(panel2.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(panel2.getLayer()).thenReturn(1);
        when(panel2.canFocusOnTransition()).thenReturn(true);

        when(mPanelUtils.getTaskPanel(any())).thenAnswer(invocation -> {
            Predicate<TaskPanel> predicate = invocation.getArgument(0);
            if (predicate.test(panel1)) {
                return panel1;
            }
            if (predicate.test(panel2)) {
                return panel2;
            }
            return null;
        });

        // 2. Setup Target State for reconciled transaction (contains TEST_PANEL_1 and TEST_PANEL_2)
        Transition transition1 = mock(Transition.class);
        Variant toVariant1 = mock(Variant.class);
        when(toVariant1.isVisible()).thenReturn(true);
        when(toVariant1.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(toVariant1.getLayer()).thenReturn(1);
        when(transition1.getToVariant()).thenReturn(toVariant1);

        Transition transition2 = mock(Transition.class);
        Variant toVariant2 = mock(Variant.class);
        when(toVariant2.isVisible()).thenReturn(false);
        when(toVariant2.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(toVariant2.getLayer()).thenReturn(1);
        when(transition2.getToVariant()).thenReturn(toVariant2);

        PanelTransaction resultingTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition1)
                .addPanelTransaction(TEST_PANEL_2, transition2)
                .setHasWindowChanges(true)
                .build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // 3. Setup WM Changes for TEST_PANEL_2 to trigger a conflict
        AutoTaskStackState wmState2 = mock(AutoTaskStackState.class);
        when(wmState2.isAboveBarrier()).thenReturn(false);
        when(wmState2.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(wmState2.getLayer()).thenReturn(1);
        List<TaskStackStateChange> changes = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_2, wmState2));

        // Setup WM State from Controller to be empty (so TEST_PANEL_1 has null wmState)
        when(mAutoTaskStackController.getTaskStackStateMap()).thenReturn(Collections.emptyMap());

        // 4. Run reconcile
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(ongoingBinder, changes, mInfo);

        // 5. Verify it did NOT merge (started new transition due to null wmState for TEST_PANEL_1)
        verify(mAutoTaskStackController).startTransition(any());
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(ongoingBinder))
                .isNull();
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(newBinder))
                .isEqualTo(resultingTransaction);
    }

    @Test
    public void testReconcile_cannotMerge_visibilityMismatch_startsNewTransition() {
        IBinder ongoingBinder = new Binder();
        IBinder newBinder = new Binder();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(newBinder);

        // 1. Setup TaskPanel (currently visible)
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        Rect currentBounds = new Rect(0, 0, 100, 100);
        when(mTaskPanel.getBounds()).thenReturn(currentBounds);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        Variant currentVariant = mock(Variant.class);
        when(currentVariant.isVisible()).thenReturn(true);
        when(currentVariant.getLayer()).thenReturn(1);
        when(currentVariant.getBounds()).thenReturn(currentBounds);
        when(mPanelUtils.getCurrentVariant(TEST_PANEL_1)).thenReturn(currentVariant);

        // 2. Setup Target State (toVariant is visible)
        Transition transition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        when(toVariant.isVisible()).thenReturn(true);
        when(toVariant.getBounds()).thenReturn(currentBounds);
        when(toVariant.getLayer()).thenReturn(1);
        when(transition.getToVariant()).thenReturn(toVariant);

        PanelTransaction resultingTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition)
                .setHasWindowChanges(true)
                .build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        // 3. Setup WM Changes (wmState is not visible - creating conflict with current visible
        // panel and mismatch with target visible state)
        AutoTaskStackState wmState = mock(AutoTaskStackState.class);
        when(wmState.isAboveBarrier()).thenReturn(false);
        when(wmState.getBounds()).thenReturn(currentBounds);
        when(wmState.getLayer()).thenReturn(1);
        List<TaskStackStateChange> changes = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, wmState));

        // 4. Run reconcile
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(ongoingBinder, changes, mInfo);

        // 5. Verify it did NOT merge (started new transition due to visibility mismatch)
        verify(mAutoTaskStackController).startTransition(any());
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(ongoingBinder))
                .isNull();
        assertThat(mPanelTransitionCoordinator.getPendingPanelTransaction(newBinder))
                .isEqualTo(resultingTransaction);
    }

    @Test
    @EnableFlags(Flags.FLAG_SCALABLE_UI_CLEAR_BACK_STACK_ON_HOME)
    public void testStartTransition_panelInvisible_clearsBackStackIfEnabled() {
        IBinder binder = new Binder();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(binder);

        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mTaskPanel.hasRestart()).thenReturn(false);
        // Important: this mocks the task panel property
        when(mTaskPanel.isClearBackStackWheneverInvisibleEnabled()).thenReturn(true);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        Transition transition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        when(toVariant.isVisible()).thenReturn(false);
        when(toVariant.getLayer()).thenReturn(1);
        when(toVariant.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(transition.getToVariant()).thenReturn(toVariant);

        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition)
                .setHasWindowChanges(true)
                .build();

        mPanelTransitionCoordinator.startTransition(panelTransaction);
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(
                binder, Collections.emptyList(), /* transitionInfo= */ null);

        verify(mTaskPanel).hideTasksBelowBarrier();
    }

    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_CLEAR_BACK_STACK_ON_HOME)
    public void testStartTransition_panelInvisible_doesNotClearBackStackIfFlagDisabled() {
        IBinder binder = new Binder();
        when(mAutoTaskStackController.startTransition(any())).thenReturn(binder);

        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ true);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mTaskPanel.hasRestart()).thenReturn(false);
        when(mTaskPanel.isClearBackStackWheneverInvisibleEnabled()).thenReturn(true);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        Transition transition = mock(Transition.class);
        Variant toVariant = mock(Variant.class);
        when(toVariant.isVisible()).thenReturn(false);
        when(toVariant.getLayer()).thenReturn(1);
        when(toVariant.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(transition.getToVariant()).thenReturn(toVariant);

        PanelTransaction panelTransaction = new PanelTransaction.Builder()
                .addPanelTransaction(TEST_PANEL_1, transition)
                .setHasWindowChanges(true)
                .build();

        mPanelTransitionCoordinator.startTransition(panelTransaction);
        mPanelTransitionCoordinator.reconcileAutoTaskStackState(
                binder, Collections.emptyList(), /* transitionInfo= */ null);

        verify(mTaskPanel, never()).hideTasksBelowBarrier();
    }

    /**
     * Verifies that when an open conflict is detected for a task panel whose root task is empty,
     * no {@link SystemEventConstants#SYSTEM_TASK_OPEN_EVENT_ID} event is triggered during
     * reconciliation to avoid keeping empty panels stuck open.
     */
    @Test
    public void testReconcileAutoTaskStackState_openConflictWithEmptyRootTask_noOpenEvent() {
        // Setup conflict: TaskPanel is currently invisible, but AutoTaskStackState reports
        // above barrier.
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ false);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mTaskPanel.getRootTaskId()).thenReturn(TEST_TASK_ID_1);
        // Set root task to empty
        when(mTaskPanel.isRootTaskEmpty()).thenReturn(true);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        AutoTaskStackState changedState = mock(AutoTaskStackState.class);
        when(changedState.isAboveBarrier()).thenReturn(true);
        when(changedState.getLayer()).thenReturn(1);
        when(changedState.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        List<TaskStackStateChange> changedTaskStacks = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, changedState));

        PanelTransaction resultingTransaction = new PanelTransaction.Builder().build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        mPanelTransitionCoordinator.reconcileAutoTaskStackState(new Binder(), changedTaskStacks,
                mInfo);

        // Verify that no task open event was generated for the empty panel
        ArgumentCaptor<List<Event>> eventsCaptor = ArgumentCaptor.forClass(List.class);
        ExtendedMockito.verify(
                () -> StateManager.handleEvents(eventsCaptor.capture(), anyBoolean()));
        List<Event> events = eventsCaptor.getValue();
        assertThat(events.stream().noneMatch(
                event -> event.getId().equals(SYSTEM_TASK_OPEN_EVENT_ID))).isTrue();
    }

    /**
     * Verifies that when an open conflict is detected for a task panel whose root task is
     * NOT empty, a {@link SystemEventConstants#SYSTEM_TASK_OPEN_EVENT_ID} event is generated
     * during reconciliation.
     */
    @Test
    public void testReconcileAutoTaskStackState_openConflictWithNonEmptyRootTask_hasOpenEvent() {
        // Setup conflict: TaskPanel is currently invisible, but AutoTaskStackState
        // reports above barrier.
        setupTaskPanel(TEST_PANEL_1, TEST_TASK_ID_1, /* isVisible= */ false);
        when(mTaskPanel.getLayer()).thenReturn(1);
        when(mTaskPanel.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        when(mTaskPanel.getRootTaskId()).thenReturn(TEST_TASK_ID_1);
        // Set root task to NOT empty
        when(mTaskPanel.isRootTaskEmpty()).thenReturn(false);
        when(mPanelUtils.getTaskPanel(any())).thenReturn(mTaskPanel);

        AutoTaskStackState changedState = mock(AutoTaskStackState.class);
        when(changedState.isAboveBarrier()).thenReturn(true);
        when(changedState.getLayer()).thenReturn(1);
        when(changedState.getBounds()).thenReturn(new Rect(0, 0, 100, 100));
        List<TaskStackStateChange> changedTaskStacks = Collections.singletonList(
                new TaskStackStateChange(TEST_TASK_ID_1, changedState));

        PanelTransaction resultingTransaction = new PanelTransaction.Builder().build();
        ExtendedMockito.doReturn(resultingTransaction).when(
                () -> StateManager.handleEvents(any(), anyBoolean()));

        mPanelTransitionCoordinator.reconcileAutoTaskStackState(new Binder(), changedTaskStacks,
                mInfo);

        // Verify that a task open event was dispatched for the non-empty task panel
        ArgumentCaptor<List<Event>> eventsCaptor = ArgumentCaptor.forClass(List.class);
        ExtendedMockito.verify(
                () -> StateManager.handleEvents(eventsCaptor.capture(), anyBoolean()));
        List<Event> events = eventsCaptor.getValue();
        assertThat(events.stream().anyMatch(
                event -> event.getId().equals(SYSTEM_TASK_OPEN_EVENT_ID)
                        && TEST_PANEL_1.equals(event.getPanelId()))).isTrue();
    }
}

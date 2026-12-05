/*
 * Copyright (C) 2020 The Android Open Source Project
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

package com.android.systemui.car.keyguard;

import static com.google.common.truth.Truth.assertThat;

import static kotlinx.coroutines.flow.FlowKt.first;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.testing.TestableLooper;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.compose.animation.scene.OverlayKey;
import com.android.keyguard.KeyguardMessageAreaController;
import com.android.keyguard.KeyguardSecurityContainerController;
import com.android.keyguard.KeyguardSecurityModel;
import com.android.keyguard.KeyguardUpdateMonitor;
import com.android.keyguard.ViewMediatorCallback;
import com.android.keyguard.dagger.KeyguardBouncerComponent;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.bouncer.domain.interactor.BouncerMessageInteractor;
import com.android.systemui.bouncer.domain.interactor.PrimaryBouncerCallbackInteractor;
import com.android.systemui.bouncer.domain.interactor.PrimaryBouncerInteractor;
import com.android.systemui.bouncer.ui.BouncerView;
import com.android.systemui.bouncer.ui.viewmodel.KeyguardBouncerViewModel;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.keyguard.bouncer.CarBouncerSceneContainerViewModel;
import com.android.systemui.car.users.CarMUMDUserUtil;
import com.android.systemui.car.window.OverlayViewGlobalStateController;
import com.android.systemui.car.window.SystemUIOverlayWindowController;
import com.android.systemui.keyguard.ui.viewmodel.GlanceableHubToPrimaryBouncerTransitionViewModel;
import com.android.systemui.keyguard.ui.viewmodel.PrimaryBouncerToDreamingTransitionViewModel;
import com.android.systemui.keyguard.ui.viewmodel.PrimaryBouncerToGoneTransitionViewModel;
import com.android.systemui.log.BouncerLogger;
import com.android.systemui.scene.domain.interactor.LegacySceneInteractor;
import com.android.systemui.scene.shared.model.Overlays;
import com.android.systemui.scene.shared.model.SceneDataSourceDelegator;
import com.android.systemui.scene.ui.view.WindowRootViewKeyEventHandler;
import com.android.systemui.scene.ui.viewmodel.ToBouncerTransitionViewModel;
import com.android.systemui.settings.UserTracker;
import com.android.systemui.statusbar.domain.interactor.StatusBarKeyguardViewManagerInteractor;
import com.android.systemui.statusbar.phone.BiometricUnlockController;
import com.android.systemui.statusbar.policy.KeyguardStateController;
import com.android.systemui.toast.ToastFactory;
import com.android.systemui.user.domain.interactor.SelectedUserInteractor;
import com.android.systemui.util.concurrency.FakeExecutor;
import com.android.systemui.util.kotlin.JavaAdapter;
import com.android.systemui.util.time.FakeSystemClock;

import kotlin.coroutines.EmptyCoroutineContext;

import kotlinx.coroutines.BuildersKt;
import kotlinx.coroutines.CoroutineDispatcher;
import kotlinx.coroutines.flow.Flow;
import kotlinx.coroutines.flow.FlowKt;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper(setAsMainLooper = true)
@SmallTest
public class CarKeyguardViewControllerTest extends CarSysuiTestCase {

    private CarKeyguardViewController mCarKeyguardViewController;
    private FakeExecutor mExecutor;

    @Mock
    private UserTracker mUserTracker;
    @Mock
    private OverlayViewGlobalStateController mOverlayViewGlobalStateController;
    @Mock
    private SystemUIOverlayWindowController mSystemUIOverlayWindowController;
    @Mock
    private PrimaryBouncerCallbackInteractor mPrimaryBouncerCallbackInteractor;
    @Mock
    private PrimaryBouncerInteractor mPrimaryBouncerInteractor;
    @Mock
    private KeyguardStateController mKeyguardStateController;
    @Mock
    private KeyguardSecurityModel mKeyguardSecurityModel;
    @Mock
    private KeyguardBouncerViewModel mKeyguardBouncerViewModel;
    @Mock
    private KeyguardBouncerComponent.Factory mKeyguardBouncerComponentFactory;
    @Mock
    private PrimaryBouncerToDreamingTransitionViewModel
            mPrimaryBouncerToDreamingTransitionViewModel;
    @Mock
    private PrimaryBouncerToGoneTransitionViewModel mPrimaryBouncerToGoneTransitionViewModel;
    @Mock
    private GlanceableHubToPrimaryBouncerTransitionViewModel
            mGlanceableHubToPrimaryBouncerTransitionViewModel;
    @Mock
    private BouncerView mBouncerView;
    @Mock
    private KeyguardSystemBarPresenter mKeyguardSystemBarPresenter;
    @Mock
    private CarKeyguardCancelInteractor mCarKeyguardCancelInteractor;
    @Mock
    private LegacySceneInteractor mSceneInteractor;
    @Mock
    private JavaAdapter mJavaAdapter;
    @Mock
    private StatusBarKeyguardViewManagerInteractor mStatusBarKeyguardViewManagerInteractor;
    @Mock
    private CarMUMDUserUtil mCarMUMDUserUtil;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        ViewGroup mockBaseLayout = new FrameLayout(mContext);

        when(mSystemUIOverlayWindowController.getBaseLayout()).thenReturn(mockBaseLayout);
        when(mCarMUMDUserUtil.isSecondaryMUMDSystemUI()).thenReturn(false);
        mExecutor = new FakeExecutor(new FakeSystemClock());

        KeyguardBouncerComponent keyguardBouncerComponent = mock(KeyguardBouncerComponent.class);
        KeyguardSecurityContainerController securityContainerController = mock(
                KeyguardSecurityContainerController.class);
        when(mKeyguardBouncerComponentFactory.create(any(ViewGroup.class))).thenReturn(
                keyguardBouncerComponent);
        when(keyguardBouncerComponent.getSecurityContainerController()).thenReturn(
                securityContainerController);

        when(mStatusBarKeyguardViewManagerInteractor.getKeyguardViewVisibility())
                .thenReturn(StateFlowKt.MutableStateFlow(false));
        when(mStatusBarKeyguardViewManagerInteractor.getKeyguardViewOcclusionState())
                .thenReturn(StateFlowKt.MutableStateFlow(false));
        when(mStatusBarKeyguardViewManagerInteractor
                .getNotifyKeyguardStateControllerKeyguardWillBeShowing())
                .thenReturn(FlowKt.emptyFlow());
        when(mSceneInteractor.getCurrentOverlays())
                .thenReturn(StateFlowKt.MutableStateFlow(Collections.emptySet()));
    }

    @Test
    public void onShow_bouncerIsSecure_keyguardIsVisible() {
        createKeyguardViewController();
        setIsSecure(true);
        mCarKeyguardViewController.show(/* options= */ null);

        verify(mOverlayViewGlobalStateController).showView(eq(mCarKeyguardViewController), any());
    }

    @Test
    public void onShow_bouncerNotSecure_hidesBouncerAndDestroysTheView() {
        createKeyguardViewController();
        setIsSecure(false);
        mCarKeyguardViewController.show(/* options= */ null);
        waitForDelayableExecutor();

        verify(mPrimaryBouncerInteractor, Mockito.times(2)).hide();
    }

    @Test
    public void onShow_bouncerNotSecure_keyguardIsNotVisible() {
        createKeyguardViewController();
        setIsSecure(false);
        mCarKeyguardViewController.show(/* options= */ null);
        waitForDelayableExecutor();

        // Here we check for both showView and hideView since the current implementation of show
        // with bouncer being not secure has the following method execution orders:
        // 1) show -> start -> showView
        // 2) show -> reset -> dismissAndCollapse -> hide -> stop -> hideView
        // Hence, we want to make sure that showView is called before hideView and not in any
        // other combination.
        InOrder inOrder = inOrder(mOverlayViewGlobalStateController);
        inOrder.verify(mOverlayViewGlobalStateController).showView(eq(mCarKeyguardViewController),
                any());
        inOrder.verify(mOverlayViewGlobalStateController).hideView(eq(mCarKeyguardViewController),
                any());
    }

    @Test
    public void onHide_keyguardShowing_hidesBouncerAndDestroysTheView() {
        createKeyguardViewController();
        setIsSecure(true);
        mCarKeyguardViewController.show(/* options= */ null);
        mCarKeyguardViewController.hide(/* startTime= */ 0, /* fadeoutDelay= */ 0);

        verify(mPrimaryBouncerInteractor).hide();
    }

    @Test
    public void onHide_keyguardNotShown_doesNotHideOrDestroyBouncer() {
        createKeyguardViewController();
        mCarKeyguardViewController.hide(/* startTime= */ 0, /* fadeoutDelay= */ 0);

        verify(mPrimaryBouncerInteractor, never()).hide();
    }

    @Test
    public void onHide_KeyguardNotVisible() {
        createKeyguardViewController();
        setIsSecure(true);
        mCarKeyguardViewController.show(/* options= */ null);
        mCarKeyguardViewController.hide(/* startTime= */ 0, /* fadeoutDelay= */ 0);

        InOrder inOrder = inOrder(mOverlayViewGlobalStateController);
        inOrder.verify(mOverlayViewGlobalStateController).showView(eq(mCarKeyguardViewController),
                any());
        inOrder.verify(mOverlayViewGlobalStateController).hideView(eq(mCarKeyguardViewController),
                any());
    }

    @Test
    public void setOccludedTrue_currentlyIsLocked_showsNavigationButtons() {
        createKeyguardViewController();
        setIsSecure(true);
        mCarKeyguardViewController.show(/* options= */ null);

        when(mKeyguardStateController.isUnlocked()).thenReturn(true);
        mCarKeyguardViewController.setOccluded(/* occluded= */ true);
        verify(mKeyguardSystemBarPresenter, never()).showAllOcclusionButtons();

        when(mKeyguardStateController.isUnlocked()).thenReturn(false);
        mCarKeyguardViewController.setOccluded(/* occluded= */ true);
        verify(mKeyguardSystemBarPresenter).showAllOcclusionButtons();
    }

    @Test
    public void onCancelClicked_delegatesToCarKeyguardCancelInteractor() {
        createKeyguardViewController();
        setIsSecure(true);
        mCarKeyguardViewController.show(/* options= */ null);
        mCarKeyguardViewController.onCancelClicked();

        verify(mCarKeyguardCancelInteractor).onCancelClicked();
    }

    @Test
    public void onEnterSleepModeAndThenShowKeyguard_bouncerNotSecure_keyguardIsVisible() {
        createKeyguardViewController();
        setIsSecure(false);
        mCarKeyguardViewController.onStartedGoingToSleep();
        mCarKeyguardViewController.show(/* options= */ null);
        waitForDelayableExecutor();

        // We want to make sure that showView is called beforehand and hideView is never called
        // so that the Keyguard is visible as a result.
        InOrder inOrder = inOrder(mOverlayViewGlobalStateController);
        inOrder.verify(mOverlayViewGlobalStateController).showView(eq(mCarKeyguardViewController),
                any());
        inOrder.verify(mOverlayViewGlobalStateController, never()).hideView(
                eq(mCarKeyguardViewController), any());
    }

    @Test
    public void onFinishedGoingToSleep() {
        createKeyguardViewController();
        mCarKeyguardViewController.onFinishedGoingToSleep();
        verify(mPrimaryBouncerInteractor).hide();
    }

    @Test
    public void onDeviceWakeUpWhileKeyguardShown_bouncerNotSecure_keyguardIsNotVisible() {
        createKeyguardViewController();
        setIsSecure(false);
        mCarKeyguardViewController.onStartedGoingToSleep();
        mCarKeyguardViewController.show(/* options= */ null);
        mCarKeyguardViewController.onStartedWakingUp();
        waitForDelayableExecutor();

        // We want to make sure that showView is called beforehand and then hideView is called so
        // that the Keyguard is invisible as a result.
        InOrder inOrder = inOrder(mOverlayViewGlobalStateController);
        inOrder.verify(mOverlayViewGlobalStateController).showView(eq(mCarKeyguardViewController),
                any());
        inOrder.verify(mOverlayViewGlobalStateController).hideView(eq(mCarKeyguardViewController),
                any());
    }

    @Test
    public void setOccluded_isOccludedTrue_bouncerOverlayActive_setOccludedFalse()
            throws Exception {
        StateFlow<Boolean> isOccludedFlow = StateFlowKt.MutableStateFlow(true);
        StateFlow<Set<OverlayKey>> overlaysFlow = StateFlowKt.MutableStateFlow(
                Collections.singleton(Overlays.Bouncer));
        when(mStatusBarKeyguardViewManagerInteractor.getKeyguardViewOcclusionState())
                .thenReturn(isOccludedFlow);
        when(mSceneInteractor.getCurrentOverlays()).thenReturn(overlaysFlow);

        createKeyguardViewController();
        ArgumentCaptor<Flow> flowCaptor = ArgumentCaptor.forClass(Flow.class);
        ArgumentCaptor<Consumer> consumerCaptor = ArgumentCaptor.forClass(Consumer.class);

        verify(mJavaAdapter, Mockito.atLeastOnce()).alwaysCollectFlow(
                flowCaptor.capture(), consumerCaptor.capture());

        Flow<Boolean> occlusionFlow = flowCaptor.getAllValues().get(1);
        Consumer<Boolean> setOccludedConsumer = consumerCaptor.getAllValues().get(1);

        Boolean isOccludedEmitted = BuildersKt.runBlocking(
                EmptyCoroutineContext.INSTANCE,
                (scope, continuation) -> first(occlusionFlow, continuation)
        );

        assertThat(isOccludedEmitted).isFalse();

        setOccludedConsumer.accept(isOccludedEmitted);
        verify(mOverlayViewGlobalStateController).setOccluded(false);
    }

    private void createKeyguardViewController() {
        mCarKeyguardViewController = new CarKeyguardViewController(
                mContext,
                mUserTracker,
                mExecutor,
                mock(WindowManager.class),
                mock(ToastFactory.class),
                mSystemUIOverlayWindowController,
                mOverlayViewGlobalStateController,
                mKeyguardStateController,
                mock(KeyguardUpdateMonitor.class),
                () -> mock(BiometricUnlockController.class),
                mock(ViewMediatorCallback.class),
                mPrimaryBouncerCallbackInteractor,
                mPrimaryBouncerInteractor,
                mKeyguardSecurityModel,
                mKeyguardBouncerViewModel,
                mPrimaryBouncerToDreamingTransitionViewModel,
                mPrimaryBouncerToGoneTransitionViewModel,
                mGlanceableHubToPrimaryBouncerTransitionViewModel,
                mKeyguardBouncerComponentFactory,
                mBouncerView,
                mock(KeyguardMessageAreaController.Factory.class),
                mock(BouncerLogger.class),
                mock(BouncerMessageInteractor.class),
                mock(SelectedUserInteractor.class),
                Optional.of(mKeyguardSystemBarPresenter),
                mStatusBarKeyguardViewManagerInteractor,
                mSceneInteractor,
                mock(CoroutineDispatcher.class),
                () -> mock(CarBouncerSceneContainerViewModel.class),
                Collections::emptySet,
                mock(ToBouncerTransitionViewModel.Factory.class),
                mock(WindowRootViewKeyEventHandler.class),
                mock(SceneDataSourceDelegator.class),
                mJavaAdapter,
                mCarKeyguardCancelInteractor,
                mCarMUMDUserUtil
        );
        mCarKeyguardViewController.inflate();
    }

    private void waitForDelayableExecutor() {
        mExecutor.advanceClockToLast();
        mExecutor.runAllReady();
    }

    private void setIsSecure(boolean isSecure) {
        when(mKeyguardSecurityModel.getSecurityMode(anyInt())).thenReturn(
                isSecure ? KeyguardSecurityModel.SecurityMode.PIN
                        : KeyguardSecurityModel.SecurityMode.None);
    }
}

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

package com.android.systemui.car.notification;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.testing.TestableLooper;
import android.testing.TestableResources;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.car.notification.CarNotificationTypeItem;
import com.android.car.notification.R;
import com.android.car.notification.headsup.animationhelper.CarHeadsUpNotificationBottomAnimationHelper;
import com.android.car.notification.headsup.animationhelper.CarHeadsUpNotificationTopAnimationHelper;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarDeviceProvisionedController;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.window.OverlayViewGlobalStateController;
import com.android.systemui.car.wm.scalableui.systemwindow.HunWindow;
import com.android.systemui.car.wm.scalableui.systemwindow.SystemUiWindow;
import com.android.systemui.car.wm.scalableui.systemwindow.SystemUiWindow.WindowUpdateCallback;
import com.android.systemui.car.wm.scalableui.systemwindow.SystemUiWindowProvider;
import com.android.systemui.car.wm.scalableui.systemwindow.SystemUiWindowProvider.WindowReadyListener;
import com.android.systemui.util.concurrency.FakeExecutor;
import com.android.systemui.util.time.FakeSystemClock;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.Optional;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class CarHeadsUpNotificationSystemContainerTest extends CarSysuiTestCase {
    private CarHeadsUpNotificationSystemContainer mCarHeadsUpNotificationSystemContainer;
    @Mock
    private CarDeviceProvisionedController mCarDeviceProvisionedController;
    @Mock
    private OverlayViewGlobalStateController mOverlayViewGlobalStateController;
    @Mock
    private SystemUiWindowProvider mSystemUiWindowProvider;
    @Mock
    private HunWindow mHunWindow;
    @Mock
    private View mNotificationView;
    @Mock
    private View mNotificationView2;

    private FakeExecutor mExecutor;
    private WindowManager.LayoutParams mLayoutParams;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(/* testClass= */this);

        mExecutor = new FakeExecutor(new FakeSystemClock());
        mLayoutParams = new WindowManager.LayoutParams();
        when(mOverlayViewGlobalStateController.shouldShowHUN()).thenReturn(true);
        when(mCarDeviceProvisionedController.isCurrentUserFullySetup()).thenReturn(true);
        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.of(mHunWindow));
        when(mHunWindow.getLayoutParams()).thenReturn(mLayoutParams);
        when(mNotificationView.getLayoutParams()).thenReturn(
                new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        when(mNotificationView2.getLayoutParams()).thenReturn(
                new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

        mContext.ensureTestableResources();
    }

    private CarHeadsUpNotificationSystemContainer createContainer(
            SystemUiWindowProvider windowProvider) {
        return new CarHeadsUpNotificationSystemContainer(
                mContext,
                mCarDeviceProvisionedController,
                mOverlayViewGlobalStateController,
                windowProvider,
                mExecutor);
    }

    private CarHeadsUpNotificationSystemContainer createContainer() {
        return createContainer(mSystemUiWindowProvider);
    }

    @Test
    public void initializeVisibility_hunWindowPresent_doesNothing() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        // Set initial visibility to something other than INVISIBLE
        mCarHeadsUpNotificationSystemContainer.getHunRootView().setVisibility(View.VISIBLE);

        mCarHeadsUpNotificationSystemContainer.initializeVisibility();

        // Visibility should not be changed by initializeVisibility when HunWindow is present
        assertThat(mCarHeadsUpNotificationSystemContainer.getHunRootView().getVisibility())
                .isEqualTo(View.VISIBLE);
    }

    @Test
    public void initializeVisibility_hunWindowNotPresent_setsInvisible() {
        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.empty());
        mCarHeadsUpNotificationSystemContainer = createContainer();
        // Set initial visibility to something other than INVISIBLE
        mCarHeadsUpNotificationSystemContainer.getHunRootView().setVisibility(View.VISIBLE);

        mCarHeadsUpNotificationSystemContainer.initializeVisibility();

        assertThat(mCarHeadsUpNotificationSystemContainer.getHunRootView().getVisibility())
                .isEqualTo(View.INVISIBLE);
    }

    @Test
    public void inflateLayout_hunWindowPresent_gravityBottom_showOnBottomIsTrue() {
        mLayoutParams.gravity = Gravity.BOTTOM;
        mCarHeadsUpNotificationSystemContainer = createContainer();

        assertThat(mCarHeadsUpNotificationSystemContainer.shouldShowHunOnBottom()).isTrue();
    }

    @Test
    public void inflateLayout_hunWindowPresent_gravityTop_showOnBottomIsFalse() {
        mLayoutParams.gravity = Gravity.TOP;
        mCarHeadsUpNotificationSystemContainer = createContainer();

        assertThat(mCarHeadsUpNotificationSystemContainer.shouldShowHunOnBottom()).isFalse();
    }

    @Test
    public void inflateLayout_hunWindowPresentButLayoutParamsNull_fallsBackToSuper() {
        // Arrange: HunWindow is present but its LayoutParams are null.
        when(mHunWindow.getLayoutParams()).thenReturn(null);
        TestableResources testableResources = mContext.getOrCreateTestableResources();
        testableResources.addOverride(R.bool.config_showHeadsUpNotificationOnBottom, true);

        // Act: The constructor calls inflateLayout.
        mCarHeadsUpNotificationSystemContainer = createContainer();

        // Assert: Verify that the container fell back to the superclass implementation,
        // which uses the config resource to determine its position.
        assertThat(mCarHeadsUpNotificationSystemContainer.shouldShowHunOnBottom()).isTrue();
    }

    @Test
    public void inflateLayout_hunWindowNotPresent_showOnBottomIsTrue() {
        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.empty());
        TestableResources testableResources = mContext.getOrCreateTestableResources();
        testableResources.addOverride(R.bool.config_showHeadsUpNotificationOnBottom, true);
        mCarHeadsUpNotificationSystemContainer = createContainer();

        assertThat(mCarHeadsUpNotificationSystemContainer.shouldShowHunOnBottom()).isTrue();
    }

    @Test
    public void getAnimationHelper_hunWindowPresent_gravityBottom_returnsBottomHelper() {
        mLayoutParams.gravity = Gravity.BOTTOM;
        mCarHeadsUpNotificationSystemContainer = createContainer();

        assertThat(mCarHeadsUpNotificationSystemContainer.getAnimationHelper())
                .isInstanceOf(CarHeadsUpNotificationBottomAnimationHelper.class);
    }

    @Test
    public void getAnimationHelper_hunWindowPresent_gravityTop_returnsTopHelper() {
        mLayoutParams.gravity = Gravity.TOP;
        mCarHeadsUpNotificationSystemContainer = createContainer();

        assertThat(mCarHeadsUpNotificationSystemContainer.getAnimationHelper())
                .isInstanceOf(CarHeadsUpNotificationTopAnimationHelper.class);
    }

    @Test
    public void getAnimationHelper_hunWindowNotPresent_returnsBottomHelper() {
        SystemUiWindowProvider mockProvider = mock(SystemUiWindowProvider.class);
        when(mockProvider.getHunWindow()).thenReturn(Optional.empty());
        String bottomHelperClass = CarHeadsUpNotificationBottomAnimationHelper.class.getName();
        TestableResources testableResources = mContext.getOrCreateTestableResources();
        testableResources.addOverride(R.string.config_headsUpNotificationAnimationHelper,
                bottomHelperClass);

        mCarHeadsUpNotificationSystemContainer = createContainer(mockProvider);

        assertThat(mCarHeadsUpNotificationSystemContainer.getAnimationHelper())
                .isInstanceOf(CarHeadsUpNotificationBottomAnimationHelper.class);
    }

    @Test
    public void displayNotification_firstNotification_presentsContainer() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        mCarHeadsUpNotificationSystemContainer.displayNotification(mNotificationView,
                CarNotificationTypeItem.INBOX, false);
        verify(mHunWindow).show();
    }

    @Test
    public void removeNotification_lastNotification_dismissesContainer() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        mCarHeadsUpNotificationSystemContainer.displayNotification(mNotificationView,
                CarNotificationTypeItem.INBOX, false);
        mCarHeadsUpNotificationSystemContainer.removeNotification(mNotificationView);
        verify(mHunWindow).hide();
    }

    @Test
    public void removeNotification_nonLastNotification_doesNotDismissContainer() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        mCarHeadsUpNotificationSystemContainer.displayNotification(mNotificationView,
                CarNotificationTypeItem.INBOX, false);
        mCarHeadsUpNotificationSystemContainer.displayNotification(mNotificationView2,
                CarNotificationTypeItem.INBOX, false);
        reset(mHunWindow);

        mCarHeadsUpNotificationSystemContainer.removeNotification(mNotificationView);

        verify(mHunWindow, never()).hide();
    }

    @Test
    public void displayNotification_userFullySetupTrue_presentsContainer() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        mCarHeadsUpNotificationSystemContainer.displayNotification(mNotificationView,
                CarNotificationTypeItem.INBOX, false);
        verify(mHunWindow).show();
    }

    @Test
    public void displayNotification_userFullySetupFalse_doesNotPresentContainer() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        when(mCarDeviceProvisionedController.isCurrentUserFullySetup()).thenReturn(false);
        mCarHeadsUpNotificationSystemContainer.displayNotification(mNotificationView,
                CarNotificationTypeItem.INBOX, false);
        verify(mHunWindow, never()).show();
    }

    @Test
    public void displayNotification_overlayWindowStateShouldShowHUNFalse_doesNotPresentContainer() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        when(mOverlayViewGlobalStateController.shouldShowHUN()).thenReturn(false);
        mCarHeadsUpNotificationSystemContainer.displayNotification(mNotificationView,
                CarNotificationTypeItem.INBOX, false);
        verify(mHunWindow, never()).show();
    }

    @Test
    public void displayNotification_overlayWindowStateShouldShowHUNTrue_presentsContainer() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        mCarHeadsUpNotificationSystemContainer.displayNotification(mNotificationView,
                CarNotificationTypeItem.INBOX, false);
        verify(mHunWindow).show();
    }

    @Test
    public void presentContainer_hunWindowPresent_showIsCalled() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        mCarHeadsUpNotificationSystemContainer.presentContainer();

        verify(mHunWindow).show();
    }

    @Test
    public void dismissContainer_hunWindowPresent_hideIsCalled() {
        mCarHeadsUpNotificationSystemContainer = createContainer();
        mCarHeadsUpNotificationSystemContainer.dismissContainer();

        verify(mHunWindow).hide();
    }

    @Test
    public void presentContainer_hunWindowNotPresent_containerIsVisible() {
        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.empty());
        mCarHeadsUpNotificationSystemContainer = createContainer();

        mCarHeadsUpNotificationSystemContainer.presentContainer();

        assertThat(mCarHeadsUpNotificationSystemContainer.isVisible()).isTrue();
    }

    @Test
    public void dismissContainer_hunWindowNotPresent_containerIsInvisible() {
        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.empty());
        mCarHeadsUpNotificationSystemContainer = createContainer();
        mCarHeadsUpNotificationSystemContainer.presentContainer();

        mCarHeadsUpNotificationSystemContainer.dismissContainer();

        assertThat(mCarHeadsUpNotificationSystemContainer.isVisible()).isFalse();
    }

    @Test
    public void readinessListener_hunWindowBecomesAvailable_attachesOnMainExecutor() {
        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.empty());
        ArgumentCaptor<WindowReadyListener> captor =
                ArgumentCaptor.forClass(WindowReadyListener.class);

        mCarHeadsUpNotificationSystemContainer = createContainer();
        verify(mSystemUiWindowProvider).addReadinessListener(captor.capture());

        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.of(mHunWindow));

        // Trigger readiness listener from background thread
        captor.getValue().onReady();

        // Should not attach until main executor runs
        verify(mHunWindow, never()).setRootView(any(), any());

        // Run main executor tasks
        mExecutor.runAllReady();

        verify(mHunWindow).setRootView(any(), any());
    }

    @Test
    public void windowUpdateCallback_onBoundsChange_dispatchedOnMainExecutor() {
        ArgumentCaptor<WindowUpdateCallback> captor =
                ArgumentCaptor.forClass(WindowUpdateCallback.class);

        mCarHeadsUpNotificationSystemContainer = createContainer();
        verify(mHunWindow).addCallback(captor.capture());
        reset(mHunWindow);
        when(mHunWindow.getLayoutParams()).thenReturn(mLayoutParams);

        captor.getValue().onBoundsChange("hun_panel", new android.graphics.Rect(0, 0, 100, 100));

        verify(mHunWindow, never()).setRootView(any(), any());

        mExecutor.runAllReady();

        verify(mHunWindow).setRootView(any(), any());
    }

    @Test
    public void shouldShowHunOnBottom_dynamicallyChecksHunWindowGravity() {
        mLayoutParams.gravity = Gravity.TOP;
        mCarHeadsUpNotificationSystemContainer = createContainer();

        assertThat(mCarHeadsUpNotificationSystemContainer.shouldShowHunOnBottom()).isFalse();

        mLayoutParams.gravity = Gravity.BOTTOM;
        assertThat(mCarHeadsUpNotificationSystemContainer.shouldShowHunOnBottom()).isTrue();

        mLayoutParams.gravity = Gravity.TOP;
        assertThat(mCarHeadsUpNotificationSystemContainer.shouldShowHunOnBottom()).isFalse();
    }

    @Test
    public void onReadinessChange_transitionFromFallback_removesOldRootViewImmediate() {
        WindowManager mockWm = mock(WindowManager.class);
        mContext.addMockSystemService(WindowManager.class, mockWm);

        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.empty());
        ArgumentCaptor<SystemUiWindowProvider.WindowReadyListener> readinessCaptor =
                ArgumentCaptor.forClass(SystemUiWindowProvider.WindowReadyListener.class);

        mCarHeadsUpNotificationSystemContainer = createContainer();

        verify(mSystemUiWindowProvider).addReadinessListener(readinessCaptor.capture());

        View fallbackRootView = mCarHeadsUpNotificationSystemContainer.getHunRootView();
        ViewGroup parentView = new FrameLayout(mContext);
        parentView.addView(fallbackRootView);

        when(mSystemUiWindowProvider.getHunWindow()).thenReturn(Optional.of(mHunWindow));
        readinessCaptor.getValue().onReady();

        mExecutor.runAllReady();

        verify(mockWm).removeViewImmediate(fallbackRootView);
        verify(mHunWindow).setRootView(any(), any());
    }

    @Test
    public void onGravityChange_hunWindowPresent_doesNotCallWindowManagerRemoveViewImmediate() {
        WindowManager mockWm = mock(WindowManager.class);
        mContext.addMockSystemService(WindowManager.class, mockWm);

        mLayoutParams.gravity = Gravity.TOP;
        ArgumentCaptor<SystemUiWindow.WindowUpdateCallback> callbackCaptor =
                ArgumentCaptor.forClass(SystemUiWindow.WindowUpdateCallback.class);

        mCarHeadsUpNotificationSystemContainer = createContainer();

        verify(mHunWindow).addCallback(callbackCaptor.capture());

        mLayoutParams.gravity = Gravity.BOTTOM;
        callbackCaptor.getValue().onGravityChange("panelId", Gravity.BOTTOM);

        mExecutor.runAllReady();

        verify(mockWm, never()).removeViewImmediate(any());
        verify(mHunWindow, times(2)).setRootView(any(), any());
    }
}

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

package com.android.systemui.car.wm.scalableui.systemevents;

import static android.app.role.RoleManager.ROLE_HOME;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.role.RoleManager;
import android.car.Car;
import android.car.CarOccupantZoneManager;
import android.car.drivingstate.CarUxRestrictions;
import android.car.user.CarUserManager;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.os.UserHandle;
import android.os.UserManager;
import android.platform.test.annotations.DisableFlags;
import android.testing.TestableLooper;
import android.view.Display;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.car.scalableui.model.Event;
import com.android.car.scalableui.model.PanelType;
import com.android.car.scalableui.panel.Panel;
import com.android.car.scalableui.panel.PanelPool;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarDeviceProvisionedController;
import com.android.systemui.car.CarDeviceProvisionedListener;
import com.android.systemui.car.CarServiceProvider;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.Flags;
import com.android.systemui.car.display.DisplayStateHelper;
import com.android.systemui.car.flags.Flag;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.shared.R;
import com.android.systemui.car.uxre.CarUxRestrictionsUtil;
import com.android.systemui.car.wm.scalableui.EventDispatcher;
import com.android.systemui.car.wm.scalableui.panel.ScalableUiUserRepository;
import com.android.systemui.car.wm.scalableui.panel.TaskPanel;
import com.android.systemui.car.wm.scalableui.panel.panelupdates.PanelConfigReadStateMonitor;
import com.android.systemui.settings.DisplayTracker;
import com.android.systemui.settings.UserTracker;
import com.android.systemui.statusbar.policy.KeyguardStateController;

import dagger.Lazy;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;

import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class SystemEventHandlerTest extends CarSysuiTestCase {

    private static final int TEST_USER_ID = 10;
    private static final int TEST_DISPLAY_ID = 1;
    private static final int DRIVER_USER_ID = 10;
    private static final int PASSENGER_USER_ID = 11;
    private static final int LOCKED_USER_ID = 12;

    @Mock
    private UserManager mUserManager;
    @Mock
    private PackageManager mPackageManager;
    @Mock
    private CarServiceProvider mCarServiceProvider;
    @Mock
    private UserTracker mUserTracker;
    @Mock
    private DisplayTracker mDisplayTracker;
    @Mock
    private Lazy<DisplayStateHelper> mDisplayStateHelperLazy;
    @Mock
    private DisplayStateHelper mDisplayStateHelper;
    @Mock
    private KeyguardStateController mKeyguardStateController;
    @Mock
    private CarDeviceProvisionedController mCarDeviceProvisionedController;
    @Mock
    private Car mCar;
    @Mock
    private EventDispatcher mEventDispatcher;
    @Mock
    private FlagManager mFlagManager;
    @Mock
    private CarUserManager mCarUserManager;
    @Mock
    private CarOccupantZoneManager mCarOccupantZoneManager;
    @Mock
    private Display mDisplay;
    @Mock
    private CarUxRestrictionsUtil mCarUxRestrictionsUtil;
    @Mock
    private CarUxRestrictions mCarUxRestrictions;
    @Mock
    private RoleManager mRoleManager;
    @Mock
    private PanelConfigReadStateMonitor mPanelConfigReadStateMonitor;
    private ScalableUiUserRepository mScalableUiUserRepository;
    @Captor
    private ArgumentCaptor<CarUserManager.UserLifecycleListener> mUserLifecycleListenerCaptor;
    @Captor
    private ArgumentCaptor<KeyguardStateController.Callback> mKeyguardCallbackCaptor;
    @Captor
    private ArgumentCaptor<Event> mEventCaptor;
    @Captor
    private ArgumentCaptor<List<Event>> mEventsCaptor;
    @Captor
    private ArgumentCaptor<CarUxRestrictionsUtil.OnUxRestrictionsChangedListener>
            mUxrListenerCaptor;
    @Captor
    private ArgumentCaptor<DisplayStateHelper.Listener> mDisplayListenerCaptor;
    @Captor
    private ArgumentCaptor<UserTracker.Callback> mUserTrackerCallbackCaptor;
    @Captor
    private ArgumentCaptor<CarDeviceProvisionedListener> mCarDeviceProvisionedListenerCaptor;

    private SystemEventHandler mSystemEventHandler;
    private final Executor mBackgroundExecutor = Runnable::run;
    private final Executor mMainExecutor = Runnable::run;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        mScalableUiUserRepository = new ScalableUiUserRepository();

        when(mPackageManager.hasSystemFeature(
                PackageManager.FEATURE_CAR_SPLITSCREEN_MULTITASKING)).thenReturn(true);
        mContext.setMockPackageManager(mPackageManager);
        mContext.getOrCreateTestableResources().addOverride(
                R.bool.config_enableScalableUI, true);
        mContext = spy(mContext);
        doNothing().when(mContext).startActivityAsUser(any(Intent.class), any(UserHandle.class));
        when(mCarDeviceProvisionedController.isUserSetup(anyInt())).thenReturn(true);
        when(mDisplayStateHelperLazy.get()).thenReturn(mDisplayStateHelper);
        when(mUserTracker.getUserId()).thenReturn(TEST_USER_ID);
        when(mUserTracker.getUserHandle()).thenReturn(UserHandle.of(TEST_USER_ID));
        when(mUserManager.getVisibleUsers()).thenReturn(Set.of(UserHandle.of(TEST_USER_ID)));
        when(mUserManager.isUserUnlocked(any(UserHandle.class))).thenReturn(true);
        when(mUserManager.isUserUnlocked(anyInt())).thenReturn(true);
        doReturn(mMainExecutor).when(mContext).getMainExecutor();
        when(mDisplayTracker.getAllDisplays()).thenReturn(new Display[]{mDisplay});
        when(mDisplay.getDisplayId()).thenReturn(TEST_DISPLAY_ID);
        when(mCar.getCarManager(CarUserManager.class)).thenReturn(mCarUserManager);
        when(mCar.getCarManager(CarOccupantZoneManager.class)).thenReturn(mCarOccupantZoneManager);
        when(mCarOccupantZoneManager.getUserForDisplayId(anyInt()))
                .thenReturn(CarOccupantZoneManager.INVALID_USER_ID);
        when(mCarOccupantZoneManager.getUserForDisplayId(TEST_DISPLAY_ID)).thenReturn(TEST_USER_ID);
        when(mDisplayTracker.getDefaultDisplayId()).thenReturn(TEST_DISPLAY_ID);
        when(mCarUxRestrictionsUtil.getCurrentRestrictions()).thenReturn(mCarUxRestrictions);
        when(mContext.getSystemService(RoleManager.class)).thenReturn(mRoleManager);
        when(mFlagManager.isEnabled(Flag.ScalableUiNoSuwHome)).thenReturn(true);

        TaskPanel mockSuwPanel = Mockito.mock(TaskPanel.class);
        when(mockSuwPanel.isSetupPanel()).thenReturn(true);
        when(mockSuwPanel.isReady()).thenReturn(true);
        PanelPool.getInstance().setDelegate((id, type) -> mockSuwPanel);
        PanelPool.getInstance().getOrCreatePanel("suw_panel", PanelType.TASK);

        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = "com.android.car.setupwizard";
        resolveInfo.activityInfo.name = "com.android.car.setupwizard.WelcomeActivity";
        when(mPackageManager.queryIntentActivitiesAsUser(
                any(Intent.class), anyInt(), any(UserHandle.class)))
                .thenReturn(List.of(resolveInfo));

        mSystemEventHandler = new SystemEventHandler(
                mContext,
                mUserManager,
                mBackgroundExecutor,
                mCarServiceProvider,
                mUserTracker,
                mDisplayTracker,
                mDisplayStateHelperLazy,
                mKeyguardStateController,
                mCarDeviceProvisionedController,
                mEventDispatcher,
                mFlagManager,
                mCarUxRestrictionsUtil,
                mPanelConfigReadStateMonitor,
                mScalableUiUserRepository
        );
    }

    @Test
    public void start_addPanelConfigReadStateMonitor() {
        // Arrange
        when(mPanelConfigReadStateMonitor.isReady()).thenReturn(true);

        // Act
        mSystemEventHandler.start();

        // Assert
        verify(mPanelConfigReadStateMonitor).addListener(any());
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        assertThat(mEventCaptor.getValue().getId()).isEqualTo(
                SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
        assertThat(mScalableUiUserRepository.hasUserSwitched(TEST_USER_ID)).isTrue();
    }

    @Test
    public void registerUserEventListener_registersCarUserManagerListenerOnMainExecutor() {
        // Arrange
        mSystemEventHandler.start();

        // Act
        simulateCarServiceConnection();

        // Assert
        verify(mCarUserManager).addListener(
                eq(mMainExecutor), mUserLifecycleListenerCaptor.capture());
        verify(mCarUserManager, never()).addListener(eq(mBackgroundExecutor), any());
    }

    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void start_whenFlagDisabled_addsPanelConfigMonitor() {
        // Act
        mSystemEventHandler.start();

        // Assert
        verify(mPanelConfigReadStateMonitor).addListener(any());
    }

    @Test
    public void onReady_onSecondarySystemUI_whenSetupNotComplete_triggersSuwLaunch() {
        // Arrange
        when(mCarDeviceProvisionedController.isUserSetup(anyInt())).thenReturn(false);
        mScalableUiUserRepository.setUserSetupComplete(TEST_USER_ID, false);
        mSystemEventHandler = spy(mSystemEventHandler);
        doReturn(true).when(mSystemEventHandler).isSecondaryMUMDScalableUIEnabled();
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listenerCaptor.getValue().onReady();

        // Verify event dispatcher was called
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(SystemEventConstants.SYSTEM_ENTER_SUW_EVENT_ID);
    }

    @Test
    public void onPanelReady_whenSetupPanelReady_triggersSuwLaunch() {
        // Arrange
        PanelPool.getInstance().clearPanels();
        TaskPanel unreadySuwPanel = Mockito.mock(TaskPanel.class);
        when(unreadySuwPanel.isSetupPanel()).thenReturn(true);
        when(unreadySuwPanel.isReady()).thenReturn(false);
        PanelPool.getInstance().setDelegate((id, type) -> unreadySuwPanel);
        PanelPool.getInstance().getOrCreatePanel("suw_panel", PanelType.TASK);

        when(mCarDeviceProvisionedController.isUserSetup(anyInt())).thenReturn(false);
        mScalableUiUserRepository.setUserSetupComplete(TEST_USER_ID, false);
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        mSystemEventHandler.start();
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher);

        // Now panel becomes ready
        when(unreadySuwPanel.isReady()).thenReturn(true);

        // Act - notify panel ready via PanelPool
        PanelPool.getInstance().notifyPanelReady("suw_panel");
        TestableLooper.get(this).processAllMessages();

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(SystemEventConstants.SYSTEM_ENTER_SUW_EVENT_ID);
    }

    @Test
    public void handleSuwLaunch_whenIntentNotAvailable_doesNotSendEnterSuwEvent() {
        // Arrange
        when(mCarDeviceProvisionedController.isUserSetup(anyInt())).thenReturn(false);
        mScalableUiUserRepository.setUserSetupComplete(TEST_USER_ID, false);
        when(mPackageManager.queryIntentActivitiesAsUser(
                any(Intent.class), anyInt(), any(UserHandle.class)))
                .thenReturn(List.of());
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        // Act
        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher);
        listenerCaptor.getValue().onReady();

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void handleSuwLaunch_whenSuwPanelNotReady_delaysSuwLaunch() {
        // Arrange
        PanelPool.getInstance().clearPanels();
        TaskPanel unreadySuwPanel = Mockito.mock(TaskPanel.class);
        when(unreadySuwPanel.isSetupPanel()).thenReturn(true);
        when(unreadySuwPanel.isReady()).thenReturn(false);
        PanelPool.getInstance().setDelegate((id, type) -> unreadySuwPanel);
        PanelPool.getInstance().getOrCreatePanel("suw_panel", PanelType.TASK);

        when(mCarDeviceProvisionedController.isUserSetup(anyInt())).thenReturn(false);
        mScalableUiUserRepository.setUserSetupComplete(TEST_USER_ID, false);
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        // Act
        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher);
        listenerCaptor.getValue().onReady();

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void onUserUnlocked_sendsUserAuthenticatedEvent() {
        // Arrange
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarUserManager).addListener(any(), mUserLifecycleListenerCaptor.capture());
        CarUserManager.UserLifecycleListener listener = mUserLifecycleListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listener.onEvent(new CarUserManager.UserLifecycleEvent(
                CarUserManager.USER_LIFECYCLE_EVENT_TYPE_UNLOCKED, TEST_USER_ID));

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(
                SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
    }

    @Test
    public void onKeyguardHidden_sendsKeyguardHiddenAndUserAuthEvents() {
        // Arrange
        when(mUserManager.isUserUnlocked(any(UserHandle.class))).thenReturn(false);
        when(mKeyguardStateController.isShowing()).thenReturn(true);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mKeyguardStateController).addCallback(mKeyguardCallbackCaptor.capture());
        KeyguardStateController.Callback callback = mKeyguardCallbackCaptor.getValue();
        when(mUserManager.isUserUnlocked(any(UserHandle.class))).thenReturn(true);
        when(mUserManager.isUserUnlocked(anyInt())).thenReturn(true);
        doReturn(mMainExecutor).when(mContext).getMainExecutor();
        when(mKeyguardStateController.isShowing()).thenReturn(false);
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        callback.onKeyguardShowingChanged();

        // Assert
        verify(mEventDispatcher).executeEvents(mEventsCaptor.capture());
        List<Event> events = mEventsCaptor.getValue();
        assertThat(events.stream().anyMatch(event -> event.getId().equals(
                SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID))).isTrue();
        assertThat(events.stream().anyMatch(event -> event.getId().equals(
                SystemEventConstants.SYSTEM_KEYGUARD_HIDDEN_EVENT_ID))).isTrue();
    }

    @Test
    public void onKeyguardShown_sendsKeyguardShownEvent() {
        // Arrange
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mKeyguardStateController).addCallback(mKeyguardCallbackCaptor.capture());
        KeyguardStateController.Callback callback = mKeyguardCallbackCaptor.getValue();
        when(mKeyguardStateController.isShowing()).thenReturn(true);
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        callback.onKeyguardShowingChanged();

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(SystemEventConstants.SYSTEM_KEYGUARD_SHOWN_EVENT_ID);
    }

    @Test
    public void onUserSetupInProgress_sendsEnterSuwEvent() {
        // Arrange
        when(mCarDeviceProvisionedController.isUserSetup(anyInt())).thenReturn(false);
        when(mCarDeviceProvisionedController.isCurrentUserSetupInProgress()).thenReturn(true);
        mScalableUiUserRepository.setUserSetupComplete(TEST_USER_ID, false);

        // Act
        mSystemEventHandler.start();
        simulateCarServiceConnection();

        // Assert
        verify(mEventDispatcher, atLeastOnce()).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(SystemEventConstants.SYSTEM_ENTER_SUW_EVENT_ID);
    }

    @Test
    public void onUserSetupComplete_sendsExitSuwEvent() {
        // Arrange
        when(mCarDeviceProvisionedController.isCurrentUserSetupInProgress()).thenReturn(true);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarDeviceProvisionedController).addCallback(
                mCarDeviceProvisionedListenerCaptor.capture());
        CarDeviceProvisionedListener listener = mCarDeviceProvisionedListenerCaptor.getValue();
        when(mCarDeviceProvisionedController.isCurrentUserSetupInProgress()).thenReturn(false);
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listener.onUserSetupInProgressChanged();

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(SystemEventConstants.SYSTEM_EXIT_SUW_EVENT_ID);
    }

    @Test
    public void start_uxrRestricted_sendsUxrStateChangedEvent() {
        // Arrange
        when(mCarUxRestrictions.isRequiresDistractionOptimization()).thenReturn(true);

        // Act
        mSystemEventHandler.start();

        // Assert
        verify(mEventDispatcher, atLeastOnce()).executeEvent(mEventCaptor.capture());
        List<Event> events = mEventCaptor.getAllValues().stream().filter(
                event -> event.getId().equals(
                        SystemEventConstants.SYSTEM_UXR_STATE_CHANGED_EVENT_ID)).toList();
        assertThat(events.size()).isEqualTo(1);
        assertThat(events.getFirst().getTokens().get(
                SystemEventConstants.SYSTEM_UXR_RESTRICTED_TOKEN_ID)).isEqualTo("true");
    }

    @Test
    public void onUxRestrictionsChanged_restricted_sendsUxrStateChangedEvent() {
        // Arrange
        when(mCarUxRestrictions.isRequiresDistractionOptimization()).thenReturn(false);
        mSystemEventHandler.start();
        verify(mCarUxRestrictionsUtil).register(mUxrListenerCaptor.capture());
        CarUxRestrictionsUtil.OnUxRestrictionsChangedListener listener =
                mUxrListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        CarUxRestrictions newRestrictions = Mockito.mock(CarUxRestrictions.class);
        when(newRestrictions.isRequiresDistractionOptimization()).thenReturn(true);
        listener.onRestrictionsChanged(newRestrictions);

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(SystemEventConstants.SYSTEM_UXR_STATE_CHANGED_EVENT_ID);
        assertThat(event.getTokens().get(SystemEventConstants.SYSTEM_UXR_RESTRICTED_TOKEN_ID))
                .isEqualTo("true");
    }

    @Test
    public void onUxRestrictionsChanged_notRestricted_sendsUxrStateChangedEvent() {
        // Arrange
        when(mCarUxRestrictions.isRequiresDistractionOptimization()).thenReturn(true);
        mSystemEventHandler.start();
        verify(mCarUxRestrictionsUtil).register(mUxrListenerCaptor.capture());
        CarUxRestrictionsUtil.OnUxRestrictionsChangedListener listener =
                mUxrListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        CarUxRestrictions newRestrictions = Mockito.mock(CarUxRestrictions.class);
        when(newRestrictions.isRequiresDistractionOptimization()).thenReturn(false);
        listener.onRestrictionsChanged(newRestrictions);

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(SystemEventConstants.SYSTEM_UXR_STATE_CHANGED_EVENT_ID);
        assertThat(event.getTokens().get(SystemEventConstants.SYSTEM_UXR_RESTRICTED_TOKEN_ID))
                .isEqualTo("false");
    }

    @Test
    public void onUxRestrictionsChanged_sameState_doesNotSendEvent() {
        // Arrange
        when(mCarUxRestrictions.isRequiresDistractionOptimization()).thenReturn(true);
        mSystemEventHandler.start();
        verify(mCarUxRestrictionsUtil).register(mUxrListenerCaptor.capture());
        CarUxRestrictionsUtil.OnUxRestrictionsChangedListener listener =
                mUxrListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        CarUxRestrictions newRestrictions = Mockito.mock(CarUxRestrictions.class);
        when(newRestrictions.isRequiresDistractionOptimization()).thenReturn(true);
        listener.onRestrictionsChanged(newRestrictions);

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @After
    public void tearDown() {
        PanelPool.getInstance().clearPanels();
        PanelPool.getInstance().setDelegate(null);
    }

    @Test
    public void onConfigChanged_uiModeChanged_refreshesTheme() {
        Panel mockPanel = Mockito.mock(Panel.class);
        PanelPool.getInstance().setDelegate((id, type) -> mockPanel);
        PanelPool.getInstance().getOrCreatePanel("test_panel", PanelType.TASK);

        Configuration config = new Configuration();
        config.uiMode = Configuration.UI_MODE_NIGHT_YES;

        mSystemEventHandler.onConfigChanged(config);

        verify(mockPanel).refreshTheme();
    }

    @Test
    public void onConfigChanged_assetPathChanged_refreshesTheme() {
        Panel mockPanel = Mockito.mock(Panel.class);
        PanelPool.getInstance().setDelegate((id, type) -> mockPanel);
        PanelPool.getInstance().getOrCreatePanel("test_panel", PanelType.TASK);

        Configuration config = new Configuration();
        config.assetsSeq = 10;

        mSystemEventHandler.onConfigChanged(config);

        verify(mockPanel).refreshTheme();
    }

    @Test
    public void onConfigChanged_otherConfigChanged_doesNotRefreshTheme() {
        Panel mockPanel = Mockito.mock(Panel.class);
        PanelPool.getInstance().setDelegate((id, type) -> mockPanel);
        PanelPool.getInstance().getOrCreatePanel("test_panel", PanelType.TASK);

        Configuration config = new Configuration();
        config.orientation = Configuration.ORIENTATION_LANDSCAPE;

        mSystemEventHandler.onConfigChanged(config);

        verify(mockPanel, never()).refreshTheme();
    }


    @Test
    public void onReady_whenUserLocked_doesNotDispatchUserAuthEvent() {
        // Arrange
        when(mUserManager.isUserUnlocked(any(UserHandle.class))).thenReturn(false);
        when(mUserManager.isUserUnlocked(anyInt())).thenReturn(false);
        mScalableUiUserRepository.setUserReady(TEST_USER_ID, false);
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listenerCaptor.getValue().onReady();

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
        assertThat(mScalableUiUserRepository.hasUserSwitched(TEST_USER_ID)).isFalse();
    }

    // =========================================================================
    // 2. SUW Launch Idempotency
    // =========================================================================

    @Test
    public void handleSuwLaunch_whenSuwAlreadyLaunched_doesNotRedispatchSuwOrStartActivity() {
        // Arrange
        when(mCarDeviceProvisionedController.isUserSetup(TEST_USER_ID)).thenReturn(false);
        mScalableUiUserRepository.setUserSetupComplete(TEST_USER_ID, false);
        mScalableUiUserRepository.setSuwLaunched(TEST_USER_ID, true);
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher, mContext);

        // Act
        listenerCaptor.getValue().onReady();

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
        verify(mContext, never()).startActivityAsUser(any(Intent.class), any(UserHandle.class));
    }

    @Test
    public void handleSuwLaunch_idempotency_secondCallDoesNotReLaunch() {
        // Arrange
        when(mCarDeviceProvisionedController.isUserSetup(TEST_USER_ID)).thenReturn(false);
        mScalableUiUserRepository.setUserSetupComplete(TEST_USER_ID, false);
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher, mContext);

        // Act 1: First invocation launches SUW
        listenerCaptor.getValue().onReady();
        verify(mEventDispatcher, times(1)).executeEvent(any(Event.class));
        verify(mContext, times(1))
                .startActivityAsUser(any(Intent.class), eq(UserHandle.of(TEST_USER_ID)));
        assertThat(mScalableUiUserRepository.isSuwLaunched(TEST_USER_ID)).isTrue();

        Mockito.clearInvocations(mEventDispatcher, mContext);

        // Act 2: Second invocation should be ignored due to idempotency
        listenerCaptor.getValue().onReady();

        // Assert 2
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
        verify(mContext, never()).startActivityAsUser(any(Intent.class), any(UserHandle.class));
    }

    // =========================================================================
    // 3. SUW Flag Gating (Flag.ScalableUiNoSuwHome)
    // =========================================================================

    @Test
    public void handleSuwLaunch_whenScalableUiNoSuwHomeDisabled_doesNotDispatchEvents() {
        // Arrange
        when(mFlagManager.isEnabled(Flag.ScalableUiNoSuwHome)).thenReturn(false);
        when(mCarDeviceProvisionedController.isUserSetup(TEST_USER_ID)).thenReturn(false);
        mScalableUiUserRepository.setUserSetupComplete(TEST_USER_ID, false);
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher, mContext);

        // Act
        listenerCaptor.getValue().onReady();

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
        verify(mContext, never()).startActivityAsUser(any(Intent.class), any(UserHandle.class));
    }

    // =========================================================================
    // 4. Headless User 0 Isolation
    // =========================================================================

    @Test
    public void checkAndHandleUserUnlocked_systemUser_returnsFalseAndDoesNotSendEvent() {
        // Act
        boolean handled = mSystemEventHandler.checkAndHandleUserUnlocked(UserHandle.USER_SYSTEM);

        // Assert
        assertThat(handled).isFalse();
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void handleUserUnlocked_systemUser_doesNotDispatchEvents() {
        // Act
        mSystemEventHandler.handleUserUnlocked(UserHandle.SYSTEM);

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void onUserLifecycleEvent_systemUser_isIgnored() {
        // Arrange
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarUserManager).addListener(any(), mUserLifecycleListenerCaptor.capture());
        CarUserManager.UserLifecycleListener listener = mUserLifecycleListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listener.onEvent(new CarUserManager.UserLifecycleEvent(
                CarUserManager.USER_LIFECYCLE_EVENT_TYPE_VISIBLE, UserHandle.USER_SYSTEM));

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void updateUserSetupState_whenSystemUser_isIgnored() {
        // Arrange
        when(mUserTracker.getUserHandle()).thenReturn(UserHandle.SYSTEM);
        when(mUserTracker.getUserId()).thenReturn(UserHandle.USER_SYSTEM);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarDeviceProvisionedController).addCallback(
                mCarDeviceProvisionedListenerCaptor.capture());
        CarDeviceProvisionedListener listener = mCarDeviceProvisionedListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listener.onUserSetupChanged();

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    // =========================================================================
    // 5. Display Power State & Keyguard Multi-User HSUM Iteration
    // =========================================================================

    @Test
    public void onDisplayPowerStateChanged_screenOn_iteratesVisibleUsers_dispatchesEvents() {
        // Arrange
        int driverDisplayId = TEST_DISPLAY_ID;
        int passengerDisplayId = 2;
        int lockedDisplayId = 3;
        int systemDisplayId = 4;
        int unassignedDisplayId = 5;

        UserHandle driverUser = UserHandle.of(DRIVER_USER_ID);
        UserHandle passengerUser = UserHandle.of(PASSENGER_USER_ID);
        UserHandle lockedUser = UserHandle.of(LOCKED_USER_ID);

        when(mCarOccupantZoneManager.getUserForDisplayId(driverDisplayId))
                .thenReturn(DRIVER_USER_ID);
        when(mCarOccupantZoneManager.getUserForDisplayId(passengerDisplayId))
                .thenReturn(PASSENGER_USER_ID);
        when(mCarOccupantZoneManager.getUserForDisplayId(lockedDisplayId))
                .thenReturn(LOCKED_USER_ID);
        when(mCarOccupantZoneManager.getUserForDisplayId(systemDisplayId))
                .thenReturn(UserHandle.USER_SYSTEM);
        when(mCarOccupantZoneManager.getUserForDisplayId(unassignedDisplayId))
                .thenReturn(CarOccupantZoneManager.INVALID_USER_ID);

        when(mUserManager.isUserUnlocked(driverUser)).thenReturn(true);
        when(mUserManager.isUserUnlocked(DRIVER_USER_ID)).thenReturn(true);
        when(mUserManager.isUserUnlocked(passengerUser)).thenReturn(false);
        when(mUserManager.isUserUnlocked(PASSENGER_USER_ID)).thenReturn(false);
        // Passenger user is fast-unlocked via repository
        mScalableUiUserRepository.setUserReady(PASSENGER_USER_ID, true);
        when(mUserManager.isUserUnlocked(lockedUser)).thenReturn(false);
        when(mUserManager.isUserUnlocked(LOCKED_USER_ID)).thenReturn(false);

        when(mCarDeviceProvisionedController.isUserSetup(DRIVER_USER_ID)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetup(PASSENGER_USER_ID)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetup(LOCKED_USER_ID)).thenReturn(true);
        mScalableUiUserRepository.setUserSetupComplete(DRIVER_USER_ID, true);
        mScalableUiUserRepository.setUserSetupComplete(PASSENGER_USER_ID, true);
        mScalableUiUserRepository.setUserSetupComplete(LOCKED_USER_ID, true);

        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mDisplayStateHelper).addListener(mDisplayListenerCaptor.capture());
        DisplayStateHelper.Listener displayListener = mDisplayListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act 1: Driver display turns on -> should dispatch scoped event to driver display
        displayListener.onDisplayPowerStateChanged(driverDisplayId, true);

        // Assert 1
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId()).isEqualTo(
                SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
        assertThat(event.getApplicableDisplays()).containsExactly(driverDisplayId);
        assertThat(mScalableUiUserRepository.hasUserSwitched(DRIVER_USER_ID)).isTrue();

        Mockito.clearInvocations(mEventDispatcher);

        // Act 2: Passenger display (fast unlocked) turns on -> dispatch scoped event
        displayListener.onDisplayPowerStateChanged(passengerDisplayId, true);

        // Assert 2
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event passengerEvent = mEventCaptor.getValue();
        assertThat(passengerEvent.getId()).isEqualTo(
                SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
        assertThat(passengerEvent.getApplicableDisplays()).containsExactly(passengerDisplayId);
        assertThat(mScalableUiUserRepository.hasUserSwitched(PASSENGER_USER_ID)).isTrue();

        Mockito.clearInvocations(mEventDispatcher);

        // Act 3: Locked display turns on -> should NOT dispatch
        displayListener.onDisplayPowerStateChanged(lockedDisplayId, true);
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
        assertThat(mScalableUiUserRepository.hasUserSwitched(LOCKED_USER_ID)).isFalse();

        // Act 4: System user display turns on -> should NOT dispatch
        displayListener.onDisplayPowerStateChanged(systemDisplayId, true);
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));

        // Act 5: Unassigned non-default display turns on -> should NOT dispatch
        displayListener.onDisplayPowerStateChanged(unassignedDisplayId, true);
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void onDisplayPowerStateChanged_screenOff_doesNotDispatchEvents() {
        // Arrange
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mDisplayStateHelper).addListener(mDisplayListenerCaptor.capture());
        DisplayStateHelper.Listener displayListener = mDisplayListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        displayListener.onDisplayPowerStateChanged(TEST_DISPLAY_ID, false);

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void onDisplayPowerStateChanged_screenOn_whenKeyguardShowing_doesNotDispatchEvents() {
        // Arrange
        when(mKeyguardStateController.isShowing()).thenReturn(true);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mDisplayStateHelper).addListener(mDisplayListenerCaptor.capture());
        DisplayStateHelper.Listener displayListener = mDisplayListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        displayListener.onDisplayPowerStateChanged(TEST_DISPLAY_ID, true);

        // Assert
        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void onKeyguardHidden_iteratesVisibleUsers_dispatchesAuthEvents() {
        // Arrange
        UserHandle systemUser = UserHandle.SYSTEM;
        UserHandle driverUser = UserHandle.of(DRIVER_USER_ID);
        UserHandle passengerUser = UserHandle.of(PASSENGER_USER_ID);
        UserHandle lockedUser = UserHandle.of(LOCKED_USER_ID);

        when(mUserManager.getVisibleUsers()).thenReturn(
                Set.of(systemUser, driverUser, passengerUser, lockedUser));
        when(mUserManager.isUserUnlocked(driverUser)).thenReturn(true);
        when(mUserManager.isUserUnlocked(passengerUser)).thenReturn(true);
        when(mUserManager.isUserUnlocked(lockedUser)).thenReturn(false);
        when(mUserManager.isUserUnlocked(LOCKED_USER_ID)).thenReturn(false);

        when(mCarDeviceProvisionedController.isUserSetup(DRIVER_USER_ID)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetup(PASSENGER_USER_ID)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetup(LOCKED_USER_ID)).thenReturn(true);
        mScalableUiUserRepository.setUserSetupComplete(DRIVER_USER_ID, true);
        mScalableUiUserRepository.setUserSetupComplete(PASSENGER_USER_ID, true);
        mScalableUiUserRepository.setUserSetupComplete(LOCKED_USER_ID, true);

        when(mKeyguardStateController.isShowing()).thenReturn(true);
        mSystemEventHandler.start();
        verify(mKeyguardStateController).addCallback(mKeyguardCallbackCaptor.capture());
        KeyguardStateController.Callback callback = mKeyguardCallbackCaptor.getValue();

        when(mKeyguardStateController.isShowing()).thenReturn(false);
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        callback.onKeyguardShowingChanged();

        // Assert
        verify(mEventDispatcher).executeEvents(mEventsCaptor.capture());
        List<Event> events = mEventsCaptor.getValue();
        assertThat(events.stream().anyMatch(event -> event.getId().equals(
                SystemEventConstants.SYSTEM_KEYGUARD_HIDDEN_EVENT_ID))).isTrue();
        long authEventCount = events.stream().filter(event -> event.getId().equals(
                SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID)).count();
        assertThat(authEventCount).isEqualTo(2);
        assertThat(mScalableUiUserRepository.hasUserSwitched(DRIVER_USER_ID)).isTrue();
        assertThat(mScalableUiUserRepository.hasUserSwitched(PASSENGER_USER_ID)).isTrue();
        assertThat(mScalableUiUserRepository.hasUserSwitched(LOCKED_USER_ID)).isFalse();
    }

    // =========================================================================
    // 6. Flag-Disabled Fallback Verification
    // =========================================================================

    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void onDisplayPowerStateChanged_whenFlagDisabled_handlesSingleUser() {
        // Arrange
        when(mUserTracker.getUserId()).thenReturn(TEST_USER_ID);
        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(true);
        when(mUserManager.isUserUnlocked(TEST_USER_ID)).thenReturn(true);
        mSystemEventHandler.start();
        verify(mDisplayStateHelper).addListener(mDisplayListenerCaptor.capture());
        DisplayStateHelper.Listener displayListener = mDisplayListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        displayListener.onDisplayPowerStateChanged(TEST_DISPLAY_ID, true);

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId())
                .isEqualTo(SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
        assertThat(mScalableUiUserRepository.hasUserSwitched(TEST_USER_ID)).isTrue();
    }

    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void onKeyguardHidden_whenFlagDisabled_handlesSingleUser() {
        // Arrange
        when(mUserTracker.getUserId()).thenReturn(TEST_USER_ID);
        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(false);
        when(mUserManager.isUserUnlocked(TEST_USER_ID)).thenReturn(false);
        when(mKeyguardStateController.isShowing()).thenReturn(true);
        mSystemEventHandler.start();
        verify(mKeyguardStateController).addCallback(mKeyguardCallbackCaptor.capture());
        KeyguardStateController.Callback callback = mKeyguardCallbackCaptor.getValue();

        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(true);
        when(mUserManager.isUserUnlocked(TEST_USER_ID)).thenReturn(true);
        when(mKeyguardStateController.isShowing()).thenReturn(false);
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        callback.onKeyguardShowingChanged();

        // Assert
        verify(mEventDispatcher).executeEvents(mEventsCaptor.capture());
        List<Event> events = mEventsCaptor.getValue();
        assertThat(events.stream().anyMatch(event -> event.getId().equals(
                SystemEventConstants.SYSTEM_KEYGUARD_HIDDEN_EVENT_ID))).isTrue();
        assertThat(events.stream().anyMatch(event -> event.getId().equals(
                SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID))).isTrue();
        assertThat(mScalableUiUserRepository.hasUserSwitched(TEST_USER_ID)).isTrue();
    }

    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void onBeforeUserSwitching_whenFlagDisabled_dispatchesBeforeUserSwitchEvent() {
        // Arrange
        mSystemEventHandler.start();
        verify(mUserTracker).addCallback(
                mUserTrackerCallbackCaptor.capture(), eq(mBackgroundExecutor));
        UserTracker.Callback callback = mUserTrackerCallbackCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        callback.onBeforeUserSwitching(TEST_USER_ID + 1);

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId())
                .isEqualTo(SystemEventConstants.SYSTEM_BEFORE_USER_SWITCH_EVENT_ID);
    }

    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void onUserChanged_whenFlagDisabled_dispatchesUserSwitchCompleteEvent() {
        // Arrange
        mSystemEventHandler.start();
        verify(mUserTracker).addCallback(
                mUserTrackerCallbackCaptor.capture(), eq(mBackgroundExecutor));
        UserTracker.Callback callback = mUserTrackerCallbackCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        callback.onUserChanged(TEST_USER_ID, mContext);

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId())
                .isEqualTo(SystemEventConstants.SYSTEM_USER_SWITCH_COMPLETE_EVENT_ID);
    }

    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void onReady_whenFlagDisabled_onSecondaryUI_handlesSingleUser() {
        // Arrange
        mSystemEventHandler = spy(mSystemEventHandler);
        doReturn(true).when(mSystemEventHandler).isSecondaryMUMDScalableUIEnabled();
        when(mUserTracker.getUserId()).thenReturn(TEST_USER_ID);
        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listenerCaptor.getValue().onReady();

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId())
                .isEqualTo(SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
    }

    // =========================================================================
    // 7. Additional Lifecycle & SUW Edge Cases
    // =========================================================================

    @Test
    public void onUserLifecycleEvent_userSwitching_resetsUserStateAndSuwLaunched() {
        // Arrange
        mScalableUiUserRepository.setUserReady(TEST_USER_ID, true);
        mScalableUiUserRepository.setSuwLaunched(TEST_USER_ID, true);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarUserManager).addListener(any(), mUserLifecycleListenerCaptor.capture());
        CarUserManager.UserLifecycleListener listener = mUserLifecycleListenerCaptor.getValue();

        // Act
        listener.onEvent(new CarUserManager.UserLifecycleEvent(
                CarUserManager.USER_LIFECYCLE_EVENT_TYPE_SWITCHING, TEST_USER_ID));

        // Assert
        assertThat(mScalableUiUserRepository.isUserReady(TEST_USER_ID)).isFalse();
        assertThat(mScalableUiUserRepository.isSuwLaunched(TEST_USER_ID)).isFalse();
    }

    @Test
    public void onUserLifecycleEvent_userUnlocking_marksUserReadyAndSetupComplete() {
        // Arrange
        mScalableUiUserRepository.setUserReady(TEST_USER_ID, false);
        when(mCarDeviceProvisionedController.isUserSetup(TEST_USER_ID)).thenReturn(true);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarUserManager).addListener(any(), mUserLifecycleListenerCaptor.capture());
        CarUserManager.UserLifecycleListener listener = mUserLifecycleListenerCaptor.getValue();

        // Act
        listener.onEvent(new CarUserManager.UserLifecycleEvent(
                CarUserManager.USER_LIFECYCLE_EVENT_TYPE_UNLOCKING, TEST_USER_ID));

        // Assert
        assertThat(mScalableUiUserRepository.isUserReady(TEST_USER_ID)).isTrue();
        assertThat(mScalableUiUserRepository.isUserSetupComplete(TEST_USER_ID)).isTrue();
    }

    @Test
    public void onBeforeUserSwitching_clearsOldUserStateAndResetsSuwLaunched() {
        // Arrange
        int oldUser = TEST_USER_ID;
        int newUser = TEST_USER_ID + 1;
        mScalableUiUserRepository.setUserReady(oldUser, true);
        mScalableUiUserRepository.setSuwLaunched(newUser, true);

        mSystemEventHandler.start();
        verify(mUserTracker).addCallback(
                mUserTrackerCallbackCaptor.capture(), eq(mMainExecutor));
        UserTracker.Callback callback = mUserTrackerCallbackCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        callback.onBeforeUserSwitching(newUser);

        // Assert
        assertThat(mScalableUiUserRepository.isSuwLaunched(newUser)).isFalse();
        assertThat(mScalableUiUserRepository.isUserReady(oldUser)).isFalse();
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        assertThat(mEventCaptor.getValue().getId()).isEqualTo(
                SystemEventConstants.SYSTEM_BEFORE_USER_SWITCH_EVENT_ID);
    }

    @Test
    public void onUserChanged_whenUserUnlocked_dispatchesUserSwitchCompleteAndAuthEvents() {
        // Arrange
        when(mUserManager.isUserUnlocked(UserHandle.of(TEST_USER_ID))).thenReturn(true);
        when(mUserManager.isUserUnlocked(TEST_USER_ID)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetup(TEST_USER_ID)).thenReturn(true);
        mSystemEventHandler.start();
        verify(mUserTracker).addCallback(
                mUserTrackerCallbackCaptor.capture(), eq(mMainExecutor));
        UserTracker.Callback callback = mUserTrackerCallbackCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        callback.onUserChanged(TEST_USER_ID, mContext);

        // Assert
        verify(mEventDispatcher, times(2)).executeEvent(mEventCaptor.capture());
        List<Event> events = mEventCaptor.getAllValues();
        assertThat(events.get(0).getId()).isEqualTo(
                SystemEventConstants.SYSTEM_USER_SWITCH_COMPLETE_EVENT_ID);
        assertThat(events.get(1).getId()).isEqualTo(
                SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
    }

    @Test
    public void handleSuwLaunch_whenSetupCompleteButSetupInProgress_sendsSuwHomeResetIntent() {
        // Arrange
        when(mCarDeviceProvisionedController.isUserSetup(TEST_USER_ID)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetupInProgress(TEST_USER_ID))
                .thenReturn(true);
        when(mCarDeviceProvisionedController.isCurrentUserSetupInProgress()).thenReturn(true);
        ResolveInfo resolveInfo = new ResolveInfo();
        resolveInfo.activityInfo = new ActivityInfo();
        resolveInfo.activityInfo.packageName = "com.android.car.setupwizard";
        when(mPackageManager.resolveActivityAsUser(
                any(Intent.class), anyInt(), eq(TEST_USER_ID)))
                .thenReturn(resolveInfo);
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mContext);

        // Act
        listenerCaptor.getValue().onReady();

        // Assert
        ArgumentCaptor<Intent> intentCaptor = ArgumentCaptor.forClass(Intent.class);
        verify(mContext).startActivityAsUser(
                intentCaptor.capture(), eq(UserHandle.of(TEST_USER_ID)));
        Intent intent = intentCaptor.getValue();
        assertThat(intent.getAction()).isEqualTo(Intent.ACTION_MAIN);
        assertThat(intent.getCategories()).contains(Intent.CATEGORY_HOME);
        assertThat(intent.getPackage()).isEqualTo("com.android.car.setupwizard");
        assertThat((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0).isTrue();
    }

    @Test
    public void isUserSetupComplete_guestUser_returnsTrue() {
        // Arrange
        int guestUserId = 15;
        when(mUserManager.isGuestUser(guestUserId)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetup(guestUserId)).thenReturn(true);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarUserManager).addListener(any(), mUserLifecycleListenerCaptor.capture());
        CarUserManager.UserLifecycleListener listener = mUserLifecycleListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listener.onEvent(new CarUserManager.UserLifecycleEvent(
                CarUserManager.USER_LIFECYCLE_EVENT_TYPE_UNLOCKED, guestUserId));

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId())
                .isEqualTo(SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
    }

    private void simulateCarServiceConnection() {
        ArgumentCaptor<CarServiceProvider.CarServiceOnConnectedListener> listenerCaptor =
                ArgumentCaptor.forClass(CarServiceProvider.CarServiceOnConnectedListener.class);
        verify(mCarServiceProvider).addListener(listenerCaptor.capture());
        CarServiceProvider.CarServiceOnConnectedListener listener = listenerCaptor.getValue();
        listener.onConnected(mCar);
    }
    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void onUserLifecycleEvent_userVisible_whenFlagDisabledAndNoHomeRole_noSuwLaunch() {
        // Arrange
        when(mRoleManager.getRoleHoldersAsUser(ROLE_HOME, UserHandle.of(TEST_USER_ID)))
                .thenReturn(List.of());
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarUserManager).addListener(any(), mUserLifecycleListenerCaptor.capture());
        CarUserManager.UserLifecycleListener listener = mUserLifecycleListenerCaptor.getValue();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listener.onEvent(new CarUserManager.UserLifecycleEvent(
                CarUserManager.USER_LIFECYCLE_EVENT_TYPE_VISIBLE, TEST_USER_ID));

        // Assert
        verify(mEventDispatcher, never()).executeEvent(mEventCaptor.capture());
        verify(mContext, never()).startActivityAsUser(any(Intent.class), any(UserHandle.class));
    }

    @Test
    @DisableFlags(Flags.FLAG_SCALABLE_UI_USER_SWITCH_PANEL_RESET)
    public void onUserLifecycleEvent_userVisible_whenFlagDisabledAndHomeRolePresent_launchesSuw() {
        // Arrange
        when(mPanelConfigReadStateMonitor.isReady()).thenReturn(true);
        when(mRoleManager.getRoleHoldersAsUser(ROLE_HOME, UserHandle.of(TEST_USER_ID)))
                .thenReturn(List.of("com.android.car.launcher"));
        when(mCarDeviceProvisionedController.isUserSetup(TEST_USER_ID)).thenReturn(false);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarUserManager).addListener(any(), mUserLifecycleListenerCaptor.capture());
        CarUserManager.UserLifecycleListener listener = mUserLifecycleListenerCaptor.getValue();
        mScalableUiUserRepository.setSuwLaunched(TEST_USER_ID, false);
        Mockito.clearInvocations(mContext);

        // Act
        listener.onEvent(new CarUserManager.UserLifecycleEvent(
                CarUserManager.USER_LIFECYCLE_EVENT_TYPE_VISIBLE, TEST_USER_ID));

        // Assert
        verify(mContext).startActivityAsUser(any(Intent.class), eq(UserHandle.of(TEST_USER_ID)));
    }

    @Test
    public void onUserLifecycleEvent_userVisible_whenFlagEnabledAndHomeRoleAbsent_launchesSuw() {
        // Arrange
        when(mPanelConfigReadStateMonitor.isReady()).thenReturn(true);
        when(mRoleManager.getRoleHoldersAsUser(ROLE_HOME, UserHandle.of(TEST_USER_ID)))
                .thenReturn(List.of());
        when(mCarDeviceProvisionedController.isUserSetup(TEST_USER_ID)).thenReturn(false);
        when(mUserManager.isUserUnlocked(any(UserHandle.class))).thenReturn(false);
        when(mUserManager.isUserUnlocked(anyInt())).thenReturn(false);
        mSystemEventHandler.start();
        simulateCarServiceConnection();
        verify(mCarUserManager).addListener(any(), mUserLifecycleListenerCaptor.capture());
        CarUserManager.UserLifecycleListener listener = mUserLifecycleListenerCaptor.getValue();
        mScalableUiUserRepository.setSuwLaunched(TEST_USER_ID, false);
        Mockito.clearInvocations(mEventDispatcher);
        Mockito.clearInvocations(mContext);

        // Act
        listener.onEvent(new CarUserManager.UserLifecycleEvent(
                CarUserManager.USER_LIFECYCLE_EVENT_TYPE_VISIBLE, TEST_USER_ID));

        // Assert
        verify(mEventDispatcher).executeEvent(mEventCaptor.capture());
        assertThat(mEventCaptor.getValue().getId()).isEqualTo(
                SystemEventConstants.SYSTEM_ENTER_SUW_EVENT_ID);
        verify(mContext).startActivityAsUser(any(Intent.class), eq(UserHandle.of(TEST_USER_ID)));
    }
    @Test
    public void onReady_whenSecondaryMUMD_onlyHandlesCurrentProcessUser() {
        // Arrange
        int secondaryUserId = 11;
        when(mUserTracker.getUserId()).thenReturn(secondaryUserId);
        when(mUserTracker.getUserHandle()).thenReturn(UserHandle.of(secondaryUserId));
        when(mUserManager.getVisibleUsers()).thenReturn(Set.of(
                UserHandle.of(0), UserHandle.of(10), UserHandle.of(11)));
        when(mUserManager.isUserUnlocked(secondaryUserId)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetup(secondaryUserId)).thenReturn(true);
        doReturn(false).when(mPanelConfigReadStateMonitor).isReady();

        mSystemEventHandler = new SystemEventHandler(
                mContext,
                mUserManager,
                mBackgroundExecutor,
                mCarServiceProvider,
                mUserTracker,
                mDisplayTracker,
                mDisplayStateHelperLazy,
                mKeyguardStateController,
                mCarDeviceProvisionedController,
                mEventDispatcher,
                mFlagManager,
                mCarUxRestrictionsUtil,
                mPanelConfigReadStateMonitor,
                mScalableUiUserRepository
        ) {
            @Override
            boolean isSecondaryMUMDScalableUIEnabled() {
                return true;
            }
        };

        mSystemEventHandler.start();
        ArgumentCaptor<PanelConfigReadStateMonitor.Listener> listenerCaptor =
                ArgumentCaptor.forClass(PanelConfigReadStateMonitor.Listener.class);
        verify(mPanelConfigReadStateMonitor).addListener(listenerCaptor.capture());
        doReturn(true).when(mPanelConfigReadStateMonitor).isReady();
        Mockito.clearInvocations(mEventDispatcher);

        // Act
        listenerCaptor.getValue().onReady();

        // Assert: only secondaryUserId is authenticated, User 10 is not touched
        verify(mEventDispatcher, times(1)).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId())
                .isEqualTo(SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
        assertThat(mScalableUiUserRepository.hasUserSwitched(secondaryUserId)).isTrue();
        assertThat(mScalableUiUserRepository.hasUserSwitched(10)).isFalse();
    }

    @Test
    public void handleUserUnlocked_whenSecondaryMUMD_dispatchesEventForCurrentProcessUser() {
        // Arrange
        int secondaryUserId = 11;
        when(mUserTracker.getUserId()).thenReturn(secondaryUserId);
        when(mUserTracker.getUserHandle()).thenReturn(UserHandle.of(secondaryUserId));
        when(mUserManager.isUserUnlocked(secondaryUserId)).thenReturn(true);
        when(mCarDeviceProvisionedController.isUserSetup(secondaryUserId)).thenReturn(true);

        mSystemEventHandler = new SystemEventHandler(
                mContext,
                mUserManager,
                mBackgroundExecutor,
                mCarServiceProvider,
                mUserTracker,
                mDisplayTracker,
                mDisplayStateHelperLazy,
                mKeyguardStateController,
                mCarDeviceProvisionedController,
                mEventDispatcher,
                mFlagManager,
                mCarUxRestrictionsUtil,
                mPanelConfigReadStateMonitor,
                mScalableUiUserRepository
        ) {
            @Override
            boolean isSecondaryMUMDScalableUIEnabled() {
                return true;
            }
        };

        // Act
        mSystemEventHandler.handleUserUnlocked(UserHandle.of(secondaryUserId));

        // Assert: authentication event is dispatched for secondaryUserId
        verify(mEventDispatcher, times(1)).executeEvent(mEventCaptor.capture());
        Event event = mEventCaptor.getValue();
        assertThat(event.getId())
                .isEqualTo(SystemEventConstants.SYSTEM_USER_AUTHENTICATED_EVENT_ID);
        assertThat(mScalableUiUserRepository.hasUserSwitched(secondaryUserId)).isTrue();
    }
}

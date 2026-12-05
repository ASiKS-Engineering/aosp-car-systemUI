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

package com.android.systemui.car.input;

import static android.view.DisplayAdjustments.DEFAULT_DISPLAY_ADJUSTMENTS;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.car.Car;
import android.car.CarOccupantZoneManager;
import android.car.hardware.power.CarPowerManager;
import android.car.settings.CarSettings;
import android.content.Context;
import android.database.ContentObserver;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.testing.TestableLooper;
import android.util.ArraySet;
import android.util.Log;
import android.util.SparseArray;
import android.view.Display;
import android.view.DisplayAdjustments;
import android.view.InputEvent;
import android.view.InputEventReceiver;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarServiceProvider;
import com.android.systemui.car.CarServiceProvider.CarServiceOnConnectedListener;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.process.ProcessWrapper;
import com.android.systemui.user.domain.interactor.HeadlessSystemUserMode;
import com.android.systemui.util.settings.GlobalSettings;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper(setAsMainLooper = true)
@SmallTest
public class DisplayInputSinkControllerTest extends CarSysuiTestCase {
    private static final String TAG = DisplayInputSinkControllerTest.class.getSimpleName();

    private static final String EMPTY_SETTING_VALUE = "";

    @Mock
    private DisplayManager mDisplayManager;
    @Mock
    private UserManager mUserManager;
    @Mock
    private ProcessWrapper mProcessWrapper;
    @Mock
    private HeadlessSystemUserMode mHeadlessSystemUserMode;
    @Mock
    private GlobalSettings mGlobalSettings;
    @Mock
    private DisplayInputSink.OnInputEventListener mCallback;
    @Mock
    private CarServiceProvider mCarServiceProvider;
    @Mock
    private Car mCar;
    @Mock
    private CarPowerManager mCarPowerManager;
    @Mock
    private CarOccupantZoneManager mCarOccupantZoneManager;

    private DisplayInputSinkController mDisplayInputSinkController;
    private Handler mHandler;
    private final SparseArray<DisplayInputSink> mDisplayInputSinks = new SparseArray<>();
    private final ArraySet<Integer> mDisplayInputLockWindows = new ArraySet<>();
    private final ArraySet<String> mDisplayInputLockSetting = new ArraySet<>();
    private final SparseArray<Display> mPassengerDisplays = new SparseArray();
    @Mock
    private Display mPassengerDisplay1;
    private final int mPassengerDisplayId1 = 1001;
    private final String mPassengerDisplayUniqueId1 = "testUniqueId1001";
    @Mock
    private Display mPassengerDisplay2;
    private final int mPassengerDisplayId2 = 1002;
    private final String mPassengerDisplayUniqueId2 = "testUniqueId1002";

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        mHandler = new Handler(Looper.getMainLooper());
        mContext.addMockSystemService(DisplayManager.class, mDisplayManager);
        mDisplayInputSinkController =
                new TestDisplayInputSinkController(mContext, mHandler, mCarServiceProvider,
                        mUserManager, mProcessWrapper, mHeadlessSystemUserMode, mGlobalSettings,
                        mDisplayInputSinks, mDisplayInputLockWindows, mDisplayInputLockSetting,
                        mPassengerDisplays);
        writeDisplayInputLockSetting(EMPTY_SETTING_VALUE);
        doAnswer(invocation -> {
            CarServiceOnConnectedListener listener = invocation.getArgument(0);
            listener.onConnected(mCar);
            return null;
        }).when(mCarServiceProvider).addListener(any(CarServiceOnConnectedListener.class));
        doReturn(mCarPowerManager).when(mCar).getCarManager(CarPowerManager.class);
        doReturn(mCarOccupantZoneManager).when(mCar).getCarManager(CarOccupantZoneManager.class);
        when(mUserManager.isVisibleBackgroundFullUsersSupported()).thenReturn(true);
        // Initialize two displays as passenger displays.
        setUpDisplay(mPassengerDisplay1, mPassengerDisplayId1, mPassengerDisplayUniqueId1);
        setUpDisplay(mPassengerDisplay2, mPassengerDisplayId2, mPassengerDisplayUniqueId2);
    }

    @Test
    public void start_nonMUMDSystem_controllerNotStarted() {
        when(mProcessWrapper.isSystemUser()).thenReturn(true);
        when(mHeadlessSystemUserMode.isHeadlessSystemUserMode()).thenReturn(true);
        when(mUserManager.isVisibleBackgroundFullUsersSupported()).thenReturn(false);

        mDisplayInputSinkController.start();

        verify(mGlobalSettings, never())
                .registerContentObserverAsync(any(Uri.class), any(ContentObserver.class));
        verify(mDisplayManager, never()).registerDisplayListener(
                any(DisplayManager.DisplayListener.class),
                any());
    }

    @Test
    public void start_nonSystemUser_controllerNotStarted() {
        when(mProcessWrapper.isSystemUser()).thenReturn(false);
        when(mHeadlessSystemUserMode.isHeadlessSystemUserMode()).thenReturn(true);

        mDisplayInputSinkController.start();

        verify(mGlobalSettings, never())
                .registerContentObserverAsync(any(Uri.class), any(ContentObserver.class));
        verify(mDisplayManager, never()).registerDisplayListener(
                any(DisplayManager.DisplayListener.class),
                any());
    }

    @Test
    public void start_systemUser_controllerStarted() {
        when(mProcessWrapper.isSystemUser()).thenReturn(true);
        when(mHeadlessSystemUserMode.isHeadlessSystemUserMode()).thenReturn(true);

        mDisplayInputSinkController.start();

        verify(mGlobalSettings, times(1))
                .registerContentObserverAsync(any(Uri.class), any(ContentObserver.class));
        verify(mDisplayManager, times(1)).registerDisplayListener(
                any(DisplayManager.DisplayListener.class),
                any());
    }

    @Test
    public void mayStartDisplayInputLock_withValidDisplay_createsDisplayInputSink() {
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();

        mDisplayInputSinkController.mayStartDisplayInputLock(mPassengerDisplay1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
    }

    @Test
    public void mayStartDisplayInputLock_alreadyStarted_displayInputSinkRemainsSame() {
        addDisplayInputLock(mPassengerDisplay1);
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();

        mDisplayInputSinkController.mayStartDisplayInputLock(mPassengerDisplay1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
    }

    @Test
    public void mayStopDisplayInputLockLocked_inputLockStarted_removesDisplayInputSink() {
        addDisplayInputLock(mPassengerDisplay1);
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();

        mDisplayInputSinkController.mayStopDisplayInputLock(mPassengerDisplay1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
    }

    @Test
    public void mayStopDisplayInputLockLocked_inputLockNotStarted_doesNotStopDisplayInputLock() {
        addDisplayInputLock(mPassengerDisplay2);
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isTrue();

        mDisplayInputSinkController.mayStopDisplayInputLock(mPassengerDisplay1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isTrue();
    }

    @Test
    public void onDisplayAdded_withValidDisplay_callsStartDisplayInputLock() {
        when(mProcessWrapper.isSystemUser()).thenReturn(true);
        mDisplayInputSinkController.start();
        writeDisplayInputLockSetting(mPassengerDisplayUniqueId2);
        mDisplayInputLockSetting.add(mPassengerDisplayUniqueId2);

        mDisplayInputSinkController.mDisplayListener.onDisplayAdded(mPassengerDisplayId2);

        assertThat(isInputLockStarted(mPassengerDisplayId2)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId2)).isFalse();
    }

    @Test
    public void onDisplayAdded_withNonPassengerDisplay_doesNotCallStartDisplayInputLock() {
        int nonPassengerDisplayId = 999;
        String nonPassengerUniqueId = "testUniqueId999";
        mDisplayInputLockSetting.add(nonPassengerUniqueId);

        mDisplayInputSinkController.mDisplayListener.onDisplayAdded(nonPassengerDisplayId);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId2)).isFalse();
    }

    @Test
    public void onDisplayAdded_updatesDisplayInputLockFromCurrentSetting() {
        // Initially display 2 is not locked.
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isFalse();
        // In the settings, display 2 is set to be locked.
        writeDisplayInputLockSetting(mPassengerDisplayUniqueId2);

        // onDisplayAdded() updates display input locking from the current settings value.
        mDisplayInputSinkController.mDisplayListener.onDisplayAdded(mPassengerDisplayId2);

        assertThat(isInputLockStarted(mPassengerDisplayId2)).isTrue();
    }

    @Test
    public void onDisplayRemoved_inputLockStarted_callsStopDisplayInputLock() {
        when(mProcessWrapper.isSystemUser()).thenReturn(true);
        mDisplayInputSinkController.start();
        addDisplayInputLock(mPassengerDisplay1);
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();

        mDisplayInputSinkController.mDisplayListener.onDisplayRemoved(mPassengerDisplayId1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
    }

    @Test
    public void onDisplayChangedToTurnOff_onUnlockedDisplay_startsDisplayInputMonitor() {
        doReturn(Display.STATE_OFF).when(mPassengerDisplay1).getState();

        mDisplayInputSinkController.mDisplayListener.onDisplayChanged(mPassengerDisplayId1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isTrue();
    }

    @Test
    public void onDisplayChangedToTurnOff_onLockedDisplay_doesNotStartsDisplayInputLockOrMonitor() {
        addDisplayInputLock(mPassengerDisplay1);
        doReturn(Display.STATE_OFF).when(mPassengerDisplay1).getState();
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();

        mDisplayInputSinkController.mDisplayListener.onDisplayChanged(mPassengerDisplayId1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
        assertThat(mDisplayInputLockWindows.contains(mPassengerDisplayId1)).isTrue();
    }

    @Test
    public void onDisplayChangedToTurnOn_onUnlockedDisplay_stopsDisplayInputMonitor() {
        addDisplayInputMonitor(mPassengerDisplay1);
        doReturn(Display.STATE_ON).when(mPassengerDisplay1).getState();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isTrue();

        mDisplayInputSinkController.mDisplayListener.onDisplayChanged(mPassengerDisplayId1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
    }

    @Test
    public void onDisplayChangedToTurnOn_onLockedDisplay_doesNotStopDisplayInputLockOrMonitor() {
        addDisplayInputLock(mPassengerDisplay1);
        doReturn(Display.STATE_ON).when(mPassengerDisplay1).getState();
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();

        mDisplayInputSinkController.mDisplayListener.onDisplayChanged(mPassengerDisplayId1);

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
        assertThat(mDisplayInputLockWindows.contains(mPassengerDisplayId1)).isTrue();
    }

    @Test
    public void refreshDisplayInputLock_withValidSettingValue_callsStartDisplayInputLock() {
        writeDisplayInputLockSetting(mPassengerDisplayUniqueId1);

        mDisplayInputSinkController.refreshDisplayInputLockSetting();

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
    }

    @Test
    public void refreshDisplayInputLock_withInvalidSettingValue_doesNotCallStartDisplayInputLock() {
        String settingUniqueId = "invalidUniqueId";
        writeDisplayInputLockSetting(settingUniqueId);

        mDisplayInputSinkController.refreshDisplayInputLockSetting();

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId2)).isFalse();
    }

    @Test
    public void refreshDisplayInputLock_duplicateEntriesInSettingValue_onlyOneEntryIsValid() {
        writeDisplayInputLockSetting(
                mPassengerDisplayUniqueId1 + "," + mPassengerDisplayUniqueId1);

        mDisplayInputSinkController.refreshDisplayInputLockSetting();

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
    }

    @Test
    public void refreshDisplayInputLock_inputLockAlreadyStarted_doesNotCallStartDisplayInputLock() {
        addDisplayInputLock(mPassengerDisplay1);
        writeDisplayInputLockSetting(mPassengerDisplayUniqueId1);
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();

        mDisplayInputSinkController.refreshDisplayInputLockSetting();

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
    }

    @Test
    public void refreshDisplayInputLock_settingValueReplaced_stopsExistingLockAndStartsNewLock() {
        addDisplayInputLock(mPassengerDisplay1);
        writeDisplayInputLockSetting(mPassengerDisplayUniqueId2);
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();

        mDisplayInputSinkController.refreshDisplayInputLockSetting();

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId2)).isFalse();
    }

    @Test
    public void refreshDisplayInputLock_multiEntriesInSettingValue_startsDisplayInputLockForEach() {
        writeDisplayInputLockSetting(
                mPassengerDisplayUniqueId1 + "," + mPassengerDisplayUniqueId2);

        mDisplayInputSinkController.refreshDisplayInputLockSetting();

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isTrue();
        assertThat(isInputMonitorStarted(mPassengerDisplayId2)).isFalse();
    }

    @Test
    public void refreshDisplayInputLock_settingValueRemoved_stopsDisplayInputLockForEach() {
        addDisplayInputLock(mPassengerDisplay1);
        addDisplayInputLock(mPassengerDisplay2);
        writeDisplayInputLockSetting(EMPTY_SETTING_VALUE);
        assertThat(isInputLockStarted(mPassengerDisplayId1)).isTrue();
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isTrue();

        mDisplayInputSinkController.refreshDisplayInputLockSetting();

        assertThat(isInputLockStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId1)).isFalse();
        assertThat(isInputLockStarted(mPassengerDisplayId2)).isFalse();
        assertThat(isInputMonitorStarted(mPassengerDisplayId2)).isFalse();
    }

    @Test
    public void onInputEvent_inputEventReceived_callbackOnInputEvent() {
        DisplayInputSink displayInputSinks =
                createMockDisplayInputSink(mCallback);

        displayInputSinks.getInputEventReceiver().onInputEvent(mock(InputEvent.class));

        verify(mCallback).onInputEvent(any(InputEvent.class));
    }

    @Test
    public void displayInputMonitorCallback_triggers_notifyUserActivity() {
        when(mProcessWrapper.isSystemUser()).thenReturn(true);
        mDisplayInputSinkController.start();  // To setup CarPowerManager

        doReturn(Display.STATE_OFF).when(mPassengerDisplay1).getState();
        mDisplayInputSinkController.mDisplayListener.onDisplayChanged(mPassengerDisplayId1);

        DisplayInputSink inputSink = mDisplayInputSinks.get(mPassengerDisplayId1);
        assertThat(inputSink).isNotNull();

        MotionEvent event = obtainMotionEvent(MotionEvent.ACTION_DOWN, 0, 0, mPassengerDisplayId1);
        inputSink.getInputEventReceiver().onInputEvent(event);

        verify(mCarPowerManager, times(1)).notifyUserActivity(mPassengerDisplayId1);
    }

    @Test
    public void displayInputLockCallback_triggers_notifyUserActivity() {
        when(mProcessWrapper.isSystemUser()).thenReturn(true);
        writeDisplayInputLockSetting(mPassengerDisplayUniqueId2);
        mDisplayInputSinkController.start();  // To setup CarPowerManager and start the input lock.

        assertThat(isInputLockStarted(mPassengerDisplayId2)).isTrue();
        DisplayInputSink inputSink = mDisplayInputSinks.get(mPassengerDisplayId2);
        assertThat(inputSink).isNotNull();

        MotionEvent event = obtainMotionEvent(MotionEvent.ACTION_DOWN, 0, 0, mPassengerDisplayId2);
        inputSink.getInputEventReceiver().onInputEvent(event);

        verify(mCarPowerManager, times(1)).notifyUserActivity(mPassengerDisplayId2);
    }

    private MotionEvent obtainMotionEvent(int action, int x, int y, int displayId) {
        long eventTime = SystemClock.uptimeMillis();
        MotionEvent event = mock(MotionEvent.class);
        when(event.getAction()).thenReturn(action);
        when(event.getX()).thenReturn((float) x);
        when(event.getY()).thenReturn((float) y);
        when(event.getDisplayId()).thenReturn(displayId);
        when(event.getEventTime()).thenReturn(eventTime);
        return event;
    }

    private void writeDisplayInputLockSetting(@NonNull String value) {
        when(mGlobalSettings.getString(CarSettings.Global.DISPLAY_INPUT_LOCK)).thenReturn(value);
    }

    private void setUpDisplay(Display display, int displayId, String uniqueId) {
        DisplayAdjustments daj = DEFAULT_DISPLAY_ADJUSTMENTS;
        doReturn(display).when(mDisplayManager).getDisplay(displayId);
        doReturn(uniqueId).when(display).getUniqueId();
        doReturn(displayId).when(display).getDisplayId();
        doReturn(daj).when(display).getDisplayAdjustments();
        mPassengerDisplays.put(displayId, display);
    }

    private boolean isInputLockStarted(int displayId) {
        if (!mDisplayInputLockWindows.contains(displayId)) {
            Log.d(TAG, "isInputLockStarted: No DisplayInputLockWindow for display#" + displayId);
            return false;
        }
        if (!mDisplayInputSinks.contains(displayId)) {
            Log.d(TAG, "isInputLockStarted: No DisplayInputSink for display#" + displayId);
            return false;
        }
        return true;
    }

    private boolean isInputMonitorStarted(int displayId) {
        if (mDisplayInputLockWindows.contains(displayId)) {
            Log.d(TAG, "isInputMonitorStarted: InputLock started for display#" + displayId);
            return false;
        }
        if (!mDisplayInputSinks.contains(displayId)) {
            Log.d(TAG, "isInputMonitorStarted: No DisplayInputSink for display#" + displayId);
            return false;
        }
        return true;
    }

    private void addDisplayInputLock(Display display) {
        mDisplayInputLockSetting.add(display.getUniqueId());
        int displayId = display.getDisplayId();
        mDisplayInputLockWindows.add(displayId);
        DisplayInputSink displayInputSinks = createMockDisplayInputSink(mCallback);
        mDisplayInputSinks.put(displayId, displayInputSinks);
    }

    private void addDisplayInputMonitor(Display display) {
        int displayId = display.getDisplayId();
        DisplayInputSink displayInputSinks = createMockDisplayInputSink(mCallback);
        mDisplayInputSinks.put(displayId, displayInputSinks);
    }

    private static DisplayInputSink createMockDisplayInputSink(
            DisplayInputSink.OnInputEventListener callback) {
        DisplayInputSink sink = mock(DisplayInputSink.class);
        InputEventReceiver receiver = mock(InputEventReceiver.class);
        doAnswer(invocation -> {
            callback.onInputEvent(invocation.getArgument(0));
            return null;
        }).when(receiver).onInputEvent(any());
        when(sink.getInputEventReceiver()).thenReturn(receiver);
        return sink;
    }

    private static class TestDisplayInputSinkController extends DisplayInputSinkController {

        TestDisplayInputSinkController(Context context, Handler handler,
                CarServiceProvider carServiceProvider, UserManager userManager,
                ProcessWrapper processWrapper, HeadlessSystemUserMode headlessSystemUserMode,
                GlobalSettings globalSettings, SparseArray<DisplayInputSink> displayInputSinks,
                ArraySet<Integer> displayInputLockedDisplays,
                ArraySet<String> displayInputLockSetting,
                SparseArray<Display> passengerDisplays) {
            super(context, handler, carServiceProvider, userManager, processWrapper,
                    headlessSystemUserMode,
                    globalSettings, displayInputSinks, displayInputLockedDisplays,
                    displayInputLockSetting,
                    passengerDisplays);
        }

        @Override
        DisplayInputSink createDisplayInputSink(Display display,
                DisplayInputSink.OnInputEventListener callback) {
            return createMockDisplayInputSink(callback);
        }
    }
}

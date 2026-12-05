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

package com.android.systemui.car.globalgestures.base;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.testing.TestableLooper;
import android.view.Display;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.flags.Flag;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.settings.DisplayTracker;
import com.android.systemui.shared.system.InputMonitorCompat;
import com.android.systemui.util.concurrency.UiThreadContext;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.HashMap;
import java.util.Map;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class CarGestureRouterTest extends CarSysuiTestCase {

    private CarGestureRouter mRouter;

    @Mock
    private DisplayTracker mDisplayTracker;
    @Mock
    private FlagManager mFlagManager;
    @Mock
    private UiThreadContext mUiThreadContext;
    @Mock
    private InputMonitorCompat mInputMonitor;
    @Mock
    private CarGestureHandler mGestureHandler1;
    @Mock
    private CarGestureHandler mGestureHandler2;

    private Map<Integer, CarGestureHandler> mHandlers;
    private CarGestureRouter.InputMonitorBuilder mInputMonitorBuilder;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        mInputMonitorBuilder = (name, displayId, context) -> mInputMonitor;
        when(mFlagManager.isEnabled(Flag.GlobalGestures)).thenReturn(true);

        mHandlers = new HashMap<>();
        mHandlers.put(1, mGestureHandler1);
        mHandlers.put(2, mGestureHandler2);

        when(mDisplayTracker.getDefaultDisplayId()).thenReturn(Display.DEFAULT_DISPLAY);

        mRouter = new CarGestureRouter(mContext, mHandlers, mDisplayTracker, mFlagManager,
                mUiThreadContext, mInputMonitorBuilder);
    }

    @Test
    public void start_emptyHandlers_skipsMonitorInitialization() {
        CarGestureRouter emptyRouter = new CarGestureRouter(mContext, new HashMap<>(),
                mDisplayTracker, mFlagManager, mUiThreadContext, mInputMonitorBuilder);
        emptyRouter.start();

        verify(mDisplayTracker, never()).getDefaultDisplayId();
        verify(mInputMonitor, never()).getInputReceiver(any(), any(), any());
    }

    @Test
    public void start_withHandlers_initializesDisplayMonitor() {
        mRouter.start();

        verify(mDisplayTracker, times(1)).getDefaultDisplayId();
        verify(mInputMonitor).getInputReceiver(any(), any(), any());
    }
}

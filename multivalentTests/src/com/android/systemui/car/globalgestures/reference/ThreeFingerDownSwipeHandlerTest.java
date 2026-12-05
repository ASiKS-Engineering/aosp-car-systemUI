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

package com.android.systemui.car.globalgestures.reference;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.view.Display;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.car.scalableui.model.Event;
import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.wm.scalableui.EventDispatcher;
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants;
import com.android.systemui.settings.DisplayTracker;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@SmallTest
public class ThreeFingerDownSwipeHandlerTest extends CarSysuiTestCase {

    private ThreeFingerDownSwipeHandler mHandler;

    @Mock
    private EventDispatcher mEventDispatcher;
    @Mock
    private DisplayTracker mDisplayTracker;
    @Mock
    private Display mDisplay;

    private float mTouchSlop;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        mTouchSlop = ViewConfiguration.get(mContext).getScaledTouchSlop();

        when(mDisplayTracker.getAllDisplays()).thenReturn(new Display[]{mDisplay});
        when(mDisplay.getDisplayId()).thenReturn(Display.DEFAULT_DISPLAY);

        mHandler = new ThreeFingerDownSwipeHandler(mContext, mEventDispatcher, mDisplayTracker);
    }

    @Test
    public void onMotionEvent_1Pointer_ignored() {
        MotionEvent downEvent = createMotionEvent(MotionEvent.ACTION_DOWN, 1, 100, 100);
        MotionEvent moveEvent = createMotionEvent(MotionEvent.ACTION_MOVE, 1, 100, 300);

        assertThat(mHandler.onMotionEvent(downEvent)).isFalse();
        assertThat(mHandler.onMotionEvent(moveEvent)).isFalse();

        verify(mEventDispatcher, never()).executeEvent(any(Event.class));
    }

    @Test
    public void onMotionEvent_3Pointer_swipeDown_matchedAndDispatched() {
        // ACTION_POINTER_DOWN with 3 pointers triggers tracking
        MotionEvent pointerDownEvent = createMotionEvent(MotionEvent.ACTION_POINTER_DOWN,
                3, 100, 100);
        assertThat(mHandler.onMotionEvent(pointerDownEvent)).isFalse();

        // Move 3 pointers downward beyond threshold
        MotionEvent moveEvent = createMotionEvent(MotionEvent.ACTION_MOVE,
                3, 100, 100 + mTouchSlop + 200);
        assertThat(mHandler.onMotionEvent(moveEvent)).isTrue();

        // Verify Home Event is dispatched
        ArgumentCaptor<Event> eventCaptor = ArgumentCaptor.forClass(Event.class);
        verify(mEventDispatcher).executeEvent(eventCaptor.capture());

        Event capturedEvent = eventCaptor.getValue();
        assertThat(capturedEvent.getId()).isEqualTo(SystemEventConstants.SYSTEM_HOME_EVENT_ID);
    }

    private MotionEvent createMotionEvent(int action, int pointerCount, float x, float y) {
        MotionEvent.PointerProperties[] properties =
                new MotionEvent.PointerProperties[pointerCount];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[pointerCount];

        for (int i = 0; i < pointerCount; i++) {
            properties[i] = new MotionEvent.PointerProperties();
            properties[i].id = i;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = x;
            coords[i].y = y;
        }

        return MotionEvent.obtain(
                /* downTime= */ 0,
                /* eventTime= */ 0,
                action,
                pointerCount,
                properties,
                coords,
                /* metaState= */ 0,
                /* buttonState= */ 0,
                /* xPrecision= */ 0,
                /* yPrecision= */ 0,
                /* deviceId= */ 0,
                /* edgeFlags= */ 0,
                /* source= */ 0,
                /* flags= */ 0
        );
    }
}

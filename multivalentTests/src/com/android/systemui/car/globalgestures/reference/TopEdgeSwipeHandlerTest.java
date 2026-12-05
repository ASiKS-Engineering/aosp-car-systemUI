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

import android.view.MotionEvent;
import android.view.ViewConfiguration;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.notification.NotificationPanelViewController;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@SmallTest
public class TopEdgeSwipeHandlerTest extends CarSysuiTestCase {

    private TopEdgeSwipeHandler mHandler;

    @Mock
    private NotificationPanelViewController mNotificationPanelViewController;

    private float mTouchSlop;
    private float mEdgeThreshold;
    private float mSwipeMinDistance;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        mTouchSlop = ViewConfiguration.get(mContext).getScaledTouchSlop();
        mEdgeThreshold = mContext.getResources().getDimensionPixelSize(
                R.dimen.top_edge_swipe_threshold);
        mSwipeMinDistance = mContext.getResources().getDimensionPixelSize(
                R.dimen.top_edge_swipe_min_distance);

        mHandler = new TopEdgeSwipeHandler(mContext, mNotificationPanelViewController);
    }

    @Test
    public void onMotionEvent_downOutsideThreshold_ignored() {
        // Y coordinate is well below the top edge threshold
        MotionEvent downEvent = createMotionEvent(MotionEvent.ACTION_DOWN,
                1, 100, mEdgeThreshold + 100);

        assertThat(mHandler.onMotionEvent(downEvent)).isFalse();
        verify(mNotificationPanelViewController, never()).onDragOpenEvent(any());
    }

    @Test
    public void onMotionEvent_downInsideThreshold_preparesPanelListener() {
        // Y coordinate is inside the top edge threshold
        MotionEvent downEvent = createMotionEvent(MotionEvent.ACTION_DOWN,
                1, 100, mEdgeThreshold - 10);

        // Should return false to wait for ACTION_MOVE, but still pass DOWN to the listener
        assertThat(mHandler.onMotionEvent(downEvent)).isFalse();
        verify(mNotificationPanelViewController).onDragOpenEvent(downEvent);
    }

    @Test
    public void onMotionEvent_moveHorizontal_ignored() {
        float startY = mEdgeThreshold - 10;
        MotionEvent downEvent = createMotionEvent(MotionEvent.ACTION_DOWN, 1, 100, startY);
        mHandler.onMotionEvent(downEvent);

        // Move horizontally more than vertically
        MotionEvent moveEvent = createMotionEvent(MotionEvent.ACTION_MOVE,
                1, 300, startY + 5);

        assertThat(mHandler.onMotionEvent(moveEvent)).isFalse();
        // Listener should only have been called for the initial DOWN event
        verify(mNotificationPanelViewController, never()).onDragOpenEvent(moveEvent);
    }

    @Test
    public void onMotionEvent_swipeDown_interceptedAndPassedToPanel() {
        float startY = mEdgeThreshold - 10;
        MotionEvent downEvent = createMotionEvent(MotionEvent.ACTION_DOWN, 1, 100, startY);
        mHandler.onMotionEvent(downEvent);

        // Move vertically downward beyond touch slop and min distance
        float moveY = startY + Math.max(mTouchSlop, mSwipeMinDistance) + 50;
        MotionEvent moveEvent = createMotionEvent(MotionEvent.ACTION_MOVE, 1, 100, moveY);

        assertThat(mHandler.onMotionEvent(moveEvent)).isTrue();
        verify(mNotificationPanelViewController).onDragOpenEvent(moveEvent);
    }

    @Test
    public void onMotionEvent_multiPointer_ignored() {
        float startY = mEdgeThreshold - 10;
        MotionEvent downEvent = createMotionEvent(MotionEvent.ACTION_DOWN, 1, 100, startY);
        mHandler.onMotionEvent(downEvent);

        // Move downward but with 2 pointers
        float moveY = startY + Math.max(mTouchSlop, mSwipeMinDistance) + 50;
        MotionEvent moveEvent = createMotionEvent(MotionEvent.ACTION_MOVE, 2, 100, moveY);

        assertThat(mHandler.onMotionEvent(moveEvent)).isFalse();
    }

    @Test
    public void onMotionEvent_intercepted_routesSubsequentEvents() {
        float startY = mEdgeThreshold - 10;
        MotionEvent downEvent = createMotionEvent(MotionEvent.ACTION_DOWN, 1, 100, startY);
        mHandler.onMotionEvent(downEvent);

        // Move vertically downward to trigger intercept
        float moveY = startY + Math.max(mTouchSlop, mSwipeMinDistance) + 50;
        MotionEvent moveEvent = createMotionEvent(MotionEvent.ACTION_MOVE, 1, 100, moveY);
        mHandler.onMotionEvent(moveEvent);

        // Send a subsequent move event
        MotionEvent secondMoveEvent = createMotionEvent(MotionEvent.ACTION_MOVE,
                1, 100, moveY + 50);

        assertThat(mHandler.onMotionEvent(secondMoveEvent)).isTrue();
        verify(mNotificationPanelViewController).onDragOpenEvent(secondMoveEvent);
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

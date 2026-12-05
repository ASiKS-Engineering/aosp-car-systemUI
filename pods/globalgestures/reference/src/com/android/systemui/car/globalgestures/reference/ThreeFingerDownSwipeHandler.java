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

import android.content.Context;
import android.util.Log;
import android.view.Display;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import com.android.car.scalableui.model.Event;
import com.android.systemui.car.globalgestures.base.CarGestureHandler;
import com.android.systemui.car.wm.scalableui.EventDispatcher;
import com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants;
import com.android.systemui.settings.DisplayTracker;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import javax.inject.Inject;

/**
 * Custom gesture handler that detects a three-finger swipe down anywhere on the screen and sends
 * a home event.
 */
public class ThreeFingerDownSwipeHandler implements CarGestureHandler {
    private static final String TAG = ThreeFingerDownSwipeHandler.class.getSimpleName();

    private final float mSwipeMinDistance;
    private final float mTouchSlop;
    private final EventDispatcher mEventDispatcher;
    private final DisplayTracker mDisplayTracker;

    private float mDownY = 0;
    private boolean mIntercepted = false;
    private boolean mIsTracking = false;

    @Inject
    public ThreeFingerDownSwipeHandler(Context context,
            EventDispatcher eventDispatcher,
            DisplayTracker displayTracker) {
        mSwipeMinDistance = context.getResources().getDimensionPixelSize(
                R.dimen.three_finger_swipe_min_distance);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mEventDispatcher = eventDispatcher;
        mDisplayTracker = displayTracker;
    }

    @Override
    public boolean onMotionEvent(MotionEvent event) {

        if (mSwipeMinDistance <= 0) {
            return false;
        }

        int action = event.getActionMasked();

        switch (action) {
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() == 3) {
                    // Three fingers detected, start tracking
                    mDownY = getAverageY(event);
                    mIsTracking = true;
                    mIntercepted = false;
                } else if (event.getPointerCount() > 3) {
                    cancelTracking();
                }
                break;

            case MotionEvent.ACTION_MOVE:
                if (mIsTracking && event.getPointerCount() == 3 && !mIntercepted) {
                    float currentY = getAverageY(event);
                    float deltaY = currentY - mDownY;

                    if (deltaY > mTouchSlop) {
                        if (deltaY >= mSwipeMinDistance) {
                            mIntercepted = true;
                            executeAction();
                            return true;
                        }
                    }
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerCount() < 3) {
                    cancelTracking();
                }
                break;
        }

        return mIntercepted;
    }

    private void cancelTracking() {
        mIsTracking = false;
        mIntercepted = false;
    }

    private float getAverageY(MotionEvent event) {
        float sum = 0;
        int count = event.getPointerCount();
        for (int i = 0; i < count; i++) {
            sum += event.getY(i);
        }
        return sum / count;
    }

    private void executeAction() {
        Log.i(TAG, "Three-finger downward swipe gesture detected! Dispatching Home Event.");

        List<Integer> displayIds = Arrays.stream(mDisplayTracker.getAllDisplays())
                .map(Display::getDisplayId)
                .collect(Collectors.toList());

        Event homeEvent = new Event.Builder(SystemEventConstants.SYSTEM_HOME_EVENT_ID)
                .addApplicableDisplays(displayIds)
                .build();

        mEventDispatcher.executeEvent(homeEvent);
    }
}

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
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import com.android.systemui.car.globalgestures.base.CarGestureHandler;
import com.android.systemui.car.notification.NotificationPanelViewController;

import javax.inject.Inject;

/**
 * Custom gesture handler that detects a one-finger swipe starting near the top edge of the screen
 * to open the notification panel.
 */
public class TopEdgeSwipeHandler implements CarGestureHandler {
    private static final String TAG = TopEdgeSwipeHandler.class.getSimpleName();

    private final float mEdgeThreshold;
    private final float mSwipeMinDistance;
    private final float mTouchSlop;
    private final NotificationPanelViewController mNotificationPanelViewController;

    private float mDownX;
    private float mDownY;
    private boolean mIntercepted = false;

    @Inject
    public TopEdgeSwipeHandler(Context context,
            NotificationPanelViewController notificationPanelViewController) {
        mEdgeThreshold = context.getResources().getDimensionPixelSize(
                R.dimen.top_edge_swipe_threshold);
        mSwipeMinDistance = context.getResources().getDimensionPixelSize(
                R.dimen.top_edge_swipe_min_distance);
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mNotificationPanelViewController = notificationPanelViewController;
    }

    @Override
    public boolean onMotionEvent(MotionEvent event) {
        int action = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();

        if (mIntercepted) {
            // Route continuing touch events to the drag open touch listener
            executeAction(event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                mIntercepted = false;
            }
            return true;
        }

        if (mSwipeMinDistance <= 0) {
            return false;
        }

        if (mNotificationPanelViewController.isPanelExpanded()) {
            return false;
        }

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mDownX = x;
                mDownY = y;
                mIntercepted = false;
                // Only start tracking if the initial touch is within the specified edge margin
                if (y <= mEdgeThreshold) {
                    // Pass ACTION_DOWN to prepare the Panel's drag listener
                    executeAction(event);
                    return false; // Wait for ACTION_MOVE to confirm gesture before full intercept
                }
                break;

            case MotionEvent.ACTION_MOVE:
                if (event.getPointerCount() != 1) {
                    return false;
                }
                if (mDownY <= mEdgeThreshold && !mIntercepted) {
                    float deltaY = y - mDownY;
                    float deltaX = Math.abs(x - mDownX);
                    // Detect vertical swipe downwards
                    if (deltaY > mTouchSlop && deltaY > deltaX) {
                        if (deltaY >= mSwipeMinDistance) {
                            mIntercepted = true;
                            executeAction(event);
                            return true;
                        }
                    }
                }
                break;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mIntercepted = false;
                break;
        }

        return mIntercepted;
    }

    private void executeAction(MotionEvent event) {
        Log.i(TAG, "Top edge swipe gesture detected! Handing touch to Notification Panel.");

        mNotificationPanelViewController.onDragOpenEvent(event);
    }
}

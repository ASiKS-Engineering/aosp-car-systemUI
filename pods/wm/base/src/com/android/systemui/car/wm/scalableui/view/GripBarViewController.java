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
package com.android.systemui.car.wm.scalableui.view;

import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.EVENT_ID_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.FLINGTHRESHOLD_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.HANDLEPOSITION_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.ORIENTATION_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.SNAPTHRESHOLD_TAG;
import static com.android.systemui.car.wm.scalableui.systemevents.SystemEventConstants.PANEL_DRAG_DIRECTION_ID;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Trace;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.car.scalableui.model.BreakPoint;
import com.android.car.scalableui.model.Event;
import com.android.car.scalableui.model.KeyFrameEvent;
import com.android.car.scalableui.model.PanelControllerMetadata;
import com.android.car.scalableui.panel.DecorPanelController;
import com.android.systemui.car.wm.scalableui.EventDispatcher;
import com.android.systemui.car.wm.scalableui.panel.controller.DecorPanelViewMap;

import dagger.assisted.Assisted;
import dagger.assisted.AssistedFactory;
import dagger.assisted.AssistedInject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.inject.Provider;

/**
 * A Controller for the {@link GripBarBase}
 * <p>
 * Configuration for the GripBar is read from the controller metadata. The array should contain
 * values defining the behavior of the GripBar. The following keys in the configuration
 * array are used:
 * </p>
 * <ul>
 * <li>View provider name (String)</li>
 * <li>View class name (String)</li>
 * <li>Drag event ID (String)</li>
 * <li>Orientation (0 for vertical, 1 for horizontal) (Integer)</li>
 * <li>Snap threshold (Dimension)</li>
 * <li>Fling threshold (Dimension)</li>
 * <li>Breakpoint definition array (Integer)</li>
 * <li>Handle bar positioning</li>
 * </ul>
 */
public class GripBarViewController extends DecorPanelControllerBase implements
        GripBarBase.GripBarEventHandler {
    static final String DRAG_NO_CHANGE = "noChange";
    static final String DRAG_INCREASE = "increase";
    static final String DRAG_DECREASE = "decrease";

    private static final String TAG = GripBarViewController.class.getSimpleName();
    private final EventDispatcher mEventDispatcher;
    private final List<BreakPoint> mBreakPoints;
    private GripBarBase mGripBar;
    private boolean mIsHorizontal;
    private String mDragEventId;
    private String mHandlePosition;
    private float mSnapThreshold;
    private float mFlingThreshold = -1f;
    private float mDragStart;
    private float mLastDispatchedProgress = -1;

    private final GestureDetector mGestureDetector;
    private final GestureDetector.SimpleOnGestureListener mGestureListener =
            new GestureDetector.SimpleOnGestureListener() {

                @Override
                public boolean onSingleTapUp(@NonNull MotionEvent e) {
                    logIfDebuggable(() -> "onclick " + e);

                    float value = mIsHorizontal ? e.getRawX() : e.getRawY();
                    int closestIndex = findClosestBreakPointIndex(value);
                    int nextBreakPoint = (closestIndex + 1) % mBreakPoints.size();

                    Event event = new Event.Builder(mBreakPoints.get(nextBreakPoint).getEventId())
                            .setPanelId(mPanelId)
                            .build();
                    dispatchEvent(event);

                    return true;
                }

                @Override
                public boolean onScroll(@Nullable MotionEvent e1, @NonNull MotionEvent e2,
                        float distanceX, float distanceY) {
                    float value = mIsHorizontal ? e2.getRawX() : e2.getRawY();
                    BreakPoint closest = findClosestBreakPoint(value);
                    value = getSnapValue(value, closest);
                    float min = mBreakPoints.getFirst().getPoint();
                    float max = mBreakPoints.getLast().getPoint();
                    float progress = (value - min) / (max - min);
                    if (progress < 0 || progress > 1) {
                        progress = progress < 0 ? 0 : 1;
                    }

                    dispatchDragEvent(progress, value);

                    return true;
                }

                @Override
                public boolean onFling(@Nullable MotionEvent e1, @NonNull MotionEvent e2,
                        float velocityX, float velocityY) {
                    float velocity = mIsHorizontal ? velocityX : velocityY;
                    if (mFlingThreshold < 0 || Math.abs(velocity) < mFlingThreshold) {
                        logIfDebuggable(() -> "onFling did not meet threshold velocity="
                                + velocity);
                        return false;
                    }
                    logIfDebuggable(() -> "onFling velocity=" + velocity);
                    float value = mIsHorizontal ? e2.getRawX() : e2.getRawY();
                    BreakPoint closest = findClosestBreakPointInDirection(value, velocity > 0);
                    dispatchDragEndEvent(value, closest);
                    return true;
                }
            };

    @AssistedInject
    public GripBarViewController(@Assisted String panelId,
            @Assisted PanelControllerMetadata metadata,
            @DecorPanelViewMap Map<Class<?>, Provider<View>> decorPanelViewMap,
            @NonNull EventDispatcher eventDispatcher, Context context) {
        super(panelId, metadata, decorPanelViewMap);
        mEventDispatcher = eventDispatcher;
        mBreakPoints = new ArrayList<>();

        mGestureDetector = new GestureDetector(context, mGestureListener);
        mGestureDetector.setIsLongpressEnabled(false);

        init(metadata);
    }

    @AssistedFactory
    public interface Factory extends DecorPanelController.Factory<GripBarViewController> {
        /** Create an instance of GripBarViewController with the provided PanelControllerMetadata */
        GripBarViewController create(String panelId, PanelControllerMetadata metadata);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    @Nullable
    public View getView() {
        View view = super.getView();
        if (view instanceof GripBarBase gripBar) {
            mGripBar = gripBar;
        } else {
            throw new RuntimeException("GripBarViewController must have a GripBarBase view");
        }
        mGripBar.addGripBarEventHandlers(this);
        mGripBar.setHandlePosition(mIsHorizontal, mHandlePosition);
        return mGripBar;
    }

    private void init(PanelControllerMetadata metadata) {
        mDragEventId = metadata.getStringConfiguration(EVENT_ID_TAG);
        mIsHorizontal = Integer.parseInt(
                metadata.getStringConfiguration(ORIENTATION_TAG)) == 1;
        mHandlePosition = metadata.getStringConfiguration(HANDLEPOSITION_TAG);
        mSnapThreshold = Integer.parseInt(
                metadata.getStringConfiguration(SNAPTHRESHOLD_TAG));
        String flingThresholdString = metadata.getStringConfiguration(FLINGTHRESHOLD_TAG);
        if (flingThresholdString != null) {
            mFlingThreshold = Integer.parseInt(flingThresholdString);
        }
        mBreakPoints.clear();
        mBreakPoints.addAll(metadata.getBreakPoints());
        if (mBreakPoints.size() < 2) {
            throw new RuntimeException("Invalid breakpoints: " + mBreakPoints.size());
        }
        logIfDebuggable(() -> "Parse array: " + this);
    }

    private void dispatchEvent(Event event) {
        mEventDispatcher.executeEvent(event);
    }

    private float getDistance(BreakPoint breakPoint, float value) {
        return Math.abs(value - breakPoint.getPoint());
    }

    private BreakPoint findClosestBreakPoint(float value) {
        return mBreakPoints.get(findClosestBreakPointIndex(value));
    }

    private int findClosestBreakPointIndex(float value) {
        int closestIdx = 0;
        float minDistance = Float.MAX_VALUE;
        for (int i = 0; i < mBreakPoints.size(); i++) {
            float distance = getDistance(mBreakPoints.get(i), value);
            if (distance < minDistance) {
                minDistance = distance;
                closestIdx = i;
            }
        }
        return closestIdx;
    }

    private BreakPoint findClosestBreakPointInDirection(float value, boolean positiveDirection) {
        BreakPoint closest = null;
        float minDistance = Float.MAX_VALUE;
        for (BreakPoint breakPoint : mBreakPoints) {
            float distance = getDistance(breakPoint, value);
            if (distance < minDistance && (positiveDirection ^ (breakPoint.getPoint() < value))) {
                minDistance = distance;
                closest = breakPoint;
            }
        }
        if (closest == null) {
            // fallback to actual closest
            closest = findClosestBreakPoint(value);
        }
        return closest;
    }

    private float getSnapValue(float rawValue, BreakPoint closest) {
        float closestDistance = getDistance(closest, rawValue);
        if (closestDistance < mSnapThreshold) {
            return closest.getPoint();
        }
        return rawValue;
    }

    @Override
    public void onTouch(MotionEvent event) {
        Trace.beginSection("GripBar#onTouch " + MotionEvent.actionToString(event.getAction()));

        // Capture the start position immediately on DOWN
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            mDragStart = mIsHorizontal ? event.getRawX() : event.getRawY();
        }

        boolean consumed = mGestureDetector.onTouchEvent(event);
        if (consumed) {
            Trace.endSection();
            return;
        }

        if (event.getAction() != MotionEvent.ACTION_CANCEL
                && event.getAction() != MotionEvent.ACTION_UP) {
            Trace.endSection();
            return;
        }

        float value = mIsHorizontal ? event.getRawX() : event.getRawY();
        BreakPoint closest = findClosestBreakPoint(value);
        value = getSnapValue(value, closest);
        dispatchDragEndEvent(value, closest);
        Trace.endSection();
    }

    /**
     * Dispatches an event indicating an ongoing drag.
     * @param progress The progress of drag between 0 and 1. This value indicates the progress of
     *                 drag between two adjacent breakpionts.*
     * @param value The drag value in pixels
     */
    private void dispatchDragEvent(float progress, float value) {
        if (progress == mLastDispatchedProgress) {
            // don't dispatch multiple events from same progress
            return;
        }

        Event keyFrameEvent = new KeyFrameEvent.Builder(mDragEventId, progress)
                .setPanelId(mPanelId)
                .addToken(PANEL_DRAG_DIRECTION_ID, getDragDirection(value))
                .build();
        dispatchEvent(keyFrameEvent);

        mLastDispatchedProgress = progress;
    }

    /**
     * Dispatches an event indicating the end of drag.
     * @param value The drag value in pixels
     * @param breakPoint The breakpoint the drag should end on.
     */
    private void dispatchDragEndEvent(float value, BreakPoint breakPoint) {
        dispatchEvent(new Event.Builder(breakPoint.getEventId())
                .addToken(PANEL_DRAG_DIRECTION_ID, getDragDirection(value))
                .setPanelId(mPanelId)
                .build());
    }

    /**
     * Specifies the direction of the drag.
     * @param value The drag value
     * @return The token value to be used for the <code>direction</code> key.
     */
    private String getDragDirection(float value) {
        if (value < mDragStart) {
            return DRAG_DECREASE;
        } else if (value > mDragStart) {
            return DRAG_INCREASE;
        } else {
            return DRAG_NO_CHANGE;
        }
    }

    @Override
    public String toString() {
        String breakpointsString = mBreakPoints.stream()
                .map(Object::toString)
                .collect(Collectors.joining(", ", "[", "]"));

        return "GripBarViewProvider {"
                + "mPanelId=" + mPanelId
                + ", mGripBar=" + mGripBar
                + ", mIsHorizontal=" + mIsHorizontal
                + ", mDragEventId='" + mDragEventId + '\''
                + ", mSnapThreshold=" + mSnapThreshold
                + ", mFlingThreshold=" + mFlingThreshold
                + ", mBreakPoints=" + breakpointsString + '}';
    }
}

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

import android.content.Context;
import android.os.Build;
import android.util.Log;
import android.view.InputEvent;
import android.view.MotionEvent;

import androidx.annotation.VisibleForTesting;

import com.android.systemui.CoreStartable;
import com.android.systemui.car.flags.Flag;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.settings.DisplayTracker;
import com.android.systemui.shared.system.InputChannelCompat;
import com.android.systemui.shared.system.InputMonitorCompat;
import com.android.systemui.util.concurrency.BackPanelUiThread;
import com.android.systemui.util.concurrency.UiThreadContext;

import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.inject.Inject;

/**
 * Core startable router that monitors screen gestures on the default display and forwards
 * them to registered custom {@link CarGestureHandler}s.
 */
@SysUISingleton
public class CarGestureRouter implements CoreStartable {
    private static final String TAG = CarGestureRouter.class.getSimpleName();
    private static final boolean DEBUG = Build.IS_DEBUGGABLE;
    private static final String MONITOR_TAG = "car-systemui-global-gestures";

    private final Context mContext;
    private final List<CarGestureHandler> mGestureHandlers;
    private final DisplayTracker mDisplayTracker;
    private final FlagManager mFlagManager;
    private final UiThreadContext mUiThreadContext;
    private final InputMonitorBuilder mInputMonitorBuilder;

    private InputMonitorCompat mInputMonitor;
    private InputChannelCompat.InputEventReceiver mInputReceiver;
    private CarGestureHandler mActiveHandler = null;

    @Inject
    public CarGestureRouter(Context context, Map<Integer, CarGestureHandler> gestureHandlers,
            DisplayTracker displayTracker,
            FlagManager flagManager,
            @BackPanelUiThread UiThreadContext uiThreadContext) {
        this(context, gestureHandlers, displayTracker, flagManager, uiThreadContext,
                InputMonitorCompat::new);
    }

    @VisibleForTesting
    CarGestureRouter(Context context, Map<Integer, CarGestureHandler> gestureHandlers,
             DisplayTracker displayTracker,
             FlagManager flagManager,
             UiThreadContext uiThreadContext,
             InputMonitorBuilder inputMonitorBuilder) {
        mContext = context;
        // Gesture handler map uses GesturePriority integer key - sort the handler map into a list
        // in ascending order by key
        mGestureHandlers = gestureHandlers.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .collect(Collectors.toList());
        mDisplayTracker = displayTracker;
        mFlagManager = flagManager;
        mUiThreadContext = uiThreadContext;
        mInputMonitorBuilder = inputMonitorBuilder;
    }


    @Override
    public void start() {
        if (!mFlagManager.isEnabled(Flag.GlobalGestures)) {
            return;
        }

        if (mGestureHandlers.isEmpty()) {
            Log.i(TAG, "No custom gesture handlers registered. Skipping initialization.");
            return;
        }

        int displayId = mDisplayTracker.getDefaultDisplayId();
        Log.i(TAG, "Initializing CarGestureRouter with " + mGestureHandlers.size()
                + " handlers on display " + displayId);

        mInputMonitor = mInputMonitorBuilder.build(MONITOR_TAG, displayId, mContext);
        mInputReceiver = mInputMonitor.getInputReceiver(
                mUiThreadContext.getLooper(),
                mUiThreadContext.getChoreographer(),
                this::onInputEvent
        );
    }

    private void onInputEvent(InputEvent event) {
        if (!(event instanceof MotionEvent motionEvent)) {
            return;
        }

        int action = motionEvent.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            mActiveHandler = null;
        }

        if (mActiveHandler != null) {
            // A handler has already intercepted this gesture sequence. Keep feeding it.
            mActiveHandler.onMotionEvent(motionEvent);
        } else {
            // Query handlers to see if one wants to intercept the gesture.
            for (CarGestureHandler handler : mGestureHandlers) {
                boolean handled = false;
                try {
                    handled = handler.onMotionEvent(motionEvent);
                } catch (Exception e) {
                    Log.e(TAG, "Exception generated by handler "
                            + handler.getClass().getSimpleName(), e);
                }
                if (handled) {
                    mActiveHandler = handler;
                    mInputMonitor.pilferPointers();
                    if (DEBUG) {
                        Log.d(TAG, "Gesture intercepted by " + handler.getClass().getSimpleName());
                    }
                    break;
                }
            }
        }

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            mActiveHandler = null;
        }
    }

    @Override
    public void dump(PrintWriter pw, String[] args) {
        pw.println("CarGestureRouter State:");
        pw.println("  Registered Handlers: " + mGestureHandlers.size());
        for (CarGestureHandler handler : mGestureHandlers) {
            pw.println("    - " + handler.getClass().getName());
        }
        pw.println("Active Handler: "
                + (mActiveHandler != null ? mActiveHandler.getClass().getSimpleName() : "None"));
    }

    interface InputMonitorBuilder {
        InputMonitorCompat build(String name, int displayId, Context context);
    }
}

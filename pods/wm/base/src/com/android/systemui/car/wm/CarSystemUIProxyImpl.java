/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.systemui.car.wm;

import static android.app.WindowConfiguration.WINDOWING_MODE_MULTI_WINDOW;

import android.app.ActivityManager;
import android.app.ActivityTaskManager;
import android.car.Car;
import android.car.CarOccupantZoneManager;
import android.car.app.CarActivityManager;
import android.car.app.CarSystemUIProxy;
import android.car.app.CarTaskViewClient;
import android.car.app.CarTaskViewHost;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Binder;
import android.os.Process;
import android.util.ArraySet;
import android.util.Slog;
import android.view.Display;
import android.window.DisplayAreaInfo;
import android.window.WindowContainerTransaction;

import androidx.annotation.NonNull;

import com.android.systemui.Dumpable;
import com.android.systemui.car.CarServiceProvider;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.wm.scalableui.ScalableUIUtils;
import com.android.systemui.car.wm.taskview.RemoteCarTaskViewServerImpl;
import com.android.systemui.dump.DumpManager;
import com.android.wm.shell.RootTaskDisplayAreaOrganizer;
import com.android.wm.shell.ShellTaskOrganizer;
import com.android.wm.shell.automotive.AutoTaskStackController;
import com.android.wm.shell.common.ShellExecutor;
import com.android.wm.shell.common.SyncTransactionQueue;
import com.android.wm.shell.dagger.WMSingleton;
import com.android.wm.shell.shared.annotations.ShellMainThread;
import com.android.wm.shell.taskview.TaskViewTransitions;
import com.android.wm.shell.windowdecor.WindowDecorViewModel;

import java.io.PrintWriter;
import java.util.List;
import java.util.Optional;

import javax.inject.Inject;

/**
 * This class provides a concrete implementation for {@link CarSystemUIProxy}. It hosts all the
 * system ui interaction that is required by other apps.
 */
@WMSingleton
public final class CarSystemUIProxyImpl
        implements CarSystemUIProxy, CarServiceProvider.CarServiceOnConnectedListener, Dumpable {
    private static final String TAG = CarSystemUIProxyImpl.class.getSimpleName();

    private final Context mContext;
    private final FlagManager mFlagManager;
    private final SyncTransactionQueue mSyncQueue;
    private final ShellTaskOrganizer mTaskOrganizer;
    private final RootTaskDisplayAreaOrganizer mRootTaskDisplayAreaOrganizer;
    private final TaskViewTransitions mTaskViewTransitions;
    private final ArraySet<RemoteCarTaskViewServerImpl> mRemoteCarTaskViewServerSet =
            new ArraySet<>();
    private final DisplayManager mDisplayManager;
    private final ShellExecutor mMainExecutor;
    private final Optional<WindowDecorViewModel> mWindowDecorViewModelOptional;
    private final AutoTaskStackController mAutoTaskStackController;
    private final CarWMUserHelper mUserHelper;

    private boolean mConnected;
    private CarActivityManager mCarActivityManager;

    private static final int MOVE_TASK_TO_DISPLAY_MILLIS = 2000;

    /**
     * Returns true if {@link CarSystemUIProxyImpl} should be registered, false
     * if current user is not a system user.
     */
    public static boolean shouldRegisterCarSystemUIProxy(Context context) {
        if (!Process.myUserHandle().isSystem()) {
            Slog.i(TAG, "Non system user.");
            return false;
        }
        return true;
    }

    @Inject
    public CarSystemUIProxyImpl(
            Context context,
            FlagManager flagManager,
            CarServiceProvider carServiceProvider,
            SyncTransactionQueue syncTransactionQueue,
            ShellTaskOrganizer taskOrganizer,
            RootTaskDisplayAreaOrganizer rootTaskDisplayAreaOrganizer,
            TaskViewTransitions taskViewTransitions,
            DumpManager dumpManager,
            @ShellMainThread ShellExecutor mainExecutor,
            Optional<WindowDecorViewModel> windowDecorViewModelOptional,
            AutoTaskStackController autoTaskStackController,
            CarWMUserHelper userHelper) {
        mContext = context;
        mFlagManager = flagManager;
        mTaskOrganizer = taskOrganizer;
        mRootTaskDisplayAreaOrganizer = rootTaskDisplayAreaOrganizer;
        mSyncQueue = syncTransactionQueue;
        mTaskViewTransitions = taskViewTransitions;
        mMainExecutor = mainExecutor;
        mWindowDecorViewModelOptional = windowDecorViewModelOptional;
        mAutoTaskStackController = autoTaskStackController;
        mUserHelper = userHelper;
        mDisplayManager = mContext.getSystemService(DisplayManager.class);
        dumpManager.registerDumpable(this);

        if (!shouldRegisterCarSystemUIProxy(mContext)) {
            Slog.i(TAG, "Not registering CarSystemUIProxy.");
            return;
        }
        carServiceProvider.addListener(this);
    }

    /** Returns true if a taskview with a launch root task exists on {@code displayId}. */
    public boolean isLaunchRootTaskPresent(int displayId) {
        for (RemoteCarTaskViewServerImpl remoteCarTaskViewServer : mRemoteCarTaskViewServerSet) {
            if (remoteCarTaskViewServer.hasLaunchRootTaskOnDisplay(displayId)) {
                return true;
            }
        }
        return false;
    }

    /** Returns the list of all the task views. */
    public ArraySet<RemoteCarTaskViewServerImpl> getAllTaskViews() {
        return mRemoteCarTaskViewServerSet;
    }

    @Override
    public CarTaskViewHost createControlledCarTaskView(CarTaskViewClient carTaskViewClient) {
        return createCarTaskView(carTaskViewClient);
    }

    @Override
    public CarTaskViewHost createCarTaskView(CarTaskViewClient carTaskViewClient) {
        ensureManageSystemUIPermission(mContext);

        if (ScalableUIUtils.isScalableUIEnabled(mContext, mFlagManager)) {
            throw new IllegalStateException("CarTaskView is not available when "
                    + "ScalableUI is enabled. Use the new "
                    + "ScalableUI + car-wm-shell for windowing.");
        }

        RemoteCarTaskViewServerImpl remoteCarTaskViewServerImpl =
                new RemoteCarTaskViewServerImpl(
                        mContext,
                        mTaskOrganizer,
                        mSyncQueue,
                        carTaskViewClient,
                        this,
                        mTaskViewTransitions,
                        mCarActivityManager,
                        mMainExecutor,
                        mWindowDecorViewModelOptional);
        mRemoteCarTaskViewServerSet.add(remoteCarTaskViewServerImpl);
        return remoteCarTaskViewServerImpl.getHostImpl();
    }

    @Override
    public void moveTaskToDisplay(int taskId, int displayId) {
        ensureManageSystemUIPermission(mContext);
        if (!android.car.feature.Flags.moveTaskToDisplay()) {
            Slog.d(TAG, "moveTaskToDisplay: Feature flag disabled.");
            return;
        }

        ActivityManager.RunningTaskInfo taskInfo = mTaskOrganizer.getRunningTaskInfo(taskId);
        if (taskInfo == null) {
            Slog.e(TAG, "moveTaskToDisplay: Task not found: " + taskId);
            return;
        }

        // TODO(b/555299448): Move display check to AutoTaskStackControllerImpl and remove
        // moveTaskToDisplayLegacy to avoid duplicating code
        int targetDisplayUser = mUserHelper.getUserIdForDisplay(displayId);
        if (targetDisplayUser != CarOccupantZoneManager.INVALID_USER_ID
                && targetDisplayUser != taskInfo.userId) {
            Slog.w(TAG, "moveTaskToDisplay: User " + taskInfo.userId
                    + " does not own display: " + displayId);
            return;
        }

        if (ScalableUIUtils.isScalableUIEnabled(mContext, mFlagManager)) {
            if (mAutoTaskStackController != null) {
                mAutoTaskStackController.moveTaskToDisplay(taskId, displayId);
                return;
            }
        }

        moveTaskToDisplayLegacy(taskInfo, displayId);
    }

    private void moveTaskToDisplayLegacy(
            ActivityManager.RunningTaskInfo taskInfo, int displayId) {
        mMainExecutor.execute(() -> {
            int taskId = taskInfo.taskId;
            DisplayAreaInfo displayAreaInfo =
                    mRootTaskDisplayAreaOrganizer.getDisplayAreaInfo(displayId);
            if (displayAreaInfo != null) {
                Slog.i(TAG, "moveTaskToDisplayLegacy: TDA already exists for display: " + displayId
                        + ", reparenting task: " + taskId);
                reparentTaskToDisplayArea(taskInfo, displayAreaInfo);
                return;
            }

            MoveTaskToDisplayTdaListener listener =
                    new MoveTaskToDisplayTdaListener(taskId, displayId);
            Runnable timeoutRunnable = () -> {
                listener.cleanUp();
                Slog.w(TAG, "moveTaskToDisplayLegacy: Timeout waiting for TDA for display: "
                        + displayId + ", task: " + taskId + ". Canceling move.");
            };
            listener.setTimeoutRunnable(timeoutRunnable);

            mMainExecutor.executeDelayed(timeoutRunnable, /* delayMillis */
                    MOVE_TASK_TO_DISPLAY_MILLIS);

            mRootTaskDisplayAreaOrganizer.registerListener(displayId, listener);
        });
    }

    private void reparentTaskToDisplayArea(
            ActivityManager.RunningTaskInfo taskInfo,
            DisplayAreaInfo displayAreaInfo) {
        WindowContainerTransaction wct = new WindowContainerTransaction();
        wct.reparent(taskInfo.token, displayAreaInfo.token, true /* onTop */);
        mSyncQueue.queue(wct);
    }

    /**
     * When moving a task to a virtual display, the target TDA on the display may not be
     * instantiated immediately if the virtual display is newly created. This listener lets the task
     * move wait for the TDA to appear in this case.
     */
    // TODO(b/554172043): Remove this listener and let the app wait for the TDA to appear
    private class MoveTaskToDisplayTdaListener
            implements RootTaskDisplayAreaOrganizer.RootTaskDisplayAreaListener {
        private final int mTaskId;
        private final int mDisplayId;
        private Runnable mTimeoutRunnable;

        MoveTaskToDisplayTdaListener(int taskId, int displayId) {
            mTaskId = taskId;
            mDisplayId = displayId;
        }

        void setTimeoutRunnable(Runnable timeoutRunnable) {
            mTimeoutRunnable = timeoutRunnable;
        }

        @Override
        public void onDisplayAreaAppeared(DisplayAreaInfo displayAreaInfo) {
            ActivityManager.RunningTaskInfo taskInfo = mTaskOrganizer.getRunningTaskInfo(mTaskId);
            if (taskInfo == null) {
                Slog.w(TAG, "moveTaskToDisplay: Task " + mTaskId
                        + " vanished before TDA appeared on display " + mDisplayId);
                cleanUp();
                return;
            }
            Slog.i(TAG, "moveTaskToDisplay: TDA appeared for display: " + mDisplayId
                    + ", reparenting task: " + mTaskId);
            reparentTaskToDisplayArea(taskInfo, displayAreaInfo);
            cleanUp();
        }

        void cleanUp() {
            mRootTaskDisplayAreaOrganizer.unregisterListener(mDisplayId, this);
            if (mTimeoutRunnable != null) {
                mMainExecutor.removeCallbacks(mTimeoutRunnable);
            }
        }
    }

    /** Clears the taskview from the internal state. */
    public void onCarTaskViewReleased(RemoteCarTaskViewServerImpl remoteCarTaskViewServer) {
        mRemoteCarTaskViewServerSet.remove(remoteCarTaskViewServer);
    }

    @Override
    public void onConnected(Car car) {
        mConnected = true;
        removeExistingTaskViewTasks();

        mCarActivityManager = car.getCarManager(CarActivityManager.class);
        mCarActivityManager.registerCarSystemUIProxy(this);
    }

    @Override
    public void dump(@NonNull PrintWriter pw, @NonNull String[] args) {
        pw.println("  user:" + mContext.getUserId());
        pw.println("  shouldRegisterCarSystemUiProxy:" + shouldRegisterCarSystemUIProxy(mContext));
        pw.println("  mConnected:" + mConnected);
        pw.println("  mRemoteCarTaskViewServerSet size:" + mRemoteCarTaskViewServerSet.size());
        pw.println("  mRemoteCarTaskViewServerSet:");
        for (RemoteCarTaskViewServerImpl remoteCarTaskViewServer : mRemoteCarTaskViewServerSet) {
            pw.println("    " + remoteCarTaskViewServer);
        }
    }

    private void removeExistingTaskViewTasks() {
        if (ScalableUIUtils.isScalableUIEnabled(mContext, mFlagManager)) {
            return;
        }
        Display[] displays = mDisplayManager.getDisplays();
        for (int i = 0; i < displays.length; i++) {
            List<ActivityManager.RunningTaskInfo> taskInfos =
                    mTaskOrganizer.getRunningTasks(displays[i].getDisplayId());
            removeMultiWindowTasks(taskInfos);
        }
    }

    private static void removeMultiWindowTasks(List<ActivityManager.RunningTaskInfo> taskInfos) {
        ActivityTaskManager atm = ActivityTaskManager.getInstance();
        for (ActivityManager.RunningTaskInfo taskInfo : taskInfos) {
            // In Auto, only TaskView tasks have WINDOWING_MODE_MULTI_WINDOW as of now.
            if (taskInfo.getWindowingMode() == WINDOWING_MODE_MULTI_WINDOW) {
                Slog.d(TAG, "Found a dangling task, removing: " + taskInfo.taskId);
                atm.removeTask(taskInfo.taskId);
            }
        }
    }

    /**
     * Checks the permission of the calling process. Throws {@link SecurityException} if
     * {@link Car#PERMISSION_MANAGE_CAR_SYSTEM_UI} is not granted.
     */
    public static void ensureManageSystemUIPermission(Context context) {
        if (Binder.getCallingPid() == android.os.Process.myPid()) {
            // If called from within CarSystemUI, allow.
            return;
        }
        if (context.checkCallingPermission(Car.PERMISSION_MANAGE_CAR_SYSTEM_UI)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        throw new SecurityException("requires permission " + Car.PERMISSION_MANAGE_CAR_SYSTEM_UI);
    }
}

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

package com.android.systemui.car.wm.taskview;

import static android.app.ActivityTaskManager.INVALID_TASK_ID;

import static com.android.systemui.car.wm.CarSystemUIProxyImpl.ensureManageSystemUIPermission;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.ActivityTaskManager;
import android.app.PendingIntent;
import android.car.app.CarActivityManager;
import android.car.app.CarTaskViewClient;
import android.car.app.CarTaskViewHost;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Bundle;
import android.os.DeadSystemRuntimeException;
import android.util.Slog;
import android.util.SparseArray;
import android.view.InsetsBoundingRect;
import android.view.InsetsSource;
import android.view.SurfaceControl;
import android.window.WindowContainerTransaction;

import com.android.internal.annotations.Keep;
import com.android.systemui.car.wm.CarSystemUIProxyImpl;
import com.android.wm.shell.ShellTaskOrganizer;
import com.android.wm.shell.common.ShellExecutor;
import com.android.wm.shell.common.SyncTransactionQueue;
import com.android.wm.shell.shared.annotations.ShellMainThread;
import com.android.wm.shell.taskview.TaskViewBase;
import com.android.wm.shell.taskview.TaskViewTaskController;
import com.android.wm.shell.taskview.TaskViewTransitions;
import com.android.wm.shell.windowdecor.WindowDecorViewModel;

import java.util.Optional;

/** Server side implementation for {@code RemoteCarTaskView}. */
public class RemoteCarTaskViewServerImpl implements TaskViewBase {
    private static final String TAG = RemoteCarTaskViewServerImpl.class.getSimpleName();

    /**
     * The window bounds follow the layout of the host view. For a single layout pass they can be
     * wrong, e.g. when the IME or a system bar changes the insets: the bounds shrink by the bar
     * size and are restored about 40 ms later. Applying both would resize the embedded app twice
     * (one window transition each), so a new bounds value is only applied once no other one
     * arrives within this time.
     */
    private static final long TASK_BOUNDS_SETTLE_MS = 100;

    private final Context mContext;
    private final CarTaskViewClient mCarTaskViewClient;
    private final TaskViewTaskController mTaskViewTaskController;
    private final CarSystemUIProxyImpl mCarSystemUIProxy;
    private final Binder mInsetsOwner = new Binder();
    private final SparseArray<Rect> mInsets = new SparseArray<>();
    private final ShellTaskOrganizer mShellTaskOrganizer;
    private final CarActivityManager mCarActivityManager;
    private final TaskViewTransitions mTaskViewTransitions;
    private final Optional<WindowDecorViewModel> mWindowDecorViewModelOptional;
    private final ShellExecutor mMainExecutor;

    private RootTaskMediator mRootTaskMediator;
    private boolean mReleased;

    // Accessed on the shell main thread only.
    private Rect mAppliedBounds;
    private int mAppliedBoundsTaskId = INVALID_TASK_ID;
    private Rect mPendingBounds;
    private final Runnable mApplyPendingBounds = this::applyPendingBounds;

    private final CarTaskViewHost mHostImpl = new CarTaskViewHost() {
        @Override
        public void release() {
            ensureManageSystemUIPermission(mContext);
            if (mReleased) {
                Slog.w(TAG, "TaskView server part already released");
                return;
            }
            mInsets.clear();
            mMainExecutor.removeCallbacks(mApplyPendingBounds);
            int taskIdToRemove = INVALID_TASK_ID;
            if (mTaskViewTaskController.getTaskInfo() != null) {
                taskIdToRemove = mTaskViewTaskController.getTaskInfo().taskId;
            }
            mTaskViewTaskController.release();

            if (mRootTaskMediator != null) {
                mRootTaskMediator.release();
            } else if (taskIdToRemove != INVALID_TASK_ID) {
                Slog.w(TAG, "Removing embedded task: " + taskIdToRemove);
                ActivityTaskManager.getInstance().removeTask(taskIdToRemove);
            }
            mCarSystemUIProxy.onCarTaskViewReleased(RemoteCarTaskViewServerImpl.this);
            mReleased = true;
        }

        @Override
        public void notifySurfaceCreated(SurfaceControl control) {
            ensureManageSystemUIPermission(mContext);
            Slog.i(TAG, "notifySurfaceCreated: control=" + control
                    + ", taskId=" + taskIdOf(mTaskViewTaskController.getTaskInfo()));
            if (control == null) {
                Slog.e(TAG, "notifySurfaceCreated called with null SurfaceControl!");
                return;
            }
            mTaskViewTaskController.surfaceCreated(control);
        }

        @Override
        public void setWindowBounds(Rect bounds) {
            ensureManageSystemUIPermission(mContext);
            Slog.i(TAG, "setWindowBounds: bounds=" + bounds
                    + ", taskId=" + taskIdOf(mTaskViewTaskController.getTaskInfo()));
            if (bounds == null || bounds.isEmpty()) {
                Slog.w(TAG, "setWindowBounds called with invalid bounds: " + bounds);
                return;
            }
            final Rect requestedBounds = new Rect(bounds);
            mMainExecutor.execute(() -> scheduleTaskBounds(requestedBounds));
        }

        @Override
        public void notifySurfaceDestroyed() {
            ensureManageSystemUIPermission(mContext);
            mTaskViewTaskController.surfaceDestroyed();
        }

        @Override
        public void startActivity(
                PendingIntent pendingIntent,
                Intent fillInIntent,
                Bundle options,
                Rect launchBounds) {
            ensureManageSystemUIPermission(mContext);
            ActivityOptions opt = ActivityOptions.fromBundle(options);
            // Need this for the pending intent to work under BAL hardening.
            opt.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS);
            mTaskViewTransitions.startActivity(
                    mTaskViewTaskController,
                    pendingIntent,
                    fillInIntent,
                    opt,
                    launchBounds);
        }

        /**
         * Creates the root task in this task view. Should be called only once for the lifetime of
         * this task view.
         */
        @Override
        // TODO(b/24087642): Remove @Keep once this method is promoted to SystemApi.
        // @Keep is used to prevent the removal of this method by the compiler as it is a hidden api
        // in the base class.
        @Keep
        public void createRootTask(int displayId) {
            ensureManageSystemUIPermission(mContext);
            if (mRootTaskMediator != null) {
                throw new IllegalStateException("Root task is already created for this task view.");
            }
            mRootTaskMediator = new RootTaskMediator(
                    displayId,
                    /* isLaunchRoot= */ false,
                    /* embedHomeTask= */ false,
                    /* embedRecentsTask= */ false,
                    /* embedAssistantTask= */ false,
                    mShellTaskOrganizer,
                    mTaskViewTaskController,
                    RemoteCarTaskViewServerImpl.this,
                    mCarActivityManager,
                    mTaskViewTransitions,
                    mWindowDecorViewModelOptional);
        }

        /**
         * Creates the launch root task in this task view. Should be called only once for the
         * lifetime of this task view.
         */
        @Override
        // TODO(b/24087642): Remove @Keep once this method is promoted to SystemApi.
        // @Keep is used to prevent the removal of this method by the compiler as it is a hidden api
        // in the base class.
        @Keep
        public void createLaunchRootTask(int displayId, boolean embedHomeTask,
                boolean embedRecentsTask, boolean embedAssistantTask) {
            ensureManageSystemUIPermission(mContext);
            if (mCarSystemUIProxy.isLaunchRootTaskPresent(displayId)) {
                throw new IllegalArgumentException("Cannot create more than 1 root task on the"
                        + " display=" + displayId);
            }

            // TODO(b/299535374): Remove setHideTaskWithSurface once the taskviews with launch root
            //  tasks are moved to an always visible window (surface) in SystemUI.
            mTaskViewTaskController.setHideTaskWithSurface(false);

            mRootTaskMediator = new RootTaskMediator(
                    displayId,
                    /* isLaunchRoot= */ true,
                    embedHomeTask,
                    embedRecentsTask,
                    embedAssistantTask,
                    mShellTaskOrganizer,
                    mTaskViewTaskController,
                    RemoteCarTaskViewServerImpl.this,
                    mCarActivityManager,
                    mTaskViewTransitions,
                    mWindowDecorViewModelOptional);
        }

        @Override
        public void showEmbeddedTask() {
            ensureManageSystemUIPermission(mContext);
            ActivityManager.RunningTaskInfo taskInfo = mTaskViewTaskController.getTaskInfo();
            Slog.i(TAG, "showEmbeddedTask: taskId=" + taskIdOf(taskInfo));
            if (taskInfo == null) {
                return;
            }
            mMainExecutor.execute(() -> {
                mTaskViewTransitions.setTaskViewVisible(mTaskViewTaskController, /* visible= */
                        true, /* reorder= */ true);
                // setTaskViewVisible() is a no-op while TaskViewTransitions still believes the
                // task is visible. That state is not updated when the system hides the task
                // (e.g. HOME root task brought to front), so also reorder the task explicitly.
                mTaskViewTransitions.reorderTaskViewTask(mTaskViewTaskController, /* onTop= */
                        true);
            });
        }

        @Override
        // TODO(b/24087642): Remove @Keep once this method is promoted to SystemApi.
        // @Keep is used to prevent the removal of this method by the compiler as it is a hidden api
        // in the base class.
        @Keep
        public void setTaskVisibility(boolean visibility) {
            ensureManageSystemUIPermission(mContext);
            ActivityManager.RunningTaskInfo taskInfo = mTaskViewTaskController.getTaskInfo();
                Slog.i(TAG, "setTaskVisibility: visibility=" + visibility
                        + ", taskId=" + taskIdOf(taskInfo));
            if (taskInfo == null) {
                return;
            }
            mMainExecutor.execute(() ->
                    mTaskViewTransitions.setTaskViewVisible(mTaskViewTaskController, visibility));
        }

        @Override
        // TODO(b/24087642): Remove @Keep once this method is promoted to SystemApi.
        // @Keep is used to prevent the removal of this method by the compiler as it is a hidden api
        // in the base class.
        @Keep
        public void reorderTask(boolean onTop) {
            ensureManageSystemUIPermission(mContext);
            ActivityManager.RunningTaskInfo taskInfo = mTaskViewTaskController.getTaskInfo();
                Slog.i(TAG, "reorderTask: onTop=" + onTop + ", taskId=" + taskIdOf(taskInfo));
            if (taskInfo == null) {
                return;
            }

            mMainExecutor.execute(() ->
                    mTaskViewTransitions.reorderTaskViewTask(mTaskViewTaskController, onTop));
        }

        @Override
        public void addInsets(int index, int type, @NonNull Rect frame) {
            ensureManageSystemUIPermission(mContext);
            mInsets.append(InsetsSource.createId(mInsetsOwner, index, type), frame);

            if (mTaskViewTaskController.getTaskInfo() == null) {
                // The insets will be applied later as part of onTaskAppeared.
                Slog.w(TAG, "Cannot apply insets as the task token is not present.");
                return;
            }
            WindowContainerTransaction wct = new WindowContainerTransaction();
            if (com.android.window.flags.Flags.improveFluidResizingPerformance()) {
                wct.addInsetsSource(mTaskViewTaskController.getTaskInfo().token,
                        mInsetsOwner, index, type, frame,
                        /* boundingRects = */ (InsetsBoundingRect[]) null, /* flags = */ 0);
            } else {
                wct.addInsetsSource(mTaskViewTaskController.getTaskInfo().token,
                        mInsetsOwner, index, type, frame,
                        /* boundingRects = */ (Rect[]) null, /* flags = */ 0);
            }
            mShellTaskOrganizer.applyTransaction(wct);
        }

        @Override
        public void removeInsets(int index, int type) {
            ensureManageSystemUIPermission(mContext);
            if (mInsets.size() == 0) {
                Slog.w(TAG, "No insets set.");
                return;
            }
            int id = InsetsSource.createId(mInsetsOwner, index, type);
            if (!mInsets.contains(id)) {
                Slog.w(TAG, "Insets type: " + type + " can't be removed as it was not "
                        + "applied as part of the last addInsets()");
                return;
            }
            mInsets.remove(id);

            if (mTaskViewTaskController.getTaskInfo() == null) {
                Slog.w(TAG, "Cannot remove insets as the task token is not present.");
                return;
            }
            WindowContainerTransaction wct = new WindowContainerTransaction();
            wct.removeInsetsSource(mTaskViewTaskController.getTaskInfo().token,
                    mInsetsOwner, index, type);
            mShellTaskOrganizer.applyTransaction(wct);
        }
    };

    public RemoteCarTaskViewServerImpl(
            Context context,
            ShellTaskOrganizer organizer,
            SyncTransactionQueue syncQueue,
            CarTaskViewClient carTaskViewClient,
            CarSystemUIProxyImpl carSystemUIProxy,
            TaskViewTransitions taskViewTransitions,
            CarActivityManager carActivityManager,
            @ShellMainThread ShellExecutor mainExecutor,
            Optional<WindowDecorViewModel> windowDecorViewModelOptional) {
        mContext = context;
        mCarTaskViewClient = carTaskViewClient;
        mCarSystemUIProxy = carSystemUIProxy;
        mShellTaskOrganizer = organizer;
        mCarActivityManager = carActivityManager;
        mTaskViewTransitions = taskViewTransitions;
        mMainExecutor = mainExecutor;
        mWindowDecorViewModelOptional = windowDecorViewModelOptional;

        mTaskViewTaskController =
                new TaskViewTaskController(context, organizer, taskViewTransitions, syncQueue);
        mTaskViewTaskController.setTaskViewBase(this);
    }

    public CarTaskViewHost getHostImpl() {
        return mHostImpl;
    }

    private static String taskIdOf(ActivityManager.RunningTaskInfo taskInfo) {
        return taskInfo == null ? "null" : String.valueOf(taskInfo.taskId);
    }

    /**
     * Applies the bounds right away the first time and after a short quiet period otherwise, see
     * {@link #TASK_BOUNDS_SETTLE_MS}.
     */
    @ShellMainThread
    private void scheduleTaskBounds(Rect bounds) {
        if (mReleased) {
            return;
        }
        mMainExecutor.removeCallbacks(mApplyPendingBounds);
        mPendingBounds = bounds;
        if (mAppliedBounds == null) {
            applyPendingBounds();
            return;
        }
        mMainExecutor.executeDelayed(mApplyPendingBounds, TASK_BOUNDS_SETTLE_MS);
    }

    @ShellMainThread
    private void applyPendingBounds() {
        Rect bounds = mPendingBounds;
        mPendingBounds = null;
        if (bounds == null || mReleased) {
            return;
        }
        ActivityManager.RunningTaskInfo taskInfo = mTaskViewTaskController.getTaskInfo();
        int taskId = taskInfo == null ? INVALID_TASK_ID : taskInfo.taskId;
        if (taskId != INVALID_TASK_ID && taskId == mAppliedBoundsTaskId
                && bounds.equals(mAppliedBounds)) {
            Slog.i(TAG, "setWindowBounds: bounds unchanged after settling, not applied again: "
                    + bounds + ", taskId=" + taskId);
            return;
        }
        mAppliedBounds = new Rect(bounds);
        mAppliedBoundsTaskId = taskId;
        mTaskViewTransitions.setTaskBounds(mTaskViewTaskController, bounds);
    }

    /** Returns true if a taskview with a launch root task exists on given {@code display}. */
    public boolean hasLaunchRootTaskOnDisplay(int display) {
        return mRootTaskMediator != null && mRootTaskMediator.isLaunchRoot()
                && mRootTaskMediator.getDisplayId() == display;
    }

    @Override
    public Rect getCurrentBoundsOnScreen() {
        try {
            Rect bounds = mCarTaskViewClient.getCurrentBoundsOnScreen();
            // Log warning if bounds are empty or null - indicates TaskView rendering issue
            if (bounds == null || bounds.isEmpty()) {
                Slog.w(TAG, "WARNING: getCurrentBoundsOnScreen() returned empty/null bounds: " + bounds
                        + " - TaskView may not be rendered properly");
                return null;  // Return null instead of Rect(0,0,0,0) to signal error
            }
            return bounds;
        } catch (DeadSystemRuntimeException ex) {
            Slog.w(TAG, "Failed to call getCurrentBoundsOnScreen() as TaskView client has "
                    + "already died. Host part will be released shortly.");
        }
        return null;  // Return null to indicate error, not Rect(0,0,0,0)
    }

    @Override
    public String toString() {
        ActivityManager.RunningTaskInfo taskInfo = mTaskViewTaskController.getTaskInfo();
        return "RemoteCarTaskViewServerImpl {"
                + "insets=" + mInsets
                + ", taskId=" + (taskInfo == null ? "null" : taskInfo.taskId)
                + ", taskInfo=" + (taskInfo == null ? "null" : taskInfo)
                + ", rootTaskMediator=" + (mRootTaskMediator == null ? "null"
                : mRootTaskMediator.toString())
                + "}";
    }

    @Override
    public void setResizeBgColor(SurfaceControl.Transaction transaction, int color) {
        try {
            mCarTaskViewClient.setResizeBackgroundColor(transaction, color);
        } catch (DeadSystemRuntimeException e) {
            Slog.w(TAG, "Failed to call setResizeBackgroundColor() as TaskView client has "
                    + "already died. Host part will be released shortly.");
        }
    }

    @Override
    public void onTaskAppeared(ActivityManager.RunningTaskInfo taskInfo, SurfaceControl leash) {
        applyAllInsets();
        try {
            mCarTaskViewClient.onTaskAppeared(taskInfo, leash);
        } catch (DeadSystemRuntimeException e) {
            Slog.w(TAG, "Failed to call onTaskAppeared() as TaskView client has already died, "
                    + "already died. Host part will be released shortly.");
        }
    }

    @Override
    public void onTaskInfoChanged(ActivityManager.RunningTaskInfo taskInfo) {
        try {
            mCarTaskViewClient.onTaskInfoChanged(taskInfo);
        } catch (DeadSystemRuntimeException e) {
            Slog.w(TAG, "Failed to call onTaskInfoChanged() as TaskView client has already died, "
                    + "already died. Host part will be released shortly.");
        }
    }

    @Override
    public void onTaskVanished(ActivityManager.RunningTaskInfo taskInfo) {
        try {
            mCarTaskViewClient.onTaskVanished(taskInfo);
        } catch (DeadSystemRuntimeException e) {
            Slog.w(TAG, "Failed to call onTaskVanished() as TaskView client has already died, "
                    + "already died. Host part will be released shortly.");
        }
    }

    private void applyAllInsets() {
        if (mInsets.size() == 0) {
            Slog.w(TAG, "Cannot apply null or empty insets");
            return;
        }
        if (mTaskViewTaskController.getTaskInfo() == null) {
            Slog.w(TAG, "Cannot apply insets as the task token is not present.");
            return;
        }
        WindowContainerTransaction wct = new WindowContainerTransaction();
        for (int i = 0; i < mInsets.size(); i++) {
            final int id = mInsets.keyAt(i);
            final Rect frame = mInsets.valueAt(i);
            if (com.android.window.flags.Flags.improveFluidResizingPerformance()) {
                wct.addInsetsSource(mTaskViewTaskController.getTaskInfo().token,
                        mInsetsOwner, InsetsSource.getIndex(id), InsetsSource.getType(id), frame,
                        (InsetsBoundingRect[]) null /* boundingRects */, 0 /* flags */);
            } else {
                wct.addInsetsSource(mTaskViewTaskController.getTaskInfo().token,
                        mInsetsOwner, InsetsSource.getIndex(id), InsetsSource.getType(id), frame,
                        (Rect []) null /* boundingRects */, 0 /* flags */);
            }
        }
        mShellTaskOrganizer.applyTransaction(wct);
    }

    /**
     * Gets the task info of the running task.
     */
    @Nullable
    ActivityManager.RunningTaskInfo getTaskInfo() {
        if (mTaskViewTaskController == null) {
            return null;
        }
        return mTaskViewTaskController.getTaskInfo();
    }
}

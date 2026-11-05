package com.android.systemui.car.systembar.base;

import android.app.ActivityOptions;
import android.app.ActivityTaskManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import java.util.List;

/**
 * Returns to the CamperNavigator map when a system bar button is pressed while an activity of
 * another app covers it.
 *
 * <p>The map import opens the file picker inside the navigator task. The system bar buttons only
 * start other activities, so the navigator task keeps showing the picker and nothing leads back to
 * the map. Starting the navigator activity again (it is singleTask) delivers a new intent to it
 * and finishes everything above it, without moving or recreating the task.
 */
final class NavigatorCoverCloser {
    private static final String TAG = "NavigatorCoverCloser";
    private static final String NAVIGATOR_PACKAGE = "com.example.campernavigator";
    private static final String NAVIGATOR_ACTIVITY = NAVIGATOR_PACKAGE + ".MainActivity";

    private NavigatorCoverCloser() {}

    /**
     * To be called when a touch gesture starts on a system bar. Only touches on a clickable view
     * count, a touch on an empty part of the bar does nothing.
     */
    static void onBarTouchDown(ViewGroup bar, float x, float y) {
        if (hasClickableViewAt(bar, x, y)) {
            closeCoveringActivities(bar.getContext());
        }
    }

    private static void closeCoveringActivities(Context context) {
        try {
            List<ActivityTaskManager.RootTaskInfo> tasks =
                    ActivityTaskManager.getService().getAllRootTaskInfosOnDisplay(
                            context.getDisplayId());
            if (tasks == null) {
                return;
            }
            for (ActivityTaskManager.RootTaskInfo task : tasks) {
                if (isCoveredNavigatorTask(task)) {
                    returnToNavigator(context, task);
                    return;
                }
            }
        } catch (RemoteException e) {
            Log.e(TAG, "Failed getting root tasks", e);
        }
    }

    /** True for a visible navigator task whose top activity belongs to another app. */
    private static boolean isCoveredNavigatorTask(ActivityTaskManager.RootTaskInfo task) {
        ComponentName base = task.baseActivity;
        ComponentName top = task.topActivity;
        return task.visible
                && base != null && top != null
                && NAVIGATOR_PACKAGE.equals(base.getPackageName())
                && !NAVIGATOR_PACKAGE.equals(top.getPackageName());
    }

    private static void returnToNavigator(Context context, ActivityTaskManager.RootTaskInfo task) {
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .setComponent(new ComponentName(NAVIGATOR_PACKAGE, NAVIGATOR_ACTIVITY))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        // Without a mode the navigator falls back to HOME, so keep the mode that is shown.
        String mode = NavigationUiModeTracker.getMode();
        if (mode != null) {
            intent.putExtra(NavigationUiModeTracker.EXTRA_MODE, mode);
        }
        Log.i(TAG, "Closing " + task.topActivity.flattenToShortString()
                + " above the navigator, mode=" + mode);
        try {
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(context.getDisplayId());
            context.startActivityAsUser(intent, options.toBundle(), UserHandle.of(task.userId));
        } catch (RuntimeException e) {
            Log.e(TAG, "Failed to return to the navigator", e);
        }
    }

    private static boolean hasClickableViewAt(ViewGroup group, float x, float y) {
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }
            float childX = x + group.getScrollX() - child.getLeft();
            float childY = y + group.getScrollY() - child.getTop();
            if (childX < 0 || childY < 0 || childX >= child.getWidth()
                    || childY >= child.getHeight()) {
                continue;
            }
            if (child.isClickable() && child.isEnabled()) {
                return true;
            }
            if (child instanceof ViewGroup
                    && hasClickableViewAt((ViewGroup) child, childX, childY)) {
                return true;
            }
        }
        return false;
    }
}

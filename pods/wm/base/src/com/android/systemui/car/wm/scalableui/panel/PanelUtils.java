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
package com.android.systemui.car.wm.scalableui.panel;

import android.annotation.NonNull;
import android.app.ActivityManager;
import android.app.TaskInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.car.scalableui.manager.StateManager;
import com.android.car.scalableui.model.Event;
import com.android.car.scalableui.model.PanelControllerMetadata;
import com.android.car.scalableui.model.PanelState;
import com.android.car.scalableui.model.Transition;
import com.android.car.scalableui.model.Variant;
import com.android.car.scalableui.panel.Panel;
import com.android.car.scalableui.panel.PanelPool;
import com.android.systemui.car.users.CarMUMDUserUtil;
import com.android.wm.shell.dagger.WMSingleton;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import javax.inject.Inject;

/**
 * This utility class provides helper methods for {@link TaskPanel}.
 */
@WMSingleton
public class PanelUtils {
    private static final String TAG = PanelUtils.class.getSimpleName();
    private static final boolean DEBUG = Build.isDebuggable();
    private final Context mContext;
    private final CarMUMDUserUtil mMUMDUserUtil;
    private final UserManager mUserManager;
    private final ScalableUiUserRepository mUserRepository;

    @Inject
    public PanelUtils(Context context, CarMUMDUserUtil mumdUserUtil,
            ScalableUiUserRepository userRepository) {
        mContext = context;
        mMUMDUserUtil = mumdUserUtil;
        mUserManager = mContext.getSystemService(UserManager.class);
        mUserRepository = userRepository;
    }

    /**
     * Checks if any panel in the pool handles the given root task ID.
     *
     * @param rootTaskId The root task ID to check.
     * @return True if a panel with the given root task ID exists in the pool, false otherwise.
     */
    public boolean handles(int rootTaskId) {
        return getTaskPanel(panel -> panel.getRootTaskId() == rootTaskId) != null;
    }

    /**
     * Retrieves a {@link TaskPanel} that satisfies the given {@link Predicate}.
     *
     * @param predicate The predicate to test against potential {@link TaskPanel} instances.
     * @return The matching {@link TaskPanel}, or null if none is found.
     */
    @Nullable
    public TaskPanel getTaskPanel(Predicate<TaskPanel> predicate) {
        return (TaskPanel) PanelPool.getInstance().getPanel(
                p -> (p instanceof TaskPanel tp) && predicate.test(tp));
    }

    /**
     * Retrieves all {@link TaskPanel} instances that satisfy the given {@link Predicate}.
     *
     * @param predicate The predicate to test against potential {@link TaskPanel} instances.
     * @return A list of matching {@link TaskPanel} instances.
     */
    @NonNull
    public List<TaskPanel> getTaskPanels(Predicate<TaskPanel> predicate) {
        List<TaskPanel> panels = new ArrayList<>();
        for (Panel p : PanelPool.getInstance().getPanels(
                panel -> panel instanceof TaskPanel tp && predicate.test(tp))) {
            panels.add((TaskPanel) p);
        }
        return panels;
    }

    /**
     * Retrieves a {@link DecorPanel} that satisfies the given {@link Predicate}.
     *
     * @param predicate The predicate to test against potential {@link DecorPanel} instances.
     * @return The matching {@link DecorPanel}, or null if none is found.
     */
    @Nullable
    public DecorPanel getDecorPanel(Predicate<DecorPanel> predicate) {
        return (DecorPanel) PanelPool.getInstance().getPanel(
                p -> (p instanceof DecorPanel decorPanel) && predicate.test(decorPanel));
    }

    /**
     * Retrieves a {@link SysUIPanel} that satisfies the given {@link Predicate}.
     *
     * @param predicate The predicate to test against potential {@link SysUIPanel} instances.
     * @return The matching {@link SysUIPanel}, or null if none is found.
     */
    @Nullable
    public SysUIPanel getSysUiPanel(Predicate<SysUIPanel> predicate) {
        return (SysUIPanel) PanelPool.getInstance().getPanel(
                p -> (p instanceof SysUIPanel sysUiPanel) && predicate.test(sysUiPanel));
    }

    /**
     * Retrieve the current variant set on the PanelState for a particular panel id.
     */
    @Nullable
    public Variant getCurrentVariant(String panelId) {
        PanelState panelState = StateManager.getPanelState(panelId);
        if (panelState == null) {
            return null;
        }
        return panelState.getCurrentVariant();
    }

    /**
     * Checks if the user is unlocked.
     */
    public boolean isUserUnlocked() {
        int userId = mMUMDUserUtil.isSecondaryMUMDSystemUI()
                ? mContext.getUserId()
                : ActivityManager.getCurrentUser();

        return isUserUnlocked(userId);
    }

    /**
     * Checks if the given user is unlocked.
     */
    public boolean isUserUnlocked(int userId) {
        return mUserManager != null && mUserManager.isUserUnlocked(userId);
    }
    /**
     * Checks if a user is setup complete, with a guest user bypass.
     */
    public boolean isUserSetupComplete(int userId) {
        return mUserRepository.isUserSetupComplete(userId) || mUserManager.isGuestUser(userId);
    }

    /**
     * Unified helper to decide if an app should be launched in a panel for a given user.
     *
     * <p>Normally, app launches are blocked until the user is fully setup (i.e., setup wizard is
     * complete) to prevent standard applications from running during the onboarding flow. However,
     * the Setup Wizard panel itself must be allowed to launch before setup is complete so that
     * the onboarding flow can run and complete the setup.
     *
     * @param userId The ID of the user owning the panel.
     * @param isSuwPanel True if the panel is the designated Setup Wizard panel.
     */
    public boolean shouldLaunchAppForPanel(int userId, boolean isSuwPanel) {
        boolean isReady = isUserReady(userId);
        boolean isSetup = isUserSetupComplete(userId);

        return isReady && (isSetup || isSuwPanel);
    }

    /**
     * Checks if a user is ready for app launches.
     *
     * Note: This relies on both the CarUserManager lifecycle broadcast state
     * (via mUserRepository) and the native framework unlock state (via UserManager).
     * The native check is a fast-path to prevent intent swallows when lifecycle broadcasts lag.
     */
    public boolean isUserReady(int userId) {
        return mUserRepository.isUserReady(userId) || isUserUnlocked(userId);
    }

    /**
     * Helper method to safely extract the ComponentName from a TaskInfo.
     * It checks topActivity, realActivity, baseActivity, and finally the baseIntent
     * in that order to find a valid component.
     *
     * @param taskInfo The TaskInfo object.
     * @return The ComponentName associated with the task, or null if it cannot be determined.
     */
    @Nullable
    public ComponentName getTaskComponentName(@Nullable TaskInfo taskInfo) {
        if (taskInfo == null) {
            return null;
        }

        // 1. Try topActivity
        if (taskInfo.topActivity != null) {
            return taskInfo.topActivity;
        }

        // 2. Try realActivity
        if (taskInfo.realActivity != null) {
            return taskInfo.realActivity;
        }

        // 3. Try baseActivity (the original attempt)
        if (taskInfo.baseActivity != null) {
            return taskInfo.baseActivity;
        }

        // 4. Try getting the component from the baseIntent
        ComponentName component = taskInfo.baseIntent.getComponent();
        if (component != null) {
            return component;
        }

        // If none of the above worked, return null
        Log.w(TAG, "Could not determine component for taskId: " + taskInfo.taskId);
        return null;
    }

    /**
     * Helper method to safely extract the package name from a TaskInfo.
     * See {@link #getTaskComponentName} for ordering of retrieving component. If not present,
     * attempt to fall back to baseIntent package.
     *
     * @param taskInfo The TaskInfo object.
     * @return The package name associated with the task, or null if it cannot be determined.
     */
    @Nullable
    public String getTaskPackageName(@Nullable TaskInfo taskInfo) {
        if (taskInfo == null) {
            return null;
        }

        ComponentName taskComponentName = getTaskComponentName(taskInfo);
        if (taskComponentName != null) {
            return taskComponentName.getPackageName();
        }

        // If component is null, the package might be set explicitly on the intent
        String intentPackage = taskInfo.baseIntent.getPackage();
        if (intentPackage != null) {
            return intentPackage;
        }

        // If none of the above worked, return null
        Log.w(TAG, "Could not determine package name for taskId: " + taskInfo.taskId);
        return null;
    }

    /**
     * Parses persistent activity {@link ComponentName}s from package names specified in the
     * configuration for a target user.
     */
    @NonNull
    public Set<ComponentName> parsePersistentActivitiesFromPackages(
            @NonNull PanelControllerMetadata panelControllerMetadata, @NonNull String configName,
            @Nullable UserHandle user) {
        Set<ComponentName> set = new HashSet<>();
        for (String item : panelControllerMetadata.getListConfiguration(configName)) {
            set.addAll(getComponentNamesFromPackage(item, user));
        }
        return set;
    }

    /**
     * Queries activities matching the given intent filters for system user and target user.
     */
    @NonNull
    public Set<ComponentName> queryIntentActivitiesFromFilters(@NonNull List<Intent> filters,
            @Nullable UserHandle user) {
        Set<ComponentName> set = new HashSet<>();
        if (filters.isEmpty()) {
            return set;
        }
        PackageManager pm = mContext.getPackageManager();
        Set<UserHandle> userIdsToQuery = getUserIdsToQuery(user);

        for (Intent filter : filters) {
            for (UserHandle u : userIdsToQuery) {
                int userId = u.getIdentifier();
                List<ResolveInfo> result = pm.queryIntentActivitiesAsUser(
                        filter, PackageManager.MATCH_ALL, userId);
                for (ResolveInfo info : result) {
                    if (info != null && info.activityInfo != null
                            && info.activityInfo.getComponentName() != null) {
                        set.add(info.activityInfo.getComponentName());
                    }
                }
            }
        }
        return set;
    }

    /**
     * Helper method to query activities from a package for a target user.
     */
    @NonNull
    private Set<ComponentName> getComponentNamesFromPackage(@Nullable String packageName,
            @Nullable UserHandle user) {
        Set<ComponentName> set = new HashSet<>();
        if (packageName == null) {
            return set;
        }
        PackageManager pm = mContext.getPackageManager();
        Set<UserHandle> userIdsToQuery = getUserIdsToQuery(user);

        for (UserHandle u : userIdsToQuery) {
            int userId = u.getIdentifier();
            try {
                if (DEBUG) {
                    Log.d(TAG, "getComponentNamesFromPackage: packageName=" + packageName
                            + ", userId=" + userId);
                }
                PackageInfo packageInfo = pm.getPackageInfoAsUser(packageName,
                        PackageManager.GET_ACTIVITIES | PackageManager.MATCH_ALL,
                        userId);
                int actCount = (packageInfo != null && packageInfo.activities != null)
                        ? packageInfo.activities.length : -1;
                if (DEBUG) {
                    Log.d(TAG, "getComponentNamesFromPackage: packageName=" + packageName
                            + ", userId=" + userId + ", activityCount=" + actCount);
                }
                if (packageInfo != null && packageInfo.activities != null) {
                    for (ActivityInfo ai : packageInfo.activities) {
                        set.add(ai.getComponentName());
                    }
                }
            } catch (PackageManager.NameNotFoundException e) {
                if (DEBUG) {
                    Log.d(TAG, "Fail to find package Info for " + packageName
                            + " on userId=" + userId + ", e=" + e);
                }
            }
        }
        return set;
    }
    private Set<UserHandle> getUserIdsToQuery(@Nullable UserHandle targetUser) {
        Set<UserHandle> userIdsToQuery = new HashSet<>();
        userIdsToQuery.add(UserHandle.SYSTEM);
        if (targetUser != null) {
            userIdsToQuery.add(targetUser);
        }
        return userIdsToQuery;
    }

    /**
     * Retrieves the {@link Transition} for a given {@link Event} applied to a specific panelId
     * without triggering any changes to the state.
     */
    @Nullable
    public Transition peekPanelTransitionForEvent(@NonNull Event event, @NonNull String panelId) {
        PanelState state = StateManager.getPanelState(panelId);
        if (state == null) {
            Log.e(TAG, "panel state is null");
            return null;
        }
        return state.getTransition(event);
    }

    /**
     * Checks if the given panel is the Setup Wizard panel.
     *
     * @param panel The panel to check.
     * @return True if the panel is a TaskPanel and is the designated Setup Wizard panel.
     */
    public static boolean isSetupPanel(@Nullable Panel panel) {
        return panel instanceof TaskPanel && ((TaskPanel) panel).isSetupPanel();
    }
}

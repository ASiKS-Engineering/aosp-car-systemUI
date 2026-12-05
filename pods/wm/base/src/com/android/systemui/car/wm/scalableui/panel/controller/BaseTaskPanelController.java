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
package com.android.systemui.car.wm.scalableui.panel.controller;

import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.DEFAULT_COMPONENT_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.DEFAULT_INTENT_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.DEFAULT_TASK_USER_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.PERSISTENT_ACTIVITY_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.PERSISTENT_PACKAGE_TAG;
import static com.android.car.scalableui.loader.xml.parser.PanelControllerParser.UPDATABLE_INTENT_FILTER_TAG;

import android.annotation.NonNull;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.UserHandle;
import android.util.Log;

import androidx.annotation.CallSuper;
import androidx.annotation.GuardedBy;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.car.scalableui.model.PanelControllerMetadata;
import com.android.car.scalableui.panel.TaskPanelController;
import com.android.car.scalableui.panel.TaskPanelHandler;
import com.android.systemui.car.flags.Flag;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.wm.scalableui.panel.PanelUtils;

import dagger.assisted.Assisted;
import dagger.assisted.AssistedFactory;
import dagger.assisted.AssistedInject;

import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * A base controller for managing {@link com.android.systemui.car.wm.scalableui.panel.TaskPanel}.
 *
 * <p>This class provides a foundational implementation for {@link TaskPanelController},
 * handling common tasks such as initializing based on {@link PanelControllerMetadata},
 * managing persistent activities, setting a default component, and responding to
 * application installation and uninstallation events. Subclasses can extend this
 * class to implement specific panel behaviors.
 */
public class BaseTaskPanelController implements TaskPanelController {
    private static final String TAG = BaseTaskPanelController.class.getSimpleName();
    protected static final boolean DEBUG = Build.isDebuggable();
    private static final String DEFAULT_TASK_USER_SYSTEM = "SYSTEM";
    private static final String DEFAULT_TASK_USER_VISIBLE = "VISIBLE";
    private static final String PACKAGE_DATA_SCHEME = "package";
    protected final Context mContext;
    @NonNull
    private final Object mLock = new Object();
    @NonNull
    private final String mPanelId;
    @NonNull
    private final PanelControllerMetadata mPanelControllerMetadata;

    @NonNull
    private final PanelUtils mPanelUtils;
    protected final FlagManager mFlagManager;
    @Nullable
    private ComponentName mDefaultComponent;
    @NonNull
    private UserHandle mDefaultTaskUser = UserHandle.CURRENT;
    @Nullable
    private Intent mDefaultIntent;
    @NonNull
    private final List<Intent> mUpdateFilters = new ArrayList<>();
    @GuardedBy("mLock")
    @Nullable
    private TaskPanelHandler mTaskPanelHandler;
    @GuardedBy("mLock")
    @Nullable
    private BroadcastReceiver mAppsUpdateReceiver;
    @GuardedBy("mLock")
    @Nullable
    private BroadcastReceiver mUserSwitchReceiver;
    @GuardedBy("mLock")
    private final Map<UserHandle, Set<ComponentName>> mCachedPersistentActivities = new HashMap<>();

    /**
     * Constructs a new {@code BaseTaskPanelController}.
     *
     * @param context                 The application context.
     * @param panelId                 The unique ID of the panel.
     * @param panelControllerMetadata The metadata associated with this panel controller,
     *                                containing configuration information.
     * @param panelUtils              Utility class for panel queries.
     * @param flagManager             Manager for feature flags.
     */
    @AssistedInject
    public BaseTaskPanelController(@NonNull Context context, @Assisted String panelId,
            @NonNull @Assisted PanelControllerMetadata panelControllerMetadata,
            @NonNull PanelUtils panelUtils,
            @NonNull FlagManager flagManager) {
        mContext = context;
        mPanelId = panelId;
        mPanelControllerMetadata = panelControllerMetadata;
        mPanelUtils = panelUtils;
        mFlagManager = flagManager;
    }

    @AssistedFactory
    public interface Factory extends TaskPanelController.Factory<BaseTaskPanelController> {
        /**
         * Creates an instance of BaseTaskPanelController using the provided
         * PanelControllerMetadata.
         */
        BaseTaskPanelController create(String panelId, PanelControllerMetadata metadata);
    }

    @Override
    @CallSuper
    public void init() {
        mDefaultComponent = parseDefaultComponent(mPanelControllerMetadata);
        if (mFlagManager.isEnabled(Flag.RootTaskCluster)) {
            parseDefaultTaskUser(mPanelControllerMetadata);
        }
        mDefaultIntent = parseDefaultIntent(mPanelControllerMetadata);
        mUpdateFilters.addAll(parseUpdateFilters(mPanelControllerMetadata));
        registerApplicationUpdateReceiver();
        registerUserSwitchReceiver();
        updatePersistentActivities();
        logIfDebuggable(() -> "Panel Controller init: " + this);
    }

    @Override
    public void destroy() {
        synchronized (mLock) {
            if (mAppsUpdateReceiver != null) {
                try {
                    mContext.unregisterReceiver(mAppsUpdateReceiver);
                } catch (IllegalArgumentException e) {
                    Log.w(TAG, "Receiver not registered or already unregistered", e);
                }
                mAppsUpdateReceiver = null;
            }
            if (mUserSwitchReceiver != null) {
                try {
                    mContext.unregisterReceiver(mUserSwitchReceiver);
                } catch (IllegalArgumentException e) {
                    Log.w(TAG, "Receiver not registered or already unregistered", e);
                }
                mUserSwitchReceiver = null;
            }
            mCachedPersistentActivities.clear();
        }
        logIfDebuggable(() -> "Panel Controller destroyed");
    }

    private List<Intent> parseUpdateFilters(@NonNull PanelControllerMetadata metadata) {
        List<Intent> intents = new ArrayList<>();
        for (String s : metadata.getListConfiguration(UPDATABLE_INTENT_FILTER_TAG)) {
            Intent intent = getIntentFromString(s);
            if (intent != null) {
                intents.add(intent);
            }
        }
        return intents;
    }

    private ComponentName parseDefaultComponent(@NonNull PanelControllerMetadata metadata) {
        String defaultIntentString =
                metadata.getStringConfiguration(DEFAULT_COMPONENT_TAG);
        return defaultIntentString == null ? null : ComponentName.unflattenFromString(
                defaultIntentString);
    }


    private void parseDefaultTaskUser(@NonNull PanelControllerMetadata metadata) {
        String defaultTaskUser = metadata.getStringConfiguration(DEFAULT_TASK_USER_TAG);
        if (defaultTaskUser == null) return;

        // Supported values of DEFAULT_TASK_USER_TAG are "SYSTEM" and "VISIBLE".
        if (defaultTaskUser.equals(DEFAULT_TASK_USER_SYSTEM)) {
            mDefaultTaskUser = UserHandle.SYSTEM;
        } else if (!defaultTaskUser.equals(DEFAULT_TASK_USER_VISIBLE)) {
            throw new IllegalArgumentException("Invalid value specified for <"
                    + DEFAULT_TASK_USER_TAG + "> tag: " + defaultTaskUser);
        }
    }

    private Intent parseDefaultIntent(@NonNull PanelControllerMetadata metadata) {
        String intentString = metadata.getStringConfiguration(
                DEFAULT_INTENT_TAG);
        return getIntentFromString(intentString);
    }

    private void registerApplicationUpdateReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addDataScheme(PACKAGE_DATA_SCHEME);

        synchronized (mLock) {
            mAppsUpdateReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    updatePersistentActivities();
                }
            };
            mContext.registerReceiverAsUser(
                    mAppsUpdateReceiver,
                    UserHandle.ALL, // Necessary because CarSystemUi lives in User 0
                    filter,
                    /* broadcastPermission= */ null,
                    /* scheduler= */ null,
                    Context.RECEIVER_EXPORTED);
        }
    }

    private void registerUserSwitchReceiver() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_USER_SWITCHED);
        filter.addAction(Intent.ACTION_USER_UNLOCKED);
        synchronized (mLock) {
            mUserSwitchReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    updatePersistentActivities();
                }
            };
            // TODO(b/541310692): Refactor for MUMD, the TaskPanelController should stick to a
            // certain user.
            mContext.registerReceiverAsUser(
                    mUserSwitchReceiver,
                    UserHandle.ALL,
                    filter,
                    /* broadcastPermission= */ null,
                    /* scheduler= */ null,
                    Context.RECEIVER_EXPORTED);
        }
    }

    @VisibleForTesting
    void updatePersistentActivities() {
        synchronized (mLock) {
            Set<UserHandle> usersToUpdate = mCachedPersistentActivities.isEmpty()
                    ? Set.of(UserHandle.CURRENT)
                    : new HashSet<>(mCachedPersistentActivities.keySet());

            boolean hasChanged = false;

            for (UserHandle user : usersToUpdate) {
                Set<ComponentName> newActivities = fetchPersistentActivities(user);
                Set<ComponentName> previousActivities = mCachedPersistentActivities.get(user);

                if (previousActivities == null || !previousActivities.equals(newActivities)) {
                    mCachedPersistentActivities.put(user, newActivities);
                    hasChanged = true;
                }
            }

            if (hasChanged && mTaskPanelHandler != null) {
                mTaskPanelHandler.onApplicationChanged();
            }
        }
    }

    @NonNull
    private Set<ComponentName> fetchPersistentActivities(@Nullable UserHandle user) {
        UserHandle effectiveUser = user != null ? user : UserHandle.CURRENT;
        Set<ComponentName> newActivities = new HashSet<>();
        newActivities.addAll(
                mPanelUtils.queryIntentActivitiesFromFilters(mUpdateFilters, effectiveUser));
        newActivities.addAll(
                mPanelUtils.parsePersistentActivitiesFromPackages(mPanelControllerMetadata,
                        PERSISTENT_PACKAGE_TAG, effectiveUser));
        newActivities.addAll(parsePersistentActivities(mPanelControllerMetadata,
                PERSISTENT_ACTIVITY_TAG));
        return newActivities;
    }

    @NonNull
    protected String getPanelId() {
        return mPanelId;
    }

    protected void logIfDebuggable(Supplier<String> s) {
        if (DEBUG) {
            Log.d(TAG, mPanelId + ", " + s.get());
        }
    }

    @Nullable
    private Intent getIntentFromString(@Nullable String string) {
        if (string == null) {
            return null;
        }
        try {
            return Intent.parseUri(string, Intent.URI_INTENT_SCHEME);
        } catch (URISyntaxException e) {
            Log.e(TAG, "Fail to parse intent string" + string + ", e=" + e);
            return null;
        }
    }

    private Set<ComponentName> parsePersistentActivities(
            @NonNull PanelControllerMetadata panelControllerMetadata, @NonNull String configName) {
        Set<ComponentName> set = new HashSet<>();
        for (String item : panelControllerMetadata.getListConfiguration(configName)) {
            ComponentName componentName = ComponentName.unflattenFromString(item);
            if (componentName != null) {
                set.add(componentName);
            }
        }
        return set;
    }

    @Override
    public Intent getDefaultComponent() {
        final Intent intent;
        if (mDefaultComponent != null) {
            intent = new Intent();
            intent.setComponent(mDefaultComponent);
        } else if (mDefaultIntent != null) {
            intent = new Intent(mDefaultIntent); // make a copy for safety
        } else {
            intent = null;
        }
        logIfDebuggable(() -> "getDefaultComponent =  " + intent);
        return intent;
    }

    @Override
    @NonNull
    public UserHandle getDefaultTaskUser() {
        return mDefaultTaskUser;
    }

    @Override
    @NonNull
    public Set<ComponentName> getPersistentActivities(@Nullable UserHandle user) {
        UserHandle effectiveUser = user != null ? user : UserHandle.CURRENT;
        synchronized (mLock) {
            if (mCachedPersistentActivities.containsKey(effectiveUser)) {
                return Collections.unmodifiableSet(mCachedPersistentActivities.get(effectiveUser));
            }
            Set<ComponentName> newActivities = fetchPersistentActivities(effectiveUser);
            mCachedPersistentActivities.put(effectiveUser, newActivities);
            return Collections.unmodifiableSet(newActivities);
        }
    }

    @Override
    public void registerTaskPanelHandler(TaskPanelHandler taskPanelHandler) {
        synchronized (mLock) {
            mTaskPanelHandler = taskPanelHandler;
        }
    }

    @Override
    public boolean handles(ComponentName componentName, @Nullable UserHandle user) {
        return getPersistentActivities(user).contains(componentName);
    }

    @Override
    public String toString() {
        String persistentActivities = parsePersistentActivities(mPanelControllerMetadata,
                PERSISTENT_ACTIVITY_TAG).stream()
                .filter(Objects::nonNull)
                .map(ComponentName::toString)
                .collect(Collectors.joining("\n,"));
        String updateFilters = mUpdateFilters.stream()
                .filter(Objects::nonNull)
                .map(Intent::toString)
                .collect(Collectors.joining("\n,"));
        return "PanelController{"
                + "mPanelControllerMetadata=" + mPanelControllerMetadata
                + "\n, mPersistentActivities=" + persistentActivities
                + "\n, mDefaultComponent=" + getDefaultComponent()
                + (mFlagManager.isEnabled(Flag.RootTaskCluster)
                        ? ("\n, mDefaultTaskUser=" + getDefaultTaskUser()) : "")
                + "\n, mUpdateFilters=" + updateFilters
                + '}';
    }
}

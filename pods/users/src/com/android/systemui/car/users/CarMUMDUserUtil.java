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

package com.android.systemui.car.users;

import android.app.ActivityManager;
import android.car.CarOccupantZoneManager;
import android.os.UserHandle;
import android.os.UserManager;

import androidx.annotation.NonNull;

import com.android.systemui.process.ProcessWrapper;

import javax.inject.Inject;
import javax.inject.Singleton;

@Singleton
public class CarMUMDUserUtil {
    private final UserManager mUserManager;
    private final ActivityManager mActivityManager;
    private final ProcessWrapper mProcessWrapper;

    @Inject
    public CarMUMDUserUtil(UserManager userManager, ActivityManager activityManager,
            ProcessWrapper processWrapper) {
        mUserManager = userManager;
        mActivityManager = activityManager;
        mProcessWrapper = processWrapper;
    }

    /**
     * Helper function that returns {@code true} if the current system supports MUMD.
     */
    public boolean isMUMDSystemUI() {
        return mUserManager.isVisibleBackgroundFullUsersSupported();
    }

    /**
     * Helper function that returns {@code true} if the current SystemUI instance is the driver
     * (primary) SystemUI on an MUMD system.
     */
    public boolean isDriverMUMDSystemUI() {
        return isMUMDSystemUI()
                && !mUserManager.isVisibleBackgroundFullUsersOnDefaultDisplaySupported()
                && mProcessWrapper.isSystemUser();
    }

    /**
     * Helper function that returns {@code true} if the current instance of SystemUI is running as
     * a secondary user on MUMD system.
     */
    public boolean isSecondaryMUMDSystemUI() {
        UserHandle myUserHandle = mProcessWrapper.myUserHandle();
        return isMUMDSystemUI()
                && !myUserHandle.isSystem()
                && !mActivityManager.isProfileForeground(myUserHandle);
    }

    /**
     * Helper function that returns {@code true} if the current instance of SystemUI is running as
     * the system user on a MUPAND system.
     */
    public boolean isMUPANDSystemUI() {
        return mUserManager.isVisibleBackgroundFullUsersOnDefaultDisplaySupported()
                && mProcessWrapper.isSystemUser();
    }

    /**
     * Helper function that returns {@code true} if the specified displayId is associated with the
     * current SystemUI instance.
     */
    public boolean isCurrentSystemUIDisplay(
            @NonNull CarOccupantZoneManager carOccupantZoneManager,
            @NonNull CarOccupantZoneManager.OccupantZoneInfo occupantZone,
            int displayId) {
        if (!isMUMDSystemUI()) {
            return true;
        }
        return carOccupantZoneManager.getAllDisplaysForOccupant(occupantZone).stream().anyMatch(
                d -> d.getDisplayId() == displayId);
    }
}

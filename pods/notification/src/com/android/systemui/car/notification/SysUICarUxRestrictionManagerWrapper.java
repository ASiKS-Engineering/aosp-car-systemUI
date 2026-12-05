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

package com.android.systemui.car.notification;

import android.car.drivingstate.CarUxRestrictions;
import android.car.drivingstate.CarUxRestrictionsManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.car.notification.CarHeadsUpNotificationManager;
import com.android.car.notification.CarNotificationView;
import com.android.car.notification.CarUxRestrictionManagerWrapper;
import com.android.car.notification.PreprocessingManager;
import com.android.systemui.car.uxre.CarUxRestrictionsUtil;
import com.android.systemui.dagger.SysUISingleton;

import javax.inject.Inject;

/**
 * SystemUI-specific wrapper for {@link CarUxRestrictionManagerWrapper} that bridges UX restriction
 * updates from {@link CarUxRestrictionsUtil} to {@link CarUxRestrictionManagerWrapper} consumers.
 *
 * In CarSystemUI, {@link CarUxRestrictionsUtil} is the single source of truth and manages the
 * single process-level listener with {@link CarUxRestrictionsManager}.
 */
@SysUISingleton
public final class SysUICarUxRestrictionManagerWrapper extends CarUxRestrictionManagerWrapper
        implements CarUxRestrictionsUtil.OnUxRestrictionsChangedListener {

    private final CarUxRestrictionsUtil mCarUxRestrictionsUtil;

    @Inject
    public SysUICarUxRestrictionManagerWrapper(
            @NonNull CarUxRestrictionsUtil carUxRestrictionsUtil) {
        mCarUxRestrictionsUtil = carUxRestrictionsUtil;
    }

    void init() {
        mCarUxRestrictionsUtil.register(this);
    }

    @Override
    public void setCarHeadsUpNotificationManager(
            @Nullable CarHeadsUpNotificationManager carHeadsUpNotificationManager) {
        super.setCarHeadsUpNotificationManager(carHeadsUpNotificationManager);
        if (carHeadsUpNotificationManager != null) {
            carHeadsUpNotificationManager.onUxRestrictionsChanged(getCurrentCarUxRestrictions());
        }
    }

    @Override
    public void setCarNotificationView(@Nullable CarNotificationView carNotificationView) {
        super.setCarNotificationView(carNotificationView);
        if (carNotificationView != null) {
            carNotificationView.onUxRestrictionsChanged(getCurrentCarUxRestrictions());
        }
    }

    @Override
    public void setPreprocessingManager(@Nullable PreprocessingManager preprocessingManager) {
        super.setPreprocessingManager(preprocessingManager);
        if (preprocessingManager != null) {
            preprocessingManager.onUxRestrictionsChanged(getCurrentCarUxRestrictions());
        }
    }

    @Override
    public void onRestrictionsChanged(@NonNull CarUxRestrictions carUxRestrictions) {
        super.onUxRestrictionsChanged(carUxRestrictions);
    }

    @NonNull
    @Override
    public CarUxRestrictions getCurrentCarUxRestrictions() {
        return mCarUxRestrictionsUtil.getCurrentRestrictions();
    }

    @Override
    public void setCarUxRestrictionsManager(
            @Nullable CarUxRestrictionsManager carUxRestrictionsManager) {
        // No-op: CarUxRestrictionsUtil manages CarUxRestrictionsManager listener in CarSystemUI.
    }

    @VisibleForTesting
    void cleanup() {
        mCarUxRestrictionsUtil.unregister(this);
    }
}

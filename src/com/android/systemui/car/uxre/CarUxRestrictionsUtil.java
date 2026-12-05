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
package com.android.systemui.car.uxre;

import android.car.drivingstate.CarUxRestrictions;
import android.car.drivingstate.CarUxRestrictionsManager;
import android.util.Log;

import androidx.annotation.NonNull;

import com.android.systemui.car.CarServiceProvider;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import javax.inject.Inject;
import javax.inject.Singleton;

/**
 * Utility class for working with Car UX restrictions. Similar to CarServiceProvider, this class is
 * a global singleton that can be used in either SysUI or WM scopes.
 */
@Singleton
public class CarUxRestrictionsUtil {
    private static final String TAG = CarUxRestrictionsUtil.class.getSimpleName();
    private final Set<OnUxRestrictionsChangedListener> mObservers = new CopyOnWriteArraySet<>();
    @NonNull
    private CarUxRestrictions mCarUxRestrictions = getDefaultRestrictions();
    private final CarUxRestrictionsManager.OnUxRestrictionsChangedListener mListener =
            (carUxRestrictions) -> {
                mCarUxRestrictions = Objects.requireNonNullElseGet(carUxRestrictions,
                        CarUxRestrictionsUtil::getDefaultRestrictions);

                for (OnUxRestrictionsChangedListener observer : mObservers) {
                    observer.onRestrictionsChanged(mCarUxRestrictions);
                }
            };

    @Inject
    public CarUxRestrictionsUtil(CarServiceProvider carServiceProvider) {
        carServiceProvider.addListener(car -> {
            CarUxRestrictionsManager carUxRestrictionsManager =
                    car.getCarManager(CarUxRestrictionsManager.class);
            if (carUxRestrictionsManager == null) {
                Log.e(TAG, "CarUxRestrictionsManager not available");
                return;
            }
            carUxRestrictionsManager.registerListener(mListener);
            mListener.onUxRestrictionsChanged(
                    carUxRestrictionsManager.getCurrentCarUxRestrictions());
        });
    }

    /**
     * Registers a listener on this class for updates to CarUxRestrictions. Multiple listeners may
     * be registered.
     */
    public void register(OnUxRestrictionsChangedListener listener) {
        mObservers.add(listener);
        listener.onRestrictionsChanged(mCarUxRestrictions);
    }

    /**
     * Unregisters a registered listener
     */
    public void unregister(OnUxRestrictionsChangedListener listener) {
        mObservers.remove(listener);
    }

    @NonNull
    public CarUxRestrictions getCurrentRestrictions() {
        return mCarUxRestrictions;
    }

    @NonNull
    private static CarUxRestrictions getDefaultRestrictions() {
        return new CarUxRestrictions.Builder(
                true, CarUxRestrictions.UX_RESTRICTIONS_FULLY_RESTRICTED, 0)
                .build();
    }

    /**
     * Listener interface used to update clients on UxRestrictions changes
     */
    public interface OnUxRestrictionsChangedListener {
        /**
         * Called when CarUxRestrictions changes
         */
        void onRestrictionsChanged(@NonNull CarUxRestrictions carUxRestrictions);
    }
}

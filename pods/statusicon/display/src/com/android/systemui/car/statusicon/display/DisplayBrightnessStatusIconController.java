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

package com.android.systemui.car.statusicon.display;

import android.content.Context;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.provider.Settings;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.car.statusicon.base.StatusIconView;
import com.android.systemui.car.statusicon.base.StatusIconViewController;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.settings.UserTracker;
import com.android.systemui.util.settings.SystemSettings;

import dagger.assisted.Assisted;
import dagger.assisted.AssistedFactory;
import dagger.assisted.AssistedInject;

import java.util.concurrent.Executor;

/** A controller for display brightness status icon in the Quick Controls entry point area. */
public class DisplayBrightnessStatusIconController extends StatusIconViewController {

    private final Context mContext;
    private final Resources mResources;
    private final UserTracker mUserTracker;
    private final SystemSettings mSystemSettings;
    private final Handler mMainHandler;
    private final Executor mMainExecutor;
    private final int mBrightnessLowThreshold;
    private final int mBrightnessMediumThreshold;
    private final int mDefaultBrightness;

    private final Drawable mBrightnessAutoDrawable;
    private final Drawable mBrightnessEmptyDrawable;
    private final Drawable mBrightnessMediumDrawable;
    private final Drawable mBrightnessHighDrawable;

    private Drawable mBrightnessStatusIconDrawable;

    private final UserTracker.Callback mUserTrackerCallback =
            new UserTracker.Callback() {
                @Override
                public void onUserChanged(int newUser, Context userContext) {
                    registerBrightnessObserver();
                    updateStatus();
                }
            };

    private final ContentObserver mBrightnessObserver =
            new ContentObserver(null) {
                @Override
                public void onChange(boolean selfChange, Uri uri) {
                    mMainExecutor.execute(() -> updateStatus());
                }
            };

    @AssistedInject
    DisplayBrightnessStatusIconController(
            @Assisted StatusIconView view,
            CarSystemBarElementStatusBarDisableController disableController,
            CarSystemBarElementStateController stateController,
            Context context,
            UserTracker userTracker,
            SystemSettings systemSettings,
            @Main Handler mainHandler,
            @Main Executor mainExecutor,
            @Main Resources resources) {
        super(view, disableController, stateController);
        mContext = context;
        mResources = resources;
        mUserTracker = userTracker;
        mSystemSettings = systemSettings;
        mMainHandler = mainHandler;
        mMainExecutor = mainExecutor;
        mBrightnessLowThreshold =
                resources.getInteger(R.integer.config_brightness_low_threshold);
        mBrightnessMediumThreshold =
                resources.getInteger(R.integer.config_brightness_medium_threshold);
        mDefaultBrightness =
                resources.getInteger(R.integer.config_default_brightness);

        mBrightnessAutoDrawable = resources.getDrawable(
                R.drawable.car_ic_brightness_auto, context.getTheme());
        mBrightnessEmptyDrawable = resources.getDrawable(
                R.drawable.car_ic_brightness_empty, context.getTheme());
        mBrightnessMediumDrawable = resources.getDrawable(
                R.drawable.car_ic_brightness_medium, context.getTheme());
        mBrightnessHighDrawable = resources.getDrawable(
                R.drawable.car_ic_brightness_high, context.getTheme());
    }

    @AssistedFactory
    public interface Factory
            extends StatusIconViewController.Factory<DisplayBrightnessStatusIconController> {}

    @Override
    protected void onViewAttached() {
        super.onViewAttached();
        mUserTracker.addCallback(mUserTrackerCallback, mMainExecutor);
        registerBrightnessObserver();
        updateStatus();
    }

    @Override
    protected void onViewDetached() {
        super.onViewDetached();
        unregisterBrightnessObserver();
        mUserTracker.removeCallback(mUserTrackerCallback);
    }

    private boolean mBrightnessObserverRegistered = false;

    private void registerBrightnessObserver() {
        unregisterBrightnessObserver();
        int userId = mUserTracker.getUserId();
        mSystemSettings.registerContentObserverForUserSync(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
                /* notifyForDescendants= */ false,
                mBrightnessObserver,
                userId);
        mSystemSettings.registerContentObserverForUserSync(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                /* notifyForDescendants= */ false,
                mBrightnessObserver,
                userId);
        mBrightnessObserverRegistered = true;
    }

    private void unregisterBrightnessObserver() {
        if (!mBrightnessObserverRegistered) {
            return;
        }
        mSystemSettings.unregisterContentObserverSync(mBrightnessObserver);
        mBrightnessObserverRegistered = false;
    }

    @Override
    protected void updateStatus() {
        int userId = mUserTracker.getUserId();
        int brightnessMode = mSystemSettings.getIntForUser(
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                userId);

        if (brightnessMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
            mBrightnessStatusIconDrawable = mBrightnessAutoDrawable;
        } else {
            int brightness = mSystemSettings.getIntForUser(
                    Settings.System.SCREEN_BRIGHTNESS,
                    mDefaultBrightness,
                    userId);

            if (brightness <= mBrightnessLowThreshold) {
                mBrightnessStatusIconDrawable = mBrightnessEmptyDrawable;
            } else if (brightness <= mBrightnessMediumThreshold) {
                mBrightnessStatusIconDrawable = mBrightnessMediumDrawable;
            } else {
                mBrightnessStatusIconDrawable = mBrightnessHighDrawable;
            }
        }

        setIconDrawableToDisplay(mBrightnessStatusIconDrawable);
        onStatusUpdated();
    }

    /** Get the current brightness status icon in the QC entry point area. */
    @VisibleForTesting
    @Nullable
    Drawable getBrightnessStatusIconDrawable() {
        return mBrightnessStatusIconDrawable;
    }

    @VisibleForTesting
    Drawable getBrightnessAutoDrawable() {
        return mBrightnessAutoDrawable;
    }

    @VisibleForTesting
    Drawable getBrightnessEmptyDrawable() {
        return mBrightnessEmptyDrawable;
    }

    @VisibleForTesting
    Drawable getBrightnessMediumDrawable() {
        return mBrightnessMediumDrawable;
    }

    @VisibleForTesting
    Drawable getBrightnessHighDrawable() {
        return mBrightnessHighDrawable;
    }
}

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

package com.android.systemui.car.wm.scalableui;

import static android.car.CarOccupantZoneManager.INVALID_USER_ID;

import static com.android.wm.shell.automotive.mumd.common.AutoWmShellUtils.isDriverMUMDScalableUIEnabled;
import static com.android.wm.shell.automotive.mumd.common.AutoWmShellUtils.isMUMDScalableUIEnabled;
import static com.android.wm.shell.automotive.mumd.common.AutoWmShellUtils.isSecondaryMUMDScalableUIEnabled;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.Build;
import android.util.Log;

import com.android.systemui.car.flags.Flag;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.wm.CarWMUserHelper;
import com.android.systemui.car.wm.CarWMUserHelper.OccupantZoneChangeListener;
import com.android.wm.shell.automotive.mumd.host.AutoTransitionHandlerMediator;
import com.android.wm.shell.automotive.mumd.remote.internal.CarWmShellProxyController;
import com.android.wm.shell.dagger.WMSingleton;
import com.android.wm.shell.sysui.ConfigurationChangeListener;
import com.android.wm.shell.sysui.ShellController;
import com.android.wm.shell.sysui.ShellInit;

import java.util.List;

import javax.annotation.concurrent.GuardedBy;

/**
 * Class to include ScalableUI constructs that need to be initialized on startup.
 */
@WMSingleton
public class ScalableUIWMInitializer implements ConfigurationChangeListener {
    private static final String TAG = ScalableUIWMInitializer.class.getSimpleName();
    private static final boolean DEBUG = Build.IS_DEBUGGABLE;

    private final Context mContext;
    private final ActionConfigReader mActionConfigReader;
    private final PanelConfigReader mPanelConfigReader;
    private final PanelAutoTaskStackTransitionHandlerDelegate
            mPanelAutoTaskStackTransitionHandlerDelegate;
    private final ScalableUIDumpsys mScalableUIDumpsys;
    private final Object mLock = new Object();
    @GuardedBy("mLock")
    private Configuration mConfiguration;
    private final AutoTaskStackHelper mAutoTaskStackHelper;
    private final CarWmShellProxyController mProxyController;
    private final CarWMUserHelper mCarWMUserHelper;
    private final AutoTransitionHandlerMediator mAutoTransitionHandlerMediator;
    private final FlagManager mFlagManager;

    private Runnable mInitRunnable = this::init;
    private OccupantZoneChangeListener mOccupantZoneChangeListener = this::updateDisplayIdsForUser;

    public ScalableUIWMInitializer(Context context, ShellInit shellInit,
            ActionConfigReader actionConfigReader, PanelConfigReader panelConfigReader,
            PanelAutoTaskStackTransitionHandlerDelegate delegate,
            ScalableUIDumpsys scalableUIDumpsys, AutoTaskStackHelper autoTaskStackHelper,
            FlagManager flagManager, ShellController shellController,
            CarWmShellProxyController proxyController,
            CarWMUserHelper carWMUserHelper,
            AutoTransitionHandlerMediator autoTransitionHandlerMediator) {
        shellInit.addInitCallback(this::onInit, this);
        mContext = context;
        mActionConfigReader = actionConfigReader;
        mPanelConfigReader = panelConfigReader;
        mPanelAutoTaskStackTransitionHandlerDelegate = delegate;
        mScalableUIDumpsys = scalableUIDumpsys;
        mAutoTaskStackHelper = autoTaskStackHelper;
        shellController.addConfigurationChangeListener(this);
        mConfiguration = new Configuration(context.getResources().getConfiguration());
        mProxyController = proxyController;
        mCarWMUserHelper = carWMUserHelper;
        mAutoTransitionHandlerMediator = autoTransitionHandlerMediator;
        mFlagManager = flagManager;
    }

    /**
     * Initialize the WM components of ScalableUI.
     * For the system user, this will initialize the components immediately while for the secondary
     * MUMD users, this initialization will be performed once the proxy is connected.
     */
    public void onInit() {
        if (isSecondaryMUMDScalableUIEnabled()) {
            mProxyController.start(mInitRunnable);
            return;
        }
        mInitRunnable.run();
    }

    private void init() {
        mPanelAutoTaskStackTransitionHandlerDelegate.init();
        mPanelConfigReader.init();
        mActionConfigReader.init();
        mScalableUIDumpsys.init();

        if (mFlagManager.isEnabled(Flag.ScalableUIMainDisplayConfig)
                && isMUMDScalableUIEnabled()) {
            // When ScalableUIMainDisplayConfig is enabled, panel configuration depends on
            // occupant zone information. We need to reload panels once CarService is connected
            // and CarWMUserHelper is ready to provide display mapping information.
            mCarWMUserHelper.addCarServiceLifecycleListener(car -> reloadPanels());
        }

        if (isSecondaryMUMDScalableUIEnabled()) {
            updateDisplayIdsForUser();
        } else if (isDriverMUMDScalableUIEnabled()) {
            mCarWMUserHelper.addOccupantZoneChangeListener(mOccupantZoneChangeListener);
        }
    }

    private void updateDisplayIdsForUser() {
        int userId = isSecondaryMUMDScalableUIEnabled()
                ? mContext.getUserId()
                : mCarWMUserHelper.getUserIdForDisplay(mContext.getDisplayId());
        if (userId == INVALID_USER_ID) {
            if (isDriverMUMDScalableUIEnabled()) {
                userId = ActivityManager.getCurrentUser();
            } else {
                debugLog("onOccupantZonesChanged: INVALID_USER_ID");
                return;
            }
        }
        List<Integer> displayIds = mCarWMUserHelper.getDisplayIdsForUser(userId);
        if (displayIds.isEmpty()) {
            debugLog("onOccupantZonesChanged: displayIds empty");
            return;
        }
        debugLog("onOccupantZonesChanged: userId=" + userId + " displayIds=" + displayIds);
        if (isSecondaryMUMDScalableUIEnabled()) {
            mProxyController.updateDisplayIdsForUser(userId, displayIds);
        } else {
            mAutoTransitionHandlerMediator.updateDisplayIdsForUser(userId, displayIds);
        }
    }

    private void reloadPanels() {
        mAutoTaskStackHelper.reloadTaskConfigs();
        reloadDecorPanels();
        mActionConfigReader.init();
        mScalableUIDumpsys.init();
        if (isSecondaryMUMDScalableUIEnabled()) {
            updateDisplayIdsForUser();
        }
    }

    private void reloadDecorPanels() {
        synchronized (mLock) {
            mPanelConfigReader.reloadConfig(mConfiguration);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        debugLog("onConfigChanged" + newConfig);
        synchronized (mLock) {
            int diff = mConfiguration.updateFrom(newConfig);
            boolean orientationChanged = ((diff & ActivityInfo.CONFIG_ORIENTATION) != 0);
            boolean assetPathChanged = (diff & ActivityInfo.CONFIG_ASSETS_PATHS) != 0;
            boolean densityChanged = (diff & ActivityInfo.CONFIG_DENSITY) != 0;
            boolean screenSizeChanged = (diff & ActivityInfo.CONFIG_SCREEN_SIZE) != 0;
            boolean uiModeChanged = (diff & ActivityInfo.CONFIG_UI_MODE) != 0;
            debugLog("onConfigurationChanged: orientationChanged=" + orientationChanged
                    + " assetPathChanged=" + assetPathChanged
                    + " densityChanged=" + densityChanged
                    + " screenSizeChanged=" + screenSizeChanged
                    + " uiModeChanged=" + uiModeChanged);
            boolean structuralChanged = orientationChanged || assetPathChanged
                    || densityChanged || screenSizeChanged;
            if (structuralChanged) {
                reloadPanels();
            } else if (uiModeChanged) {
                reloadDecorPanels();
            }
        }
    }

    private void debugLog(String logMsg) {
        if (DEBUG) {
            Log.d(TAG, logMsg);
        }
    }
}

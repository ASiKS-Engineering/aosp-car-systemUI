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

package com.android.systemui.car.wm.scalableui;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.util.Log;

import com.android.car.scalableui.loader.xml.parser.HunPanelParser;
import com.android.car.scalableui.manager.StateManager;
import com.android.car.scalableui.model.PanelState;
import com.android.car.scalableui.panel.PanelUpdatePublisher;
import com.android.systemui.car.flags.FlagManager;
import com.android.systemui.car.users.CarMUMDUserUtil;
import com.android.systemui.car.wm.CarWMUserHelper;
import com.android.systemui.car.wm.scalableui.panel.DecorPanel;
import com.android.systemui.car.wm.scalableui.panel.SysUIPanel;
import com.android.systemui.car.wm.scalableui.panel.TaskPanel;
import com.android.systemui.car.wm.scalableui.panel.panelupdates.PanelConfigReadStateMonitor;
import com.android.systemui.car.wm.scalableui.panel.panelupdates.PanelUpdateConsumer;
import com.android.systemui.car.wm.scalableui.panel.panelupdates.ScalableUIPanelUpdateImpl;
import com.android.systemui.car.wm.scalableui.systemwindow.HunWindow;
import com.android.wm.shell.automotive.mumd.host.AutoTransitionHandlerMediator;
import com.android.wm.shell.automotive.mumd.remote.internal.CarWmShellProxyController;
import com.android.wm.shell.dagger.WMSingleton;
import com.android.wm.shell.sysui.ShellController;
import com.android.wm.shell.sysui.ShellInit;

import dagger.Lazy;
import dagger.Module;
import dagger.Provides;

import java.util.Optional;

/**
 * Dagger module to provide ScalableUI-related dependencies.
 */
@Module
public abstract class ScalableUIWMModule {
    private static final String TAG = ScalableUIWMModule.class.getSimpleName();

    @WMSingleton
    @Provides
    static Optional<PanelConfigReader> providesPanelConfigReader(
            Context context,
            TaskPanel.Factory taskPanelFactory,
            DecorPanel.Factory decorPanelFactory,
            SysUIPanel.Factory sysUiPanelFactory,
            PanelConfigReadStateMonitor panelConfigMonitor,
            FlagManager flagManager,
            CarWMUserHelper carWMUserHelper,
            CarMUMDUserUtil carMUMDUserUtil
    ) {
        if (ScalableUIUtils.isScalableUIEnabled(context, flagManager)) {
            return Optional.of(new PanelConfigReader(
                    context,
                    taskPanelFactory,
                    decorPanelFactory,
                    sysUiPanelFactory,
                    panelConfigMonitor,
                    flagManager,
                    carWMUserHelper,
                    carMUMDUserUtil));
        }
        return Optional.empty();
    }

    @WMSingleton
    @Provides
    static Optional<ActionConfigReader> providesActionConfigReader(Context context,
            FlagManager flagManager) {
        if (ScalableUIUtils.isScalableUIEnabled(context, flagManager)) {
            return Optional.of(new ActionConfigReader(context, flagManager));
        }
        return Optional.empty();
    }

    @WMSingleton
    @Provides
    static Optional<ScalableUIWMInitializer> provideScalableUIInitializer(ShellInit shellInit,
            Context context,
            Optional<ActionConfigReader> actionConfigReaderOptional,
            Optional<PanelConfigReader> panelConfigReaderOptional,
            Lazy<PanelAutoTaskStackTransitionHandlerDelegate> delegate,
            ScalableUIDumpsys scalableUIDumpsys,
            FlagManager flagManager,
            AutoTaskStackHelper autoTaskStackHelper,
            ShellController shellController,
            CarWmShellProxyController proxyController,
            CarWMUserHelper carWMUserHelper,
            AutoTransitionHandlerMediator autoTransitionHandlerMediator) {
        if (ScalableUIUtils.isScalableUIEnabled(context, flagManager)
                && panelConfigReaderOptional.isPresent()) {
            return Optional.of(
                    new ScalableUIWMInitializer(context, shellInit,
                            actionConfigReaderOptional.get(),
                            panelConfigReaderOptional.get(), delegate.get(), scalableUIDumpsys,
                            autoTaskStackHelper, flagManager, shellController,
                            proxyController, carWMUserHelper, autoTransitionHandlerMediator));
        }
        return Optional.empty();
    }

    @WMSingleton
    @Provides
    static FlagManager provideFlagManager(Context context) {
        return new FlagManager(context);
    }

    @WMSingleton
    @Provides
    static Optional<ScalableUIPanelUpdateImpl> provideScalableUIPanelUpdateImpl(Context context,
            FlagManager flagManager) {
        if (ScalableUIUtils.isScalableUIEnabled(context, flagManager)) {
            return Optional.of(new ScalableUIPanelUpdateImpl());
        }
        return Optional.empty();
    }

    @WMSingleton
    @Provides
    static Optional<PanelUpdatePublisher> providePanelUpdatePublisher(
            Optional<ScalableUIPanelUpdateImpl> scalableUIPanelUpdateOptional) {
        if (scalableUIPanelUpdateOptional.isPresent()) {
            return Optional.of(scalableUIPanelUpdateOptional.get());
        }
        return Optional.empty();
    }

    @WMSingleton
    @Provides
    static Optional<PanelUpdateConsumer> providePanelUpdateConsumer(
            Optional<ScalableUIPanelUpdateImpl> scalableUIPanelUpdateOptional) {
        if (scalableUIPanelUpdateOptional.isPresent()) {
            return Optional.of(scalableUIPanelUpdateOptional.get());
        }
        return Optional.empty();
    }

    @WMSingleton
    @Provides
    static Optional<HunWindow> provideHunWindow(Context context, DisplayManager displayManager,
            Optional<PanelUpdateConsumer> consumer, EventDispatcher dispatcher) {
        if (consumer.isPresent()) {
            PanelState panelState = StateManager.getPanelState(HunPanelParser.HUN_PANEL_ID);
            if (panelState == null) {
                Log.w(TAG, "HunWindow not initialized because PanelState for HUN_PANEL_ID "
                        + "is null.");
                return Optional.empty();
            }
            try {
                return Optional.of(
                        new HunWindow(context, displayManager, consumer.get(), dispatcher,
                                panelState.getDisplayId()));
            } catch (IllegalStateException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }
}

/*
 * Copyright (C) 2019 The Android Open Source Project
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

package com.android.systemui;

import com.android.systemui.bundle.core.PodModuleCore;
import com.android.systemui.bundle.legacy.PodModuleLegacy;
import com.android.systemui.car.keyguard.bouncer.CarSceneContainerFrameworkModule;
import com.android.systemui.car.wm.scalableui.EventDispatcher;
import com.android.systemui.car.wm.scalableui.ScalableUIWMInitializer;
import com.android.systemui.car.wm.scalableui.configuration.SystemUiConfigurationProvider;
import com.android.systemui.car.wm.scalableui.panel.TaskPanelInfoRepository;
import com.android.systemui.car.wm.scalableui.panel.panelupdates.PanelConfigReadStateMonitor;
import com.android.systemui.car.wm.scalableui.systemwindow.SystemUiWindowProvider;
import com.android.systemui.dagger.DependencyProvider;
import com.android.systemui.dagger.SysUIComponent;
import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.dagger.SystemUIModule;
import com.android.systemui.shade.ShadeDisplayAwareWindowWithoutShadeModule;
import com.android.wm.shell.RootTaskDisplayAreaOrganizer;

import dagger.BindsInstance;
import dagger.Subcomponent;

import java.util.Optional;

/**
 * Dagger Subcomponent for Core SysUI.
 */
@SysUISingleton
@Subcomponent(modules = {
        CarComponentBinder.class,
        DependencyProvider.class,
        SystemUIModule.class,
        PodModuleCar.class,
        PodModuleCore.class,
        PodModuleLegacy.class,
        CarSystemUICoreStartableModule.class,
        CarSystemUIModule.class,
        CarSystemUIBinder.class,
        CarSceneContainerFrameworkModule.class,
        ShadeDisplayAwareWindowWithoutShadeModule.class
})
public interface CarSysUIComponent extends SysUIComponent {

    /**
     * Builder for a CarSysUIComponent.
     */
    @Subcomponent.Builder
    interface Builder extends SysUIComponent.Builder {
        @BindsInstance
        Builder setRootTaskDisplayAreaOrganizer(Optional<RootTaskDisplayAreaOrganizer> r);

        /**
         * Sets an optional {@link ScalableUIWMInitializer} for the builder.
         */
        @BindsInstance
        Builder setScalableUIWMInitializer(Optional<ScalableUIWMInitializer> initializer);

        /**
         * Sets the ScalableUI {@link TaskPanelInfoRepository} for the builder.
         */
        @BindsInstance
        Builder setTaskPanelInfoRepository(TaskPanelInfoRepository repository);

        /**
         * Sets the ScalableUI {@link EventDispatcher} for the builder.
         */
        @BindsInstance
        Builder setScalableUIEventDispatcher(EventDispatcher dispatcher);

        /**
         * Sets the {@link SystemUiWindowProvider} for the builder.
         */
        @BindsInstance
        Builder setSystemUiWindowProvider(SystemUiWindowProvider provider);

        /**
         * Sets the {@link SystemUiConfigurationProvider} for the builder.
         */
        @BindsInstance
        Builder setSystemUiConfigurationProvider(SystemUiConfigurationProvider provider);

        /**
         * Sets the {@link PanelConfigReadStateMonitor} for the builder.
         */
        @BindsInstance
        Builder setPanelConfigReadStateMonitor(PanelConfigReadStateMonitor monitor);

        CarSysUIComponent build();
    }
}

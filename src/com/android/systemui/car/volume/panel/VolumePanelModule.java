/*
 * Copyright (C) 2026 ASiKS Engineering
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

package com.android.systemui.car.volume.panel;

import static com.android.systemui.car.volume.panel.VolumePanelViewController.OVERLAY_TYPE_VOLUME_PANEL;

import com.android.systemui.car.flexibleui.CarSystemBarElementController;
import com.android.systemui.car.window.OverlayViewController;
import com.android.systemui.car.window.OverlayViewMediator;

import dagger.Binds;
import dagger.Module;
import dagger.multibindings.ClassKey;
import dagger.multibindings.IntoMap;
import dagger.multibindings.StringKey;

/** Dagger bindings for the pull-down volume panel. */
@Module
public abstract class VolumePanelModule {

    /** Overlay controller for the "volume_panel" container of the overlay window. */
    @Binds
    @IntoMap
    @StringKey(OVERLAY_TYPE_VOLUME_PANEL)
    abstract OverlayViewController bindVolumePanelViewController(
            VolumePanelViewController controller);

    /** Mediator, enabled via config_carSystemUIOverlayViewsMediators. */
    @Binds
    @IntoMap
    @ClassKey(VolumePanelViewMediator.class)
    abstract OverlayViewMediator bindVolumePanelViewMediator(VolumePanelViewMediator mediator);

    /** Controller of the grab handle in the top system bar (systemui:controller). */
    @Binds
    @IntoMap
    @ClassKey(VolumePanelHandleController.class)
    abstract CarSystemBarElementController.Factory bindVolumePanelHandleControllerFactory(
            VolumePanelHandleController.Factory factory);
}

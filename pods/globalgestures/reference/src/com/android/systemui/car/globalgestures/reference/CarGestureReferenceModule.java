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

package com.android.systemui.car.globalgestures.reference;

import static com.android.systemui.car.globalgestures.base.CarGestureBaseModule.GesturePriority;

import com.android.systemui.car.globalgestures.base.CarGestureHandler;

import dagger.Binds;
import dagger.Module;
import dagger.multibindings.IntoMap;

/**
 * Dagger module to facilitate bindings for CarSystemUI reference gesture handlers.
 */
@Module
public abstract class CarGestureReferenceModule {

    @Binds
    @IntoMap
    @GesturePriority(1)
    abstract CarGestureHandler bindTopEdgeSwipeHandler(
            TopEdgeSwipeHandler handler);

    @Binds
    @IntoMap
    @GesturePriority(2)
    abstract CarGestureHandler bindThreeFingerDownSwipeHandler(
            ThreeFingerDownSwipeHandler handler);
}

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

package com.android.systemui.car.globalgestures.base;

import com.android.systemui.CoreStartable;

import java.util.Map;

import dagger.Binds;
import dagger.MapKey;
import dagger.Module;
import dagger.multibindings.ClassKey;
import dagger.multibindings.IntoMap;
import dagger.multibindings.Multibinds;

/**
 * Dagger module to facilitate bindings for CarSystemUI gesture handlers.
 * Handlers can bind to this set using @IntoSet.
 */
@Module
public abstract class CarGestureBaseModule {
    @Multibinds
    abstract Map<Integer, CarGestureHandler> bindGestureHandlerMap();

    @Binds
    @IntoMap
    @ClassKey(CarGestureRouter.class)
    abstract CoreStartable bindCarGestureRouter(CarGestureRouter startable);

    /**
     * Integer key to be used by the gesture handler map bindings. The lower the priority value,
     * the higher the priority the handler will be.
     */
    @MapKey
    public @interface GesturePriority {
        int value();
    }
}

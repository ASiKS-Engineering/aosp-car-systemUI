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

import android.view.MotionEvent;

/**
 * Interface for defining custom gestural interaction in CarSystemUI.
 */
public interface CarGestureHandler {

    /**
     * Evaluates whether this handler wants to intercept and handle the active motion event stream.
     *
     * @param event The current motion event.
     * @return {@code true} if the handler recognizes and intercepts the gesture, {@code false}
     *         otherwise.
     */
    boolean onMotionEvent(MotionEvent event);
}

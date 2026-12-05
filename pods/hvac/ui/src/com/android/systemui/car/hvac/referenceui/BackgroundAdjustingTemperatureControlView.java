/*
 * Copyright (C) 2021 The Android Open Source Project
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

package com.android.systemui.car.hvac.referenceui;

import android.car.VehiclePropertyIds;
import android.car.hardware.CarPropertyValue;
import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.Nullable;

import com.android.systemui.car.hvac.TemperatureControlView;
import com.android.systemui.car.hvac.ui.R;

/**
 * {@link TemperatureControlView} with an added feature of the temperature control bar background
 * adjusting based on the temperature set vs current temperature.
 */
public class BackgroundAdjustingTemperatureControlView extends TemperatureControlView {

    private static final String TAG = "BgAdjTemperatureCtlView";

    private float mCurrentAmbientTempC = Float.NaN;

    private static final int[] STATE_HVAC_WARM = {R.attr.hvacStateWarm};
    private static final int[] STATE_HVAC_COLD = {R.attr.hvacStateCold};
    private static final int[] STATE_HVAC_UNAVAILABLE = {R.attr.hvacStateUnavailable};

    public BackgroundAdjustingTemperatureControlView(Context context,
            @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void onPropertyChanged(CarPropertyValue value) {
        if (value.getPropertyId() == VehiclePropertyIds.HVAC_TEMPERATURE_CURRENT) {
            mCurrentAmbientTempC = (Float) value.getValue();
        }
        // This will call updateTemperatureView() which posts updateTemperatureViewUiThread()
        super.onPropertyChanged(value);
    }

    @Override
    protected void updateTemperatureViewUiThread() {
        super.updateTemperatureViewUiThread();
        // Update drawable state to trigger background color animation in XML selector
        refreshDrawableState();
    }

    @Override
    public int[] onCreateDrawableState(int extraSpace) {
        final int[] drawableState = super.onCreateDrawableState(extraSpace + 2);

        if (!isTemperatureAvailableForChange()) {
            mergeDrawableStates(drawableState, STATE_HVAC_UNAVAILABLE);
            return drawableState;
        }

        if (!Float.isNaN(mCurrentAmbientTempC)) {
            if (getCurrentTempC() > mCurrentAmbientTempC) {
                mergeDrawableStates(drawableState, STATE_HVAC_WARM);
            } else if (getCurrentTempC() < mCurrentAmbientTempC) {
                mergeDrawableStates(drawableState, STATE_HVAC_COLD);
            }
        }
        return drawableState;
    }
}

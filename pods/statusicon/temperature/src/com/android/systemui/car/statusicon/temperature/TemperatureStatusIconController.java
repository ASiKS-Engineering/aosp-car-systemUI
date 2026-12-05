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

package com.android.systemui.car.statusicon.temperature;

import static android.car.VehicleAreaSeat.SEAT_UNKNOWN;
import static android.car.VehiclePropertyIds.ENV_OUTSIDE_TEMPERATURE;
import static android.car.VehiclePropertyIds.HVAC_TEMPERATURE_DISPLAY_UNITS;

import android.car.VehicleUnit;
import android.car.hardware.CarPropertyValue;
import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import android.os.Build;
import android.util.Log;

import com.android.systemui.car.CarServiceProvider;
import com.android.systemui.car.flexibleui.CarSystemBarElementController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.car.flexibleui.layout.CarSystemBarTextView;

import dagger.assisted.Assisted;
import dagger.assisted.AssistedFactory;
import dagger.assisted.AssistedInject;

/** A controller for the current VHAL temperature view. */
public class TemperatureStatusIconController
        extends CarSystemBarElementController<CarSystemBarTextView> {

    private static final String TAG = TemperatureStatusIconController.class.getSimpleName();
    private static final boolean DEBUG = Build.IS_DEBUGGABLE;

    private static final int[] SENSOR_PROPERTIES = {
            ENV_OUTSIDE_TEMPERATURE,
            HVAC_TEMPERATURE_DISPLAY_UNITS
    };

    private final Context mContext;
    private final CarServiceProvider mCarServiceProvider;
    private final String mTemperatureFormatCelsius;
    private final String mTemperatureFormatFahrenheit;
    private CarPropertyManager mCarPropertyManager;
    private boolean mIsTemperatureAvailable = false;
    private float mTemperatureValueInCelsius;
    private int mTemperatureUnit;

    private final CarPropertyManager.CarPropertyEventCallback mPropertyEventCallback =
            new CarPropertyManager.CarPropertyEventCallback() {
                @Override
                public void onChangeEvent(CarPropertyValue value) {
                    handleTemperaturePropertyChange(value.getPropertyId(), value);
                }
                @Override
                public void onErrorEvent(int propId, int zone) {
                    Log.w(TAG, "Could not handle " + propId + " change event in zone " + zone);
                }
            };


    private final CarServiceProvider.CarServiceOnConnectedListener mCarServiceLifecycleListener =
            car -> {
                mCarPropertyManager = car.getCarManager(CarPropertyManager.class);
                if (mCarPropertyManager == null) {
                    return;
                }
                initializeHvacProperties();
                registerHvacPropertyEventListeners();
            };

    @AssistedInject
    protected TemperatureStatusIconController(
            @Assisted CarSystemBarTextView view,
            CarSystemBarElementStatusBarDisableController disableController,
            CarSystemBarElementStateController stateController,
            Context context,
            CarServiceProvider carServiceProvider) {
        super(view, disableController, stateController);
        mContext = context;
        mCarServiceProvider = carServiceProvider;

        mTemperatureFormatCelsius = mContext.getResources().getString(
                R.string.statusicon_temperature_format_celsius);
        mTemperatureFormatFahrenheit = mContext.getResources().getString(
                R.string.statusicon_temperature_format_fahrenheit);
    }

    @AssistedFactory
    public interface Factory extends
            CarSystemBarElementController.Factory<CarSystemBarTextView,
                    TemperatureStatusIconController> {
    }

    @Override
    protected void onViewAttached() {
        super.onViewAttached();
        mCarServiceProvider.addListener(mCarServiceLifecycleListener);
    }

    @Override
    protected void onViewDetached() {
        super.onViewDetached();
        updateTemperatureAvailability(false);
        mCarServiceProvider.removeListener(mCarServiceLifecycleListener);
        if (mCarPropertyManager != null) {
            mCarPropertyManager.unsubscribePropertyEvents(mPropertyEventCallback);
        }
    }

    @Override
    protected boolean shouldBeVisible() {
        return mIsTemperatureAvailable;
    }

    private void initializeHvacProperties() {
        int temperatureAreaId =
                mCarPropertyManager.getAreaId(ENV_OUTSIDE_TEMPERATURE, SEAT_UNKNOWN);
        mTemperatureValueInCelsius =
                mCarPropertyManager.getFloatProperty(ENV_OUTSIDE_TEMPERATURE, temperatureAreaId);
        int unitAreaId =
                mCarPropertyManager.getAreaId(HVAC_TEMPERATURE_DISPLAY_UNITS, SEAT_UNKNOWN);
        mTemperatureUnit =
                mCarPropertyManager.getIntProperty(HVAC_TEMPERATURE_DISPLAY_UNITS, unitAreaId);
        updateHvacProperties();
        updateTemperatureAvailability(true);
    }

    private void registerHvacPropertyEventListeners() {
        for (Integer propertyId : SENSOR_PROPERTIES) {
            mCarPropertyManager.subscribePropertyEvents(propertyId, mPropertyEventCallback);
        }
    }

    private void handleTemperaturePropertyChange(int propertyId, CarPropertyValue value) {
        switch (propertyId) {
            case ENV_OUTSIDE_TEMPERATURE -> mTemperatureValueInCelsius = (float) value.getValue();
            case HVAC_TEMPERATURE_DISPLAY_UNITS -> mTemperatureUnit = (Integer) value.getValue();
            default -> {
                logIfDebuggable("Unknown property" + value);
                return;
            }
        }
        updateHvacProperties();
    }

    private void updateHvacProperties() {
        boolean displayInFahrenheit = mTemperatureUnit == VehicleUnit.FAHRENHEIT;
        float tempToDisplay = displayInFahrenheit ? celsiusToFahrenheit(
                mTemperatureValueInCelsius)
                : mTemperatureValueInCelsius;
        String temperatureString =
                String.format(
                        displayInFahrenheit
                                ? mTemperatureFormatFahrenheit
                                : mTemperatureFormatCelsius,
                        tempToDisplay
                );

        logIfDebuggable("New sensor string is " + temperatureString);
        updateTemperatureText(temperatureString);
    }

    private void updateTemperatureText(String text) {
        mView.setText(text);
    }

    private void updateTemperatureAvailability(boolean available) {
        if (mIsTemperatureAvailable == available) {
            return;
        }
        mIsTemperatureAvailable = available;
        updateVisibility();
    }

    private float celsiusToFahrenheit(float tempC) {
        return (tempC * 9f / 5f) + 32;
    }

    private void logIfDebuggable(String msg) {
        if (DEBUG) {
            Log.d(TAG, msg);
        }
    }
}

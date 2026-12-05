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

package com.android.systemui.car.hvac;

import static android.car.VehiclePropertyIds.HVAC_POWER_ON;
import static android.car.VehiclePropertyIds.HVAC_TEMPERATURE_SET;

import android.car.hardware.CarPropertyConfig;
import android.car.hardware.CarPropertyValue;
import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.systemui.car.flexibleui.CarSystemBarElement;
import com.android.systemui.car.flexibleui.CarSystemBarElementFlags;
import com.android.systemui.car.flexibleui.CarSystemBarElementResolver;
import com.android.systemui.car.hvac.ui.R;

import java.util.List;

public class TemperatureControlView extends LinearLayout implements HvacView, CarSystemBarElement {
    protected static final int BUTTON_REPEAT_INTERVAL_MS = 500;
    protected TextView mTempTextView;
    protected TextView mOffTextView;
    protected ImageView mIncreaseButton;
    protected ImageView mDecreaseButton;

    private static final int INVALID_ID = -1;

    /**
     * @see android.car.VehiclePropertyIds#HVAC_TEMPERATURE_SET
     */
    private static final int HVAC_TEMPERATURE_SET_CONFIG_ARRAY_SIZE = 6;

    private final int mAreaId;

    private final Class<?> mElementControllerClassAttr;
    private final int mSystemBarDisableFlags;
    private final int mSystemBarDisable2Flags;
    private final boolean mDisableForLockTaskModeLocked;

    private boolean mPowerOn = false;
    private boolean mDisableViewIfPowerOff = false;
    private boolean mTemperatureSetAvailable = false;
    private HvacPropertySetter mHvacPropertySetter;
    private String mTempInDisplay;
    private float mMinTempC;
    private float mMinTempF;
    private float mMaxTempC;
    private String mTemperatureFormatCelsius;
    private String mTemperatureFormatFahrenheit;

    private float mTemperatureIncrementCelsius;
    private float mTemperatureIncrementFahrenheit;
    private float mCurrentTempC = -1.0f;
    private boolean mDisplayInFahrenheit = true;
    private float mDisabledAlpha;

    public TemperatureControlView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        TypedArray typedArray = context.obtainStyledAttributes(attrs, R.styleable.HvacView);
        mAreaId = typedArray.getInt(R.styleable.HvacView_hvacAreaId, INVALID_ID);

        mTemperatureFormatCelsius =
                getResources().getString(R.string.hvac_temperature_format_celsius);
        mTemperatureFormatFahrenheit =
                getResources().getString(R.string.hvac_temperature_format_fahrenheit);
        mTemperatureIncrementCelsius =
                getResources().getFloat(R.fraction.celsius_temperature_increment);
        mTemperatureIncrementFahrenheit =
                getResources().getFloat(R.fraction.fahrenheit_temperature_increment);

        mMinTempC = getResources().getFloat(R.dimen.hvac_min_value_celsius);
        mMinTempF = getResources().getFloat(R.dimen.hvac_min_value_fahrenheit);
        mMaxTempC = getResources().getFloat(R.dimen.hvac_max_value_celsius);

        TypedValue typedValue = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.disabledAlpha, typedValue, true);
        mDisabledAlpha = typedValue.type == TypedValue.TYPE_FLOAT ? typedValue.getFloat() : 0.38f;

        mElementControllerClassAttr =
                CarSystemBarElementResolver.getElementControllerClassFromAttributes(context, attrs);
        mSystemBarDisableFlags =
                CarSystemBarElementFlags.getStatusBarManagerDisableFlagsFromAttributes(
                        context, attrs);
        mSystemBarDisable2Flags =
                CarSystemBarElementFlags.getStatusBarManagerDisable2FlagsFromAttributes(
                        context, attrs);
        mDisableForLockTaskModeLocked =
                CarSystemBarElementFlags.getDisableForLockTaskModeLockedFromAttributes(
                        context, attrs);
    }

    @Override
    public void onFinishInflate() {
        super.onFinishInflate();
        mTempTextView = requireViewById(R.id.hvac_temperature_text);
        mOffTextView = requireViewById(R.id.hvac_off_text);
        mIncreaseButton = requireViewById(R.id.hvac_increase_button);
        mDecreaseButton = requireViewById(R.id.hvac_decrease_button);

        initButtons();
        updateTemperatureView();
    }

    @Override
    public void onHvacTemperatureUnitChanged(boolean usesFahrenheit) {
        mDisplayInFahrenheit = usesFahrenheit;
        updateTemperatureView();
    }

    @Override
    public void onPropertyChanged(CarPropertyValue value) {
        if (value.getPropertyId() == HVAC_TEMPERATURE_SET) {
            mCurrentTempC = (Float) value.getValue();
            mTemperatureSetAvailable = value.getStatus() == CarPropertyValue.STATUS_AVAILABLE;
        }

        if (value.getPropertyId() == HVAC_POWER_ON) {
            mPowerOn = (Boolean) value.getValue();
        }
        updateTemperatureView();
    }

    @Override
    public @HvacController.HvacProperty Integer getHvacPropertyToView() {
        return HVAC_TEMPERATURE_SET;
    }

    @Override
    public @HvacController.AreaId Integer getAreaId() {
        return mAreaId;
    }

    @Override
    public void setHvacPropertySetter(HvacPropertySetter hvacPropertySetter) {
        mHvacPropertySetter = hvacPropertySetter;
    }

    @Override
    public void setDisableViewIfPowerOff(boolean disableViewIfPowerOff) {
        mDisableViewIfPowerOff = disableViewIfPowerOff;
    }

    @Override
    public void setConfigInfo(CarPropertyConfig<?> carPropertyConfig) {
        List<Integer> configArray = carPropertyConfig.getConfigArray();
        if (configArray.size() != HVAC_TEMPERATURE_SET_CONFIG_ARRAY_SIZE) {
            return;
        }
        // Need to divide by 10 because config array values are
        // temperature values that have been multiplied by 10.
        mMinTempC = configArray.get(0) / 10f;
        mMaxTempC = configArray.get(1) / 10f;
        mTemperatureIncrementCelsius = configArray.get(2) / 10f;
        mMinTempF = configArray.get(3) / 10f;
        mTemperatureIncrementFahrenheit = configArray.get(5) / 10f;
    }

    @Override
    public void onLocaleListChanged() {
        updateTemperatureView();
    }

    /** Returns {@code true} if temperature should be available for change. */
    public boolean isTemperatureAvailableForChange() {
        return HvacUtils.shouldAllowControl(mDisableViewIfPowerOff, mPowerOn)
                && mTemperatureSetAvailable
                && mHvacPropertySetter != null;
    }

    /** Set the {@link OnClickListener} for the temperature view. */
    public void setTemperatureButtonClickListener(OnClickListener onClickListener) {
        this.setOnClickListener(onClickListener);
    }

    @Override
    public Class<?> getElementControllerClass() {
        if (mElementControllerClassAttr != null) {
            return mElementControllerClassAttr;
        }
        return null;
    }

    @Override
    public int getSystemBarDisableFlags() {
        return mSystemBarDisableFlags;
    }

    @Override
    public int getSystemBarDisable2Flags() {
        return mSystemBarDisable2Flags;
    }

    @Override
    public boolean disableForLockTaskModeLocked() {
        return mDisableForLockTaskModeLocked;
    }

    protected void updateTemperatureViewUiThread() {
        mTempTextView.setText(mTempInDisplay);

        boolean canChangeTemperature = isTemperatureAvailableForChange();
        float alpha = canChangeTemperature ? 1.0f : mDisabledAlpha;

        mTempTextView.setVisibility(canChangeTemperature ? View.VISIBLE : View.INVISIBLE);
        mOffTextView.setVisibility(canChangeTemperature ? View.GONE : View.VISIBLE);
        mOffTextView.setAlpha(alpha);

        mIncreaseButton.setVisibility(View.VISIBLE);
        mIncreaseButton.setEnabled(canChangeTemperature);
        mIncreaseButton.setAlpha(alpha);

        mDecreaseButton.setVisibility(View.VISIBLE);
        mDecreaseButton.setEnabled(canChangeTemperature);
        mDecreaseButton.setAlpha(alpha);
    }

    protected String getTempInDisplay() {
        return mTempInDisplay;
    }

    protected float getCurrentTempC() {
        return mCurrentTempC;
    }

    @VisibleForTesting
    String getTempFormatInFahrenheit() {
        return mTemperatureFormatFahrenheit;
    }

    @VisibleForTesting
    String getTempFormatInCelsius() {
        return mTemperatureFormatCelsius;
    }

    @VisibleForTesting
    float getCelsiusTemperatureIncrement() {
        return mTemperatureIncrementCelsius;
    }

    @VisibleForTesting
    float getFahrenheitTemperatureIncrement() {
        return mTemperatureIncrementFahrenheit;
    }

    private void initButtons() {
        mIncreaseButton.setOnClickListener((v) -> incrementTemperature(true));
        mDecreaseButton.setOnClickListener((v) -> incrementTemperature(false));

        setHoldToRepeatButton(mIncreaseButton);
        setHoldToRepeatButton(mDecreaseButton);
    }

    private void incrementTemperature(boolean increment) {
        if (!isTemperatureAvailableForChange()) {
            return;
        }

        float newTempC =
                increment
                        ? mCurrentTempC + mTemperatureIncrementCelsius
                        : mCurrentTempC - mTemperatureIncrementCelsius;
        newTempC = Math.min(newTempC, mMaxTempC);
        newTempC = Math.max(newTempC, mMinTempC);
        mHvacPropertySetter.setHvacProperty(HVAC_TEMPERATURE_SET, mAreaId, newTempC);
    }

    private void updateTemperatureView() {
        if (mPowerOn) {
            float tempToDisplayUnformatted =
                    mDisplayInFahrenheit ? celsiusToFahrenheit(mCurrentTempC) : mCurrentTempC;

            mTempInDisplay =
                    String.format(
                            mDisplayInFahrenheit
                                     ? mTemperatureFormatFahrenheit
                                     : mTemperatureFormatCelsius,
                            tempToDisplayUnformatted);
        }
        mContext.getMainExecutor().execute(this::updateTemperatureViewUiThread);
    }

    /**
     * Configures the {@code button} to perform its click action repeatedly if pressed and held with
     * {@link #BUTTON_REPEAT_INTERVAL_MS}.
     */
    private void setHoldToRepeatButton(View button) {
        Runnable repeatClickRunnable =
                new Runnable() {
                    @Override
                    public void run() {
                        if (!button.isEnabled()) {
                            mContext.getMainThreadHandler().removeCallbacks(this);
                            return;
                        }
                        button.performClick();
                        mContext.getMainThreadHandler()
                                .postDelayed(this, BUTTON_REPEAT_INTERVAL_MS);
                    }
                };

        button.setOnTouchListener(
                (view, event) -> {
                    int action = event.getAction();
                    // Handle click action here since click listener is suppressed.
                    switch (action) {
                        case MotionEvent.ACTION_DOWN -> {
                            if (button.isEnabled()) {
                                repeatClickRunnable.run();
                            }
                        }
                        case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            mContext.getMainThreadHandler().removeCallbacks(repeatClickRunnable);
                        }
                    }

                    // Return true so on click listener is not called superfluously.
                    return true;
                });
    }

    private float celsiusToFahrenheit(float tempC) {
        int numIncrements = Math.round((tempC - mMinTempC) / mTemperatureIncrementCelsius);
        return mTemperatureIncrementFahrenheit * numIncrements + mMinTempF;
    }
}

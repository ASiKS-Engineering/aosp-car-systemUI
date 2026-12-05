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

package com.android.systemui.car.hvac.toggle;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import com.android.systemui.car.hvac.HvacPropertySetter;
import com.android.systemui.car.hvac.ui.R;

public class HvacSelectionToggleButton extends HvacToggleButton<Integer> {

    private int mPropertyValue;
    private boolean mCurrentValue;

    public HvacSelectionToggleButton(Context context) {
        super(context);
    }

    public HvacSelectionToggleButton(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public HvacSelectionToggleButton(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public HvacSelectionToggleButton(Context context, AttributeSet attrs, int defStyleAttr,
            int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    @Override
    protected void parseAttributes(AttributeSet attrs) {
        super.parseAttributes(attrs);
        TypedArray typedArray = mContext.obtainStyledAttributes(
                attrs, R.styleable.HvacSelectionToggleButton);
        mPropertyValue = typedArray.getInt(
                R.styleable.HvacSelectionToggleButton_hvacPropertyValue, -1);
        typedArray.recycle();
    }

    @Override
    protected void handleClick(HvacPropertySetter propertySetter) {
        if (!mCurrentValue) {
            unselectOthersInContainer();
            mCurrentValue = true;
            updateUIState();
            propertySetter.setHvacProperty(getHvacPropertyToView(), getAreaId(), mPropertyValue);
        }
    }

    @Override
    protected boolean updateToggleState(Integer propertyValue) {
        if (propertyValue == null || propertyValue == 0 || propertyValue == -1) {
            return mCurrentValue;
        }
        mCurrentValue = (propertyValue == mPropertyValue);
        return mCurrentValue;
    }

    @Override
    protected boolean isToggleOn() {
        return mCurrentValue;
    }

    /**
     * Unselects other HvacSelectionToggleButtons in the same container.
     */
    private void unselectOthersInContainer() {
        if (getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) getParent();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child instanceof HvacSelectionToggleButton && child != this) {
                    ((HvacSelectionToggleButton) child).setCheckedState(false);
                }
            }
        }
    }

    protected void setCheckedState(boolean checked) {
        if (mCurrentValue != checked) {
            mCurrentValue = checked;
            updateUIState();
        }
    }
}

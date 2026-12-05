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

import android.testing.TestableLooper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;
import com.android.systemui.car.tests.baselib.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class HvacToggleButtonAnimatorTest extends CarSysuiTestCase {

    private HvacToggleButtonAnimator mAnimator;
    private View mView;

    @Before
    public void setUp() {
        View testLayout = LayoutInflater.from(getContext()).inflate(
                R.layout.hvac_toggle_button_view, /* root= */ null);
        mView = testLayout.findViewById(R.id.bool_toggle_button_default);

        mAnimator = new HvacToggleButtonAnimator(mView);
    }

    @Test
    public void testAnimateStateChange_toSelected_doesNotCrash() {
        int[] oldState = new int[]{};
        int[] newState = new int[]{android.R.attr.state_selected};

        mAnimator.animateStateChange(oldState, newState);

        TestableLooper.get(this).moveTimeForward(300);
        TestableLooper.get(this).processAllMessages();
    }

    @Test
    public void testAnimateStateChange_toUnselected_doesNotCrash() {
        int[] oldState = new int[]{android.R.attr.state_selected};
        int[] newState = new int[]{};

        mAnimator.animateStateChange(oldState, newState);

        TestableLooper.get(this).moveTimeForward(300);
        TestableLooper.get(this).processAllMessages();
    }

    @Test
    public void testAnimateStateChange_cancelMidAnimation_doesNotCrash() {
        int[] oldState = new int[]{};
        int[] newState = new int[]{android.R.attr.state_selected};

        mAnimator.animateStateChange(oldState, newState);

        TestableLooper.get(this).moveTimeForward(100);
        TestableLooper.get(this).processAllMessages();

        // start reverse animation while the first one is running
        mAnimator.animateStateChange(newState, oldState);
        TestableLooper.get(this).moveTimeForward(300);
        TestableLooper.get(this).processAllMessages();
    }
}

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

package com.android.systemui.car.statusicon.base;

import static com.google.common.truth.Truth.assertThat;

import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper(setAsMainLooper = true)
@SmallTest
public class StatusIconViewTest extends CarSysuiTestCase {

    private StatusIconView mStatusIconView;

    @Before
    public void setUp() {
        mStatusIconView = new StatusIconView(mContext);
    }

    @Test
    public void setSelected_updatesState() {
        mStatusIconView.setSelected(true);
        assertThat(mStatusIconView.isSelected()).isTrue();

        mStatusIconView.setSelected(false);
        assertThat(mStatusIconView.isSelected()).isFalse();
    }
}

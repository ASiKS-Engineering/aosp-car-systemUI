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

package com.android.systemui.car.wm.activity

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.CarSysuiTestCase
import com.android.systemui.car.CarSystemUiTest
import com.android.systemui.car.shared.R
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@CarSystemUiTest
@RunWith(AndroidJUnit4::class)
@SmallTest
class ActivityBlockingViewModelTest : CarSysuiTestCase() {

    private lateinit var viewModel: ActivityBlockingViewModel

    @Before
    fun setUp() {
        viewModel = ActivityBlockingViewModel()
    }

    @Test
    fun testInitialState() {
        assertThat(
            viewModel.uiState.blockedTaskId
        ).isEqualTo(ActivityBlockingViewModel.INVALID_TASK_ID)
        assertThat(viewModel.uiState.blockedActivityName).isNull()
        assertThat(viewModel.uiState.isRootDO).isFalse()
        assertThat(viewModel.uiState.rootActivityName).isNull()
        assertThat(viewModel.uiState.isDebugVisible).isFalse()
        assertThat(viewModel.uiState.isContentVisible).isFalse()
        assertThat(
            viewModel.uiState.exitButtonTextResId
        ).isEqualTo(R.string.exit_button_close_application)
    }

    @Test
    fun testUpdateIntentData() {
        viewModel.updateIntentData(
            blockedTaskId = 42,
            blockedActivityName = "com.pkg/.BlockedActivity",
            isRootDO = true,
            rootActivityName = "com.pkg/.RootActivity"
        )

        assertThat(viewModel.uiState.blockedTaskId).isEqualTo(42)
        assertThat(viewModel.uiState.blockedActivityName).isEqualTo("com.pkg/.BlockedActivity")
        assertThat(viewModel.uiState.isRootDO).isTrue()
        assertThat(viewModel.uiState.rootActivityName).isEqualTo("com.pkg/.RootActivity")
    }

    @Test
    fun testSetDebugVisible() {
        viewModel.setDebugVisible(true)
        assertThat(viewModel.uiState.isDebugVisible).isTrue()

        viewModel.setDebugVisible(false)
        assertThat(viewModel.uiState.isDebugVisible).isFalse()
    }

    @Test
    fun testSetContentVisible() {
        viewModel.setContentVisible(true)
        assertThat(viewModel.uiState.isContentVisible).isTrue()

        viewModel.setContentVisible(false)
        assertThat(viewModel.uiState.isContentVisible).isFalse()
    }

    @Test
    fun testIsExitOptionCloseApplication() {
        // Case 1: Invalid task ID
        viewModel.updateIntentData(
            blockedTaskId = ActivityBlockingViewModel.INVALID_TASK_ID,
            blockedActivityName = "com.pkg/.BlockedActivity",
            isRootDO = true,
            rootActivityName = "com.pkg/.RootActivity"
        )
        assertThat(viewModel.isExitOptionCloseApplication()).isTrue()
        assertThat(
            viewModel.uiState.exitButtonTextResId
        ).isEqualTo(R.string.exit_button_close_application)
        // Case 2: Valid task ID but not root DO
        viewModel.updateIntentData(
            blockedTaskId = 42,
            blockedActivityName = "com.pkg/.BlockedActivity",
            isRootDO = false,
            rootActivityName = "com.pkg/.RootActivity"
        )
        assertThat(viewModel.isExitOptionCloseApplication()).isTrue()
        assertThat(
            viewModel.uiState.exitButtonTextResId
        ).isEqualTo(R.string.exit_button_close_application)

        // Case 3: Valid task ID and root DO
        viewModel.updateIntentData(
            blockedTaskId = 42,
            blockedActivityName = "com.pkg/.BlockedActivity",
            isRootDO = true,
            rootActivityName = "com.pkg/.RootActivity"
        )
        assertThat(viewModel.isExitOptionCloseApplication()).isFalse()
        assertThat(viewModel.uiState.exitButtonTextResId).isEqualTo(R.string.exit_button_go_back)
    }

    @Test
    fun testDebugInfoText_noInfo() {
        viewModel.updateIntentData(
            blockedTaskId = 42,
            blockedActivityName = null,
            isRootDO = true,
            rootActivityName = null
        )
        assertThat(viewModel.uiState.debugInfoText).isEmpty()
    }

    @Test
    fun testDebugInfoText_withBlockedActivity() {
        viewModel.updateIntentData(
            blockedTaskId = 42,
            blockedActivityName = "com.pkg/.BlockedActivity",
            isRootDO = true,
            rootActivityName = null
        )
        assertThat(viewModel.uiState.debugInfoText).isEqualTo(
            "Blocked activity is .BlockedActivity\nBlocked activity package is com.pkg"
        )
    }

    @Test
    fun testDebugInfoText_sameBlockedAndRoot() {
        viewModel.updateIntentData(
            blockedTaskId = 42,
            blockedActivityName = "com.pkg/.BlockedActivity",
            isRootDO = true,
            rootActivityName = "com.pkg/.BlockedActivity"
        )
        assertThat(viewModel.uiState.debugInfoText).isEqualTo(
            "Blocked activity is .BlockedActivity\nBlocked activity package is com.pkg"
        )
    }

    @Test
    fun testDebugInfoText_differentBlockedAndRoot() {
        viewModel.updateIntentData(
            blockedTaskId = 42,
            blockedActivityName = "com.pkg/.BlockedActivity",
            isRootDO = true,
            rootActivityName = "com.pkg/.RootActivity"
        )
        assertThat(viewModel.uiState.debugInfoText).isEqualTo(
            "Blocked activity is .BlockedActivity\nBlocked activity package is com.pkg" +
                    "\n\nRoot activity is .RootActivity"
        )
    }
}

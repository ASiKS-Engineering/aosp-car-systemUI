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

import android.content.ComponentName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.android.systemui.car.shared.R

data class ActivityBlockingUiState(
    val blockedTaskId: Int = ActivityBlockingViewModel.INVALID_TASK_ID,
    val blockedActivityName: String? = null,
    val isRootDO: Boolean = false,
    val rootActivityName: String? = null,
    val isDebugVisible: Boolean = false,
    val isContentVisible: Boolean = false,
    val exitButtonTextResId: Int = R.string.exit_button_close_application,
    val debugInfoText: String = ""
)

class ActivityBlockingViewModel : ViewModel() {
    var uiState by mutableStateOf(ActivityBlockingUiState())
        private set

    fun updateIntentData(
        blockedTaskId: Int,
        blockedActivityName: String?,
        isRootDO: Boolean,
        rootActivityName: String?
    ) {
        val isExitOptionCloseApplication = isExitOptionCloseApplication(blockedTaskId, isRootDO)
        val debugInfo = getDebugInfo(blockedActivityName, rootActivityName)

        uiState = uiState.copy(
            blockedTaskId = blockedTaskId,
            blockedActivityName = blockedActivityName,
            isRootDO = isRootDO,
            rootActivityName = rootActivityName,
            exitButtonTextResId = if (isExitOptionCloseApplication) {
                R.string.exit_button_close_application
            } else {
                R.string.exit_button_go_back
            },
            debugInfoText = debugInfo
        )
    }

    fun setDebugVisible(visible: Boolean) {
        uiState = uiState.copy(isDebugVisible = visible)
    }

    fun setContentVisible(visible: Boolean) {
        uiState = uiState.copy(isContentVisible = visible)
    }

    fun isExitOptionCloseApplication(): Boolean {
        return isExitOptionCloseApplication(uiState.blockedTaskId, uiState.isRootDO)
    }

    companion object {
        const val INVALID_TASK_ID = -1

        fun isExitOptionCloseApplication(blockedTaskId: Int, isRootDO: Boolean): Boolean {
            return blockedTaskId == INVALID_TASK_ID || !isRootDO
        }

        fun getDebugInfo(blockedActivity: String?, rootActivity: String?): String {
            val debug = StringBuilder()
            val blocked = ComponentName.unflattenFromString(blockedActivity ?: "")
            if (blocked != null) {
                debug.append("Blocked activity is ").append(blocked.shortClassName)
                    .append("\nBlocked activity package is ").append(blocked.packageName)
            }

            if (rootActivity != null) {
                val root = ComponentName.unflattenFromString(rootActivity)
                if (root != null) {
                    if (root != blocked) {
                        debug.append("\n\nRoot activity is ").append(root.shortClassName)
                    }
                    if (root.packageName != blocked?.packageName) {
                        debug.append("\nRoot activity package is ").append(root.packageName)
                    }
                }
            }
            return debug.toString()
        }
    }
}

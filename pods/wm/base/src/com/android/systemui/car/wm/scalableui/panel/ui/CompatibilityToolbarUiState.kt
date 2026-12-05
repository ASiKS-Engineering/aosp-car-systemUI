/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.systemui.car.wm.scalableui.panel.ui

import android.os.Build
import android.util.Log
import com.android.car.scalableui.model.Variant
import java.util.function.Supplier
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Represents the possible UI states of the TaskToolbar.
 */
sealed class CompatibilityToolbarState {
    /** The toolbar is visible and floating within non-immersive panel bounds. */
    data object NonImmersive : CompatibilityToolbarState()

    /** The toolbar is visible and the panel is in the immersive variant state. */
    data object Immersive : CompatibilityToolbarState()
}

/**
 * A ViewModel (or state holder) for the TaskToolBar.
 *
 * This class tracks the UI state of the toolbar based on its current panel variant relative to the
 * immersive target variant and visibility, and provides a reactive [StateFlow] of state updates.
 * It is designed to be injected via Dagger.
 */
class CompatibilityToolbarUiState @Inject constructor() {

    private val _uiState =
        MutableStateFlow<CompatibilityToolbarState>(CompatibilityToolbarState.NonImmersive)
    val uiState: StateFlow<CompatibilityToolbarState> = _uiState.asStateFlow()

    /**
     * Updates the toolbar's state based on the current panel variant, the target immersive variant,
     * and panel visibility.
     *
     * The state is determined by the following logic:
     * - [CompatibilityToolbarState.Immersive] if panel is visible and currentVariant matches
     *   immersiveTargetVariant.
     * - [CompatibilityToolbarState.NonImmersive] otherwise.
     *
     * @param currentVariant The current variant of the panel.
     * @param immersiveTargetVariant The target variant configured for entering immersive mode.
     * @param panelIsVisible Whether the panel is currently visible.
     */
    fun updateToolbarState(
        currentVariant: Variant?,
        immersiveTargetVariant: Variant?,
        panelIsVisible: Boolean
    ) {
        val isImmersive = panelIsVisible &&
            currentVariant != null &&
            immersiveTargetVariant != null &&
            currentVariant.id == immersiveTargetVariant.id
        logIfDebuggable {
            "updateToolbarState: currentVariant=${currentVariant?.idName}, " +
                "immersiveTargetVariant=${immersiveTargetVariant?.idName}, " +
                "panelIsVisible=$panelIsVisible"
        }
        _uiState.value = if (isImmersive) {
            CompatibilityToolbarState.Immersive
        } else {
            CompatibilityToolbarState.NonImmersive
        }
    }

    override fun toString(): String {
        return uiState.value.toString()
    }

    companion object {
        private val DEBUG = Build.isDebuggable()

        const val TAG: String = "ToolbarUiState"
        fun logIfDebuggable(msg: Supplier<String>) {
            if (DEBUG) {
                Log.d(TAG, msg.get())
            }
        }
    }
}

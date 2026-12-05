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
package com.android.systemui.car.wm.scalableui.panel.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.car.scalableui.model.PanelState
import com.android.car.scalableui.model.Variant
import com.android.systemui.CarSysuiTestCase
import com.android.systemui.car.CarSystemUiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@CarSystemUiTest
@RunWith(AndroidJUnit4::class)
@SmallTest
class CompatibilityToolbarUiStateTest : CarSysuiTestCase() {

    private lateinit var uiState: CompatibilityToolbarUiState

    @Before
    fun setUp() {
        uiState = CompatibilityToolbarUiState()
    }

    @Test
    fun updateToolbarState_currentVariantNull_returnsNonImmersive() {
        uiState.updateToolbarState(
            currentVariant = null,
            immersiveTargetVariant = createVariant("immersive_id", "immersive"),
            panelIsVisible = true
        )

        assertThat(uiState.uiState.value).isEqualTo(CompatibilityToolbarState.NonImmersive)
    }

    @Test
    fun updateToolbarState_currentVariantMatchesImmersiveTarget_returnsImmersive() {
        val immersiveVariant = createVariant("immersive_id", "immersive")
        uiState.updateToolbarState(
            currentVariant = immersiveVariant,
            immersiveTargetVariant = immersiveVariant,
            panelIsVisible = true
        )

        assertThat(uiState.uiState.value).isEqualTo(CompatibilityToolbarState.Immersive)
    }

    @Test
    fun updateToolbarState_currentVariantDoesNotMatchImmersiveTarget_returnsNonImmersive() {
        val openVariant = createVariant("open_id", "opened")
        val immersiveVariant = createVariant("immersive_id", "immersive")
        uiState.updateToolbarState(
            currentVariant = openVariant,
            immersiveTargetVariant = immersiveVariant,
            panelIsVisible = true
        )

        assertThat(uiState.uiState.value).isEqualTo(CompatibilityToolbarState.NonImmersive)
    }

    @Test
    fun updateToolbarState_panelNotVisible_returnsNonImmersive() {
        val immersiveVariant = createVariant("immersive_id", "immersive")
        uiState.updateToolbarState(
            currentVariant = immersiveVariant,
            immersiveTargetVariant = immersiveVariant,
            panelIsVisible = false
        )

        assertThat(uiState.uiState.value).isEqualTo(CompatibilityToolbarState.NonImmersive)
    }

    private fun createVariant(id: String, idName: String): Variant {
        val panelState = PanelState("panel_id", 0)
        return requireNotNull(Variant.Builder(id, idName).build(panelState))
    }
}

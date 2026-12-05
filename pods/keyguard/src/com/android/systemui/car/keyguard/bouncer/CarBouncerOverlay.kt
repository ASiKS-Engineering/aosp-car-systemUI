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

package com.android.systemui.car.keyguard.bouncer

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import com.android.compose.animation.scene.ContentScope
import com.android.compose.animation.scene.UserAction
import com.android.compose.animation.scene.UserActionResult
import com.android.systemui.bouncer.ui.viewmodel.BouncerOverlayContentViewModel
import com.android.systemui.bouncer.ui.viewmodel.BouncerUserActionsViewModel
import com.android.systemui.car.keyguard.CarKeyguardCancelInteractor
import com.android.systemui.car.keyguard.R
import com.android.systemui.car.keyguard.bouncer.view.CarBouncerOverlayViewBinder
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.lifecycle.rememberViewModel
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.ui.composable.Overlay
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

/**
 * Car-specific bouncer overlay implementation for SceneContainer using XML layout inflation and
 * view binders.
 */
@SysUISingleton
class CarBouncerOverlay
@Inject
constructor(
    private val actionsViewModelFactory: BouncerUserActionsViewModel.Factory,
    private val contentViewModelFactory: BouncerOverlayContentViewModel.Factory,
    private val cancelInteractor: CarKeyguardCancelInteractor,
) : Overlay {
    override val key = Overlays.Bouncer

    private val actionsViewModel: BouncerUserActionsViewModel by lazy {
        actionsViewModelFactory.create()
    }

    override val userActions: Flow<Map<UserAction, UserActionResult>> = actionsViewModel.actions

    override val alwaysCompose: Boolean = false

    override suspend fun activate(): Nothing {
        actionsViewModel.activate()
    }

    @Composable
    override fun ContentScope.Content(modifier: Modifier) {
        val viewModel = rememberViewModel("CarBouncerOverlay") { contentViewModelFactory.create() }

        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures() }
        ) {
            AndroidView(
                factory = { context ->
                    val view =
                        LayoutInflater.from(
                            context
                        ).inflate(R.layout.keyguard_container, null) as ViewGroup
                    CarBouncerOverlayViewBinder.bind(
                        container = view,
                        viewModel = viewModel,
                        onCancelClicked = cancelInteractor::onCancelClicked,
                    )
                    view
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.android.compose.animation.scene.HoistedSceneTransitionLayoutState
import com.android.compose.animation.scene.SceneTransitionLayout
import com.android.compose.animation.scene.UserAction
import com.android.compose.animation.scene.UserActionResult
import com.android.compose.animation.scene.observableTransitionState
import com.android.compose.animation.scene.transitions
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.SceneDataSourceDelegator
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.scene.ui.composable.Overlay
import com.android.systemui.scene.ui.composable.SceneTransitionLayoutDataSource
import com.android.systemui.scene.ui.composable.transitions.sharedBouncerTransitions
import com.android.systemui.scene.ui.viewmodel.ToBouncerTransitionViewModel

@Composable
fun CarBouncerSceneContainer(
    viewModel: CarBouncerSceneContainerViewModel,
    bouncerOverlay: Overlay,
    toBouncerTransitionViewModel: ToBouncerTransitionViewModel,
    dataSourceDelegator: SceneDataSourceDelegator,
    modifier: Modifier = Modifier,
) {
    // Initialize with Lockscreen scene to ensure correct from/to transitions for core visibility
    // interactors
    val state = remember {
        HoistedSceneTransitionLayoutState(
            initialScene = Scenes.Lockscreen,
        )
    }

    var userActions by remember { mutableStateOf(emptyMap<UserAction, UserActionResult>()) }
    LaunchedEffect(viewModel, bouncerOverlay) {
        viewModel.filteredUserActions(bouncerOverlay.userActions).collect { userActions = it }
    }
    val coroutineScope = rememberCoroutineScope()
    val uiBoundState = state.uiBoundState

    if (uiBoundState != null) {
        DisposableEffect(uiBoundState) {
            val dataSource = SceneTransitionLayoutDataSource(uiBoundState, coroutineScope)
            dataSourceDelegator.setDelegate(
                dataSource,
                supportedScenes = setOf(Scenes.Gone, Scenes.Lockscreen, Scenes.Occluded),
                supportedOverlays = setOf(Overlays.Bouncer),
            )
            viewModel.setTransitionState(uiBoundState.observableTransitionState())
            onDispose {
                dataSourceDelegator.clearDelegate()
                viewModel.setTransitionState(null)
            }
        }
    }

    SceneTransitionLayout(
        state = state,
        transitions = transitions {
            sharedBouncerTransitions(
                toBouncerTransitionViewModel = toBouncerTransitionViewModel
            )
        },
        modifier = modifier,
        debugName = "CarBouncerSTL",
    ) {
        scene(key = Scenes.Gone, userActions = emptyMap()) { Box(Modifier.fillMaxSize()) }
        scene(key = Scenes.Lockscreen, userActions = emptyMap()) { Box(Modifier.fillMaxSize()) }
        scene(key = Scenes.Occluded, userActions = emptyMap()) { Box(Modifier.fillMaxSize()) }
        overlay(key = Overlays.Bouncer, userActions = userActions) {
            with(bouncerOverlay) { this@overlay.Content(Modifier) }
        }
    }
}

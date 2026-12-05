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

import com.android.systemui.scene.EmptySceneModule
import com.android.systemui.scene.GoneSceneModule
import com.android.systemui.scene.LockscreenSceneModule
import com.android.systemui.scene.domain.SceneDomainModule
import com.android.systemui.scene.domain.resolver.HomeSceneFamilyResolverModule
import com.android.systemui.scene.shared.model.Overlays
import com.android.systemui.scene.shared.model.SceneContainerConfig
import com.android.systemui.scene.shared.model.Scenes
import com.android.systemui.scene.ui.composable.SceneContainerTransitions
import dagger.Module
import dagger.Provides

/**
 * Scene framework Dagger module for Car SystemUI.
 * Customizes the bouncer overlay while keeping other shadeless configurations.
 */
@Module(
    includes =
        [
            CarBouncerOverlayModule::class,
            EmptySceneModule::class,
            GoneSceneModule::class,
            LockscreenSceneModule::class,
            SceneDomainModule::class,
            HomeSceneFamilyResolverModule::class,
        ]
)
object CarSceneContainerFrameworkModule {
    @Provides
    fun containerConfig(): SceneContainerConfig {
        return SceneContainerConfig(
            sceneKeys = listOf(Scenes.Gone, Scenes.Lockscreen, Scenes.Occluded),
            initialSceneKey = Scenes.Lockscreen,
            overlayKeys = listOf(Overlays.Bouncer),
            navigationDistances = mapOf(
                Scenes.Gone to 0,
                Scenes.Lockscreen to 0,
                Scenes.Occluded to 1
            ),
            transitionsBuilder = SceneContainerTransitions(),
        )
    }
}

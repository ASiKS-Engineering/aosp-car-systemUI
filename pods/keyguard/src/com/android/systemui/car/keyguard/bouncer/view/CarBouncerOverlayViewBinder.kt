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

package com.android.systemui.car.keyguard.bouncer.view

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.keyguard.KeyguardPasswordView
import com.android.systemui.bouncer.ui.viewmodel.BouncerOverlayContentViewModel
import com.android.systemui.bouncer.ui.viewmodel.PasswordBouncerViewModel
import com.android.systemui.bouncer.ui.viewmodel.PatternBouncerViewModel
import com.android.systemui.bouncer.ui.viewmodel.PinBouncerViewModel
import com.android.systemui.car.keyguard.CarKeyguardPINView
import com.android.systemui.car.keyguard.CarKeyguardPatternView
import com.android.systemui.car.keyguard.R
import com.android.systemui.lifecycle.repeatWhenAttached
import kotlinx.coroutines.flow.collectLatest

/**
 * Parent view binder for Car bouncer overlay.
 *
 * Observes [BouncerOverlayContentViewModel.authMethodViewModel] and dynamically inflates and binds
 * [keyguard_pin_view], [keyguard_password_view], [keyguard_pattern_view] into keyguard_container.
 */
object CarBouncerOverlayViewBinder {
    fun bind(
        container: ViewGroup,
        viewModel: BouncerOverlayContentViewModel,
        onCancelClicked: () -> Unit,
    ) {
        container.isClickable = true
        container.setOnClickListener { }

        container.repeatWhenAttached {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    snapshotFlow { viewModel.authMethodViewModel }.collectLatest {
                        authMethodViewModel ->
                        when (authMethodViewModel) {
                            is PinBouncerViewModel -> {
                                container.removeAllViews()
                                val pinView =
                                    LayoutInflater.from(container.context)
                                        .inflate(R.layout.keyguard_pin_view, container, false)
                                        as CarKeyguardPINView
                                container.addView(pinView)
                                CarPinBouncerViewBinder.bind(
                                    pinView,
                                    authMethodViewModel,
                                    viewModel,
                                    onCancelClicked,
                                )
                            }
                            is PasswordBouncerViewModel -> {
                                container.removeAllViews()
                                val passwordView =
                                    LayoutInflater.from(container.context)
                                        .inflate(
                                            R.layout.keyguard_password_view,
                                            container,
                                            false
                                        )
                                        as KeyguardPasswordView
                                container.addView(passwordView)
                                CarPasswordBouncerViewBinder.bind(
                                    passwordView,
                                    authMethodViewModel,
                                    viewModel,
                                    onCancelClicked,
                                )
                            }
                            is PatternBouncerViewModel -> {
                                container.removeAllViews()
                                val patternView =
                                    LayoutInflater.from(container.context)
                                        .inflate(
                                            R.layout.keyguard_pattern_view,
                                            container,
                                            false
                                        )
                                        as CarKeyguardPatternView
                                container.addView(patternView)
                                CarPatternBouncerViewBinder.bind(
                                    patternView,
                                    authMethodViewModel,
                                    viewModel,
                                    onCancelClicked,
                                )
                            }
                            else -> {
                                container.removeAllViews()
                            }
                        }
                    }
                }
            }
        }
    }
}

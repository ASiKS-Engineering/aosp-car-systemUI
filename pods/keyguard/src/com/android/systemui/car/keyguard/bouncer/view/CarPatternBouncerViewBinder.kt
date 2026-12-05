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

import android.view.View
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.internal.widget.LockPatternView
import com.android.systemui.authentication.shared.model.AuthenticationPatternCoordinate
import com.android.systemui.bouncer.ui.BouncerMessageView
import com.android.systemui.bouncer.ui.viewmodel.BouncerOverlayContentViewModel
import com.android.systemui.bouncer.ui.viewmodel.PatternBouncerViewModel
import com.android.systemui.car.keyguard.CarKeyguardPatternView
import com.android.systemui.car.keyguard.R
import com.android.systemui.lifecycle.repeatWhenAttached

/** View binder for Pattern bouncer in Car SystemUI. */
object CarPatternBouncerViewBinder {
    fun bind(
        view: CarKeyguardPatternView,
        viewModel: PatternBouncerViewModel,
        overlayContentViewModel: BouncerOverlayContentViewModel,
        onCancelClicked: () -> Unit,
    ) {
        val lockPatternView = view.findViewById<LockPatternView>(R.id.lockPatternView)
        val cancelButton = view.findViewById<View>(R.id.cancel_button)
        val bouncerMessageView = view.findViewById<BouncerMessageView>(R.id.bouncer_message_view)

        if (bouncerMessageView != null) {
            CarBouncerMessageViewBinder.bind(bouncerMessageView, overlayContentViewModel.message)
        }

        lockPatternView?.setOnPatternListener(
            object : LockPatternView.OnPatternListener {
                override fun onPatternStart() {
                    viewModel.onDown()
                }

                override fun onPatternCleared() {}

                override fun onPatternCellAdded(pattern: MutableList<LockPatternView.Cell>?) {
                    viewModel.performDotFeedback()
                }

                override fun onPatternDetected(pattern: MutableList<LockPatternView.Cell>?) {
                    if (pattern == null || pattern.size <= 1) {
                        viewModel.tryAuthenticate(input = emptyList())
                    } else {
                        val coordinates =
                            pattern.map { cell ->
                                AuthenticationPatternCoordinate(x = cell.column, y = cell.row)
                            }
                        viewModel.tryAuthenticate(input = coordinates)
                    }
                }
            }
        )

        cancelButton?.setOnClickListener { onCancelClicked() }

        view.repeatWhenAttached {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    snapshotFlow { viewModel.isPatternVisible }.collect { isVisible ->
                        lockPatternView?.isInStealthMode = !isVisible
                    }
                }
            }
        }
    }
}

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.systemui.bouncer.ui.BouncerMessageView
import com.android.systemui.bouncer.ui.viewmodel.BouncerMessageViewModel
import com.android.systemui.lifecycle.repeatWhenAttached

/** View binder for BouncerMessageView in Car SystemUI. */
object CarBouncerMessageViewBinder {
    fun bind(
        view: BouncerMessageView,
        viewModel: BouncerMessageViewModel,
    ) {
        view.repeatWhenAttached {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.onShown()
                launch {
                    viewModel.message.collect { messageViewModel ->
                        if (messageViewModel != null) {
                            val primaryText = messageViewModel.text
                            if (primaryText.isNotEmpty()) {
                                view.primaryMessageView?.text = primaryText
                                view.primaryMessageView?.visibility = View.VISIBLE
                            } else {
                                view.primaryMessageView?.visibility = View.GONE
                            }

                            val secondaryText = messageViewModel.secondaryText
                            if (!secondaryText.isNullOrEmpty()) {
                                view.secondaryMessageView?.text = secondaryText
                                view.secondaryMessageView?.visibility = View.VISIBLE
                            } else {
                                view.secondaryMessageView?.visibility = View.GONE
                            }

                            val announcement =
                                if (!secondaryText.isNullOrEmpty()) {
                                    "$primaryText $secondaryText"
                                } else {
                                    primaryText
                                }
                            if (announcement.isNotEmpty()) {
                                view.announceForAccessibility(announcement)
                            }
                        } else {
                            view.primaryMessageView?.visibility = View.GONE
                            view.secondaryMessageView?.visibility = View.GONE
                        }
                    }
                }
            }
        }
    }
}

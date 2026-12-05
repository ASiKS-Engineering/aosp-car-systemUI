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

import android.view.Display
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.snapshotFlow
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.keyguard.KeyguardPasswordView
import com.android.systemui.bouncer.ui.BouncerMessageView
import com.android.systemui.bouncer.ui.viewmodel.BouncerOverlayContentViewModel
import com.android.systemui.bouncer.ui.viewmodel.PasswordBouncerViewModel
import com.android.systemui.car.keyguard.CarPasswordEditText
import com.android.systemui.car.keyguard.R
import com.android.systemui.lifecycle.repeatWhenAttached

/** View binder for Password bouncer in Car SystemUI. */
object CarPasswordBouncerViewBinder {
    fun bind(
        view: KeyguardPasswordView,
        viewModel: PasswordBouncerViewModel,
        overlayContentViewModel: BouncerOverlayContentViewModel,
        onCancelClicked: () -> Unit,
    ) {
        val passwordEntry = view.findViewById<CarPasswordEditText>(R.id.passwordEntry)
        val switchImeButton = view.findViewById<View>(R.id.switch_ime_button)
        val cancelButton = view.findViewById<View>(R.id.cancel_button)
        val bouncerMessageView = view.findViewById<BouncerMessageView>(R.id.bouncer_message_view)

        if (bouncerMessageView != null) {
            CarBouncerMessageViewBinder.bind(bouncerMessageView, overlayContentViewModel.message)
        }

        passwordEntry?.setOnEditorActionListener { _, actionId, _ ->
            if (
                actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_NEXT ||
                actionId == EditorInfo.IME_ACTION_SEND ||
                actionId == EditorInfo.IME_NULL
            ) {
                hideKeyboard(passwordEntry)
                viewModel.onAuthenticateKeyPressed()
                true
            } else {
                false
            }
        }

        passwordEntry?.setOnFocusChangeListener { _, hasFocus ->
            viewModel.onTextFieldFocusChanged(hasFocus)
        }

        switchImeButton?.setOnClickListener {
            val displayId = view.display?.displayId ?: Display.DEFAULT_DISPLAY
            viewModel.onImeSwitcherButtonClicked(displayId)
        }

        cancelButton?.setOnClickListener {
            hideKeyboard(passwordEntry)
            onCancelClicked()
        }

        view.repeatWhenAttached {
            var isUpdatingText = false
            val textWatcher =
                passwordEntry?.addTextChangedListener { s ->
                    if (!isUpdatingText) {
                        val text = s?.toString() ?: ""
                        viewModel.textFieldState.edit { replace(0, length, text) }
                    }
                }

            val vto = view.viewTreeObserver
            val globalFocusChangeListener =
                ViewTreeObserver.OnGlobalFocusChangeListener { _, _ ->
                    viewModel.onBouncerContentFocusChanged(view.hasFocus())
                }
            vto.addOnGlobalFocusChangeListener(globalFocusChangeListener)

            passwordEntry?.let { entry ->
                entry.requestFocus()
                entry.post {
                    if (entry.isAttachedToWindow) {
                        entry.windowInsetsController?.show(WindowInsets.Type.ime())
                            ?: run {
                                val imm =
                                    entry.context.getSystemService(InputMethodManager::class.java)
                                imm?.showSoftInput(entry, InputMethodManager.SHOW_IMPLICIT)
                            }
                    }
                }
            }

            try {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    launch {
                        viewModel.isImeSwitcherButtonVisible.collect { isVisible ->
                            switchImeButton?.visibility = if (isVisible) View.VISIBLE else View.GONE
                        }
                    }

                    launch {
                        snapshotFlow { viewModel.textFieldState.text.toString() }
                            .collect { text ->
                                if (
                                    passwordEntry != null && passwordEntry.text.toString() != text
                                ) {
                                    isUpdatingText = true
                                    passwordEntry.setText(text)
                                    passwordEntry.setSelection(text.length)
                                    isUpdatingText = false
                                }
                            }
                    }

                    launch {
                        snapshotFlow { viewModel.selectedUserId }
                            .collect { userId ->
                                passwordEntry?.selectedUserId = userId
                            }
                    }
                }
            } finally {
                if (vto.isAlive) {
                    vto.removeOnGlobalFocusChangeListener(globalFocusChangeListener)
                } else {
                    view.viewTreeObserver.removeOnGlobalFocusChangeListener(
                        globalFocusChangeListener
                    )
                }
                textWatcher?.let { passwordEntry?.removeTextChangedListener(it) }
                hideKeyboard(passwordEntry)
            }
        }
    }

    private fun hideKeyboard(view: View?) {
        if (view == null) return
        view.clearFocus()
        val windowInsetsController = view.windowInsetsController
        if (windowInsetsController != null) {
            windowInsetsController.hide(WindowInsets.Type.ime())
        } else {
            val imm = view.context.getSystemService(InputMethodManager::class.java)
            imm?.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }
}

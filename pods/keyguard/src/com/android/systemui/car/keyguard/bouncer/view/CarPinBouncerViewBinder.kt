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

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.keyguard.PasswordTextView
import com.android.systemui.bouncer.ui.BouncerMessageView
import com.android.systemui.bouncer.ui.viewmodel.ActionButtonAppearance
import com.android.systemui.bouncer.ui.viewmodel.BouncerOverlayContentViewModel
import com.android.systemui.bouncer.ui.viewmodel.PinBouncerButton
import com.android.systemui.bouncer.ui.viewmodel.PinBouncerViewModel
import com.android.systemui.car.keyguard.CarKeyguardPINView
import com.android.systemui.car.keyguard.R
import com.android.systemui.lifecycle.repeatWhenAttached

/** View binder for PIN bouncer in Car SystemUI. */
object CarPinBouncerViewBinder {
    @SuppressLint("ClickableViewAccessibility")
    fun bind(
        view: CarKeyguardPINView,
        viewModel: PinBouncerViewModel,
        overlayContentViewModel: BouncerOverlayContentViewModel,
        onCancelClicked: () -> Unit,
    ) {
        // disable small landscape mode, as the motionlayout is not currently
        // implemented in automotive.
        view.setIsLockScreenLandscapeEnabled(false)
        val pinEntry = view.findViewById<PasswordTextView>(R.id.pinEntry)
        pinEntry?.setOnFocusChangeListener { _, hasFocus ->
            viewModel.onPinInputFocusChanged(hasFocus)
            viewModel.onLegacyFocusChanged(hasFocus)
        }

        val keyListener = View.OnKeyListener { _, _, androidEvent ->
            val composeKeyEvent = ComposeKeyEvent(androidEvent)
            overlayContentViewModel.onKeyEvent(composeKeyEvent)
        }
        pinEntry?.setOnKeyListener(keyListener)
        view.setOnKeyListener(keyListener)

        val deleteButton = view.findViewById<View>(R.id.delete_button)
        val enterButton = view.findViewById<View>(R.id.key_enter)
        val cancelButton = view.findViewById<View>(R.id.cancel_button)
        val bouncerMessageView = view.findViewById<BouncerMessageView>(R.id.bouncer_message_view)

        if (bouncerMessageView != null) {
            CarBouncerMessageViewBinder.bind(bouncerMessageView, overlayContentViewModel.message)
        }

        val digitKeyIds =
            mapOf(
                0 to R.id.key0,
                1 to R.id.key1,
                2 to R.id.key2,
                3 to R.id.key3,
                4 to R.id.key4,
                5 to R.id.key5,
                6 to R.id.key6,
                7 to R.id.key7,
                8 to R.id.key8,
                9 to R.id.key9,
            )

        for ((digit, id) in digitKeyIds) {
            val digitView = view.findViewById<View>(id)
            digitView?.setOnClickListener { viewModel.onPinButtonClicked(digit) }
            digitView?.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_DOWN) {
                    viewModel.onDigitButtonDown()
                }
                false
            }
            digitView?.setOnFocusChangeListener { _, hasFocus ->
                viewModel.onButtonFocusChanged(PinBouncerButton.Digit(digit), hasFocus)
            }
        }

        deleteButton?.setOnClickListener { viewModel.onBackspaceButtonClicked() }
        deleteButton?.setOnLongClickListener {
            viewModel.onBackspaceButtonLongPressed()
            true
        }
        deleteButton?.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                viewModel.onBackspaceButtonPressed()
            }
            false
        }

        enterButton?.setOnClickListener { viewModel.onAuthenticateButtonClicked() }

        deleteButton?.setOnFocusChangeListener { _, hasFocus ->
            viewModel.onButtonFocusChanged(PinBouncerButton.Backspace(), hasFocus)
        }
        enterButton?.setOnFocusChangeListener { _, hasFocus ->
            viewModel.onButtonFocusChanged(PinBouncerButton.Confirm(), hasFocus)
        }

        cancelButton?.setOnClickListener { onCancelClicked() }

        view.repeatWhenAttached {
            val vto = view.viewTreeObserver
            val globalFocusChangeListener =
                ViewTreeObserver.OnGlobalFocusChangeListener { _, _ ->
                    viewModel.onBouncerContentFocusChanged(view.hasFocus())
                }
            vto.addOnGlobalFocusChangeListener(globalFocusChangeListener)

            try {
                // Default focus request on attach
                pinEntry?.requestFocus()

                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    // Collect pin input focus requests
                    launch {
                        snapshotFlow { viewModel.isPinInputFocusRequested }.collect { isRequested ->
                            if (isRequested) {
                                pinEntry?.requestFocus()
                            }
                        }
                    }

                    // Collect legacy focus requests
                    launch {
                        snapshotFlow { viewModel.isLegacyFocusRequested }.collect { isRequested ->
                            if (isRequested) {
                                pinEntry?.requestFocus()
                            }
                        }
                    }

                    launch {
                        viewModel.pinInput.collect { pinInputViewModel ->
                            val pinDigits = pinInputViewModel.getPin()
                            if (pinEntry != null) {
                                val currentLength = pinEntry.text.length
                                if (pinDigits.isEmpty()) {
                                    if (currentLength > 0) {
                                        val isError = viewModel.animateFailure
                                        pinEntry.reset(
                                            /* error= */
                                            isError,
                                            /* animated= */
                                            true,
                                            /* announce= */
                                            true,
                                        )
                                        if (isError) {
                                            viewModel.onFailureAnimationShown()
                                        }
                                    }
                                } else if (pinDigits.size > currentLength) {
                                    for (i in currentLength until pinDigits.size) {
                                        val char = Character.forDigit(pinDigits[i], 10)
                                        pinEntry.append(char)
                                    }
                                } else if (pinDigits.size < currentLength) {
                                    for (i in currentLength - 1 downTo pinDigits.size) {
                                        pinEntry.deleteLastChar()
                                    }
                                }
                            }
                        }
                    }

                    launch {
                        snapshotFlow { viewModel.backspaceButtonAppearance }.collect { appearance ->
                            when (appearance) {
                                ActionButtonAppearance.Hidden -> {
                                    deleteButton?.visibility = View.INVISIBLE
                                    deleteButton?.isEnabled = false
                                }
                                ActionButtonAppearance.Subtle,
                                ActionButtonAppearance.Shown -> {
                                    deleteButton?.visibility = View.VISIBLE
                                    deleteButton?.isEnabled = true
                                }
                            }
                        }
                    }

                    launch {
                        snapshotFlow { viewModel.confirmButtonAppearance }.collect { appearance ->
                            when (appearance) {
                                ActionButtonAppearance.Hidden -> {
                                    enterButton?.visibility = View.INVISIBLE
                                    enterButton?.isEnabled = false
                                }
                                ActionButtonAppearance.Subtle,
                                ActionButtonAppearance.Shown -> {
                                    enterButton?.visibility = View.VISIBLE
                                    enterButton?.isEnabled = true
                                }
                            }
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
            }
        }
    }
}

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

import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.compose.foundation.text.input.TextFieldState
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.keyguard.KeyguardPasswordView
import com.android.systemui.CarSysuiTestCase
import com.android.systemui.bouncer.ui.BouncerMessageView
import com.android.systemui.bouncer.ui.viewmodel.BouncerMessageViewModel
import com.android.systemui.bouncer.ui.viewmodel.BouncerOverlayContentViewModel
import com.android.systemui.bouncer.ui.viewmodel.MessageViewModel
import com.android.systemui.bouncer.ui.viewmodel.PasswordBouncerViewModel
import com.android.systemui.car.CarSystemUiTest
import com.android.systemui.car.keyguard.CarPasswordEditText
import com.android.systemui.car.keyguard.R
import com.android.systemui.kosmos.testScope
import com.android.systemui.kosmos.useUnconfinedTestDispatcher
import com.android.systemui.runOnMainThreadAndWaitForIdleSync
import com.android.systemui.testKosmos
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Captor
import org.mockito.Mock
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.MockitoAnnotations

@OptIn(ExperimentalCoroutinesApi::class)
@CarSystemUiTest
@RunWith(AndroidJUnit4::class)
@SmallTest
class CarPasswordBouncerViewBinderTest : CarSysuiTestCase() {

    private val kosmos = testKosmos().useUnconfinedTestDispatcher()
    private val testScope = kosmos.testScope

    @Mock private lateinit var view: KeyguardPasswordView
    @Mock private lateinit var passwordEntry: CarPasswordEditText
    @Mock private lateinit var switchImeButton: View
    @Mock private lateinit var cancelButton: View
    @Mock private lateinit var bouncerMessageView: BouncerMessageView
    @Mock private lateinit var windowInsetsController: WindowInsetsController
    @Mock private lateinit var viewTreeObserver: ViewTreeObserver
    @Mock private lateinit var viewModel: PasswordBouncerViewModel
    @Mock private lateinit var overlayContentViewModel: BouncerOverlayContentViewModel
    @Mock private lateinit var bouncerMessageViewModel: BouncerMessageViewModel

    @Captor
    private lateinit var attachListenerCaptor: ArgumentCaptor<View.OnAttachStateChangeListener>
    @Captor
    private lateinit var editorActionListenerCaptor: ArgumentCaptor<TextView.OnEditorActionListener>
    @Captor
    private lateinit var focusChangeListenerCaptor: ArgumentCaptor<View.OnFocusChangeListener>
    @Captor
    private lateinit var globalFocusChangeListenerCaptor:
        ArgumentCaptor<ViewTreeObserver.OnGlobalFocusChangeListener>
    @Captor
    private lateinit var textWatcherCaptor: ArgumentCaptor<TextWatcher>

    private val isImeSwitcherVisibleFlow = MutableStateFlow(false)
    private val selectedUserIdFlow = MutableStateFlow(0)
    private val messageFlow = MutableStateFlow<MessageViewModel?>(null)
    private lateinit var openMocks: AutoCloseable

    @Before
    fun setUp() {
        openMocks = MockitoAnnotations.openMocks(this)

        `when`(view.findViewById<CarPasswordEditText>(R.id.passwordEntry)).thenReturn(passwordEntry)
        `when`(view.findViewById<View>(R.id.switch_ime_button)).thenReturn(switchImeButton)
        `when`(view.findViewById<View>(R.id.cancel_button)).thenReturn(cancelButton)
        `when`(view.findViewById<BouncerMessageView>(R.id.bouncer_message_view))
            .thenReturn(bouncerMessageView)

        `when`(view.viewTreeObserver).thenReturn(viewTreeObserver)
        `when`(view.isAttachedToWindow).thenReturn(false)
        `when`(view.windowVisibility).thenReturn(View.VISIBLE)
        `when`(viewModel.isImeSwitcherButtonVisible).thenReturn(isImeSwitcherVisibleFlow)
        `when`(viewModel.selectedUserId).thenReturn(selectedUserIdFlow.value)
        `when`(viewModel.textFieldState).thenReturn(TextFieldState(""))
        `when`(overlayContentViewModel.message).thenReturn(bouncerMessageViewModel)
        `when`(bouncerMessageViewModel.message).thenReturn(messageFlow)
        `when`(passwordEntry.windowInsetsController).thenReturn(windowInsetsController)
        `when`(passwordEntry.isAttachedToWindow).thenReturn(true)
        `when`(passwordEntry.context).thenReturn(context)
        `when`(passwordEntry.text).thenReturn(SpannableStringBuilder(""))

        `when`(passwordEntry.post(any())).thenAnswer { invocation ->
            val runnable = invocation.getArgument<Runnable>(0)
            runnable.run()
            true
        }
    }

    @After
    fun tearDown() {
        openMocks.close()
    }

    @Test
    fun bind_onAttachedToWindow_requestsFocusAndShowsIme() =
        testScope.runTest {
            runOnMainThreadAndWaitForIdleSync {
                CarPasswordBouncerViewBinder.bind(
                    view,
                    viewModel,
                    overlayContentViewModel,
                    onCancelClicked = {},
                )
            }
            runCurrent()

            verify(view, atLeastOnce())
                .addOnAttachStateChangeListener(attachListenerCaptor.capture())
            `when`(view.isAttachedToWindow).thenReturn(true)
            runOnMainThreadAndWaitForIdleSync {
                attachListenerCaptor.value.onViewAttachedToWindow(view)
            }
            runCurrent()

            verify(passwordEntry).requestFocus()
            verify(windowInsetsController).show(WindowInsets.Type.ime())
        }

    @Test
    fun bind_onAttachedToWindow_whenWindowInsetsControllerNull_usesInputMethodManager() =
        testScope.runTest {
            val inputMethodManager = mock(InputMethodManager::class.java)
            mContext.addMockSystemService(InputMethodManager::class.java, inputMethodManager)
            `when`(passwordEntry.windowInsetsController).thenReturn(null)

            runOnMainThreadAndWaitForIdleSync {
                CarPasswordBouncerViewBinder.bind(
                    view,
                    viewModel,
                    overlayContentViewModel,
                    onCancelClicked = {},
                )
            }
            runCurrent()

            verify(view, atLeastOnce())
                .addOnAttachStateChangeListener(attachListenerCaptor.capture())
            `when`(view.isAttachedToWindow).thenReturn(true)
            runOnMainThreadAndWaitForIdleSync {
                attachListenerCaptor.value.onViewAttachedToWindow(view)
            }
            runCurrent()

            verify(passwordEntry).requestFocus()
            verify(inputMethodManager)
                .showSoftInput(passwordEntry, InputMethodManager.SHOW_IMPLICIT)
        }

    @Test
    fun bind_onDetachedFromWindow_clearsFocusAndHidesIme() =
        testScope.runTest {
            runOnMainThreadAndWaitForIdleSync {
                CarPasswordBouncerViewBinder.bind(
                    view,
                    viewModel,
                    overlayContentViewModel,
                    onCancelClicked = {},
                )
            }
            runCurrent()

            verify(view, atLeastOnce())
                .addOnAttachStateChangeListener(attachListenerCaptor.capture())
            `when`(view.isAttachedToWindow).thenReturn(true)
            runOnMainThreadAndWaitForIdleSync {
                attachListenerCaptor.value.onViewAttachedToWindow(view)
            }
            runCurrent()

            `when`(view.isAttachedToWindow).thenReturn(false)
            runOnMainThreadAndWaitForIdleSync {
                attachListenerCaptor.value.onViewDetachedFromWindow(view)
            }
            runCurrent()

            verify(passwordEntry).clearFocus()
            verify(windowInsetsController).hide(WindowInsets.Type.ime())
        }

    @Test
    fun editorAction_done_authenticatesAndHidesKeyboard() =
        testScope.runTest {
            runOnMainThreadAndWaitForIdleSync {
                CarPasswordBouncerViewBinder.bind(
                    view,
                    viewModel,
                    overlayContentViewModel,
                    onCancelClicked = {},
                )
            }
            runCurrent()

            verify(passwordEntry).setOnEditorActionListener(editorActionListenerCaptor.capture())
            val handled = editorActionListenerCaptor.value.onEditorAction(
                passwordEntry,
                EditorInfo.IME_ACTION_DONE,
                null,
            )

            assertThat(handled).isTrue()
            verify(viewModel).onAuthenticateKeyPressed()
            verify(passwordEntry).clearFocus()
            verify(windowInsetsController).hide(WindowInsets.Type.ime())
        }

    @Test
    fun onPasswordEntryFocusChange_notifiesViewModel() =
        testScope.runTest {
            runOnMainThreadAndWaitForIdleSync {
                CarPasswordBouncerViewBinder.bind(
                    view,
                    viewModel,
                    overlayContentViewModel,
                    onCancelClicked = {},
                )
            }
            runCurrent()

            verify(passwordEntry).onFocusChangeListener = focusChangeListenerCaptor.capture()
            focusChangeListenerCaptor.value.onFocusChange(passwordEntry, true)

            verify(viewModel).onTextFieldFocusChanged(true)
        }

    @Test
    fun onGlobalFocusChange_notifiesViewModel() =
        testScope.runTest {
            runOnMainThreadAndWaitForIdleSync {
                CarPasswordBouncerViewBinder.bind(
                    view,
                    viewModel,
                    overlayContentViewModel,
                    onCancelClicked = {},
                )
            }
            runCurrent()

            verify(view, atLeastOnce())
                .addOnAttachStateChangeListener(attachListenerCaptor.capture())
            `when`(view.isAttachedToWindow).thenReturn(true)
            runOnMainThreadAndWaitForIdleSync {
                attachListenerCaptor.value.onViewAttachedToWindow(view)
            }
            runCurrent()

            verify(viewTreeObserver)
                .addOnGlobalFocusChangeListener(globalFocusChangeListenerCaptor.capture())
            `when`(view.hasFocus()).thenReturn(true)
            globalFocusChangeListenerCaptor.value.onGlobalFocusChanged(null, null)

            verify(viewModel).onBouncerContentFocusChanged(true)
        }

    @Test
    fun bind_onDetachedFromWindow_cleansUpTextWatcherAndGlobalFocusListener() =
        testScope.runTest {
            runOnMainThreadAndWaitForIdleSync {
                CarPasswordBouncerViewBinder.bind(
                    view,
                    viewModel,
                    overlayContentViewModel,
                    onCancelClicked = {},
                )
            }
            runCurrent()

            verify(view, atLeastOnce())
                .addOnAttachStateChangeListener(attachListenerCaptor.capture())
            `when`(view.isAttachedToWindow).thenReturn(true)
            runOnMainThreadAndWaitForIdleSync {
                attachListenerCaptor.value.onViewAttachedToWindow(view)
            }
            runCurrent()

            verify(passwordEntry).addTextChangedListener(textWatcherCaptor.capture())
            verify(viewTreeObserver)
                .addOnGlobalFocusChangeListener(globalFocusChangeListenerCaptor.capture())

            `when`(view.isAttachedToWindow).thenReturn(false)
            `when`(viewTreeObserver.isAlive).thenReturn(true)
            runOnMainThreadAndWaitForIdleSync {
                attachListenerCaptor.value.onViewDetachedFromWindow(view)
            }
            runCurrent()

            verify(passwordEntry).removeTextChangedListener(textWatcherCaptor.value)
            verify(viewTreeObserver)
                .removeOnGlobalFocusChangeListener(globalFocusChangeListenerCaptor.value)
        }
}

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

package com.android.systemui.car.wm.activity

import android.opengl.GLSurfaceView
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.systemui.car.shared.R
import com.android.systemui.compose.modifiers.sysUiResTagContainer
import com.android.systemui.compose.modifiers.sysuiResTag

/**
 * Composable screen for ActivityBlockingActivity.
 */
@Composable
fun ActivityBlockingScreen(
    viewModel: ActivityBlockingViewModel,
    onExitClicked: () -> Unit,
    glSurfaceViewProvider: () -> GLSurfaceView
) {
    val uiState = viewModel.uiState
    val density = LocalDensity.current
    val exitButtonText = stringResource(uiState.exitButtonTextResId)

    Box(modifier = Modifier.fillMaxSize().sysUiResTagContainer()) {
        // Background: Blurred Surface
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { _ ->
                val view = glSurfaceViewProvider()
                (view.parent as? android.view.ViewGroup)?.removeView(view)
                view
            }
        )

        // Foreground Content
        if (!uiState.isContentVisible) return

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(id = R.color.activity_blocking_activity_background)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.car_ic_ux_restricted),
                contentDescription = null,
                modifier = Modifier.padding(
                    bottom = dimensionResource(id = R.dimen.common_margin)
                )
            )

            Text(
                text = stringResource(id = R.string.activity_blocked_text),
                color = colorResource(id = R.color.blocking_text),
                fontSize = with(
                    density
                ) { dimensionResource(id = R.dimen.blocking_text_size).toSp() },
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(
                    dimensionResource(id = R.dimen.blocking_text_width)
                ).sysuiResTag("blocking_text")
            )

            Spacer(
                modifier = Modifier.height(
                    dimensionResource(id = R.dimen.activity_blocking_action_button_top_margin)
                )
            )

            Row(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .wrapContentHeight(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlockingButton(
                    text = exitButtonText,
                    onClick = onExitClicked,
                    modifier = Modifier.weight(1f),
                    resTag = "exit_button"
                )

                val showDebugButton = Build.IS_ENG || Build.IS_USERDEBUG
                if (showDebugButton) {
                    Spacer(
                        modifier = Modifier.width(
                            dimensionResource(
                                id = R.dimen.activity_blocking_action_button_padding_horizontal
                            )
                        )
                    )
                    BlockingButton(
                        text = stringResource(id = R.string.debug_button_text),
                        onClick = { viewModel.setDebugVisible(!uiState.isDebugVisible) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // TODO (b/535647698): Figure out OEM design tokens with composables
            if (uiState.isDebugVisible) {
                Text(
                    text = uiState.debugInfoText,
                    color = colorResource(id = R.color.blocking_text),
                    fontSize = with(
                        density
                    ) { dimensionResource(id = R.dimen.blocking_text_size).toSp() },
                )
            }
        }
    }
}

@Composable
fun BlockingButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    resTag: String? = null
) {
    val density = LocalDensity.current
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = colorResource(
                id = R.color.activity_blocking_action_button_background_color
            ),
            contentColor = colorResource(id = R.color.blocking_text)
        ),
        modifier = modifier
            .height(dimensionResource(id = R.dimen.activity_blocking_action_button_height)),
        contentPadding = PaddingValues(
            horizontal = dimensionResource(
                id = R.dimen.activity_blocking_action_button_padding_horizontal
            ),
            vertical = 0.dp
        )
    ) {
        Text(
            text = text,
            maxLines = 1,
            fontSize = with(density) {
                dimensionResource(id = R.dimen.activity_blocking_button_text_size).toSp()
            },
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Normal,
            modifier = if (resTag != null) Modifier.sysuiResTag(resTag) else Modifier
        )
    }
}

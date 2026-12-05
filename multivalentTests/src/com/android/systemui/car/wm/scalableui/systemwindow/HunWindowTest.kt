/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.car.wm.scalableui.systemwindow

import android.content.Context
import android.content.res.Resources
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.testing.TestableLooper
import android.util.DisplayMetrics
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.car.scalableui.loader.xml.parser.HunPanelParser
import com.android.systemui.CarSysuiTestCase
import com.android.systemui.car.CarSystemUiTest
import com.android.systemui.car.wm.scalableui.EventDispatcher
import com.android.systemui.car.wm.scalableui.panel.panelupdates.PanelUpdateConsumer
import com.google.common.truth.Truth
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever

@CarSystemUiTest
@SmallTest
@RunWith(AndroidJUnit4::class)
@TestableLooper.RunWithLooper
class HunWindowTest : CarSysuiTestCase() {

    private lateinit var hunWindow: HunWindow

    @Mock
    private lateinit var context: Context
    @Mock
    private lateinit var displayManager: DisplayManager
    @Mock
    private lateinit var windowManager: WindowManager
    @Mock
    private lateinit var consumer: PanelUpdateConsumer
    @Mock
    private lateinit var eventDispatcher: EventDispatcher
    @Mock
    private lateinit var display: Display
    @Mock
    private lateinit var displayContext: Context
    @Mock
    private lateinit var resources: Resources

    private val displayId = 1
    private val displayMetrics = DisplayMetrics()

    @Before
    fun setUp() {
        MockitoAnnotations.initMocks(this)
        whenever(displayManager.getDisplay(displayId)).thenReturn(display)
        whenever(context.createDisplayContext(display)).thenReturn(displayContext)
        whenever(
            displayContext.getSystemService(WindowManager::class.java)
        ).thenReturn(windowManager)
        whenever(displayContext.resources).thenReturn(resources)
        whenever(resources.displayMetrics).thenReturn(displayMetrics)
        displayMetrics.widthPixels = 1000
        displayMetrics.heightPixels = 500
        hunWindow = HunWindow(context, displayManager, consumer, eventDispatcher, displayId)
    }

    @Test
    fun getLayoutParams_boundsExist_layoutParamsAreReturned() {
        val bounds = Rect(100, 100, 900, 200)
        whenever(consumer.getBounds(HunPanelParser.Companion.HUN_PANEL_ID)).thenReturn(bounds)
        whenever(consumer.getGravity(HunPanelParser.Companion.HUN_PANEL_ID)).thenReturn(Gravity.TOP)

        val layoutParams = hunWindow.getLayoutParams()

        Truth.assertThat(layoutParams).isNotNull()
        Truth.assertThat(layoutParams?.width).isEqualTo(bounds.width())
        Truth.assertThat(layoutParams?.title).isEqualTo(HunWindow.WINDOW_TITLE)
        Truth.assertThat(layoutParams?.gravity).isEqualTo(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
    }

    @Test
    fun getLayoutParams_boundsDontExist_nullIsReturned() {
        whenever(consumer.getBounds(HunPanelParser.Companion.HUN_PANEL_ID)).thenReturn(null)

        val layoutParams = hunWindow.getLayoutParams()

        Truth.assertThat(layoutParams).isNull()
    }

    @Test
    fun getGravity_returnsGravityFromConsumer() {
        whenever(consumer.getGravity(HunPanelParser.Companion.HUN_PANEL_ID))
                .thenReturn(Gravity.BOTTOM)

        val gravity = hunWindow.gravity

        Truth.assertThat(gravity).isEqualTo(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
    }

    @Test
    fun getLayoutParams_bottomAndCenterHorizontalGravity_computesCorrectOffsetsAndGravity() {
        val bounds = Rect(100, 300, 900, 450)
        whenever(consumer.getBounds(HunPanelParser.Companion.HUN_PANEL_ID)).thenReturn(bounds)
        whenever(consumer.getGravity(HunPanelParser.Companion.HUN_PANEL_ID))
            .thenReturn(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)

        val layoutParams = hunWindow.getLayoutParams()

        Truth.assertThat(layoutParams).isNotNull()
        Truth.assertThat(layoutParams?.width).isEqualTo(bounds.width())
        Truth.assertThat(layoutParams?.height).isEqualTo(bounds.height())
        Truth.assertThat(layoutParams?.gravity).isEqualTo(
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        )
        Truth.assertThat(layoutParams?.x).isEqualTo(0)
        Truth.assertThat(layoutParams?.y).isEqualTo(50)
    }

    @Test
    fun getLayoutParams_rightAndCenterVerticalGravity_computesCorrectOffsetsAndGravity() {
        val bounds = Rect(200, 150, 950, 350)
        whenever(consumer.getBounds(HunPanelParser.Companion.HUN_PANEL_ID)).thenReturn(bounds)
        whenever(consumer.getGravity(HunPanelParser.Companion.HUN_PANEL_ID))
            .thenReturn(Gravity.RIGHT or Gravity.CENTER_VERTICAL)

        val layoutParams = hunWindow.getLayoutParams()

        Truth.assertThat(layoutParams).isNotNull()
        Truth.assertThat(layoutParams?.width).isEqualTo(bounds.width())
        Truth.assertThat(layoutParams?.height).isEqualTo(bounds.height())
        Truth.assertThat(layoutParams?.gravity).isEqualTo(
            Gravity.RIGHT or Gravity.CENTER_VERTICAL
        )
        Truth.assertThat(layoutParams?.x).isEqualTo(50)
        Truth.assertThat(layoutParams?.y).isEqualTo(0)
    }

    @Test
    fun getLayoutParams_noGravity_computesTopLeftOffsetsAndGravity() {
        val bounds = Rect(120, 80, 820, 280)
        whenever(consumer.getBounds(HunPanelParser.Companion.HUN_PANEL_ID)).thenReturn(bounds)
        whenever(consumer.getGravity(HunPanelParser.Companion.HUN_PANEL_ID))
            .thenReturn(Gravity.NO_GRAVITY)

        val layoutParams = hunWindow.getLayoutParams()

        Truth.assertThat(layoutParams).isNotNull()
        Truth.assertThat(layoutParams?.width).isEqualTo(bounds.width())
        Truth.assertThat(layoutParams?.height).isEqualTo(bounds.height())
        Truth.assertThat(layoutParams?.gravity).isEqualTo(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        Truth.assertThat(
            layoutParams?.x
        ).isEqualTo(bounds.centerX() - displayMetrics.widthPixels / 2)
        Truth.assertThat(layoutParams?.y).isEqualTo(bounds.top)
    }
}

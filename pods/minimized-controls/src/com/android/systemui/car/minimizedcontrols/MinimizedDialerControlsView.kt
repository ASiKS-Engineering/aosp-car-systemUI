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

package com.android.systemui.car.minimizedcontrols

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.AttributeSet
import android.util.Log
import android.view.LayoutInflater
import com.android.internal.R as InternalR
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import com.android.car.telephony.common.TelecomUtils.createLetterTile

/**
 * A custom view to display minimized dialer controls.
 */
class MinimizedDialerControlsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private lateinit var profileContainer: View
    private lateinit var muteButton: ImageButton
    private lateinit var endCallButton: ImageButton
    private lateinit var dialpadButton: ImageButton
    private lateinit var contactImage: ImageView
    private lateinit var appIcon: ImageView
    private lateinit var cardContainer: View
    private lateinit var metadataContainer: View
    private lateinit var avatarSpacer: View
    private lateinit var actionSpacer1: View
    private lateinit var actionSpacer2: View
    private lateinit var actionButtonsContainer: View
    private var displayNameText: android.widget.TextView? = null
    private var durationText: android.widget.Chronometer? = null
    private var callStateText: android.widget.TextView? = null
    private var secondaryCallStateText: android.widget.TextView? = null
    private var callSeparatorText: android.widget.TextView? = null

    private val layoutTokens: ResponsiveLayoutTokens

    init {
        LayoutInflater.from(context).inflate(R.layout.minimized_dialer_controls_view, this, true)
        layoutTokens = ResponsiveLayoutTokens.from(resources)

        cardContainer = findViewById(R.id.card_container)
        metadataContainer = findViewById(R.id.dialer_metadata_container)
        avatarSpacer = findViewById(R.id.dialer_avatar_spacer)
        actionSpacer1 = findViewById(R.id.dialer_spacer_1)
        actionSpacer2 = findViewById(R.id.dialer_spacer_2)
        actionButtonsContainer = findViewById(R.id.dialer_actions_container)
        profileContainer = findViewById(R.id.dialer_profile_container)
        muteButton = findViewById(R.id.dialer_mute_button)
        endCallButton = findViewById(R.id.dialer_end_call_button)
        dialpadButton = findViewById(R.id.dialer_dialpad_button)

        contactImage = findViewById(R.id.dialer_contact_image)
        appIcon = findViewById(R.id.dialer_app_icon)

        displayNameText = findViewById(R.id.dialer_display_name)
        durationText = findViewById(R.id.dialer_duration)
        callStateText = findViewById(R.id.dialer_call_state)
        secondaryCallStateText = findViewById(R.id.dialer_secondary_call_state)
        callSeparatorText = findViewById(R.id.dialer_call_separator)
    }

    fun setOnMuteClickListener(listener: OnClickListener) {
        muteButton.setOnClickListener(listener)
    }

    fun setOnEndCallClickListener(listener: OnClickListener) {
        endCallButton.setOnClickListener(listener)
    }

    fun setOnDialpadClickListener(listener: OnClickListener) {
        dialpadButton.setOnClickListener(listener)
    }

    fun updateAppIcon(icon: Drawable?) {
        val container = appIcon.parent as View
        if (icon != null) {
            appIcon.setImageDrawable(icon)
        } else {
            appIcon.setImageResource(InternalR.drawable.sym_def_app_icon)
        }
        container.visibility = View.VISIBLE
    }

    fun updateAvatar(bitmap: Bitmap?, initials: String?, identifier: String?) {
        val letterTileDrawable = createLetterTile(context, initials, identifier)
        if (bitmap != null) {
            contactImage.setImageBitmap(bitmap)
        } else {
            contactImage.setImageDrawable(letterTileDrawable)
        }
    }

    fun updateDisplay(displayName: String?, connectTimeMillis: Long?) {
        displayNameText?.text = displayName ?: ""
        if (connectTimeMillis != null) {
            durationText?.base = connectTimeMillis - System.currentTimeMillis() +
                SystemClock.elapsedRealtime()
            durationText?.start()
        } else {
            durationText?.stop()
            durationText?.text = ""
        }
    }

    fun updateCallState(state: String?) {
        callStateText?.text = state ?: ""
        callStateText?.visibility = if (state.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    fun updateSecondaryCallState(state: String?) {
        secondaryCallStateText?.text = state ?: ""
        secondaryCallStateText?.visibility = if (state.isNullOrEmpty()) View.GONE else View.VISIBLE
    }

    fun updateSeparatorVisibility(visible: Boolean) {
        callSeparatorText?.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun updateAudioState(isMuted: Boolean) {
        muteButton.isSelected = isMuted
    }

    fun setMuteButtonEnabled(enabled: Boolean) {
        muteButton.visibility = View.VISIBLE
        muteButton.isEnabled = enabled
        muteButton.alpha = if (enabled) 1.0f else 0.5f
    }

    fun setDialpadButtonEnabled(enabled: Boolean) {
        dialpadButton.visibility = View.VISIBLE
        dialpadButton.isEnabled = enabled
        dialpadButton.alpha = if (enabled) 1.0f else 0.5f
    }

    private var primaryActionClickListener: OnClickListener? = null

    fun setPrimaryActionClickListener(listener: OnClickListener) {
        primaryActionClickListener = listener
        updateClickListenerForOrientation()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
        super.onConfigurationChanged(newConfig)
        updateClickListenerForOrientation()
    }

    private fun updateClickListenerForOrientation() {
        cardContainer.isFocusable = true
        cardContainer.setOnClickListener(primaryActionClickListener)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthPx = MeasureSpec.getSize(widthMeasureSpec)
        if (widthPx < layoutTokens.smallMinPx) {
            visibility = View.INVISIBLE
            setMeasuredDimension(0, 0)
            return
        }
        if (visibility == View.INVISIBLE) {
            visibility = View.VISIBLE
        }
        applyResponsiveLayout(widthPx)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun applyResponsiveLayout(widthPx: Int) {
        val targets = ResponsiveLayoutTargets(
            metadataContainer = metadataContainer,
            avatarSpacer = avatarSpacer,
            actionSpacer1 = actionSpacer1,
            actionSpacer2 = actionSpacer2,
            actionButtonsContainer = actionButtonsContainer,
            primaryPillButton = endCallButton
        )
        MinimizedControlsResponsiveUtils.applyResponsiveLayout(widthPx, targets, layoutTokens)
    }

    companion object {
        private const val TAG = "MinimizedDialerControlsView"
    }
}

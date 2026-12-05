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

import android.app.ActivityOptions
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import com.android.car.media.common.R as MediaCommonR
import com.android.car.media.common.MediaItemMetadata
import com.android.car.media.common.browse.MediaItemsRepository
import com.android.car.media.common.playback.PlaybackViewModel
import com.android.car.media.common.source.MediaSource
import com.android.car.media.common.ui.PlaybackCardController
import com.android.car.media.common.ui.PlaybackCardViewModel
import com.android.wm.shell.common.ShellExecutor

/**
 * Controller for the Playback Card View that proxies UI updates to the Shell Executor.
 * This ensures that updates originating from background threads (like Media callbacks)
 * are properly dispatched to the Shell Main thread where the UI resides.
 */
class MinimizedMediaControlsPlaybackCardController(
    builder: Builder,
    private val shellExecutor: ShellExecutor
) : PlaybackCardController(builder) {

    private companion object {
        private const val TAG = "MinimizedMediaControlsPlaybackCardController"
    }

    public override fun setupController() {
        super.setupController()

        val clickListener = View.OnClickListener {
            mDataModel.mediaSource.value?.let { mediaSource ->
                try {
                    mediaSource.launchActivity(mContext, ActivityOptions.makeBasic())
                } catch (e: Exception) {
                    Log.e(TAG, "Error launching media app", e)
                }
            }
        }

        shellExecutor.execute {
            (mView.findViewById<View>(R.id.card_container) ?: mView)
                .setOnClickListener(clickListener)
        }
    }

    override fun updateMetadata(metadata: MediaItemMetadata?) {
        shellExecutor.execute {
            super.updateMetadata(metadata)
        }
    }

    override fun updateAlbumCoverWithDrawable(drawable: Drawable?) {
        shellExecutor.execute {
            super.updateAlbumCoverWithDrawable(drawable)
        }
    }

    override fun updateLogoWithDrawable(drawable: Drawable?) {
        shellExecutor.execute {
            super.updateLogoWithDrawable(drawable)
        }
    }

    override fun updateMediaSource(mediaSource: MediaSource?) {
        shellExecutor.execute {
            super.updateMediaSource(mediaSource)
        }
    }

    override fun updatePlaybackState(playbackState: PlaybackViewModel.PlaybackStateWrapper?) {
        shellExecutor.execute {
            super.updatePlaybackState(playbackState)
            val action1 = mView.findViewById<ImageButton>(R.id.playback_action_id1)
            val action2 = mView.findViewById<ImageButton>(R.id.playback_action_id2)
            val isPlaybackActive = playbackState != null

            updatePlaybackActionFallback(
                action1,
                isPlaybackActive,
                MediaCommonR.drawable.ic_skip_previous,
                R.drawable.ic_skip_previous_disabled
            )
            updatePlaybackActionFallback(
                action2,
                isPlaybackActive,
                MediaCommonR.drawable.ic_skip_next,
                R.drawable.ic_skip_next_disabled
            )
            mView.findViewById<View>(R.id.play_pause_button)?.isEnabled = isPlaybackActive
        }
    }

    private fun updatePlaybackActionFallback(
        action: ImageButton?,
        isPlaybackActive: Boolean,
        fallbackDrawableId: Int,
        disabledDrawableId: Int
    ) {
        val button = action ?: return
        val hasAction = isPlaybackActive && button.isEnabled

        // Apply disabled state styling when action is unavailable, or fallback icon if unset.
        // Visibility is kept explicitly at VISIBLE to preserve layout dimensions and prevent
        // the action container from reflowing when actions are disabled or unavailable.
        if (!hasAction && disabledDrawableId != 0) {
            button.setImageResource(disabledDrawableId)
            button.tag = "disabled"
        } else if (hasAction) {
            if (button.drawable == null || button.tag == "disabled") {
                if (fallbackDrawableId != 0) {
                    button.setImageResource(fallbackDrawableId)
                }
                button.tag = null
            }
        }
        button.visibility = View.VISIBLE
        button.isEnabled = hasAction
        button.isClickable = hasAction
    }

    /** Factory for creating [MinimizedMediaControlsPlaybackCardController]. */
    fun interface Factory {
        fun create(
            view: ViewGroup,
            playbackViewModel: PlaybackViewModel,
            playbackCardViewModel: PlaybackCardViewModel,
            mediaItemsRepository: MediaItemsRepository,
            context: Context
        ): MinimizedMediaControlsPlaybackCardController
    }
}

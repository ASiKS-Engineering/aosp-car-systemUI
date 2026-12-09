/*
 * Copyright (C) 2026 ASiKS Engineering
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

package com.android.systemui.car.volume.panel;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Handler;
import android.os.UserHandle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.android.systemui.car.CarDeviceProvisionedController;
import com.android.systemui.car.shared.R;
import com.android.systemui.car.window.OverlayPanelViewController;
import com.android.systemui.car.window.OverlayViewGlobalStateController;
import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.wm.shell.animation.FlingAnimationUtils;

import javax.inject.Inject;

/**
 * Volume panel that is pulled down from the handle in the middle of the top system bar.
 *
 * <p>It behaves like the volume/mute keys of the car: the -/+ buttons step the volume of the
 * currently relevant stream (call, ringtone or media) exactly like a key press, the slider sets it
 * directly and the speaker button toggles mute.
 */
@SysUISingleton
public class VolumePanelViewController extends OverlayPanelViewController {
    /** Tag of the placeholder container in sysui_overlay_window.xml. */
    public static final String OVERLAY_TYPE_VOLUME_PANEL = "volume_panel";

    // Hidden AudioManager broadcast actions.
    private static final String ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
    private static final String ACTION_STREAM_MUTE_CHANGED =
            "android.media.STREAM_MUTE_CHANGED_ACTION";

    private static final int REPEAT_INITIAL_DELAY_MS = 400;
    private static final int REPEAT_INTERVAL_MS = 120;

    /**
     * True while the panel is (partly) visible. Read by CarVolumeDialogImpl to keep the legacy
     * volume dialog from popping up on top of the panel. Main thread only.
     */
    private static boolean sPanelVisible;

    private final Context mContext;
    private final Resources mResources;
    private final Handler mHandler;
    private final AudioManager mAudioManager;
    private final float mFullyOpenDimAmount;
    private final int mAutoDismissDurationMs;

    private float mCurrentDimAmount = 0f;
    private int mStream = AudioManager.STREAM_MUSIC;
    private boolean mUserDragging;
    private boolean mReceiverRegistered;

    private View mContainer;
    private View mHandleBar;
    private View mCard;
    private ImageView mStreamIcon;
    private ImageButton mMuteButton;
    private ImageButton mDownButton;
    private ImageButton mUpButton;
    private SeekBar mSeekBar;
    private TextView mValueText;

    private final Runnable mAutoDismiss = () -> {
        if (isPanelExpanded()) {
            toggle();
        }
    };

    private final BroadcastReceiver mVolumeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshState();
        }
    };

    @Inject
    public VolumePanelViewController(Context context,
            @Main Resources resources,
            @Main Handler handler,
            OverlayViewGlobalStateController overlayViewGlobalStateController,
            FlingAnimationUtils.Builder flingAnimationUtilsBuilder,
            CarDeviceProvisionedController carDeviceProvisionedController) {
        super(context, resources, overlayViewGlobalStateController,
                flingAnimationUtilsBuilder, carDeviceProvisionedController);
        mContext = context;
        mResources = resources;
        mHandler = handler;
        mAudioManager = context.getSystemService(AudioManager.class);
        mFullyOpenDimAmount = mResources.getFloat(R.dimen.volume_panel_dim_amount);
        mAutoDismissDurationMs = mResources.getInteger(R.integer.config_volumePanelAutoDismissMs);
    }

    /** Whether the volume panel is currently shown (also while it is being dragged). */
    public static boolean isPanelShowing() {
        return sPanelVisible;
    }

    @Override
    public String getOverlayType() {
        return OVERLAY_TYPE_VOLUME_PANEL;
    }

    @Override
    public View inflate() {
        if (isInflated()) return mLayout;

        mLayout = LayoutInflater.from(mContext).inflate(R.layout.volume_panel,
                /* root= */ null, /* attachToRoot= */ false);
        mContainer = mLayout.findViewById(R.id.volume_panel_container);
        mHandleBar = mLayout.findViewById(R.id.volume_panel_handle_bar);
        mCard = mLayout.findViewById(R.id.volume_panel_card);
        mStreamIcon = mLayout.findViewById(R.id.volume_panel_stream_icon);
        mMuteButton = mLayout.findViewById(R.id.volume_panel_mute);
        mDownButton = mLayout.findViewById(R.id.volume_panel_down);
        mUpButton = mLayout.findViewById(R.id.volume_panel_up);
        mSeekBar = mLayout.findViewById(R.id.volume_panel_seekbar);
        mValueText = mLayout.findViewById(R.id.volume_panel_value);

        mMuteButton.setOnClickListener(v -> {
            adjust(AudioManager.ADJUST_TOGGLE_MUTE);
            setAutoDismissTimeout();
        });
        setUpRepeatingButton(mDownButton, AudioManager.ADJUST_LOWER);
        setUpRepeatingButton(mUpButton, AudioManager.ADJUST_RAISE);
        mSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                if (progress > seekBar.getMin() && mAudioManager.isStreamMute(mStream)) {
                    mAudioManager.adjustStreamVolume(mStream, AudioManager.ADJUST_UNMUTE, 0);
                }
                mAudioManager.setStreamVolume(mStream, progress, /* flags= */ 0);
                mValueText.setText(String.valueOf(progress));
                setAutoDismissTimeout();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                mUserDragging = true;
                removeAutoDismissTimeout();
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                mUserDragging = false;
                refreshState();
                setAutoDismissTimeout();
            }
        });

        setUpHandleBar();
        return mLayout;
    }

    /**
     * Steps the volume like a hardware key press (no system volume UI). Targets the stream shown
     * in the panel directly: adjustSuggestedStreamVolume re-resolves the stream in AudioService
     * and, without active playback, ends up on a different stream than the one displayed.
     */
    private void adjust(int direction) {
        mStream = resolveStream();
        mAudioManager.adjustStreamVolume(mStream, direction, /* flags= */ 0);
        refreshState();
    }

    /** -/+ buttons: one step on press, then auto-repeat while held, like a volume key. */
    @SuppressLint("ClickableViewAccessibility")
    private void setUpRepeatingButton(View button, int direction) {
        Runnable repeat = new Runnable() {
            @Override
            public void run() {
                adjust(direction);
                mHandler.postDelayed(this, REPEAT_INTERVAL_MS);
            }
        };
        button.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    adjust(direction);
                    removeAutoDismissTimeout();
                    mHandler.postDelayed(repeat, REPEAT_INITIAL_DELAY_MS);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    mHandler.removeCallbacks(repeat);
                    setAutoDismissTimeout();
                    return true;
                default:
                    return true;
            }
        });
        // Rotary / accessibility path.
        button.setOnClickListener(v -> {
            adjust(direction);
            setAutoDismissTimeout();
        });
    }

    /** Picks the stream the hardware keys would act on right now. */
    private int resolveStream() {
        switch (mAudioManager.getMode()) {
            case AudioManager.MODE_IN_CALL:
            case AudioManager.MODE_IN_COMMUNICATION:
                return AudioManager.STREAM_VOICE_CALL;
            case AudioManager.MODE_RINGTONE:
                return AudioManager.STREAM_RING;
            default:
                return AudioManager.STREAM_MUSIC;
        }
    }

    private void refreshState() {
        if (!isInflated() || mSeekBar == null) return;
        mStream = resolveStream();
        int min = mAudioManager.getStreamMinVolume(mStream);
        int max = mAudioManager.getStreamMaxVolume(mStream);
        int volume = mAudioManager.getStreamVolume(mStream);
        boolean muted = mAudioManager.isStreamMute(mStream);

        mSeekBar.setMin(min);
        mSeekBar.setMax(max);
        if (!mUserDragging) {
            mSeekBar.setProgress(muted ? min : volume);
        }
        mValueText.setText(muted ? "0" : String.valueOf(volume));

        boolean call = mStream == AudioManager.STREAM_VOICE_CALL;
        mStreamIcon.setImageResource(call ? R.drawable.volume_panel_ic_phone
                : R.drawable.volume_panel_ic_music);
        mMuteButton.setImageResource(muted ? R.drawable.volume_panel_ic_volume_off
                : R.drawable.volume_panel_ic_volume_on);
        mMuteButton.setContentDescription(mResources.getString(
                muted ? R.string.volume_panel_unmute : R.string.volume_panel_mute));
        mMuteButton.setActivated(muted);
        mSeekBar.setAlpha(muted ? 0.4f : 1f);
    }

    private void registerVolumeReceiver() {
        if (mReceiverRegistered) return;
        IntentFilter filter = new IntentFilter(ACTION_VOLUME_CHANGED);
        filter.addAction(ACTION_STREAM_MUTE_CHANGED);
        filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        mContext.registerReceiverAsUser(mVolumeReceiver, UserHandle.ALL, filter,
                /* broadcastPermission= */ null, mHandler, Context.RECEIVER_EXPORTED);
        mReceiverRegistered = true;
    }

    private void unregisterVolumeReceiver() {
        if (!mReceiverRegistered) return;
        mContext.unregisterReceiver(mVolumeReceiver);
        mReceiverRegistered = false;
    }

    @Override
    protected void onPanelVisible(boolean visible) {
        sPanelVisible = visible;
        if (visible) {
            refreshState();
            registerVolumeReceiver();
        } else {
            unregisterVolumeReceiver();
            removeAutoDismissTimeout();
        }
        super.onPanelVisible(visible);
    }

    @Override
    protected int getInsetTypesToFit() {
        return WindowInsets.Type.systemBars();
    }

    @Override
    protected boolean shouldShowStatusBarInsets() {
        return true;
    }

    @Override
    protected boolean shouldShowNavigationBarInsets() {
        return true;
    }

    @Override
    protected boolean shouldAnimateCollapsePanel() {
        return true;
    }

    @Override
    protected boolean shouldAnimateExpandPanel() {
        return true;
    }

    @Override
    protected boolean shouldAllowClosingScroll() {
        return true;
    }

    @Override
    protected float getDefaultDimAmount() {
        return mCurrentDimAmount;
    }

    @Override
    protected Integer getHandleBarViewId() {
        return R.id.volume_panel_handle_bar;
    }

    @Override
    protected int getFocusAreaViewId() {
        return R.id.volume_panel_container;
    }

    /**
     * The panel is small, so the default "settle" logic (percentage of the whole screen) would
     * always close it. Settle open once the finger passed ~40% of the panel height.
     */
    @Override
    protected int getSettleClosePercentage() {
        int screenHeight = mContext.getResources().getDisplayMetrics().heightPixels;
        int panelHeight = isInflated() ? getLayout().getHeight() : 0;
        if (screenHeight <= 0 || panelHeight <= 0) return 5;
        return Math.max(1, Math.round(100f * panelHeight * 0.4f / screenHeight));
    }

    @Override
    protected void onAnimateExpandPanel() {
        setAutoDismissTimeout();
    }

    @Override
    protected void onAnimateCollapsePanel() {
        removeAutoDismissTimeout();
    }

    @Override
    protected void onCollapseAnimationEnd() {
        mCurrentDimAmount = 0f;
    }

    @Override
    protected void onExpandAnimationEnd() {
        setAutoDismissTimeout();
    }

    @Override
    protected void onOpenScrollStart() {
        // no-op: state is refreshed in onPanelVisible().
    }

    /** Tapping anywhere outside the card closes the panel. */
    @Override
    protected void onTouchEvent(View view, MotionEvent event) {
        if (mCard == null) return;
        // The overlay base layout does not consume touches, so only ACTION_DOWN arrives here.
        if (isPanelExpanded() && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            Rect bounds = new Rect();
            mCard.getBoundsOnScreen(bounds);
            if (!bounds.contains((int) event.getRawX(), (int) event.getRawY())) {
                dismiss();
            }
        }
    }

    /**
     * The base class only moves the clip edge, so the card would be cut off in place and the handle
     * bar would stay pinned to the top of the screen at the end of the collapse. Slide the card and
     * the handle bar together with the visible edge instead, so the panel moves in and out as one
     * piece and leaves nothing behind.
     */
    @Override
    protected void onScroll(int y) {
        int height = getLayout().getHeight();
        if (height <= 0) return;
        int offset = Math.min(0, y - height);
        if (mContainer != null) mContainer.setTranslationY(offset);
        if (mHandleBar != null) {
            int bar = mHandleBar.getHeight();
            mHandleBar.setTranslationY(y - bar);
            // Fade the handle out before the card is gone, so it does not trail over the top bar
            // during the slow end of the collapse animation.
            mHandleBar.setAlpha(bar <= 0 ? 1f
                    : Math.min(1f, Math.max(0f, (y - 2f * bar) / bar)));
        }
        float percentageOpen = Math.min(1f, Math.max(0f, (float) y / height));
        mCurrentDimAmount = mFullyOpenDimAmount * percentageOpen;
        getOverlayViewGlobalStateController().updateWindowDimBehind(this, mCurrentDimAmount);
    }

    /** Closes the panel (animated). */
    public void dismiss() {
        removeAutoDismissTimeout();
        mHandler.post(mAutoDismiss);
    }

    private void setAutoDismissTimeout() {
        if (mAutoDismissDurationMs > 0) {
            mHandler.removeCallbacks(mAutoDismiss);
            mHandler.postDelayed(mAutoDismiss, mAutoDismissDurationMs);
        }
    }

    private void removeAutoDismissTimeout() {
        mHandler.removeCallbacks(mAutoDismiss);
    }
}

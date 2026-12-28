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

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Resources;
import android.graphics.Rect;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.SystemClock;
import android.os.UserHandle;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.android.systemui.car.shared.R;
import com.android.systemui.car.window.OverlayViewController;
import com.android.systemui.car.window.OverlayViewGlobalStateController;
import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.dagger.qualifiers.Main;

import java.util.List;

import javax.inject.Inject;

/**
 * Volume panel: a vertical card that is pulled in from the right edge of the screen (grab handle
 * {@link VolumePanelEdgeHandle}) and slides back out to the right.
 *
 * <p>It behaves like the volume/mute keys of the car: the -/+ buttons step the volume of the
 * currently relevant stream (call, ringtone or media) exactly like a key press, the slider sets it
 * directly and the speaker button toggles mute.
 *
 * <p>While the navigation app speaks a prompt (assistant or navigation guidance usage) and for
 * {@link #NAVIGATION_HOLD_MS} after it, the panel controls the navigation voice (assistant
 * stream) instead of media, so a prompt that is too loud or too quiet can be corrected right
 * away. A label below the icon names the stream.
 */
@SysUISingleton
public class VolumePanelViewController extends OverlayViewController {
    /** Tag of the placeholder container in sysui_overlay_window.xml. */
    public static final String OVERLAY_TYPE_VOLUME_PANEL = "volume_panel";

    // Hidden AudioManager broadcast actions.
    private static final String ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
    private static final String ACTION_STREAM_MUTE_CHANGED =
            "android.media.STREAM_MUTE_CHANGED_ACTION";

    private static final int REPEAT_INITIAL_DELAY_MS = 400;
    private static final int REPEAT_INTERVAL_MS = 120;

    /** How long after a navigation prompt the panel still controls the navigation voice. */
    private static final long NAVIGATION_HOLD_MS = 4000;

    private static final long SLIDE_DURATION_MS = 220;
    /** A drag that reached this fraction of the slide distance settles in its direction. */
    private static final float SETTLE_FRACTION = 0.4f;
    /** Horizontal fling speed (dp/s) that settles regardless of the distance. */
    private static final float FLING_VELOCITY_DP = 600f;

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
    private final float mFlingVelocity;
    private final int mTouchSlop;

    private float mCurrentDimAmount = 0f;
    private int mStream = AudioManager.STREAM_MUSIC;
    private boolean mUserDragging;
    private boolean mReceiverRegistered;
    /** Target state: true once the panel was opened (or is opening), false once it closes. */
    private boolean mOpen;
    /** Visible fraction of the card, 0 = hidden behind the right edge, 1 = fully in. */
    private float mFraction;
    private ValueAnimator mAnimator;
    private Runnable mVisibilityListener;
    /** Uptime until which the navigation voice stays selected, 0 = no recent prompt. */
    private long mNavigationUntil;

    private View mContainer;
    private View mCard;
    private ImageView mStreamIcon;
    private TextView mStreamLabel;
    private ImageButton mMuteButton;
    private ImageButton mDownButton;
    private ImageButton mUpButton;
    private SeekBar mSeekBar;
    private TextView mValueText;

    private final Runnable mAutoDismiss = () -> {
        if (mOpen) {
            dismiss();
        }
    };

    private final Runnable mNavigationHoldEnd = this::refreshState;

    private final AudioManager.AudioPlaybackCallback mPlaybackCallback =
            new AudioManager.AudioPlaybackCallback() {
                @Override
                public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
                    refreshState();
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
            OverlayViewGlobalStateController overlayViewGlobalStateController) {
        super(overlayViewGlobalStateController);
        mContext = context;
        mResources = resources;
        mHandler = handler;
        mAudioManager = context.getSystemService(AudioManager.class);
        mFullyOpenDimAmount = mResources.getFloat(R.dimen.volume_panel_dim_amount);
        mAutoDismissDurationMs = mResources.getInteger(R.integer.config_volumePanelAutoDismissMs);
        mFlingVelocity = FLING_VELOCITY_DP * mResources.getDisplayMetrics().density;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        // Always registered (not only while shown, the layout is inflated on first use): a panel
        // opened right after a prompt must still know about it.
        mAudioManager.registerAudioPlaybackCallback(mPlaybackCallback, mHandler);
    }

    /** Whether the volume panel is currently shown (also while it is being dragged). */
    public static boolean isPanelShowing() {
        return sPanelVisible;
    }

    /** Whether the panel is open or opening. */
    public boolean isPanelExpanded() {
        return mOpen;
    }

    /** Called whenever the panel becomes visible or fully hidden (for the edge handle). */
    void setVisibilityListener(Runnable listener) {
        mVisibilityListener = listener;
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
        mCard = mLayout.findViewById(R.id.volume_panel_card);
        mStreamIcon = mLayout.findViewById(R.id.volume_panel_stream_icon);
        mStreamLabel = mLayout.findViewById(R.id.volume_panel_stream_label);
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
        setUpCardSwipe();

        mLayout.setVisibility(View.INVISIBLE);
        applyFraction(0f);
        return mLayout;
    }

    /* ***************************************************************************************** *
     * Sliding in and out
     * ***************************************************************************************** */

    /** Opens the panel (animated). */
    public void open() {
        if (!ensureShown()) return;
        mOpen = true;
        animateTo(1f, /* velocity= */ 0f);
    }

    /** Closes the panel (animated). */
    public void dismiss() {
        removeAutoDismissTimeout();
        if (!isInflated() || !sPanelVisible) {
            mOpen = false;
            return;
        }
        mOpen = false;
        animateTo(0f, /* velocity= */ 0f);
    }

    /** Opens a closed panel, closes an open one (tap on the handle, rotary, accessibility). */
    public void toggle() {
        if (mOpen) {
            dismiss();
        } else {
            open();
        }
    }

    /** Start of a drag from the edge handle: shows the panel, still hidden behind the edge. */
    void startDrag() {
        if (!ensureShown()) return;
        cancelAnimation();
        removeAutoDismissTimeout();
    }

    /** Drag from the edge handle: {@code distance} px of the card are pulled in. */
    void dragTo(float distance) {
        if (!sPanelVisible) return;
        float slide = getSlideDistance();
        applyFraction(slide <= 0 ? 1f : Math.min(1f, Math.max(0f, distance / slide)));
    }

    /**
     * End of a drag from the edge handle. {@code velocityX} is negative when flung to the left
     * (into the screen).
     */
    void endDrag(float velocityX) {
        if (!sPanelVisible) return;
        boolean open;
        if (velocityX <= -mFlingVelocity) {
            open = true;
        } else if (velocityX >= mFlingVelocity) {
            open = false;
        } else {
            open = mFraction >= SETTLE_FRACTION;
        }
        mOpen = open;
        animateTo(open ? 1f : 0f, velocityX);
    }

    /** Shows the overlay content, returns false if that is not possible (e.g. occluded). */
    private boolean ensureShown() {
        if (!sPanelVisible) {
            getOverlayViewGlobalStateController().showView(/* viewController= */ this,
                    /* show= */ null);
            if (!isInflated() || !getOverlayViewGlobalStateController().isWindowVisible()) {
                return false;
            }
            applyFraction(0f);
            mLayout.setVisibility(View.VISIBLE);
            setPanelVisible(true);
        }
        return true;
    }

    private void animateTo(float target, float velocityX) {
        cancelAnimation();
        float distance = Math.abs(target - mFraction);
        if (distance == 0f) {
            onSlideEnd(target);
            return;
        }
        long duration = Math.max(80, (long) (SLIDE_DURATION_MS * distance));
        float speed = Math.abs(velocityX);
        if (speed > 0f) {
            // Do not slow down a fast fling.
            long flingDuration = (long) (1000f * distance * getSlideDistance() / speed);
            duration = Math.min(duration, Math.max(80, flingDuration));
        }
        mAnimator = ValueAnimator.ofFloat(mFraction, target);
        mAnimator.setDuration(duration);
        mAnimator.setInterpolator(new DecelerateInterpolator());
        mAnimator.addUpdateListener(a -> applyFraction((float) a.getAnimatedValue()));
        mAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean mCanceled;

            @Override
            public void onAnimationCancel(Animator animation) {
                mCanceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!mCanceled) {
                    onSlideEnd(target);
                }
            }
        });
        mAnimator.start();
    }

    private void cancelAnimation() {
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
    }

    private void onSlideEnd(float fraction) {
        mAnimator = null;
        if (fraction <= 0f) {
            mOpen = false;
            mLayout.setVisibility(View.INVISIBLE);
            setPanelVisible(false);
            getOverlayViewGlobalStateController().hideView(/* viewController= */ this,
                    /* hide= */ null);
        } else {
            mOpen = true;
            setAutoDismissTimeout();
        }
    }

    /** Distance the card travels between hidden (behind the right edge) and fully in. */
    private float getSlideDistance() {
        if (mContainer == null) return 0f;
        int width = mContainer.getWidth();
        if (width <= 0) {
            width = mResources.getDimensionPixelSize(R.dimen.volume_panel_card_width);
        }
        return width + mResources.getDimensionPixelSize(R.dimen.volume_panel_margin_end);
    }

    private void applyFraction(float fraction) {
        mFraction = fraction;
        if (mContainer != null) {
            mContainer.setTranslationX((1f - fraction) * getSlideDistance());
        }
        mCurrentDimAmount = mFullyOpenDimAmount * fraction;
        if (sPanelVisible) {
            getOverlayViewGlobalStateController().updateWindowDimBehind(this, mCurrentDimAmount);
        }
    }

    private void setPanelVisible(boolean visible) {
        sPanelVisible = visible;
        if (visible) {
            refreshState();
            registerVolumeReceiver();
        } else {
            unregisterVolumeReceiver();
            removeAutoDismissTimeout();
            mCurrentDimAmount = 0f;
        }
        for (OverlayViewStateListener l : mViewStateListeners) {
            l.onVisibilityChanged(visible);
        }
        if (mVisibilityListener != null) {
            mVisibilityListener.run();
        }
    }

    /** Dragging the card (outside of its controls) to the right pushes it back out. */
    @SuppressLint("ClickableViewAccessibility")
    private void setUpCardSwipe() {
        mCard.setOnTouchListener(new View.OnTouchListener() {
            private float mDownX;
            private boolean mDragging;
            private VelocityTracker mTracker;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        mDownX = event.getRawX();
                        mDragging = false;
                        mTracker = VelocityTracker.obtain();
                        mTracker.addMovement(event);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        if (mTracker != null) mTracker.addMovement(event);
                        float dx = event.getRawX() - mDownX;
                        if (!mDragging && dx > mTouchSlop) {
                            mDragging = true;
                            cancelAnimation();
                            removeAutoDismissTimeout();
                        }
                        if (mDragging) {
                            dragTo(getSlideDistance() - Math.max(0f, dx));
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        float velocity = 0f;
                        if (mTracker != null) {
                            mTracker.addMovement(event);
                            mTracker.computeCurrentVelocity(1000);
                            velocity = mTracker.getXVelocity();
                            mTracker.recycle();
                            mTracker = null;
                        }
                        if (mDragging) {
                            endDrag(velocity);
                        } else {
                            setAutoDismissTimeout();
                        }
                        mDragging = false;
                        return true;
                    }
                    default:
                        return true;
                }
            }
        });
    }

    /* ***************************************************************************************** *
     * Volume
     * ***************************************************************************************** */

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

    /**
     * Picks the stream to control right now: call or ringtone like the hardware keys, else the
     * navigation voice while (and shortly after) a prompt plays, else media.
     */
    private int resolveStream() {
        switch (mAudioManager.getMode()) {
            case AudioManager.MODE_IN_CALL:
            case AudioManager.MODE_IN_COMMUNICATION:
                return AudioManager.STREAM_VOICE_CALL;
            case AudioManager.MODE_RINGTONE:
                return AudioManager.STREAM_RING;
            default:
                return isNavigationPromptRecent()
                        ? AudioManager.STREAM_ASSISTANT : AudioManager.STREAM_MUSIC;
        }
    }

    /**
     * Whether a navigation prompt plays or ended less than {@link #NAVIGATION_HOLD_MS} ago. The
     * navigation app speaks with the assistant usage (own volume); navigation guidance is
     * accepted too.
     */
    private boolean isNavigationPromptRecent() {
        long now = SystemClock.uptimeMillis();
        for (AudioPlaybackConfiguration config
                : mAudioManager.getActivePlaybackConfigurations()) {
            int usage = config.getAudioAttributes().getUsage();
            if (config.isActive() && (usage == AudioAttributes.USAGE_ASSISTANT
                    || usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)) {
                mNavigationUntil = now + NAVIGATION_HOLD_MS;
                break;
            }
        }
        mHandler.removeCallbacks(mNavigationHoldEnd);
        if (mNavigationUntil > now) {
            // Switch back to media once the hold time is over (re-checked then).
            mHandler.postAtTime(mNavigationHoldEnd, mNavigationUntil + 1);
            return true;
        }
        mNavigationUntil = 0;
        return false;
    }

    private void refreshState() {
        if (!sPanelVisible || mSeekBar == null) {
            // Only track the prompt hold time; the views are updated when the panel opens.
            isNavigationPromptRecent();
            return;
        }
        if (!mUserDragging) {
            // Keep the stream while the thumb is held, even if the prompt hold time ends.
            mStream = resolveStream();
        }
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

        int icon;
        int label;
        switch (mStream) {
            case AudioManager.STREAM_VOICE_CALL:
                icon = R.drawable.volume_panel_ic_phone;
                label = R.string.volume_panel_stream_call;
                break;
            case AudioManager.STREAM_RING:
                icon = R.drawable.volume_panel_ic_phone;
                label = R.string.volume_panel_stream_ring;
                break;
            case AudioManager.STREAM_ASSISTANT:
                icon = R.drawable.volume_panel_ic_navigation;
                label = R.string.volume_panel_stream_navigation;
                break;
            default:
                icon = R.drawable.volume_panel_ic_music;
                label = R.string.volume_panel_stream_media;
                break;
        }
        mStreamIcon.setImageResource(icon);
        mStreamLabel.setText(label);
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

    /* ***************************************************************************************** *
     * Overlay window
     * ***************************************************************************************** */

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
    protected float getDefaultDimAmount() {
        return mCurrentDimAmount;
    }

    @Override
    protected int getFocusAreaViewId() {
        return R.id.volume_panel_container;
    }

    /** Tapping anywhere outside the card closes the panel. */
    @Override
    protected void onTouchEvent(View view, MotionEvent event) {
        if (mCard == null) return;
        // The overlay base layout does not consume touches, so only ACTION_DOWN arrives here.
        if (mOpen && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            Rect bounds = new Rect();
            mCard.getBoundsOnScreen(bounds);
            if (!bounds.contains((int) event.getRawX(), (int) event.getRawY())) {
                dismiss();
            }
        }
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

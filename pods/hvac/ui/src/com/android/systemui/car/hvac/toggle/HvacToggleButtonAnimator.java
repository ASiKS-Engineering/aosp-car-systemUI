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

package com.android.systemui.car.hvac.toggle;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.android.systemui.car.hvac.ui.R;

/**
 * Helper class to smoothly animate the background corner radius and color of HVAC buttons
 * between their selected (e.g. rounded rectangle) and unselected (e.g. fully round) states.
 */
public class HvacToggleButtonAnimator {
    private static final int ANIMATION_DURATION_MS = 200;

    private final View mView;
    private final float mUnselectedRadius;
    private final float mSelectedRadius;
    private final ColorStateList mBackgroundColors;
    private final ColorStateList mForegroundColors;
    private ValueAnimator mAnimator;
    private float mCurrentRadius;
    private int mCurrentBgColor;
    private int mCurrentFgColor;

    public HvacToggleButtonAnimator(View view) {
        mView = view;
        Context context = view.getContext();

        // Ensure the background is mutated so we don't inadvertently animate shared drawables
        // across all buttons
        if (mView.getBackground() != null) {
            mView.getBackground().mutate();
        }

        TypedValue outValue = new TypedValue();
        context.getTheme().resolveAttribute(R.attr.hvacPanelButtonRadius, outValue, true);
        mUnselectedRadius = outValue.getDimension(context.getResources().getDisplayMetrics());

        context.getTheme().resolveAttribute(R.attr.hvacPanelButtonSelectedRadius, outValue, true);
        mSelectedRadius = outValue.getDimension(context.getResources().getDisplayMetrics());

        mBackgroundColors = context.getColorStateList(R.color.hvac_button_background_color);
        mForegroundColors = context.getColorStateList(R.color.hvac_button_foreground_color);
    }

    /**
     * Animates the corner radius and background color of the view's background drawable.
     * This should be called immediately after the view's states are updated.
     *
     * @param oldState the previous drawable state array
     * @param newState the new drawable state array
     */
    public void animateStateChange(int[] oldState, int[] newState) {
        if (mView.getBackground() == null) {
            return;
        }

        boolean isRunning = mAnimator != null && mAnimator.isRunning();

        int startBgColor = isRunning ? mCurrentBgColor :
                mBackgroundColors.getColorForState(
                        oldState, mBackgroundColors.getDefaultColor());
        int endBgColor = mBackgroundColors.getColorForState(
                newState, mBackgroundColors.getDefaultColor());

        int startFgColor = isRunning ? mCurrentFgColor :
                mForegroundColors.getColorForState(
                        oldState, mForegroundColors.getDefaultColor());
        int endFgColor = mForegroundColors.getColorForState(
                newState, mForegroundColors.getDefaultColor());

        boolean wasSelected = containsState(oldState, android.R.attr.state_selected);
        boolean isSelected = containsState(newState, android.R.attr.state_selected);

        float nominalStartRadius = wasSelected ? mSelectedRadius : mUnselectedRadius;

        boolean isStarted = mAnimator != null && mAnimator.isStarted();

        float startRadius = isRunning ? mCurrentRadius : nominalStartRadius;
        float endRadius = isSelected ? mSelectedRadius : mUnselectedRadius;

        if (isStarted) {
            mAnimator.cancel();
        }

        mAnimator = ValueAnimator.ofFloat(0f, 1f);
        mAnimator.setDuration(ANIMATION_DURATION_MS);

        ArgbEvaluator argbEvaluator = new ArgbEvaluator();

        mAnimator.addUpdateListener(animation -> {
            float fraction = animation.getAnimatedFraction();

            mCurrentRadius = startRadius + (endRadius - startRadius) * fraction;
            mCurrentBgColor = (int) argbEvaluator.evaluate(fraction, startBgColor, endBgColor);
            mCurrentFgColor = (int) argbEvaluator.evaluate(fraction, startFgColor, endFgColor);

            updateBackgroundProperties(mCurrentRadius, mCurrentBgColor);
            updateForegroundProperties(mCurrentFgColor);
        });

        mAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                // Restore the ColorStateList at the end so it can seamlessly handle
                // non-animated state changes like button disabling in the future.
                // We do this even if canceled, because if it was canceled by a new animation
                // starting, the new animation will immediately overwrite these values synchronously
                // before the next frame is drawn.
                restoreColorStateList();
                restoreForegroundColorStateList();
            }
        });

        // Ensure the very first frame is evaluated synchronously so there's no visual flash
        // before the Choreographer picks up the animator.
        mCurrentRadius = startRadius;
        mCurrentBgColor = startBgColor;
        mCurrentFgColor = startFgColor;
        updateBackgroundProperties(mCurrentRadius, mCurrentBgColor);
        updateForegroundProperties(mCurrentFgColor);

        mAnimator.start();
    }

    private void updateBackgroundProperties(float radius, int color) {
        Drawable background = mView.getBackground();
        if (background instanceof StateListDrawable) {
            StateListDrawable sld = (StateListDrawable) background;
            Drawable current = sld.getCurrent();
            // Only apply animated colors to the unpressed/unfocused RippleDrawable layer.
            // If the user happens to press the button mid-animation, the pressed shape
            // will take over and we shouldn't overwrite its hardcoded pressed colors.
            if (current instanceof RippleDrawable) {
                applyPropertiesToDrawable(current, radius, color);
            }
        } else {
            applyPropertiesToDrawable(background, radius, color);
        }
    }

    private void applyPropertiesToDrawable(Drawable drawable, float radius, int color) {
        if (drawable instanceof RippleDrawable) {
            RippleDrawable ripple = (RippleDrawable) drawable;
            for (int i = 0; i < ripple.getNumberOfLayers(); i++) {
                applyPropertiesToDrawable(ripple.getDrawable(i), radius, color);
            }
        } else if (drawable instanceof GradientDrawable) {
            GradientDrawable gd = (GradientDrawable) drawable;
            gd.setCornerRadius(radius);
            gd.setColor(color);
        } else if (drawable instanceof LayerDrawable) {
            LayerDrawable layer = (LayerDrawable) drawable;
            for (int i = 0; i < layer.getNumberOfLayers(); i++) {
                applyPropertiesToDrawable(layer.getDrawable(i), radius, color);
            }
        }
    }

    private void restoreColorStateList() {
        Drawable background = mView.getBackground();
        if (background instanceof StateListDrawable) {
            StateListDrawable sld = (StateListDrawable) background;
            for (int i = 0; i < sld.getStateCount(); i++) {
                Drawable d = sld.getStateDrawable(i);
                if (d instanceof RippleDrawable) {
                    applyColorStateListToDrawable(d);
                }
            }
        } else {
            applyColorStateListToDrawable(background);
        }

        // Force the view's background to completely re-evaluate its state.
        // This fixes a bug where rapid state changes (like double clicks) cause the
        // GradientDrawable to get out of sync with the View's state.
        int[] currentState = mView.getDrawableState();
        background.setState(android.util.StateSet.NOTHING);
        background.setState(currentState);

        mView.invalidate();
    }

    private void updateForegroundProperties(int color) {
        if (mView instanceof ImageView) {
            ((ImageView) mView).setImageTintList(ColorStateList.valueOf(color));
        } else if (mView instanceof TextView) {
            ((TextView) mView).setTextColor(color);
        }
    }

    private void restoreForegroundColorStateList() {
        if (mView instanceof ImageView) {
            ((ImageView) mView).setImageTintList(mForegroundColors);
        } else if (mView instanceof TextView) {
            ((TextView) mView).setTextColor(mForegroundColors);
        }
    }

    private void applyColorStateListToDrawable(Drawable drawable) {
        if (drawable instanceof RippleDrawable) {
            RippleDrawable ripple = (RippleDrawable) drawable;
            for (int i = 0; i < ripple.getNumberOfLayers(); i++) {
                applyColorStateListToDrawable(ripple.getDrawable(i));
            }
        } else if (drawable instanceof GradientDrawable) {
            ((GradientDrawable) drawable).setColor(mBackgroundColors);
        } else if (drawable instanceof LayerDrawable) {
            LayerDrawable layer = (LayerDrawable) drawable;
            for (int i = 0; i < layer.getNumberOfLayers(); i++) {
                applyColorStateListToDrawable(layer.getDrawable(i));
            }
        }
    }

    private boolean containsState(int[] stateSet, int state) {
        if (stateSet == null) return false;
        for (int s : stateSet) {
            if (s == state) return true;
        }
        return false;
    }

    /** Cancels the ongoing animation if it is running. */
    public void cancel() {
        if (mAnimator != null && mAnimator.isRunning()) {
            mAnimator.cancel();
        }
    }
}

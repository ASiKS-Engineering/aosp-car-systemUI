/*
 * Copyright (C) 2020 The Android Open Source Project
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

package com.android.systemui.car.notification;


import static com.android.systemui.car.wm.scalableui.systemwindow.HunWindow.WINDOW_TITLE;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.car.notification.R;
import com.android.car.notification.headsup.CarHeadsUpNotificationContainer;
import com.android.car.notification.headsup.animationhelper.CarHeadsUpNotificationBottomAnimationHelper;
import com.android.car.notification.headsup.animationhelper.CarHeadsUpNotificationTopAnimationHelper;
import com.android.car.notification.headsup.animationhelper.HeadsUpNotificationAnimationHelper;
import com.android.systemui.car.CarDeviceProvisionedController;
import com.android.systemui.car.window.OverlayViewGlobalStateController;
import com.android.systemui.car.wm.scalableui.systemwindow.HunWindow;
import com.android.systemui.car.wm.scalableui.systemwindow.SystemUiWindow.WindowUpdateCallback;
import com.android.systemui.car.wm.scalableui.systemwindow.SystemUiWindowProvider;
import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.util.concurrency.DelayableExecutor;

import java.util.Optional;

import javax.inject.Inject;

/**
 * A controller for SysUI's HUN display.
 *
 * Used to attach HUNs views to window and determine whether to show HUN panel.
 */
@SysUISingleton
public class CarHeadsUpNotificationSystemContainer extends CarHeadsUpNotificationContainer {
    private static final String TAG = "CarHeadsUpNotificationSystemContainer";
    private final CarDeviceProvisionedController mCarDeviceProvisionedController;
    private final OverlayViewGlobalStateController mOverlayViewGlobalStateController;
    private final SystemUiWindowProvider mSystemUiWindowProvider;
    private final DelayableExecutor mMainExecutor;
    private Optional<HunWindow> mHunWindow;
    /**
     * Whether the HUN root view is currently attached to and managed by {@link HunWindow}
     * (as opposed to being attached directly to {@link WindowManager} via the fallback path).
     */
    private boolean mAttachedToHunWindow = false;

    /**
     * Constructs a new {@link CarHeadsUpNotificationSystemContainer}.
     */
    @Inject
    CarHeadsUpNotificationSystemContainer(Context context,
            CarDeviceProvisionedController deviceProvisionedController,
            OverlayViewGlobalStateController overlayViewGlobalStateController,
            SystemUiWindowProvider systemUiWindowProvider,
            @Main DelayableExecutor mainExecutor) {
        super(context);
        mCarDeviceProvisionedController = deviceProvisionedController;
        mOverlayViewGlobalStateController = overlayViewGlobalStateController;
        mSystemUiWindowProvider = systemUiWindowProvider;
        mMainExecutor = mainExecutor;
        mHunWindow = mSystemUiWindowProvider.getHunWindow();
        mHunWindow.ifPresent(this::setupHunWindowCallbacks);
        mSystemUiWindowProvider.addReadinessListener(() -> {
            mMainExecutor.execute(() -> {
                boolean wasEmpty = !mHunWindow.isPresent();
                if (wasEmpty && getHunWindow().isPresent()) {
                    updateLayoutAndAttach();
                }
            });
        });
        inflateLayout(context);
        initializeVisibility();
        attachToWindow();
    }

    /**
     * Registers callbacks on the {@link HunWindow} to respond to bounds, gravity, or insets
     * changes.
     */
    private void setupHunWindowCallbacks(HunWindow hunWindow) {
        hunWindow.addCallback(
                new WindowUpdateCallback() {
                    @Override
                    public void onBoundsChange(@NonNull String panelId, @NonNull Rect bounds) {
                        mMainExecutor.execute(
                                CarHeadsUpNotificationSystemContainer.this::updateLayoutAndAttach);
                    }

                    @Override
                    public void onGravityChange(@NonNull String panelId, int gravity) {
                        mMainExecutor.execute(
                                CarHeadsUpNotificationSystemContainer.this::updateLayoutAndAttach);
                    }

                    @Override
                    public void onInsetsChange(@NonNull String panelId,
                            @NonNull android.graphics.Insets insets) {
                        mMainExecutor.execute(() -> applyInsets(insets));
                    }
                });
    }

    /**
     * Returns an {@link Optional} containing the {@link HunWindow} if available from the provider.
     */
    private Optional<HunWindow> getHunWindow() {
        if (!mHunWindow.isPresent() && mSystemUiWindowProvider != null) {
            mHunWindow = mSystemUiWindowProvider.getHunWindow();
            if (mHunWindow.isPresent()) {
                setupHunWindowCallbacks(mHunWindow.get());
            }
        }
        return mHunWindow;
    }

    /**
     * Returns the animation helper for the HUN container.
     *
     * <p>If a {@link HunWindow} is present, this method determines the animation helper based on
     * the window's gravity. Otherwise, it defaults to the behavior defined in the superclass.
     * This allows the Scalable UI framework to control the HUN's animation while maintaining
     * compatibility with non-scalable environments.
     */
    @Override
    public HeadsUpNotificationAnimationHelper getAnimationHelper() {
        if (getHunWindow().isPresent()) {
            return shouldShowHunOnBottom() ? new CarHeadsUpNotificationBottomAnimationHelper()
                    : new CarHeadsUpNotificationTopAnimationHelper();
        }
        return super.getAnimationHelper();
    }

    /**
     * Inflates the layout for the HUN container.
     *
     * <p>If a {@link HunWindow} is present, this method determines the layout based on the
     * window's gravity. Otherwise, it defaults to the behavior defined in the superclass.
     * This allows the Scalable UI framework to control the HUN's position while maintaining
     * compatibility with non-scalable environments.
     */
    @Override
    protected void inflateLayout(Context context) {
        if (!getHunWindow().isPresent()) {
            super.inflateLayout(context);
            return;
        }
        WindowManager.LayoutParams lp = getHunWindow().get().getLayoutParams();
        if (lp == null) {
            Log.e(TAG, "HUN window layout params are null, can't inflate");
            // fallback to the super class's implementation which will inflate the layout
            // based on the config value.
            super.inflateLayout(context);
            return;
        }

        mShowHunOnBottom = isGravityBottom(lp.gravity);
        mHunRootView = (ViewGroup) LayoutInflater.from(context).inflate(
                mShowHunOnBottom ? R.layout.headsup_container_bottom
                        : R.layout.headsup_container, /* root= */ null,
                /* attachToRoot= */ false);
        mHunContent = mHunRootView.findViewById(R.id.headsup_content);
        applyInsets(getHunWindow().get().getInsets());
    }

    /**
     * Applies window insets as padding on the root view of the HUN container.
     *
     * @param insets The window insets to apply.
     */
    private void applyInsets(@Nullable android.graphics.Insets insets) {
        if (mHunRootView == null) {
            return;
        }
        int left = insets != null ? insets.left : 0;
        int top = insets != null ? insets.top : 0;
        int right = insets != null ? insets.right : 0;
        int bottom = insets != null ? insets.bottom : 0;
        mHunRootView.setPadding(left, top, right, bottom);
    }

    /**
     * Initializes the container visibility based on whether the scalable {@link HunWindow} is
     * present.
     */
    @Override
    protected void initializeVisibility() {
        // If the HunWindow is present, the Scalable UI framework is responsible for the initial
        // visibility state, so we do nothing. Otherwise, we fall back to the default behavior.
        if (!getHunWindow().isPresent()) {
            super.initializeVisibility();
        }
    }

    /**
     * Displays the container, delegating to {@link HunWindow} if available or falling back to
     * superclass.
     */
    @Override
    protected void presentContainer() {
        if (getHunWindow().isPresent()) {
            updateLayoutAndAttach();
            getHunWindow().get().show();
        } else {
            super.presentContainer();
        }
    }

    /**
     * Hides the container, delegating to {@link HunWindow} if available or falling back to
     * superclass.
     */
    @Override
    protected void dismissContainer() {
        if (getHunWindow().isPresent()) {
            getHunWindow().get().hide();
        } else {
            super.dismissContainer();
        }
    }

     /**
     * Attaches the Heads-Up Notification (HUN) container view to the window.
     *
     * <p>If a dedicated {@link HunWindow} is available, the HUN container's root view is set on
     * that window. Otherwise, it falls back to adding the view directly to the
     * {@link WindowManager} using the default layout parameters.
     */
    private void updateLayoutAndAttach() {
        if (!getHunWindow().isPresent()) {
            return;
        }
        WindowManager.LayoutParams lp = getHunWindow().get().getLayoutParams();
        if (lp == null) {
            return;
        }
        boolean showOnBottom = isGravityBottom(lp.gravity);
        if (!mAttachedToHunWindow || mShowHunOnBottom != showOnBottom
                || mHunRootView == null || mHunRootView.getParent() == null) {
            attachToWindow();
        }
    }

    /**
     * Attaches the HUN container view to either the {@link HunWindow} or directly to
     * {@link WindowManager}.
     */
    private void attachToWindow() {
        if (getHunWindow().isPresent()) {
            WindowManager.LayoutParams lp = getHunWindow().get().getLayoutParams();
            if (lp == null) {
                Log.e(TAG, "HUN window layout params are null, can't attach to window");
                return;
            }
            if (!mAttachedToHunWindow && mHunRootView != null && mHunRootView.getParent() != null) {
                WindowManager wm = getContext().getSystemService(WindowManager.class);
                try {
                    wm.removeViewImmediate(mHunRootView);
                } catch (IllegalArgumentException e) {
                    Log.w(TAG, "Error removing fallback HUN root view from WindowManager", e);
                }
            }
            boolean showOnBottom = isGravityBottom(lp.gravity);
            if (mShowHunOnBottom != showOnBottom || mHunRootView == null) {
                inflateLayout(getContext());
            }
            mShowHunOnBottom = showOnBottom;
            getHunWindow().get().setRootView(getHunRootView(), lp);
            mAttachedToHunWindow = true;
            return;
        }
        WindowManager wm = getContext().getSystemService(WindowManager.class);
        wm.addView(getHunRootView(), getWindowManagerLayoutParams());
        mAttachedToHunWindow = false;
    }

    @Override
    public boolean shouldShowHunOnBottom() {
        if (getHunWindow().isPresent()) {
            WindowManager.LayoutParams lp = getHunWindow().get().getLayoutParams();
            if (lp != null) {
                return isGravityBottom(lp.gravity);
            }
        }
        return super.shouldShowHunOnBottom();
    }

    /**
     * @return {@link WindowManager.LayoutParams} to be used when adding HUN Window to {@link
     * WindowManager}.
     */
    private WindowManager.LayoutParams getWindowManagerLayoutParams() {
        if (getHunWindow().isPresent()) {
            return getHunWindow().get().getLayoutParams();
        }
        // Use TYPE_STATUS_BAR_SUB_PANEL window type since we need to find a window that is
        // above status bar but below navigation bar.
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_STATUS_BAR_SUB_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);

        // Needed for passing through touches through HUN's scrim to application content
        // underneath
        lp.privateFlags = WindowManager.LayoutParams.PRIVATE_FLAG_TRUSTED_OVERLAY;

        lp.gravity = getNotificationGravity();
        lp.setTitle(WINDOW_TITLE);

        return lp;
    }

    /**
     * Computes and returns the effective gravity for notifications based on {@link HunWindow}
     * gravity.
     */
    @Override
    public int getNotificationGravity() {
        if (!getHunWindow().isPresent()) {
            return super.getNotificationGravity();
        }
        int panelGravity = Gravity.NO_GRAVITY;
        if (getHunWindow().get().getLayoutParams() != null) {
            panelGravity = getHunWindow().get().getLayoutParams().gravity;
        }
        if (panelGravity == Gravity.NO_GRAVITY) {
            panelGravity = getHunWindow().get().getGravity();
        }
        int hGravity = panelGravity & Gravity.HORIZONTAL_GRAVITY_MASK;
        if (hGravity == Gravity.NO_GRAVITY) {
            hGravity = Gravity.CENTER_HORIZONTAL;
        }
        int vGravity = panelGravity & Gravity.VERTICAL_GRAVITY_MASK;
        if (vGravity == Gravity.NO_GRAVITY) {
            vGravity = mShowHunOnBottom ? Gravity.BOTTOM : Gravity.TOP;
        }
        return hGravity | vGravity;
    }

    /**
     * Adjusts layout parameters of the notification view when displayed within a scalable
     * {@link HunWindow}.
     *
     * @param notificationView The notification view whose layout parameters are to be adjusted.
     */
    @Override
    protected void adjustNotificationViewLayoutParams(@NonNull View notificationView) {
        if (!getHunWindow().isPresent()) {
            return;
        }
        View cardView = notificationView.findViewById(R.id.card_view);
        if (cardView != null
                && cardView.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp =
                    (ViewGroup.MarginLayoutParams) cardView.getLayoutParams();
            if (mlp.leftMargin != 0 || mlp.rightMargin != 0) {
                mlp.setMargins(0, mlp.topMargin, 0, mlp.bottomMargin);
                cardView.setLayoutParams(mlp);
            }
        }
    }

    /**
     * Returns whether the HUN panel should be shown based on user setup and global overlay state.
     */
    @Override
    public boolean shouldShowHunPanel() {
        return mCarDeviceProvisionedController.isCurrentUserFullySetup()
                && mOverlayViewGlobalStateController.shouldShowHUN();
    }

    /**
     * Returns whether the given {@link WindowManager.LayoutParams} specify bottom vertical gravity.
     */
    private static boolean isGravityBottom(@Nullable WindowManager.LayoutParams lp) {
        return lp != null && isGravityBottom(lp.gravity);
    }

    /**
     * Returns whether the given gravity bitmask has bottom vertical gravity.
     */
    private static boolean isGravityBottom(int gravity) {
        return (gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM;
    }
}

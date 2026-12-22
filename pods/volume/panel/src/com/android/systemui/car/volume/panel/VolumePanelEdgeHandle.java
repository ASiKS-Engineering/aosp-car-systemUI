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
import android.content.Context;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.android.car.ui.FocusParkingView;
import com.android.systemui.car.shared.R;

/**
 * Grab handle at the right edge of the screen: a small window of its own (no insets, the apps keep
 * the full width) with a glass tab. Dragging it to the left pulls the volume panel in with the
 * finger, a tap toggles the panel. The handle hides while the panel is shown.
 * <p>
 * The window starts with a {@link FocusParkingView}: outside touch mode (after boot) Android gives
 * the first focusable view of a new window the view focus, and the RotaryService adopts a window
 * that already holds focus. Without the parking view that was the handle, so the first turn of the
 * rotary controller after boot landed here instead of in the app.
 */
class VolumePanelEdgeHandle {
    private final Context mContext;
    private final VolumePanelViewController mPanelController;
    private final int mTouchSlop;

    private WindowManager mWindowManager;
    private FrameLayout mRoot;
    private FrameLayout mView;

    private float mDownX;
    private float mDownY;
    private boolean mDragging;
    private VelocityTracker mTracker;

    VolumePanelEdgeHandle(Context context, VolumePanelViewController panelController) {
        mContext = context.createWindowContext(
                WindowManager.LayoutParams.TYPE_STATUS_BAR_ADDITIONAL, /* options= */ null);
        mPanelController = panelController;
        mTouchSlop = ViewConfiguration.get(mContext).getScaledTouchSlop();
    }

    /** Adds the handle window. */
    @SuppressLint("ClickableViewAccessibility")
    void attach() {
        if (mRoot != null) return;
        Resources res = mContext.getResources();
        mWindowManager = mContext.getSystemService(WindowManager.class);

        mRoot = new FrameLayout(mContext);
        mRoot.addView(new FocusParkingView(mContext), 0);

        mView = new FrameLayout(mContext);
        mView.setContentDescription(res.getString(R.string.volume_panel_handle));
        mView.setFocusable(true);
        mView.setClickable(true);
        mView.setOnTouchListener((v, event) -> onTouch(event));
        mView.setOnClickListener(v -> mPanelController.toggle()); // rotary / accessibility

        View glass = new View(mContext);
        glass.setBackgroundResource(R.drawable.volume_panel_handle_glass);
        glass.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        mView.addView(glass, new FrameLayout.LayoutParams(
                res.getDimensionPixelSize(R.dimen.volume_panel_edge_handle_glass_width),
                res.getDimensionPixelSize(R.dimen.volume_panel_edge_handle_glass_height),
                Gravity.END | Gravity.CENTER_VERTICAL));
        mRoot.addView(mView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                res.getDimensionPixelSize(R.dimen.volume_panel_edge_handle_touch_width),
                res.getDimensionPixelSize(R.dimen.volume_panel_edge_handle_touch_height),
                WindowManager.LayoutParams.TYPE_STATUS_BAR_ADDITIONAL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        lp.setTitle("VolumePanelEdgeHandle");
        lp.setFitInsetsTypes(0);
        lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        mWindowManager.addView(mRoot, lp);

        mPanelController.setVisibilityListener(this::refreshVisibility);
        refreshVisibility();
    }

    private void refreshVisibility() {
        if (mView != null) {
            mView.setVisibility(VolumePanelViewController.isPanelShowing()
                    ? View.INVISIBLE : View.VISIBLE);
        }
    }

    private boolean onTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = event.getRawX();
                mDownY = event.getRawY();
                mDragging = false;
                mTracker = VelocityTracker.obtain();
                mTracker.addMovement(event);
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (mTracker != null) mTracker.addMovement(event);
                float dx = mDownX - event.getRawX();
                if (!mDragging && dx > mTouchSlop
                        && dx > Math.abs(event.getRawY() - mDownY)) {
                    mDragging = true;
                    mPanelController.startDrag();
                }
                if (mDragging) {
                    mPanelController.dragTo(dx);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                float velocity = 0f;
                if (mTracker != null) {
                    mTracker.addMovement(event);
                    mTracker.computeCurrentVelocity(1000);
                    velocity = mTracker.getXVelocity();
                }
                recycleTracker();
                if (mDragging) {
                    mPanelController.endDrag(velocity);
                } else if (Math.abs(event.getRawX() - mDownX) <= mTouchSlop
                        && Math.abs(event.getRawY() - mDownY) <= mTouchSlop) {
                    mView.performClick();
                }
                mDragging = false;
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                recycleTracker();
                if (mDragging) {
                    mPanelController.endDrag(/* velocityX= */ 0f);
                }
                mDragging = false;
                return true;
            default:
                return true;
        }
    }

    private void recycleTracker() {
        if (mTracker != null) {
            mTracker.recycle();
            mTracker = null;
        }
    }
}

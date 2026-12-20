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
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import com.android.systemui.car.flexibleui.CarSystemBarElementController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.car.flexibleui.layout.CarSystemBarFrameLayout;

import dagger.assisted.Assisted;
import dagger.assisted.AssistedFactory;
import dagger.assisted.AssistedInject;

/**
 * Controller for the grab handle in the middle of the top system bar. Dragging it down pulls the
 * volume panel open, a tap toggles it. Because the handle consumes its own touches, gestures that
 * start on it never reach the notification panel listener of the top bar.
 */
public class VolumePanelHandleController
        extends CarSystemBarElementController<CarSystemBarFrameLayout> {

    private final VolumePanelViewController mPanelController;
    private final GestureDetector mTapDetector;
    /** Whether the current gesture started with the panel already open. */
    private boolean mGestureClosesPanel;

    @AssistedInject
    public VolumePanelHandleController(@Assisted CarSystemBarFrameLayout view,
            CarSystemBarElementStatusBarDisableController disableController,
            CarSystemBarElementStateController stateController,
            VolumePanelViewController panelController) {
        super(view, disableController, stateController);
        mPanelController = panelController;
        mTapDetector = new GestureDetector(view.getContext(),
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onSingleTapUp(MotionEvent e) {
                        mPanelController.toggle();
                        return true;
                    }
                });
    }

    @AssistedFactory
    public interface Factory extends
            CarSystemBarElementController.Factory<CarSystemBarFrameLayout,
                    VolumePanelHandleController> {
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    protected void onInit() {
        mView.setOnTouchListener(this::onHandleTouch);
        mView.setOnClickListener(v -> mPanelController.toggle()); // rotary / accessibility
    }

    private boolean onHandleTouch(View v, MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            mGestureClosesPanel = mPanelController.isPanelExpanded();
        }
        if (mGestureClosesPanel) {
            // Tap or upward drag on the handle closes the open panel.
            return mPanelController.getDragCloseTouchListener().onTouch(v, event);
        }
        // Drag listener first: on ACTION_UP it settles a dragged panel. A plain tap is handled
        // afterwards, otherwise the settle logic would immediately close the tapped-open panel.
        boolean consumed = mPanelController.getDragOpenTouchListener().onTouch(v, event);
        mTapDetector.onTouchEvent(event);
        return consumed;
    }
}

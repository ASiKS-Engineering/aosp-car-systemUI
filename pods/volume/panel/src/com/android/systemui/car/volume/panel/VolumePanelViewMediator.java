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

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import com.android.systemui.broadcast.BroadcastDispatcher;
import com.android.systemui.car.window.OverlayViewMediator;
import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.settings.UserTracker;

import javax.inject.Inject;

/** Wires the volume panel: grab handle at the right screen edge, closing on HOME. */
@SysUISingleton
public class VolumePanelViewMediator implements OverlayViewMediator {

    private final Context mContext;
    private final VolumePanelViewController mPanelController;
    private final BroadcastDispatcher mBroadcastDispatcher;
    private final UserTracker mUserTracker;
    private VolumePanelEdgeHandle mEdgeHandle;

    private final BroadcastReceiver mCloseReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_CLOSE_SYSTEM_DIALOGS.equals(intent.getAction())
                    && mPanelController.isPanelExpanded()) {
                mPanelController.dismiss();
            }
        }
    };

    private final UserTracker.Callback mUserTrackerCallback = new UserTracker.Callback() {
        @Override
        public void onUserChanged(int newUser, Context userContext) {
            mBroadcastDispatcher.unregisterReceiver(mCloseReceiver);
            registerCloseReceiver();
        }
    };

    @Inject
    public VolumePanelViewMediator(Context context,
            VolumePanelViewController panelController,
            BroadcastDispatcher broadcastDispatcher,
            UserTracker userTracker) {
        mContext = context;
        mPanelController = panelController;
        mBroadcastDispatcher = broadcastDispatcher;
        mUserTracker = userTracker;
    }

    @Override
    public void registerListeners() {
        registerCloseReceiver();
        mUserTracker.addCallback(mUserTrackerCallback, mContext.getMainExecutor());
    }

    @Override
    public void setUpOverlayContentViewControllers() {
        if (mEdgeHandle == null) {
            mEdgeHandle = new VolumePanelEdgeHandle(mContext, mPanelController);
            mEdgeHandle.attach();
        }
    }

    private void registerCloseReceiver() {
        mBroadcastDispatcher.registerReceiver(mCloseReceiver,
                new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS), /* executor= */ null,
                mUserTracker.getUserHandle());
    }
}

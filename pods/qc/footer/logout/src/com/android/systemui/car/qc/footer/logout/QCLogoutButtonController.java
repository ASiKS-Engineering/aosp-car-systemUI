/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.systemui.car.qc.footer.logout;


import static android.os.UserHandle.USER_NULL;
import static android.view.WindowInsets.Type.statusBars;

import android.app.AlertDialog;
import android.app.IActivityManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.RemoteException;
import android.util.Log;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.VisibleForTesting;

import com.android.systemui.car.flexibleui.CarSystemBarElementController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStateController;
import com.android.systemui.car.flexibleui.CarSystemBarElementStatusBarDisableController;
import com.android.systemui.car.qc.footer.base.QCFooterView;
import com.android.systemui.car.qc.footer.base.QCFooterViewController;
import com.android.systemui.car.uxre.CarUxRestrictionsUtil;
import com.android.systemui.settings.UserTracker;

import dagger.assisted.Assisted;
import dagger.assisted.AssistedFactory;
import dagger.assisted.AssistedInject;

/** One of {@link QCFooterView} for quick control panels, which logs out the user. */
public class QCLogoutButtonController extends QCFooterViewController {
    private static final String TAG = QCLogoutButtonController.class.getSimpleName();

    private final Context mContext;
    private final UserTracker mUserTracker;
    private final IActivityManager mIActivityManager;

    private float mConfirmLogoutDialogDimValue = -1.0f;

    private final DialogInterface.OnClickListener mOnDialogClickListener =
            (dialog, which) -> {
                if (which == DialogInterface.BUTTON_POSITIVE) {
                    dialog.dismiss();
                    logoutUser();
                } else if (which == DialogInterface.BUTTON_NEGATIVE) {
                    dialog.dismiss();
                }
            };

    @AssistedInject
    protected QCLogoutButtonController(
            @Assisted QCFooterView view,
            CarSystemBarElementStatusBarDisableController disableController,
            CarSystemBarElementStateController stateController,
            Context context,
            UserTracker userTracker,
            CarUxRestrictionsUtil carUxRestrictionsUtil,
            IActivityManager iActivityManager) {
        super(view, disableController, stateController, context, userTracker,
                carUxRestrictionsUtil);
        mContext = context;
        mUserTracker = userTracker;
        mIActivityManager = iActivityManager;
    }

    @AssistedFactory
    public interface Factory
            extends CarSystemBarElementController.Factory<QCFooterView, QCLogoutButtonController> {}

    @Override
    protected void onInit() {
        super.onInit();
        mView.setOnClickListener(v -> showDialog());
    }

    private void showDialog() {
        Intent intent = new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        mContext.sendBroadcastAsUser(intent, mUserTracker.getUserHandle());
        AlertDialog dialog = createDialog();

        // Sets window flags for the SysUI dialog
        applyCarSysUIDialogFlags(dialog);
        dialog.show();
    }

    @VisibleForTesting
    AlertDialog createDialog() {
        Context context =
                getContext()
                        .createWindowContext(
                                getContext().getDisplay(),
                                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
                                null);
        return new AlertDialog.Builder(
                        context, com.android.internal.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(com.android.systemui.car.users.R.string.user_logout_title)
                .setMessage(com.android.systemui.car.users.R.string.user_logout_message)
                .setNegativeButton(android.R.string.cancel, mOnDialogClickListener)
                .setPositiveButton(
                        com.android.systemui.car.users.R.string.user_logout,
                        mOnDialogClickListener)
                .create();
    }

    private void applyCarSysUIDialogFlags(AlertDialog dialog) {
        final Window window = dialog.getWindow();
        window.setType(WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL);
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        window.getAttributes()
                .setFitInsetsTypes(window.getAttributes().getFitInsetsTypes() & ~statusBars());
        if (mConfirmLogoutDialogDimValue < 0) {
            mConfirmLogoutDialogDimValue =
                    getContext()
                            .getResources()
                            .getFloat(
                                    com.android.systemui.car.qc.footer.logout.R.dimen
                                            .confirm_logout_dialog_dim);
        }
        window.setDimAmount(mConfirmLogoutDialogDimValue);
    }

    private void logoutUser() {
        Intent intent = new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        mContext.sendBroadcastAsUser(intent, mUserTracker.getUserHandle());

        if (mUserTracker != null) {
            int userId = mUserTracker.getUserId();
            if (userId != USER_NULL) {
                try {
                    // Use stopUserWithDelayedLocking instead of stopUser
                    // to make the call more efficient.
                    mIActivityManager.stopUserWithDelayedLocking(userId, /* callback= */ null);
                } catch (RemoteException e) {
                    Log.e(TAG, "Cannot stop user " + userId);
                    return;
                }
            }
        }
    }

    @VisibleForTesting
    protected DialogInterface.OnClickListener getOnDialogClickListener() {
        return mOnDialogClickListener;
    }
}

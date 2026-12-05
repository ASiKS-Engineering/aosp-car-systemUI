/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.car.wm.activity;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.util.Log;
import android.util.Slog;
import android.view.Display;

import com.android.internal.annotations.VisibleForTesting;
import com.android.systemui.car.shared.R;

/**
 * Router activity used to launch the intended activity on the desired private display.
 */
public class LaunchOnPrivateDisplayRouterActivity extends Activity {
    private static final String TAG = "LaunchRouterActivity";
    private static final boolean DBG = Log.isLoggable(TAG, Log.DEBUG);
    private static final String NAMESPACE_KEY = "com.android.car.app.launch_redirect";
    @VisibleForTesting
    static final String LAUNCH_PENDING_INTENT =
            NAMESPACE_KEY + ".launch_pending_intent";
    @VisibleForTesting
    static final String LAUNCH_ACTIVITY = NAMESPACE_KEY + ".launch_activity";
    @VisibleForTesting
    static final String LAUNCH_ACTIVITY_OPTIONS =
            NAMESPACE_KEY + ".launch_activity_options";
    @VisibleForTesting
    static final String LAUNCH_ACTIVITY_DISPLAY_ID =
            NAMESPACE_KEY + ".launch_activity_display_id";
    @VisibleForTesting
    static final String LAUNCH_CONTAINER_FOR_REDIRECTED_LAUNCH =
            NAMESPACE_KEY + ".launch_container_for_redirected_launch";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.launch_on_private_display_router_activity);

        Intent launchIntent = getIntent();
        if (launchIntent != null) {
            String containerName = launchIntent.getStringExtra(
                    LAUNCH_CONTAINER_FOR_REDIRECTED_LAUNCH);

            // Build ActivityOptions and only allow the desired display ID.
            Bundle optionsBundle = launchIntent.getBundleExtra(LAUNCH_ACTIVITY_OPTIONS);
            ActivityOptions options = optionsBundle != null
                    ? ActivityOptions.fromBundle(optionsBundle)
                    : ActivityOptions.makeBasic();
            int launchDisplayId = launchIntent.getIntExtra(LAUNCH_ACTIVITY_DISPLAY_ID,
                    Display.INVALID_DISPLAY);
            if (launchDisplayId != Display.INVALID_DISPLAY) {
                options.setLaunchDisplayId(launchDisplayId);
            }

            Object pendingIntentExtra = launchIntent.getParcelableExtra(
                    LAUNCH_PENDING_INTENT, PendingIntent.class);
            if (pendingIntentExtra instanceof PendingIntent) {
                PendingIntent pendingIntent = (PendingIntent) pendingIntentExtra;
                if (!isCreatorSafe(pendingIntent)) {
                    Slog.e(TAG, "Aborting launch; PendingIntent creator "
                            + "does not have required permissions");
                    finish();
                    return;
                }
                try {
                    Intent fillInIntent = new Intent();
                    fillInIntent.putExtra(LAUNCH_CONTAINER_FOR_REDIRECTED_LAUNCH, containerName);
                    if (DBG) {
                        Slog.d(TAG, "Launching pendingIntent for display: " + launchDisplayId);
                    }
                    pendingIntent.send(this, 0, fillInIntent, null, null, null, options.toBundle());
                } catch (PendingIntent.CanceledException e) {
                    Slog.e(TAG, "PendingIntent was canceled", e);
                }
            } else if (launchIntent.hasExtra(LAUNCH_ACTIVITY)) {
                Object launchActivityExtra = launchIntent.getExtras().get(LAUNCH_ACTIVITY);
                if (!(launchActivityExtra instanceof Intent)) {
                    Slog.e(TAG, "Aborting launch; LAUNCH_ACTIVITY extra is not an Intent");
                    finish();
                    return;
                }
                Intent appIntent = (Intent) launchActivityExtra;

                // Forward the container name to the app intent for LaunchParamsModifier
                appIntent.putExtra(LAUNCH_CONTAINER_FOR_REDIRECTED_LAUNCH, containerName);
                appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

                if (DBG) {
                    Slog.d(TAG, "containerName: " + containerName + ", appIntent: " + appIntent);
                }

                if (isSafeToStart(appIntent)) {
                    startActivity(appIntent, options.toBundle());
                }
            } else {
                Slog.e(TAG, "failed to dispatch intent " + getIntent()
                        + " since key for launching on the private display does not exist.");
            }
        }
        finish();
    }

    private boolean isSafeToStart(Intent intent) {
        if (intent.getComponent() == null) {
            Slog.e(TAG, "Aborting launch; target intent must be explicit: " + intent);
            return false;
        }

        ResolveInfo ri = getPackageManager().resolveActivity(intent,
                PackageManager.MATCH_DEFAULT_ONLY);
        if (ri == null || ri.activityInfo == null) {
            Slog.e(TAG, "Aborting launch; target activity not found: " + intent);
            return false;
        }

        if (!ri.activityInfo.exported) {
            Slog.e(TAG, "Aborting launch; target activity is not exported: " + intent);
            return false;
        }

        if (ri.activityInfo.permission != null) {
            Slog.e(TAG, "Aborting launch; target activity requires permission: "
                    + ri.activityInfo.permission
                    + ". Use PendingIntent flow to launch protected activities.");
            return false;
        }
        return true;
    }

    private boolean isCreatorSafe(PendingIntent pendingIntent) {
        String creatorPackage = pendingIntent.getCreatorPackage();
        if (creatorPackage == null) {
            return false;
        }
        if (getPackageManager().checkPermission(
                "android.car.permission.ACCESS_PRIVATE_DISPLAY_ID",
                creatorPackage) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return true;
    }
}

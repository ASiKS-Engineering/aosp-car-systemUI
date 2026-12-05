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
package com.android.systemui.car.wm.activity

import android.app.ActivityManager
import android.car.Car
import android.car.CarOccupantZoneManager
import android.car.app.CarActivityManager
import android.car.content.pm.CarPackageManager
import android.car.drivingstate.CarUxRestrictions
import android.car.drivingstate.CarUxRestrictionsManager
import android.car.feature.Flags
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Insets
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.util.Log
import android.util.Slog
import android.view.Display
import android.view.DisplayInfo
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import com.android.systemui.car.Flags as FeatureFlags
import com.android.systemui.car.ndo.BlockerViewModel
import com.android.systemui.car.ndo.NdoViewModelFactory
import com.android.systemui.car.shared.R
import com.android.systemui.car.wm.activity.blurredbackground.BlurredSurfaceRenderer
import java.util.concurrent.Executor
import javax.inject.Inject

/**
 * Default activity that will be launched when the current foreground activity is not allowed.
 * Additional information on blocked Activity should be passed as intent extras.
 */
class ActivityBlockingActivity @Inject constructor(
    private val mViewModelFactory: NdoViewModelFactory
) : FragmentActivity() {

    private var mGLSurfaceView: GLSurfaceView? = null
    private var mSurfaceRenderer: BlurredSurfaceRenderer? = null
    private var mIsGLSurfaceSetup = false

    private var mCar: Car? = null
    private var mUxRManager: CarUxRestrictionsManager? = null
    private var mCarPackageManager: CarPackageManager? = null
    private var mCarActivityManager: CarActivityManager? = null
    private var mCarOccupantZoneManager: CarOccupantZoneManager? = null

    private var mBlockedTaskId = ActivityBlockingViewModel.INVALID_TASK_ID
    private val mEnableCarUxrePerRootTask: Boolean =
        Flags.enableCarUxrePerRootTask()
    private var mUxRListener: CarUxRestrictionsManager.OnUxRestrictionsChangedListener? = null
    private val mHandler = Handler(Looper.getMainLooper())
    private var mBlockedActivityName: String? = null

    /**
     * Invisible focusable dummy View used to capture IME focus from blocked activities.
     *
     * In AAOS HSUM/MUMD, ActivityBlockingActivity runs as User 0 (SystemUI), whereas the blocked
     * application runs under the display occupant's user ID (User 10+). Without an active text
     * editor setting [EditorInfo.targetInputMethodUser], the InputMethodManagerService (IMMS) does
     * not switch or dismiss the occupant's active IME session. This view captures the IME focus
     * for the occupant and applies [WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN]
     * to close the keyboard.
     *
     * TODO(b/546661957): Remove this once IME connection is fixed for HSUM devices.
     */
    private val mImeStealingView by lazy {
        object : View(this) {
            init {
                isFocusable = true
                isFocusableInTouchMode = true
                alpha = 0f
            }

            override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
                val userId = getUserForCurrentDisplay()
                if (userId != CarOccupantZoneManager.INVALID_USER_ID) {
                    outAttrs.targetInputMethodUser = UserHandle.of(userId)
                }
                return BaseInputConnection(this, false)
            }
        }
    }

    // Legacy View state
    private var mExitButton: Button? = null
    private var mToggleDebug: Button? = null

    private lateinit var mBlockingUi: ActivityBlockingUi

    private val mLock = Any()

    private val mBlockingUiCommandListener = CarPackageManager.BlockingUiCommandListener {
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Slog.d(TAG, "Finishing ABA due to task stack change")
        }
        finish()
    }

    private val mOnExitButtonClickedListener = View.OnClickListener { _ ->
        if (isExitOptionCloseApplication()) {
            handleCloseApplication()
        } else {
            handleRestartingTask()
        }
    }

    private val mOnGlobalLayoutListener = object : ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            mToggleDebug?.viewTreeObserver?.removeOnGlobalLayoutListener(this)
            updateButtonWidths()
        }
    }

    private val isAppBlockingActivitiesEnabled: Boolean
        get() = resources.getBoolean(R.bool.config_enableAppBlockingActivities) &&
                packageManager.hasSystemFeature(FEATURE_BACKGROUND_AUDIO_WHILE_DRIVING)

    // =========================================================================
    // Core Lifecycle Methods
    // =========================================================================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        attachAndFocusImeStealingView()

        mBlockingUi = if (FeatureFlags.activityBlockingActivityCompose()) {
            ComposeUi()
        } else {
            LegacyUi()
        }
        lifecycle.addObserver(mBlockingUi)

        // Listen to the CarUxRestrictions so this blocking activity can be dismissed when the
        // restrictions are lifted.
        // This Activity should be launched only after car service is initialized. Currently this
        // Activity is only launched from CPMS. So this is safe to do.
        mCar =
            Car.createCar(
                this,
                null, // handler
                Car.CAR_WAIT_TIMEOUT_WAIT_FOREVER
            ) { car, ready ->
                if (!ready) return@createCar
                mCarPackageManager = car.getCarManager(Car.PACKAGE_SERVICE) as CarPackageManager
                mCarActivityManager =
                    car.getCarManager(Car.CAR_ACTIVITY_SERVICE) as CarActivityManager
                mUxRManager =
                    car.getCarManager(Car.CAR_UX_RESTRICTION_SERVICE) as? CarUxRestrictionsManager
                mCarOccupantZoneManager = car.getCarManager(CarOccupantZoneManager::class.java)

                // Re-request focus once CarOccupantZoneManager is available to ensure the IME
                // target user is accurately bound (especially for secondary passenger displays).
                attachAndFocusImeStealingView()

                if (isAppBlockingActivitiesEnabled) {
                    mBlockingUi.initializeBlocker()
                }

                // This activity would have been launched only in a restricted state.
                // But ensuring when the service connection is established, that we are still
                // in a restricted state.
                val executor = Executor { command -> mHandler.post(command) }
                mUxRManager?.run {
                    val initialUxR = if (mEnableCarUxrePerRootTask) {
                        getCurrentCarUxRestrictions(this@ActivityBlockingActivity)
                    } else {
                        currentCarUxRestrictions
                    }
                    handleUxRChange(initialUxR)

                    val listener =
                        CarUxRestrictionsManager.OnUxRestrictionsChangedListener { restrictions ->
                            handleUxRChange(restrictions)
                        }
                    mUxRListener = listener
                    if (mEnableCarUxrePerRootTask) {
                        registerListenerForUiContext(
                            this@ActivityBlockingActivity,
                            executor,
                            listener
                        )
                    } else {
                        registerListener(listener)
                    }
                }
                mCarPackageManager?.registerBlockingUiCommandListener(
                    displayId,
                    executor,
                    mBlockingUiCommandListener
                )
            }
    }

    override fun onStart() {
        super.onStart()
        if (mIsGLSurfaceSetup) {
            mGLSurfaceView?.onResume()
        }
    }

    // TODO(b/412839927): Provide a way to know the task under ABA. If the task under ABA is DO,
    // then close the ABA. Right now, it is possible that
    // - A NDO activity launch. ABA start call is fired.
    // - While ABA is being started, another DO activity comes to top.
    // - ABA shown now
    // In this case, we have NDO, DO and then ABA. We don't want to show ABA over DO activity.
    // So we need to add the logic to check what is below ABA, and if it is DO, then
    // close ABA. Currently there is no reliable way to check what task is under ABA.
    override fun onResume() {
        super.onResume()
        mBlockedTaskId =
            intent.getIntExtra(
                CarPackageManager.BLOCKING_INTENT_EXTRA_BLOCKED_TASK_ID,
                ActivityBlockingViewModel.INVALID_TASK_ID
            )
        // blockedActivity is expected to be always passed in as the topmost activity of task.
        mBlockedActivityName =
            intent.getStringExtra(CarPackageManager.BLOCKING_INTENT_EXTRA_BLOCKED_ACTIVITY_NAME)
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Slog.d(TAG, "Blocking activity $mBlockedActivityName")
        }
        attachAndFocusImeStealingView()
    }

    override fun onStop() {
        super.onStop()
        if (mIsGLSurfaceSetup) {
            // We queue this event so that it runs on the Rendering thread
            mGLSurfaceView?.queueEvent { mSurfaceRenderer?.onPause() }
            mGLSurfaceView?.onPause()
        }
        // Finish when blocking activity goes invisible to avoid it accidentally re-surfaces with
        // stale string regarding blocked activity.
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        mUxRManager?.let { manager ->
            if (mEnableCarUxrePerRootTask) {
                mUxRListener?.let { manager.unregisterListenerForUiContext(it) }
            } else {
                manager.unregisterListener()
            }
        }
        mCarPackageManager?.unregisterBlockingUiCommandListener(mBlockingUiCommandListener)
        mHandler.removeCallbacksAndMessages(null)
        mCar?.disconnect()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    // =========================================================================
    // Shared Helpers
    // =========================================================================

    private fun getSystemBarInsets(): Insets {
        return windowManager.currentWindowMetrics.windowInsets.getInsets(
            WindowInsets.Type.systemBars()
        )
    }

    /**
     * Computes a Rect that represents the portion of the screen that contains the activity that is
     * being blocked and is relative to the default task display area.
     *
     * @return Rect that represents the application window
     */
    private fun getAppWindowRect(): Rect {
        val systemBarInsets = getSystemBarInsets()
        val windowBounds = windowManager.currentWindowMetrics.bounds
        return Rect(
            systemBarInsets.left,
            systemBarInsets.top,
            windowBounds.width() - systemBarInsets.right,
            windowBounds.height() - systemBarInsets.bottom
        )
    }

    /**
     * Computes a Rect that represents the portion of the screen for which screenshot needs to be
     * taken and is relative to the display.
     *
     * @return Rect that represents the application window for which the screenshot needs to be
     * taken
     */
    private fun getScreenshotRect(): Rect {
        val systemBarInsets = getSystemBarInsets()
        val windowBounds = windowManager.currentWindowMetrics.bounds
        return Rect(
            systemBarInsets.left + windowBounds.left,
            systemBarInsets.top + windowBounds.top,
            windowBounds.width() - systemBarInsets.right,
            windowBounds.height() - systemBarInsets.bottom
        )
    }

    // If the root activity is DO, the user will have the option to go back to that activity,
    // otherwise, the user will have the option to close the blocked application
    private fun isExitOptionCloseApplication(): Boolean {
        val isRootDO =
            intent.getBooleanExtra(
                CarPackageManager.BLOCKING_INTENT_EXTRA_IS_ROOT_ACTIVITY_DO,
                false
            )
        return ActivityBlockingViewModel.isExitOptionCloseApplication(mBlockedTaskId, isRootDO)
    }

    private fun getExitButtonText(): String {
        return if (isExitOptionCloseApplication()) {
            getString(R.string.exit_button_close_application)
        } else {
            getString(R.string.exit_button_go_back)
        }
    }

    private fun getDebugInfo(blockedActivity: String?, rootActivity: String?): String {
        return ActivityBlockingViewModel.getDebugInfo(blockedActivity, rootActivity)
    }

    // If no distraction optimization is required in the new restrictions, then dismiss the
    // blocking activity (self).
    private fun handleUxRChange(restrictions: CarUxRestrictions?) {
        if (restrictions == null) return
        if (!restrictions.isRequiresDistractionOptimization) {
            finish()
        }
    }

    private fun handleCloseApplication() {
        if (isFinishing) return

        val userOnDisplay = getUserForCurrentDisplay()
        if (userOnDisplay == CarOccupantZoneManager.INVALID_USER_ID) {
            Slog.e(TAG, "can not find user on display $display to start Home")
            finish()
            return
        }

        val startMain = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivityAsUser(startMain, UserHandle.of(userOnDisplay))
        finish()
    }

    private fun handleRestartingTask() {
        // Lock on self to avoid restarting the same task twice.
        synchronized(mLock) {
            if (isFinishing) return
            if (Log.isLoggable(TAG, Log.INFO)) {
                Slog.i(TAG, "Restarting task $mBlockedTaskId")
            }
            mCarPackageManager?.restartTask(mBlockedTaskId)
            finish()
        }
    }

    private fun startBlockingActivity(blockingActivity: String?, extras: Bundle?) {
        if (isFinishing) return

        if (blockingActivity == null) {
            if (Log.isLoggable(TAG, Log.DEBUG)) {
                Slog.d(
                    TAG,
                    "Attempting to show null blocking activity, default to standard ui instead"
                )
            }
            mBlockingUi.showStandardUi()
            return
        }

        var userOnDisplay = getUserForCurrentDisplay()
        if (userOnDisplay == CarOccupantZoneManager.INVALID_USER_ID) {
            Slog.w(TAG, "Can't find user on display $displayId defaulting to USER_CURRENT")
            userOnDisplay = UserHandle.USER_CURRENT
        }

        val componentName = ComponentName.unflattenFromString(blockingActivity)
        val intent = Intent().apply {
            component = componentName
            putExtra(Intent.EXTRA_COMPONENT_NAME, mBlockedActivityName)
            if (extras != null) putExtras(extras)
        }
        try {
            startActivityAsUser(intent, UserHandle.of(userOnDisplay))
            finish()
        } catch (ex: ActivityNotFoundException) {
            Slog.e(TAG, "Unable to resolve blocking activity $blockingActivity", ex)
        } catch (ex: RuntimeException) {
            Slog.w(TAG, "Failed to launch blocking activity $blockingActivity", ex)
        }
    }

    private fun attachAndFocusImeStealingView() {
        if (mImeStealingView.parent == null) {
            addContentView(mImeStealingView, ViewGroup.LayoutParams(1, 1))
        }
        mImeStealingView.requestFocus()
    }

    private fun getUserForCurrentDisplay(): Int {
        val userId = mCarOccupantZoneManager?.getUserForDisplayId(displayId)
        if (userId != null && userId != CarOccupantZoneManager.INVALID_USER_ID) {
            return userId
        }
        // Fallback to current foreground user for default display before CarService connects
        if (displayId == Display.DEFAULT_DISPLAY) {
            return ActivityManager.getCurrentUser()
        }
        return CarOccupantZoneManager.INVALID_USER_ID
    }

    // =========================================================================
    // Compose Implementation
    // =========================================================================

    private fun setupGLSurfaceCompose() {
        val displayManager =
            applicationContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val displayInfo = DisplayInfo()

        val display = displayManager.getDisplay(displayId)
        if (display == null) {
            Slog.e(TAG, "Can't find display handle for : $displayId")
            // force close this activity since it has no home
            finish()
            return
        }
        display.getDisplayInfo(displayInfo)

        val windowRectRelativeToTaskDisplayArea = getAppWindowRect()
        val screenshotRectRelativeToDisplay = getScreenshotRect()

        mSurfaceRenderer = BlurredSurfaceRenderer(
            this, windowRectRelativeToTaskDisplayArea,
            displayId, screenshotRectRelativeToDisplay
        )

        mGLSurfaceView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(EGL_CONTEXT_VERSION)
            // Sets up the surface so that we can make it translucent if needed
            holder.setFormat(PixelFormat.TRANSLUCENT)
            setEGLConfigChooser(
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE
            )
            setRenderer(mSurfaceRenderer)
            // We only want to render the screen once
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }

        // Activity is set to translucent via its Theme. After taking a screenshot of the
        // blocked app, disable translucency so the Activity lifecycle state is STOPPED
        // instead of PAUSED
        this.setTranslucent(false)
        mIsGLSurfaceSetup = true
    }

    private interface ActivityBlockingUi : DefaultLifecycleObserver {
        fun showStandardUi()
        fun initializeBlocker()
    }

    private inner class ComposeUi : ActivityBlockingUi {
        private lateinit var mViewModel: ActivityBlockingViewModel
        private var mBlockerViewModel by mutableStateOf<BlockerViewModel?>(null)

        override fun onCreate(owner: LifecycleOwner) {
            super.onCreate(owner)
            mViewModel = ViewModelProvider(this@ActivityBlockingActivity)
                .get(ActivityBlockingViewModel::class.java)

            setupGLSurfaceCompose()

            if (!isAppBlockingActivitiesEnabled) {
                Slog.d(TAG, "Ignoring app blocking activity feature")
                mViewModel.setContentVisible(true)
            }

            setContent {
                val blockingType = mBlockerViewModel?.blockingTypeLiveData
                    ?.observeAsState()?.value

                LaunchedEffect(blockingType) {
                    if (blockingType == null) return@LaunchedEffect
                    when (blockingType) {
                        BlockerViewModel.BlockingType.DIALER -> startBlockingActivity(
                            getString(R.string.config_dialerBlockingActivity),
                            null
                        )

                        BlockerViewModel.BlockingType.DIALER_RINGING -> {
                            val extras = Bundle().apply { putBoolean(
                                EXTRA_SHOW_INCOMING_CALL,
                                true
                            ) }
                            startBlockingActivity(
                                getString(R.string.config_dialerBlockingActivity),
                                extras
                            )
                        }

                        BlockerViewModel.BlockingType.MEDIA -> startBlockingActivity(
                            getString(R.string.config_mediaBlockingActivity),
                            null
                        )

                        BlockerViewModel.BlockingType.NONE -> mViewModel.setContentVisible(true)
                    }
                }

                ActivityBlockingScreen(
                    viewModel = mViewModel,
                    onExitClicked = {
                        if (isExitOptionCloseApplication()) {
                            handleCloseApplication()
                        } else {
                            handleRestartingTask()
                        }
                    },
                    glSurfaceViewProvider = {
                        mGLSurfaceView ?: GLSurfaceView(this@ActivityBlockingActivity)
                    }
                )
            }
        }

        override fun initializeBlocker() {
            mBlockedActivityName =
                intent.getStringExtra(
                    CarPackageManager.BLOCKING_INTENT_EXTRA_BLOCKED_ACTIVITY_NAME
                )
            val viewModel =
                ViewModelProvider(this@ActivityBlockingActivity, mViewModelFactory)
                    .get(BlockerViewModel::class.java)
            var userOnDisplay = getUserForCurrentDisplay()
            if (userOnDisplay == CarOccupantZoneManager.INVALID_USER_ID) {
                Slog.w(TAG, "Can't find user on display $displayId defaulting to current user")
                userOnDisplay = UserHandle.USER_CURRENT
            }
            viewModel.initialize(mBlockedActivityName, UserHandle.of(userOnDisplay))
            mBlockerViewModel = viewModel
        }

        override fun onResume(owner: LifecycleOwner) {
            super.onResume(owner)
            val isRootDO = intent.getBooleanExtra(
                CarPackageManager.BLOCKING_INTENT_EXTRA_IS_ROOT_ACTIVITY_DO,
                false
            )
            val rootActivityName = intent.getStringExtra(
                CarPackageManager.BLOCKING_INTENT_EXTRA_ROOT_ACTIVITY_NAME
            )
            mViewModel.updateIntentData(
                blockedTaskId = mBlockedTaskId,
                blockedActivityName = mBlockedActivityName,
                isRootDO = isRootDO,
                rootActivityName = rootActivityName
            )
        }

        override fun showStandardUi() {
            mViewModel.setContentVisible(true)
        }
    }

    private inner class LegacyUi : ActivityBlockingUi {
        override fun onCreate(owner: LifecycleOwner) {
            super.onCreate(owner)
            setContentView(R.layout.activity_blocking)
            mExitButton = findViewById(R.id.exit_button)
            setupGLSurfaceLegacy()

            if (!isAppBlockingActivitiesEnabled) {
                Slog.d(TAG, "Ignoring app blocking activity feature")
                displayBlockingContentLegacy()
            }
        }

        override fun initializeBlocker() {
            mBlockedActivityName = intent.getStringExtra(
                CarPackageManager.BLOCKING_INTENT_EXTRA_BLOCKED_ACTIVITY_NAME
            )
            val blockerViewModel = ViewModelProvider(
                this@ActivityBlockingActivity,
                mViewModelFactory
            )
                .get(BlockerViewModel::class.java)
            var userOnDisplay = getUserForCurrentDisplay()
            if (userOnDisplay == CarOccupantZoneManager.INVALID_USER_ID) {
                Slog.w(TAG, "Can't find user on display $displayId defaulting to current user")
                userOnDisplay = UserHandle.USER_CURRENT
            }
            blockerViewModel.initialize(mBlockedActivityName, UserHandle.of(userOnDisplay))
            blockerViewModel.blockingTypeLiveData.observe(
                this@ActivityBlockingActivity
            ) { blockingType ->
                when (blockingType) {
                    BlockerViewModel.BlockingType.DIALER -> startBlockingActivity(
                        getString(R.string.config_dialerBlockingActivity),
                        null
                    )

                    BlockerViewModel.BlockingType.DIALER_RINGING -> {
                        val extras = Bundle().apply { putBoolean(
                            EXTRA_SHOW_INCOMING_CALL,
                            true
                        ) }
                        startBlockingActivity(
                            getString(R.string.config_dialerBlockingActivity),
                            extras
                        )
                    }

                    BlockerViewModel.BlockingType.MEDIA -> startBlockingActivity(
                        getString(R.string.config_mediaBlockingActivity),
                        null
                    )

                    BlockerViewModel.BlockingType.NONE -> displayBlockingContentLegacy()
                    else -> {}
                }
            }
        }

        override fun onResume(owner: LifecycleOwner) {
            super.onResume(owner)
            displayExitButtonLegacy()
            if (Build.IS_ENG || Build.IS_USERDEBUG) {
                displayDebugInfoLegacy()
            }
        }

        override fun onDestroy(owner: LifecycleOwner) {
            super.onDestroy(owner)
            mToggleDebug?.viewTreeObserver?.removeOnGlobalLayoutListener(mOnGlobalLayoutListener)
        }

        override fun showStandardUi() {
            displayBlockingContentLegacy()
        }
    }

    private fun setupGLSurfaceLegacy() {
        val displayManager =
            applicationContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val displayInfo = DisplayInfo()

        val display = displayManager.getDisplay(displayId)
        if (display == null) {
            Slog.e(TAG, "Can't find display handle for : $displayId")
            // force close this activity since it has no home
            finish()
            return
        }
        display.getDisplayInfo(displayInfo)

        val windowRectRelativeToTaskDisplayArea = getAppWindowRect()
        val screenshotRectRelativeToDisplay = getScreenshotRect()

        mSurfaceRenderer = BlurredSurfaceRenderer(
            this, windowRectRelativeToTaskDisplayArea,
            displayId, screenshotRectRelativeToDisplay
        )

        mGLSurfaceView = findViewById(R.id.blurred_surface_view)
        mGLSurfaceView?.apply {
            setEGLContextClientVersion(EGL_CONTEXT_VERSION)
            // Sets up the surface so that we can make it translucent if needed
            holder.setFormat(PixelFormat.TRANSLUCENT)
            setEGLConfigChooser(
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE,
                EGL_CONFIG_SIZE
            )
            setRenderer(mSurfaceRenderer)
            // We only want to render the screen once
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }

        // Activity is set to translucent via its Theme. After taking a screenshot of the
        // blocked app, disable translucency so the Activity lifecycle state is STOPPED
        // instead of PAUSED
        this.setTranslucent(false)
        mIsGLSurfaceSetup = true
    }

    private fun displayBlockingContentLegacy() {
        val blockingContent = findViewById<LinearLayout>(R.id.activity_blocking_content)
        blockingContent?.visibility = View.VISIBLE
    }

    private fun displayExitButtonLegacy() {
        mExitButton?.text = getExitButtonText()
        mExitButton?.setOnClickListener(mOnExitButtonClickedListener)
    }

    private fun displayDebugInfoLegacy() {
        val blockedActivity = intent.getStringExtra(
            CarPackageManager.BLOCKING_INTENT_EXTRA_BLOCKED_ACTIVITY_NAME
        )
        val rootActivity = intent.getStringExtra(
            CarPackageManager.BLOCKING_INTENT_EXTRA_ROOT_ACTIVITY_NAME
        )

        val debugInfo = findViewById<TextView>(R.id.debug_info)
        debugInfo?.text = getDebugInfo(blockedActivity, rootActivity)

        // We still want to ensure driving safety for non-user build;
        // toggle visibility of debug info with this button.
        mToggleDebug = findViewById(R.id.toggle_debug_info)
        mToggleDebug?.visibility = View.VISIBLE
        mToggleDebug?.setOnClickListener { _ ->
            val isDebugVisible = debugInfo?.visibility == View.VISIBLE
            debugInfo?.visibility = if (isDebugVisible) View.GONE else View.VISIBLE
        }

        mToggleDebug?.viewTreeObserver?.addOnGlobalLayoutListener(mOnGlobalLayoutListener)
    }

    // When the Debug button is visible, we set both of the visible buttons to have the width
    // of whichever button is wider
    private fun updateButtonWidths() {
        val debugButton = findViewById<Button>(R.id.toggle_debug_info) ?: return
        val exitButton = mExitButton ?: return

        val exitButtonWidth = exitButton.width
        val debugButtonWidth = debugButton.width

        if (exitButtonWidth > debugButtonWidth) {
            debugButton.width = exitButtonWidth
        } else {
            exitButton.width = debugButtonWidth
        }
    }

    companion object {
        private const val TAG = "BlockingActivity"

        // Copy of FEATURE_BACKGROUND_AUDIO_WHILE_DRIVING in androidx
        private const val FEATURE_BACKGROUND_AUDIO_WHILE_DRIVING =
            "com.android.car.background_audio_while_driving"
        private const val EXTRA_SHOW_INCOMING_CALL = "show_incoming_call"
        private const val EGL_CONTEXT_VERSION = 2
        private const val EGL_CONFIG_SIZE = 8
    }
}

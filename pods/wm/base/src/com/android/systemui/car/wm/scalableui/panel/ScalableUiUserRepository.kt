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

package com.android.systemui.car.wm.scalableui.panel

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Represents the lifecycle and setup state of a user. */
sealed interface UserState {
    /** User is stopped or not initialized. Default state. */
    object Stopped : UserState

    /** User switch transition has started; panels should reset/clear. */
    object Switching : UserState

    /** User is unlocked, but Setup Wizard (SUW) is running. Only SUW allowed. */
    object UnlockedSuw : UserState

    /** User is unlocked and fully setup. All app launches allowed. */
    object Unlocked : UserState
}

/** Internal representation of a user's flags and readiness properties. */
private data class InternalUserState(
    val isReady: Boolean = false,
    val isSetupComplete: Boolean? = null,
    val hasResetPanels: Boolean = false,
    val isSuwLaunched: Boolean = false,
    val hasSwitched: Boolean = false
) {
    fun toUserState(): UserState {
        return when {
            !isReady -> UserState.Switching
            isSetupComplete == true -> UserState.Unlocked
            else -> UserState.UnlockedSuw
        }
    }
}

/** Manages the runtime readiness and setup states of users in ScalableUI. */
@Singleton
class ScalableUiUserRepository @Inject constructor() {

    private val _internalStates = MutableStateFlow<Map<Int, InternalUserState>>(emptyMap())

    /** Observable stream of public [UserState] mapped from internal user states. */
    val userStates: Flow<Map<Int, UserState>> = _internalStates.map { states ->
        states.mapValues { it.value.toUserState() }
    }

    private fun updateState(userId: Int, transform: (InternalUserState) -> InternalUserState) {
        _internalStates.update { currentMap ->
            val currentState = currentMap[userId] ?: InternalUserState()
            currentMap + (userId to transform(currentState))
        }
    }

    /** Returns the current [UserState] for the given user. */
    fun getUserState(userId: Int): UserState {
        return _internalStates.value[userId]?.toUserState() ?: UserState.Stopped
    }

    /** Sets whether a user is ready for app launches. */
    fun setUserReady(userId: Int, ready: Boolean) {
        updateState(userId) { it.copy(isReady = ready) }
    }

    /** Returns true if the user is ready for app launches. */
    fun isUserReady(userId: Int): Boolean {
        val state = getUserState(userId)
        return state is UserState.UnlockedSuw || state is UserState.Unlocked
    }

    /** Sets whether user setup has completed. */
    fun setUserSetupComplete(userId: Int, complete: Boolean) {
        updateState(userId) { it.copy(isSetupComplete = complete) }
    }

    /** Returns true if user setup completion state has been explicitly set in the repository. */
    fun hasUserSetupState(userId: Int): Boolean {
        return _internalStates.value[userId]?.isSetupComplete != null
    }

    /** Returns true if the user setup has completed. */
    fun isUserSetupComplete(userId: Int): Boolean {
        return _internalStates.value[userId]?.isSetupComplete ?: false
    }

    /** Sets whether panels have been reset for the given user. */
    fun setPanelsReset(userId: Int, reset: Boolean) {
        updateState(userId) { it.copy(hasResetPanels = reset) }
    }

    /** Returns true if panels have been reset for the given user. */
    fun hasResetPanels(userId: Int): Boolean {
        return _internalStates.value[userId]?.hasResetPanels ?: false
    }

    /** Sets whether SUW has been launched for the given user. */
    fun setSuwLaunched(userId: Int, launched: Boolean) {
        updateState(userId) { it.copy(isSuwLaunched = launched) }
    }

    /** Returns true if a state entry exists for the given user in the repository. */
    fun hasUserState(userId: Int): Boolean {
        return _internalStates.value.containsKey(userId)
    }

    /**
     * Atomically checks if SUW has already been marked as launched for [userId].
     * If false, marks it as launched and returns true (granting launch ownership).
     * If already launched, returns false.
     */
    fun tryMarkSuwLaunched(userId: Int): Boolean {
        var acquired = false
        _internalStates.update { currentMap ->
            val currentState = currentMap[userId] ?: InternalUserState()
            if (!currentState.isSuwLaunched) {
                acquired = true
                currentMap + (userId to currentState.copy(isSuwLaunched = true))
            } else {
                acquired = false
                currentMap
            }
        }
        return acquired
    }

    /** Returns true if SUW has been launched for the given user. */
    fun isSuwLaunched(userId: Int): Boolean {
        return _internalStates.value[userId]?.isSuwLaunched ?: false
    }

    /** Sets whether the user switch transition has completed for the given user. */
    fun setUserSwitched(userId: Int, switched: Boolean) {
        updateState(userId) { it.copy(hasSwitched = switched) }
    }

    /** Returns true if the user switch transition has completed for the given user. */
    fun hasUserSwitched(userId: Int): Boolean {
        return _internalStates.value[userId]?.hasSwitched ?: false
    }

    /** Clears all stored user readiness, setup, and event states for the given user. */
    fun clearUserState(userId: Int) {
        _internalStates.update { currentMap -> currentMap - userId }
    }
}

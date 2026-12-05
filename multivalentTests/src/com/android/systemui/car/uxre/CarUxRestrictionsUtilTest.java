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

package com.android.systemui.car.uxre;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.car.Car;
import android.car.drivingstate.CarUxRestrictions;
import android.car.drivingstate.CarUxRestrictionsManager;
import android.testing.TestableLooper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarServiceProvider;
import com.android.systemui.car.CarSystemUiTest;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class CarUxRestrictionsUtilTest extends CarSysuiTestCase {

    private CarUxRestrictionsUtil mCarUxRestrictionsUtil;

    @Mock
    private CarServiceProvider mCarServiceProvider;
    @Mock
    private Car mCar;
    @Mock
    private CarUxRestrictionsManager mCarUxRestrictionsManager;
    @Mock
    private CarUxRestrictions mCarUxRestrictions;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);

        when(mCar.getCarManager(CarUxRestrictionsManager.class))
                .thenReturn(mCarUxRestrictionsManager);
        when(mCarUxRestrictionsManager.getCurrentCarUxRestrictions())
                .thenReturn(mCarUxRestrictions);

        mCarUxRestrictionsUtil = new CarUxRestrictionsUtil(mCarServiceProvider);
    }

    @Test
    public void constructor_addsListenerToCarServiceProvider() {
        verify(mCarServiceProvider).addListener(any());
    }

    @Test
    public void onCarConnected_registersUxRestrictionsListener() {
        CarServiceProvider.CarServiceOnConnectedListener carServiceLifecycleListener =
                getCarServiceOnConnectedListener();

        carServiceLifecycleListener.onConnected(mCar);

        verify(mCarUxRestrictionsManager).registerListener(any());
    }

    @Test
    public void onCarConnected_updatesCurrentRestrictions() {
        CarServiceProvider.CarServiceOnConnectedListener carServiceLifecycleListener =
                getCarServiceOnConnectedListener();
        CarUxRestrictions carUxRestrictions = mock(CarUxRestrictions.class);
        when(mCarUxRestrictionsManager.getCurrentCarUxRestrictions()).thenReturn(carUxRestrictions);

        carServiceLifecycleListener.onConnected(mCar);

        assertThat(mCarUxRestrictionsUtil.getCurrentRestrictions()).isEqualTo(carUxRestrictions);
    }

    @Test
    public void registerListener_immediatelyCallsBackWithCurrentRestrictions() {
        CarUxRestrictionsUtil.OnUxRestrictionsChangedListener listener =
                mock(CarUxRestrictionsUtil.OnUxRestrictionsChangedListener.class);
        CarUxRestrictions currentRestrictions = mCarUxRestrictionsUtil.getCurrentRestrictions();

        mCarUxRestrictionsUtil.register(listener);

        verify(listener).onRestrictionsChanged(currentRestrictions);
    }

    @Test
    public void onUxRestrictionsChanged_updatesCurrentRestrictions() {
        setupCarConnected();
        CarUxRestrictionsManager.OnUxRestrictionsChangedListener uxRestrictionsListener =
                getUxRestrictionsListener();
        CarUxRestrictions newRestrictions = mock(CarUxRestrictions.class);

        uxRestrictionsListener.onUxRestrictionsChanged(newRestrictions);

        assertThat(mCarUxRestrictionsUtil.getCurrentRestrictions()).isEqualTo(newRestrictions);
    }

    @Test
    public void onUxRestrictionsChanged_notifiesRegisteredListeners() {
        setupCarConnected();
        CarUxRestrictionsUtil.OnUxRestrictionsChangedListener listener =
                mock(CarUxRestrictionsUtil.OnUxRestrictionsChangedListener.class);
        mCarUxRestrictionsUtil.register(listener);
        CarUxRestrictionsManager.OnUxRestrictionsChangedListener uxRestrictionsListener =
                getUxRestrictionsListener();
        CarUxRestrictions newRestrictions = mock(CarUxRestrictions.class);

        uxRestrictionsListener.onUxRestrictionsChanged(newRestrictions);

        verify(listener).onRestrictionsChanged(newRestrictions);
    }

    @Test
    public void unregisterListener_stopsNotifying() {
        setupCarConnected();
        CarUxRestrictionsUtil.OnUxRestrictionsChangedListener listener =
                mock(CarUxRestrictionsUtil.OnUxRestrictionsChangedListener.class);
        mCarUxRestrictionsUtil.register(listener);
        mCarUxRestrictionsUtil.unregister(listener);
        CarUxRestrictionsManager.OnUxRestrictionsChangedListener uxRestrictionsListener =
                getUxRestrictionsListener();
        CarUxRestrictions newRestrictions = mock(CarUxRestrictions.class);

        uxRestrictionsListener.onUxRestrictionsChanged(newRestrictions);

        // verify(listener) was called once during register()
        verify(listener).onRestrictionsChanged(any());
        // Should not be called again with newRestrictions
        verify(listener, never()).onRestrictionsChanged(newRestrictions);
    }

    private void setupCarConnected() {
        CarServiceProvider.CarServiceOnConnectedListener carServiceLifecycleListener =
                getCarServiceOnConnectedListener();
        carServiceLifecycleListener.onConnected(mCar);
    }

    private CarServiceProvider.CarServiceOnConnectedListener getCarServiceOnConnectedListener() {
        ArgumentCaptor<CarServiceProvider.CarServiceOnConnectedListener> captor =
                ArgumentCaptor.forClass(CarServiceProvider.CarServiceOnConnectedListener.class);
        verify(mCarServiceProvider).addListener(captor.capture());
        return captor.getValue();
    }

    private CarUxRestrictionsManager.OnUxRestrictionsChangedListener getUxRestrictionsListener() {
        ArgumentCaptor<CarUxRestrictionsManager.OnUxRestrictionsChangedListener> captor =
                ArgumentCaptor.forClass(
                        CarUxRestrictionsManager.OnUxRestrictionsChangedListener.class);
        verify(mCarUxRestrictionsManager).registerListener(captor.capture());
        return captor.getValue();
    }
}

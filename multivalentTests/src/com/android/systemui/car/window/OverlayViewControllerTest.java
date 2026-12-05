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

package com.android.systemui.car.window;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import android.content.Context;
import android.testing.TestableLooper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.systemui.CarSysuiTestCase;
import com.android.systemui.car.CarSystemUiTest;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@CarSystemUiTest
@RunWith(AndroidJUnit4.class)
@TestableLooper.RunWithLooper
@SmallTest
public class OverlayViewControllerTest extends CarSysuiTestCase {
    private TestOverlayViewController mOverlayViewController;
    private ViewGroup mBaseLayout;

    @Mock
    private OverlayViewGlobalStateController mOverlayViewGlobalStateController;
    @Mock
    private OverlayViewController.OverlayViewStateListener mOverlayViewStateListener;

    @Captor
    private ArgumentCaptor<Runnable> mRunnableArgumentCaptor;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(/* testClass= */ this);

        mOverlayViewController = new TestOverlayViewController(mContext,
                mOverlayViewGlobalStateController);

        mBaseLayout = (ViewGroup) LayoutInflater.from(mContext).inflate(
                com.android.systemui.car.tests.baselib.R.layout.overlay_view_controller_test,
                /* root= */ null);
    }

    @Test
    public void inflate_layoutInitialized() {
        mOverlayViewController.inflate();

        assertThat(mOverlayViewController.getLayout().getId()).isEqualTo(
                com.android.systemui.car.tests.baselib.R.id.overlay_view_controller_test);
    }

    @Test
    public void inflate_onFinishInflateCalled() {
        mOverlayViewController.inflate();

        assertThat(mOverlayViewController.mOnFinishInflateCalled).isTrue();
    }

    @Test
    public void start_viewInflated_viewShown() {
        mOverlayViewController.inflate();

        mOverlayViewController.start();

        verify(mOverlayViewGlobalStateController).showView(eq(mOverlayViewController),
                mRunnableArgumentCaptor.capture());

        mRunnableArgumentCaptor.getValue().run();

        assertThat(mOverlayViewController.mShowInternalCalled).isTrue();
    }

    @Test
    public void stop_viewInflated_viewHidden() {
        mOverlayViewController.inflate();

        mOverlayViewController.stop();

        verify(mOverlayViewGlobalStateController).hideView(eq(mOverlayViewController),
                mRunnableArgumentCaptor.capture());

        mRunnableArgumentCaptor.getValue().run();

        assertThat(mOverlayViewController.mHideInternalCalled).isTrue();
    }

    @Test
    public void start_viewNotInflated_viewNotShown() {
        mOverlayViewController.start();

        verify(mOverlayViewGlobalStateController).showView(eq(mOverlayViewController),
                mRunnableArgumentCaptor.capture());

        mRunnableArgumentCaptor.getValue().run();

        assertThat(mOverlayViewController.mShowInternalCalled).isFalse();
    }

    @Test
    public void stop_viewNotInflated_viewNotHidden() {
        mOverlayViewController.stop();

        verify(mOverlayViewGlobalStateController).hideView(eq(mOverlayViewController),
                mRunnableArgumentCaptor.capture());

        mRunnableArgumentCaptor.getValue().run();

        assertThat(mOverlayViewController.mHideInternalCalled).isFalse();
    }

    @Test
    public void showInternal_callsListenerOnVisibilityChangedTrue() {
        mOverlayViewController.inflate();
        mOverlayViewController.registerViewStateListener(mOverlayViewStateListener);

        mOverlayViewController.showInternal();

        verify(mOverlayViewStateListener).onVisibilityChanged(/* isVisible= */ true);
    }

    @Test
    public void hideInternal_callsListenerOnVisibilityChangedFalse() {
        mOverlayViewController.inflate();
        mOverlayViewController.registerViewStateListener(mOverlayViewStateListener);

        mOverlayViewController.hideInternal();

        verify(mOverlayViewStateListener).onVisibilityChanged(/* isVisible= */ false);
    }

    private static class TestOverlayViewController extends OverlayViewController {
        private final Context mContext;
        boolean mOnFinishInflateCalled = false;
        boolean mShowInternalCalled = false;
        boolean mHideInternalCalled = false;

        TestOverlayViewController(Context context,
                OverlayViewGlobalStateController overlayViewGlobalStateController) {
            super(overlayViewGlobalStateController);
            mContext = context;
        }

        public String getOverlayType() {
            return "test_overlay";
        }

        @Override
        public View inflate() {
            if (isInflated()) return mLayout;
            mLayout = LayoutInflater.from(mContext).inflate(
                    com.android.systemui.car.tests.baselib.R.layout.overlay_view_controller_stub,
                    /* root= */ null,
                    /* attachToRoot= */ false);
            mOnFinishInflateCalled = true;
            return mLayout;
        }

        @Override
        protected void showInternal() {
            super.showInternal();
            mShowInternalCalled = true;
        }

        @Override
        protected void hideInternal() {
            super.hideInternal();
            mHideInternalCalled = true;
        }
    }
}

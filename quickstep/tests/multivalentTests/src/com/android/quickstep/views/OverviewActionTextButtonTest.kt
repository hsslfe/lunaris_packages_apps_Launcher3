/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.quickstep.views

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View.MeasureSpec
import androidx.test.annotation.UiThreadTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverviewActionTextButtonTest {
    @get:Rule val context = SandboxApplication()
    @get:Rule val uiContext = TestActivityContext(context)

    @Test
    @UiThreadTest
    fun strokeFollowsSizeColorAndWidthAfterLayout() {
        val button = OverviewActionTextButton(uiContext, null)
        button.background = null
        button.setActionStroke(4, Color.MAGENTA)
        fun render(width: Int): Bitmap {
            button.measure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(48, MeasureSpec.EXACTLY),
            )
            button.layout(0, 0, width, 48)
            return Bitmap.createBitmap(width, 48, Bitmap.Config.ARGB_8888).also {
                button.draw(Canvas(it))
            }
        }

        val first = render(150)
        assertThat(first.getPixel(75, 2)).isEqualTo(Color.MAGENTA)
        assertThat(first.getPixel(75, 6)).isEqualTo(Color.TRANSPARENT)
        button.setActionStroke(8, Color.CYAN)
        val resized = render(200)
        assertThat(resized.getPixel(197, 24)).isEqualTo(Color.CYAN)
        assertThat(resized.getPixel(100, 6)).isEqualTo(Color.CYAN)
        button.setActionStroke(0, Color.CYAN)
        assertThat(render(200).getPixel(100, 6)).isEqualTo(Color.TRANSPARENT)
    }
}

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

package com.android.quickstep.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.Button;

import com.android.launcher3.R;

/** A labeled Recents action that paints its optional outline inside the pill. */
public class OverviewActionTextButton extends Button {
    private final Paint mBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mRadius;

    public OverviewActionTextButton(Context context, AttributeSet attrs) {
        super(context, attrs);
        mBorder.setStyle(Paint.Style.STROKE);
        mBorder.setStrokeWidth(0f);
        mRadius = getResources().getDimension(R.dimen.recents_clear_all_outline_radius);
    }

    void setActionStroke(int width, int color) {
        if (mBorder.getStrokeWidth() == width && (width == 0 || mBorder.getColor() == color)) {
            return;
        }
        mBorder.setStrokeWidth(width);
        mBorder.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float inset = mBorder.getStrokeWidth() / 2f;
        if (inset <= 0f || getWidth() <= 2f * inset || getHeight() <= 2f * inset) return;

        float left = getScrollX() + inset;
        float top = getScrollY() + inset;
        float radius = Math.max(0f, mRadius - inset);
        canvas.drawRoundRect(left, top, getScrollX() + getWidth() - inset,
                getScrollY() + getHeight() - inset, radius, radius, mBorder);
    }
}

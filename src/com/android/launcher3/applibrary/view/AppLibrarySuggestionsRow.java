package com.android.launcher3.applibrary.view;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

/** Four visible slots, with horizontal scrolling only when additional apps are pinned. */
public class AppLibrarySuggestionsRow extends HorizontalScrollView {
    public AppLibrarySuggestionsRow(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    LinearLayout getIconRow() {
        return (LinearLayout) getChildAt(0);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        LinearLayout row = getIconRow();
        if (row != null && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            int viewport = Math.max(0, MeasureSpec.getSize(widthMeasureSpec)
                    - getPaddingLeft() - getPaddingRight());
            int count = row.getChildCount();
            int innerPadding = row.getPaddingLeft() + row.getPaddingRight();
            int width = viewport;
            if (count > 4) {
                int cell = Math.max(0, viewport - innerPadding) / 4;
                width = Math.max(viewport, cell * count + innerPadding);
            }
            row.getLayoutParams().width = width;
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        // HorizontalScrollView initially measures its child with an unspecified width.
        // Measure weighted icons at the actual row width, including off-screen slots.
        if (row != null && row.getLayoutParams().width > 0) {
            row.measure(MeasureSpec.makeMeasureSpec(row.getLayoutParams().width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(row.getMeasuredHeight(), MeasureSpec.EXACTLY));
        }
    }
}

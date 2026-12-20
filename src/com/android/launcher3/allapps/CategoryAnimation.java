package com.android.launcher3.allapps;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.Utilities;

/** Motion shared by Caddy and App Library. All positions are measured before scaling. */
public final class CategoryAnimation {
    public static final float START_SCALE = .92f;
    private static final PathInterpolator OPEN = new PathInterpolator(.25f, 0f, .15f, 1f);
    private static final PathInterpolator CLOSE = new PathInterpolator(.20f, 0f, .10f, 1f);

    private CategoryAnimation() {}

    public static ValueAnimator animator(boolean opening, float from) {
        ValueAnimator animator = ValueAnimator.ofFloat(from, opening ? 1f : 0f);
        animator.setDuration(opening ? 300 : Math.max(100, (long) (250 * from)));
        animator.setInterpolator(opening ? OPEN : CLOSE);
        return animator;
    }

    public static float panelScale(float progress) {
        return Utilities.mapRange(progress, START_SCALE, 1f);
    }

    public static float headerAlpha(float progress) {
        return Utilities.boundToRange((progress - .2f) / .8f, 0f, 1f);
    }

    private static float fade(float progress) {
        return Utilities.boundToRange((progress - .35f) / .65f, 0f, 1f);
    }

    public static final class Icon {
        private final View mView;
        private final BubbleTextView mLabel;
        private final float mDx;
        private final float mDy;
        private final float mScale;
        private final float mStagger;
        private final boolean mHasPreview;

        public Icon(View view, BubbleTextView label, int index, float dx, float dy,
                float sizeRatio, boolean hasPreview) {
            mView = view;
            mLabel = label;
            mStagger = Math.min(.18f, index * .035f);
            mDx = dx;
            mDy = dy;
            mScale = Utilities.boundToRange(sizeRatio / START_SCALE, .35f, 2f);
            mHasPreview = hasPreview;
        }

        public void apply(float progress) {
            float t = Utilities.boundToRange((progress - mStagger) / (1f - mStagger), 0f, 1f);
            mView.setTranslationX(mDx * (1f - t));
            mView.setTranslationY(mDy * (1f - t));
            float scale = Utilities.mapRange(t, mScale, 1f);
            mView.setScaleX(scale);
            mView.setScaleY(scale);
            mView.setAlpha(mHasPreview ? 1f : fade(t));
            if (mLabel != null) BubbleTextView.TEXT_ALPHA_PROPERTY.set(mLabel, fade(progress));
        }
    }
}

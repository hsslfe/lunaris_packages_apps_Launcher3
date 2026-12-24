/*
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.quickstep.util;

import static android.os.Trace.TRACE_TAG_APP;

import static com.android.launcher3.Flags.enableOverviewBackgroundWallpaperBlur;

import android.animation.Animator;
import android.view.Choreographer;
import android.animation.TimeInterpolator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.WallpaperManager;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.gui.EarlyWakeupInfo;
import android.os.Binder;
import android.os.IBinder;
import android.os.Trace;
import android.util.FloatProperty;
import android.util.Log;
import android.view.CrossWindowBlurListeners;
import android.view.SurfaceControl;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.OneShotPreDrawListener;

import com.android.app.animation.Interpolators;
import com.android.launcher3.Flags;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherPrefChangeListener;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.LauncherState;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.statemanager.StateManager;
import com.android.launcher3.statemanager.StatefulActivity;
import com.android.launcher3.uioverrides.QuickstepLauncher;
import com.android.launcher3.util.MultiPropertyFactory;
import com.android.launcher3.util.MultiPropertyFactory.MultiProperty;
import com.android.quickstep.views.RecentsViewContainer;
import com.android.systemui.shared.system.BlurUtils;

import java.util.List;

/**
 * Utility class for applying depth effect
 */
public class BaseDepthController {
    public static final float DEPTH_0_PERCENT = 0f;
    public static final float DEPTH_60_PERCENT = 0.6f;
    public static final float DEPTH_70_PERCENT = 0.7f;

    private static final FloatProperty<BaseDepthController> DEPTH =
            new FloatProperty<BaseDepthController>("depth") {
                @Override
                public void setValue(BaseDepthController depthController, float depth) {
                    depthController.setDepth(depth);
                }

                @Override
                public Float get(BaseDepthController depthController) {
                    return depthController.mDepth;
                }
            };

    private static final int DEPTH_INDEX_STATE_TRANSITION = 0;
    private static final int DEPTH_INDEX_WIDGET = 1;
    private static final int DEPTH_INDEX_COUNT = 2;

    // b/291401432
    private static final String TAG = "BaseDepthController";
    private static final boolean DEBUG = Log.isLoggable(TAG, Log.DEBUG);
    private static final long WALLPAPER_ZOOM_HANDOFF_DURATION_MS = 700;
    private static final float WALLPAPER_ZOOM_MIN_DELTA = 0.0005f;
    private static final float DEPTH_QUANTIZATION = 1024f;

    @Nullable protected final QuickstepLauncher mLauncher;
    private final StatefulActivity<?> mActivity;
    private final RecentsViewContainer mContainer;
    /** Property to set the depth for state transition. */
    public final MultiProperty stateDepth;
    /** Property to set the depth for widget picker. */
    public final MultiProperty widgetDepth;

    /**
     * Blur radius when completely zoomed out, in pixels.
     */
    protected final int mMaxBlurRadius;
    protected final WallpaperManager mWallpaperManager;
    protected boolean mCrossWindowBlursEnabled;

    private float mLastWallpaperZoom = -1f;
    private float mRawWallpaperDepth;
    private float mPendingWallpaperZoom;
    private boolean mPendingWallpaperZoomForce;
    private boolean mWallpaperZoomPosted;
    private final Runnable mApplyWallpaperZoom = this::flushWallpaperZoom;
    private float mAppWallpaperDepth = Float.NaN;
    @Nullable private ValueAnimator mAppWallpaperAnimator;
    @Nullable private Animator mAppWallpaperLaunchHandoffOwner;
    private float mAppWallpaperLaunchHandoffDepth;
    @Nullable private IBinder mWallpaperWindowToken;
    private boolean mDisposed;
    private boolean mWallpaperZoomSuppressed;
    private boolean mWallpaperHandoffPending;
    private boolean mHoldingSleepFrame;
    private long mWallpaperGeneration;
    private boolean mAllowWallpaperZooming;
    private boolean mAlternativeWallpaperZooming;
    @Nullable private ValueAnimator mWallpaperZoomHandoffAnimator;
    @Nullable private OneShotPreDrawListener mWallpaperRevealOnDraw;
    private float mWallpaperZoomHandoffStart;
    private float mWallpaperZoomHandoffTarget;

    private final LauncherPrefChangeListener mPreferenceChangeListener =
            this::onPreferenceChanged;

    /**
     * Ratio from 0 to 1, where 0 is fully zoomed out, and 1 is zoomed in.
     *
     * @see android.service.wallpaper.WallpaperService.Engine#onZoomChanged(float)
     */
    private float mDepth;
    private float mFolderDepth;

    protected SurfaceControl mBaseSurface;
    protected SurfaceControl mBaseSurfaceOverride;
    // May be temporarily null while the Launcher is being created, in which case all blur
    // requests will be applied immediately rather than synced to the RenderThread. This shouldn't
    // really happen in practice since we won't apply blur until the Launcher is interactive.
    @Nullable protected SurfaceTransactionApplier mSurfaceTransactionApplier;

    // Hints that there is potentially content behind Launcher and that we shouldn't optimize by
    // marking the launcher surface as opaque.  Only used in certain Launcher states.
    private boolean mHasContentBehindLauncher;

    /** Pause blur but allow transparent, can be used when launch something behind the Launcher. */
    protected boolean mPauseBlurs;

    /**
     * Last blur value, in pixels, that was applied.
     */
    protected int mCurrentBlur;
    @Nullable private SurfaceControl mLastBlurSurface;
    private boolean mLastBlurOpaque;

    /**
     * If we requested early wake-up offsets to SurfaceFlinger.
     */
    protected boolean mInEarlyWakeUp;

    protected boolean mWaitingOnSurfaceValidity;

    private boolean mWorkspaceBlurActive = false;
    @Nullable private List<View> mLastWorkspaceTargets;
    private int mWorkspaceEffectRadius;
    private RenderEffect mWorkspaceEffect;

    private SurfaceControl mBlurSurface = null;
    /**
     * Info for early wakeup requests to SurfaceFlinger.
     */
    private EarlyWakeupInfo mEarlyWakeupInfo = new EarlyWakeupInfo();

    public <T extends StatefulActivity<?> & RecentsViewContainer> BaseDepthController(T activity) {
        mActivity = activity;
        mContainer = activity;
        mLauncher = activity instanceof QuickstepLauncher launcher ? launcher : null;
        if (Flags.allAppsBlur() || enableOverviewBackgroundWallpaperBlur()) {
            mCrossWindowBlursEnabled =
                    CrossWindowBlurListeners.getInstance().isCrossWindowBlurEnabled();
        }
        mMaxBlurRadius = LauncherPrefs.BLUR_DEPTH.get(mActivity);
        mWallpaperManager = activity.getSystemService(WallpaperManager.class);
        readWallpaperPreferences();

        MultiPropertyFactory<BaseDepthController> depthProperty =
                new MultiPropertyFactory<>(this, DEPTH, DEPTH_INDEX_COUNT, Float::max);
        stateDepth = depthProperty.get(DEPTH_INDEX_STATE_TRANSITION);
        widgetDepth = depthProperty.get(DEPTH_INDEX_WIDGET);
        mEarlyWakeupInfo.token = new Binder();
        mEarlyWakeupInfo.trace = BaseDepthController.class.getName();
        LauncherPrefs.get(mActivity).addListener(
                mPreferenceChangeListener,
                LauncherPrefs.ALLOW_WALLPAPER_ZOOMING,
                LauncherPrefs.ALTERNATIVE_WALLPAPER_ZOOMING);
    }

    /**
     * Sets the applier to use for syncing surface transactions to the RenderThread.
     *
     * @param rootView The root view of the surface to apply the surface transactions to.
     */
    public void setSurfaceTransactionApplier(View rootView) {
        mLastBlurSurface = null;
        mSurfaceTransactionApplier = new SurfaceTransactionApplier(rootView);
    }

    /**
     * Returns if cross window blurs are enabled. In other words, whether launcher should use blurs
     * style UI or fallback style UI.
     */
    public boolean isCrossWindowBlursEnabled() {
        return mCrossWindowBlursEnabled;
    }

    protected void setCrossWindowBlursEnabled(boolean isEnabled) {
        if (mDisposed || mCrossWindowBlursEnabled == isEnabled) {
            return;
        }
        mCrossWindowBlursEnabled = isEnabled;
        if (mLauncher != null) {
            mLauncher.updateBlurStyle();
        }
        applyDepthAndBlur();
    }

    public void setHasContentBehindLauncher(boolean hasContentBehindLauncher) {
        mHasContentBehindLauncher = hasContentBehindLauncher;
    }

    public void pauseBlursOnWindows(boolean pause) {
        if (mDisposed || mPauseBlurs == pause) {
            return;
        }
        mPauseBlurs = pause;
        applyDepthBlur(null, /* applyImmediately */ false, /* skipSimilarBlur */ true, mDepth);
        if (mLauncher != null && mLauncher.getHotseat() != null) {
            mLauncher.getHotseat().postInvalidate();
        }
    }

    public boolean isBlursPaused() {
        return mPauseBlurs;
    }

    /**
     * Capture the displayed wallpaper depth before StateManager or workspace cleanup cancels
     * the outgoing reveal. The next launch may start on a later frame, so simply coalescing
     * writes within a single traversal is not sufficient.
     *
     * The hold belongs to this specific launch: cancellation before its child starts must
     * release it, and callbacks from an older launch must not release a newer hold.
     */
    public void prepareAppWallpaperLaunchHandoff(Animator owner) {
        if (mDisposed || !hasAppliedWallpaperZoom()) {
            return;
        }
        mAppWallpaperLaunchHandoffDepth = getWallpaperAnimationStartDepth(mRawWallpaperDepth);
        mAppWallpaperLaunchHandoffOwner = owner;
        owner.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mAppWallpaperLaunchHandoffOwner == owner) {
                    mAppWallpaperLaunchHandoffOwner = null;
                    applyWallpaperZoom(false);
                }
                owner.removeListener(this);
            }
        });
        // Replace any reset already queued for traversal with the held visual depth.
        applyWallpaperZoom(false);
    }

    public Animator animateAppWallpaperDepth(float from, float to, long duration,
            TimeInterpolator interpolator, @Nullable Animator launchOwner) {
        final long generation = mWallpaperGeneration;
        float startDepth = getWallpaperAnimationStartDepth(from);
        ValueAnimator animator = ValueAnimator.ofFloat(startDepth, to);
        animator.setDuration(duration);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(value -> {
            if (mAppWallpaperAnimator != animator) return;
            mAppWallpaperDepth = (Float) value.getAnimatedValue();
            applyWallpaperZoom(false);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(Animator animation) {
                if (mDisposed || mHoldingSleepFrame || mWallpaperZoomSuppressed || generation != mWallpaperGeneration
                        || (mAppWallpaperLaunchHandoffOwner != null
                        && mAppWallpaperLaunchHandoffOwner != launchOwner)) {
                    // A delayed callback from the outgoing animation cannot steal the hold.
                    return;
                }
                float currentDepth = mAppWallpaperLaunchHandoffOwner != null
                        ? mAppWallpaperLaunchHandoffDepth
                        : getWallpaperAnimationStartDepth(startDepth);
                ValueAnimator previous = mAppWallpaperAnimator;
                mAppWallpaperAnimator = animator;
                mAppWallpaperDepth = currentDepth;
                mAppWallpaperLaunchHandoffOwner = null;
                // Install the new owner before cancelling the previous one. Its end callback
                // must never expose the nominal state depth between two wallpaper animators.
                if (previous != null && previous != animator) previous.cancel();
                animator.setFloatValues(currentDepth, to);
                applyWallpaperZoom(false);
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mAppWallpaperAnimator == animation) {
                    mAppWallpaperAnimator = null;
                    mAppWallpaperDepth = Float.NaN;
                    applyWallpaperZoom(false);
                }
            }
        });
        return animator;
    }

    protected void onInvalidSurface() { }

    private void readWallpaperPreferences() {
        mAllowWallpaperZooming = LauncherPrefs.ALLOW_WALLPAPER_ZOOMING.get(mActivity);
        mAlternativeWallpaperZooming = LauncherPrefs.ALTERNATIVE_WALLPAPER_ZOOMING.get(mActivity);
    }

    private void onPreferenceChanged(String key) {
        if (LauncherPrefs.ALLOW_WALLPAPER_ZOOMING.getSharedPrefKey().equals(key)
                || LauncherPrefs.ALTERNATIVE_WALLPAPER_ZOOMING.getSharedPrefKey().equals(key)) {
            mActivity.getMainExecutor().execute(() -> {
                if (mDisposed) {
                    return;
                }
                readWallpaperPreferences();
                applyWallpaperZoom(/* force */ true);
            });
        }
    }

    public void holdWallpaperForSleep() {
        if (mDisposed || mHoldingSleepFrame) return;
        mHoldingSleepFrame = true;
        cancelWallpaperAnimations();
    }

    public void setWallpaperZoomSuppressed(boolean suppressed) {
        if (mDisposed || (!mHoldingSleepFrame && mWallpaperZoomSuppressed == suppressed)) {
            return;
        }
        mHoldingSleepFrame = false;
        mWallpaperZoomSuppressed = suppressed;
        if (suppressed) {
            // A 700 ms return animation here competes with the new keyguard zoom.
            // Retire launch and traversal work before dropping this window's contribution.
            cancelWallpaperAnimations();
            mPendingWallpaperZoom = 0f;
            mPendingWallpaperZoomForce = true;
            flushWallpaperZoom();
        } else {
            // Unlock may precede attachment. Let the existing attach callback retry
            // so the original zoom starts on a frame this window can actually draw.
            mWallpaperHandoffPending = true;
            applyWallpaperZoom(false);
        }
    }

    protected void applyDepthAndBlur() {
        applyDepthAndBlur(null, /* applyImmediately */ false, /* skipSimilarBlur */ true);
    }

    /**
     * Applies depth and blur to the launcher.
     *
     * @param surfaceTransaction optional SurfaceTransaction to apply the blur to.
     * @param applyImmediately whether to apply the blur immediately or defer to the next frame.
     * @param skipSimilarBlur whether to skip applying blur if the change is minimal.
     */
    private void applyDepthAndBlur(@Nullable SurfaceTransaction surfaceTransaction,
            boolean applyImmediately, boolean skipSimilarBlur) {
        if (mDisposed) {
            return;
        }
        float depth = mDepth;
        applyWallpaperZoom(/* force */ false);
        applyDepthBlur(surfaceTransaction, applyImmediately, skipSimilarBlur, depth);
    }

    private void applyWallpaperZoom(boolean force) {
        if (mDisposed || mHoldingSleepFrame || mWallpaperZoomSuppressed) {
            return;
        }
        if (mWallpaperHandoffPending) {
            View root = mActivity.getRootView();
            IBinder token = root == null ? null : root.getWindowToken();
            if (token == null) return;
            mWallpaperHandoffPending = false;
            if (mAppWallpaperAnimator == null && mAppWallpaperLaunchHandoffOwner == null) {
                animateWallpaperZoomHandoff(root, token);
                return;
            }
        }
        float rawDepth = getCurrentRawWallpaperDepth();
        float zoom = getWallpaperZoom(rawDepth);
        if (!force && mWallpaperZoomHandoffAnimator != null) {
            if (Float.compare(zoom, mWallpaperZoomHandoffTarget) == 0) {
                return;
            }
            if (mLastWallpaperZoom >= 0f && isBetweenCurrentAndHandoffTarget(zoom, mLastWallpaperZoom)) {
                return;
            }
        }
        cancelWallpaperZoomHandoff();
        submitWallpaperZoom(zoom, force);
    }

    private float getCurrentRawWallpaperDepth() {
        if (mAppWallpaperLaunchHandoffOwner != null) return mAppWallpaperLaunchHandoffDepth;
        return Float.isNaN(mAppWallpaperDepth) ? Math.max(mRawWallpaperDepth, mFolderDepth)
                : Math.max(mAppWallpaperDepth, widgetDepth.getValue());
    }

    public void setFolderDepth(float depth) {
        if (Float.compare(mFolderDepth, depth) == 0) {
            return;
        }
        mFolderDepth = depth;
        applyWallpaperZoom(false);
    }

    private float getWallpaperZoom(float rawDepth) {
        return mWallpaperZoomSuppressed
                ? 0f
                : mapDepthToWallpaperZoom(
                        rawDepth,
                        mAllowWallpaperZooming,
                        mAlternativeWallpaperZooming);
    }

    /**
     * Start a replacement animation at the last zoom actually sent for this window, rather
     * than the nominal depth of a launcher state that may not have finished animating.
     */
    private boolean hasAppliedWallpaperZoom() {
        View root = mActivity.getRootView();
        return !mHoldingSleepFrame && !mWallpaperZoomSuppressed && mLastWallpaperZoom >= 0f && root != null
                && mWallpaperWindowToken != null
                && root.getWindowToken() == mWallpaperWindowToken
                && mAllowWallpaperZooming;
    }

    public float getWallpaperAnimationStartDepth(float fallback) {
        if (!hasAppliedWallpaperZoom()) {
            return fallback;
        }
        float depth = mAlternativeWallpaperZooming
                ? 1f - mLastWallpaperZoom : mLastWallpaperZoom;
        return Utilities.boundToRange(depth, 0f, 1f);
    }

    private void submitWallpaperZoom(float zoom, boolean force) {
        if (mDisposed) {
            return;
        }
        // State changes, animator cancellation and blur cleanup can all write depth during
        // one animation pulse. Publish only the final zoom, after animation callbacks and
        // before traversal, so an intermediate reset cannot reach the wallpaper surface.
        mPendingWallpaperZoom = Utilities.boundToRange(zoom, 0f, 1f);
        mPendingWallpaperZoomForce |= force;
        if (!mWallpaperZoomPosted) {
            mWallpaperZoomPosted = true;
            Choreographer.getInstance().postCallback(
                    Choreographer.CALLBACK_TRAVERSAL, mApplyWallpaperZoom, null);
        }
    }

    private void flushWallpaperZoom() {
        mWallpaperZoomPosted = false;
        float zoom = mPendingWallpaperZoom;
        boolean force = mPendingWallpaperZoomForce;
        mPendingWallpaperZoomForce = false;
        if (mDisposed) {
            return;
        }
        View rootView = mActivity.getRootView();
        if (rootView == null) {
            return;
        }
        IBinder windowToken = rootView.getWindowToken();
        if (windowToken == null) {
            return;
        }

        // Only a sub-threshold change needs the launcher state depth checks.
        if (force || windowToken != mWallpaperWindowToken
                || Math.abs(mLastWallpaperZoom - zoom) >= WALLPAPER_ZOOM_MIN_DELTA
                || (Float.compare(mLastWallpaperZoom, zoom) != 0
                        && (zoom == 0f || zoom == 1f
                                || Float.compare(mDepth, getTargetStateDepth()) == 0
                                || Float.compare(mDepth, getBackgroundAppDepth()) == 0))) {
            mWallpaperManager.setWallpaperZoomOut(windowToken, zoom);

            mLastWallpaperZoom = zoom;
            mWallpaperWindowToken = windowToken;
        }
    }

    protected void onWallpaperWindowDetached() {
        mLastBlurSurface = null;
        // A detached surface may never receive the last blur frame.
        setEarlyWakeup(false);
        boolean resumeHandoff = mWallpaperHandoffPending || mWallpaperZoomHandoffAnimator != null;
        cancelWallpaperAnimations();
        mWallpaperHandoffPending = !mDisposed && resumeHandoff;
        mWallpaperWindowToken = null;
        mLastWallpaperZoom = -1f;
    }

    private void cancelWallpaperAnimations() {
        mWallpaperGeneration++;
        mWallpaperHandoffPending = false;
        mAppWallpaperLaunchHandoffOwner = null;
        ValueAnimator appAnimator = mAppWallpaperAnimator;
        mAppWallpaperAnimator = null;
        mAppWallpaperDepth = Float.NaN;
        if (appAnimator != null) appAnimator.cancel();
        cancelWallpaperZoomHandoff();
        if (mWallpaperZoomPosted) {
            Choreographer.getInstance().removeCallbacks(
                    Choreographer.CALLBACK_TRAVERSAL, mApplyWallpaperZoom, null);
            mWallpaperZoomPosted = false;
        }
        mPendingWallpaperZoomForce = false;
    }

    // A replacement window starts with no zoom contribution. Only a value sent
    // to this very token can represent the frame to continue from.
    @VisibleForTesting
    static float wallpaperHandoffStart(boolean sameWindow, float lastZoom) {
        return sameWindow && lastZoom >= 0f ? lastZoom : 0f;
    }

    @VisibleForTesting
    static float homeWallpaperStart(float lastZoom, float targetZoom, float appZoom) {
        // Suppression sends zero for both zoom modes. In the non-inverted mode zero
        // is also the home endpoint, so use the app-close starting depth in that case.
        // Otherwise continue from the actual window to avoid a jump on rapid wake.
        return lastZoom == 0f && targetZoom == 0f ? appZoom : lastZoom;
    }

    private void animateWallpaperZoomHandoff(View root, IBinder token) {
        cancelWallpaperZoomHandoff();

        float rawDepth = getCurrentRawWallpaperDepth();
        float targetZoom = getWallpaperZoom(rawDepth);
        float startZoom = wallpaperHandoffStart(token == mWallpaperWindowToken, mLastWallpaperZoom);
        // Only the suppressed-to-home transition uses the app-close profile. Keep
        // overview, widgets, app launches and fallback activities on their own paths.
        boolean revealHome = mAllowWallpaperZooming && mLauncher != null
                && mLauncher.getStateManager().isInStableState(LauncherState.NORMAL)
                && Float.compare(rawDepth, LauncherState.NORMAL.getDepth(mLauncher)) == 0;
        if (revealHome) {
            startZoom = homeWallpaperStart(startZoom, targetZoom,
                    getWallpaperZoom(getBackgroundAppDepth()));
        }
        if (Float.compare(startZoom, targetZoom) == 0) {
            submitWallpaperZoom(targetZoom, /* force */ true);
            return;
        }

        ValueAnimator animator = ValueAnimator.ofFloat(startZoom, targetZoom);
        mWallpaperZoomHandoffStart = startZoom;
        mWallpaperZoomHandoffTarget = targetZoom;
        mWallpaperZoomHandoffAnimator = animator;
        if (revealHome) {
            animator.setDuration(AppAnimationSpeed.scale(ScalingWorkspaceRevealAnim.SCALE_DURATION_MS,
                    AppAnimationSpeed.getCloseScale(mActivity)));
            animator.setInterpolator(ScalingWorkspaceRevealAnim.SCALE_INTERPOLATOR);
        } else {
            animator.setDuration(WALLPAPER_ZOOM_HANDOFF_DURATION_MS);
            animator.setInterpolator(Interpolators.EMPHASIZED_DECELERATE);
        }
        animator.addUpdateListener(animation -> {
            if (mWallpaperZoomHandoffAnimator != animation) {
                return;
            }
            float animatedZoom = (Float) animation.getAnimatedValue();
            if (!mWallpaperZoomSuppressed) {
                float liveRawDepth = getCurrentRawWallpaperDepth();
                float liveTargetZoom = getWallpaperZoom(liveRawDepth);
                if (!isBetweenCurrentAndHandoffTarget(liveTargetZoom, animatedZoom)) {
                    cancelWallpaperZoomHandoff();
                    submitWallpaperZoom(liveTargetZoom, /* force */ false);
                    return;
                }
            }
            submitWallpaperZoom(animatedZoom, /* force */ false);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mWallpaperZoomHandoffAnimator == animation) {
                    mWallpaperZoomHandoffAnimator = null;
                    if (!mWallpaperZoomSuppressed) {
                        applyWallpaperZoom(/* force */ false);
                    }
                }
            }
        });
        // A token can outlive window visibility during wake. Do not spend the reveal
        // behind a hidden launcher. Visible home and an already drawing wake start now.
        if (revealHome && (!root.isShown() || root.getWindowVisibility() != View.VISIBLE)) {
            mWallpaperRevealOnDraw = OneShotPreDrawListener.add(root, () -> {
                if (mWallpaperZoomHandoffAnimator != animator) return;
                mWallpaperRevealOnDraw = null;
                if (root.getWindowToken() == token) animator.start();
                else cancelWallpaperZoomHandoff();
            });
        } else {
            animator.start();
        }
    }

    private boolean isBetweenCurrentAndHandoffTarget(float targetZoom, float currentZoom) {
        if (mWallpaperZoomHandoffTarget > mWallpaperZoomHandoffStart) {
            return targetZoom > currentZoom && targetZoom <= mWallpaperZoomHandoffTarget;
        }
        if (mWallpaperZoomHandoffTarget < mWallpaperZoomHandoffStart) {
            return targetZoom < currentZoom && targetZoom >= mWallpaperZoomHandoffTarget;
        }
        return false;
    }

    private void cancelWallpaperZoomHandoff() {
        if (mWallpaperRevealOnDraw != null) {
            mWallpaperRevealOnDraw.removeListener();
            mWallpaperRevealOnDraw = null;
        }
        if (mWallpaperZoomHandoffAnimator != null) {
            ValueAnimator animator = mWallpaperZoomHandoffAnimator;
            mWallpaperZoomHandoffAnimator = null;
            animator.cancel();
        }
    }

    private void applyDepthBlur(@Nullable SurfaceTransaction surfaceTransaction,
            boolean applyImmediately, boolean skipSimilarBlur, float depth) {

        if (!BlurUtils.supportsBlursOnWindows()) {
            mLastBlurSurface = null;
            return;
        }
        if (mBaseSurface == null) {
            mLastBlurSurface = null;
            if (surfaceTransaction != null) {
                surfaceTransaction.getTransaction().apply();
            }
            if (DEBUG) {
                Log.d(TAG, "mSurface is null and mCurrentBlur is: " + mCurrentBlur);
            }
            return;
        }
        if (!mBaseSurface.isValid()) {
            if (DEBUG) Log.d(TAG, "mSurface is not valid");
            mLastBlurSurface = null;
            mWaitingOnSurfaceValidity = true;
            onInvalidSurface();
            return;
        }
        mWaitingOnSurfaceValidity = false;
        boolean hasOpaqueBg = mContainer.getScrimView().isFullyOpaque();
        boolean isSurfaceOpaque = !mHasContentBehindLauncher && hasOpaqueBg && !mPauseBlurs;

        float blurAmount = mapDepthToBlur(depth);
        SurfaceControl blurSurface =
                enableOverviewBackgroundWallpaperBlur() && mBlurSurface != null ? mBlurSurface
                        : mBaseSurface;

        int previousBlur = mCurrentBlur;
        int newBlur = mCrossWindowBlursEnabled && !hasOpaqueBg && !mPauseBlurs ? (int) (blurAmount
                * mMaxBlurRadius) : 0;
        int delta = Math.abs(newBlur - previousBlur);
        boolean wantsEarlyWakeUp = newBlur > 0 && blurAmount > 0 && blurAmount < 1;
        // Depth can continue changing after the blur has saturated, or with blur disabled.
        // Never swallow a surface handoff, opacity change or early wake-up transition.
        boolean reusable = skipSimilarBlur && surfaceTransaction == null && !applyImmediately
                && blurSurface == mLastBlurSurface && isSurfaceOpaque == mLastBlurOpaque
                && wantsEarlyWakeUp == mInEarlyWakeUp;
        if (reusable && (delta == 0 || (newBlur != 0 && previousBlur != 0
                && blurAmount != 1f && delta < Utilities.dpToPx(1)))) {
            if (DEBUG) {
                Log.d(TAG, "Skipping small blur delta. newBlur: " + newBlur + " previousBlur: "
                        + previousBlur + " delta: " + delta + " surface: " + blurSurface);
            }
            if (mLauncher != null && Flags.allAppsBlur()
                    && (mLastWorkspaceTargets != mLauncher.getDepthBlurTargets()
                            || (mCurrentBlur > 0 && shouldBlurWorkspaceNow()) != mWorkspaceBlurActive)) {
                blurWorkspaceDepthTargets();
            }
            return;
        }
        mCurrentBlur = newBlur;
        if (DEBUG) {
            Log.v(TAG, "Applying blur: " + mCurrentBlur + " to " + blurSurface + " applyImmediately: "
                    + applyImmediately);
        }

        if (surfaceTransaction == null) {
            surfaceTransaction = new SurfaceTransaction();
        }

        surfaceTransaction.forSurface(blurSurface)
                .setBackgroundBlurRadius(mCurrentBlur)
                .setOpaque(isSurfaceOpaque);
        // Set early wake-up flags when we know we're executing an expensive operation, this way
        // SurfaceFlinger will adjust its internal offsets to avoid jank.
        if (wantsEarlyWakeUp && !mInEarlyWakeUp) {
            setEarlyWakeup(surfaceTransaction.getTransaction(), true);
        } else if (!wantsEarlyWakeUp && mInEarlyWakeUp) {
            setEarlyWakeup(surfaceTransaction.getTransaction(), false);
        }

        if (applyImmediately || mSurfaceTransactionApplier == null) {
            if (DEBUG) {
                Log.d(TAG, "Applying blur immediately, mSurfaceTransactionApplier is null? "
                        + (mSurfaceTransactionApplier == null));
            }
            surfaceTransaction.getTransaction().apply();
        } else {
            mSurfaceTransactionApplier.scheduleApply(surfaceTransaction);
        }

        mLastBlurSurface = blurSurface;
        mLastBlurOpaque = isSurfaceOpaque;
        blurWorkspaceDepthTargets();
    }

    /**
     * Sets the early wakeup state.
     *
     * @param inEarlyWakeUp whether SurfaceFlinger's early wakeup timing should be active.
     */
    public void setEarlyWakeup(boolean inEarlyWakeUp) {
        if (mInEarlyWakeUp == inEarlyWakeUp) {
            return;
        }
        try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
            setEarlyWakeup(transaction, inEarlyWakeUp);
            transaction.apply();
        }
    }

    /**
     * Sets the early wakeup state.
     *
     * @param transaction transaction to apply to.
     * @param start whether to start or end the early wakeup.
     */
    protected void setEarlyWakeup(@NonNull SurfaceControl.Transaction transaction, boolean start) {
        if (mInEarlyWakeUp == start || (start && mDisposed)) {
            return;
        }
        if (DEBUG) Log.d(TAG, "setEarlyWakeup: " + start);
        if (start) {
            Trace.instantForTrack(TRACE_TAG_APP, TAG, "notifyRendererForGpuLoadUp");
            View root = mActivity.getRootView();
            if (root == null || root.getViewRootImpl() == null) return;
            root.getViewRootImpl().notifyRendererForGpuLoadUp("applyBlur");
            root.getViewRootImpl().notifyRendererOfExpensiveFrame("applyBlur");
            transaction.setEarlyWakeupStart(mEarlyWakeupInfo);
        } else {
            transaction.setEarlyWakeupEnd(mEarlyWakeupInfo);
        }
        mInEarlyWakeUp = start;
    }

    private boolean shouldBlurWorkspaceNow() {
        if (mLauncher == null) {
            return false;
        }
        StateManager<LauncherState, Launcher> stateManager = mLauncher.getStateManager();
        LauncherState targetState = stateManager.getTargetState() != null
                ? stateManager.getTargetState() : stateManager.getState();
        return stateManager.getCurrentStableState().shouldBlurWorkspace(targetState);
    }

    /** @return {@code true} if the workspace should be blurred. */
    @VisibleForTesting
    public boolean blurWorkspaceDepthTargets() {
        if (mLauncher == null || !Flags.allAppsBlur()) {
            return false;
        }
        boolean shouldBlurWorkspace = shouldBlurWorkspaceNow();

        int radius = shouldBlurWorkspace ? mCurrentBlur : 0;
        if (radius != mWorkspaceEffectRadius) {
            mWorkspaceEffect = radius > 0
                    ? RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL) : null;
            mWorkspaceEffectRadius = radius;
        }
        // Targets may have changed even if the effect is unchanged.
        RenderEffect blurEffect = mWorkspaceEffect;
        if (DEBUG) {
            StateManager<LauncherState, Launcher> stateManager = mLauncher.getStateManager();
            LauncherState targetState = stateManager.getTargetState() != null
                    ? stateManager.getTargetState() : stateManager.getState();
            Log.d(TAG, "shouldBlurWorkspace: " + shouldBlurWorkspace
                    + " targetState: " + targetState
                    + " currentStableState: " + stateManager.getCurrentStableState()
                    + " mCurrentBlur: " + mCurrentBlur
                    + " mLauncher.getDepthBlurTargets(): " + mLauncher.getDepthBlurTargets());
        }
        mWorkspaceBlurActive = blurEffect != null;
        mLastWorkspaceTargets = mLauncher.getDepthBlurTargets();
        for (int i = 0; i < mLastWorkspaceTargets.size(); i++) {
            mLastWorkspaceTargets.get(i).setRenderEffect(blurEffect);
        }
        return shouldBlurWorkspace;
    }

    private void setDepth(float depth) {
        depth = Utilities.boundToRange(depth, 0, 1);
        boolean wallpaperDepthChanged = Float.compare(mRawWallpaperDepth, depth) != 0;
        mRawWallpaperDepth = depth;
        // Depth of the Launcher state we are in or transitioning to.
        float targetStateDepth = getTargetStateDepth();
        float backgroundAppDepth = getBackgroundAppDepth();

        float depthF;
        if (depth == targetStateDepth || depth == backgroundAppDepth
                || depth == 0f || depth == 1f) {
            // Always apply exact target/endpoint depths without quantization drift.
            depthF = depth;
        } else {
            // Round to fine sub-pixel steps to dedupe float noise while keeping
            // wallpaper zoom smooth at high refresh rates.
            depthF = Math.round(depth * DEPTH_QUANTIZATION) / DEPTH_QUANTIZATION;
        }
        if (Float.compare(mDepth, depthF) == 0) {
            if (wallpaperDepthChanged) applyWallpaperZoom(false);
            return;
        }
        mDepth = depthF;
        applyDepthAndBlur();
    }

    /**
     * Sets the lowest surface that should not be blurred.
     * <p>
     * Blur is applied to below {@link #mBaseSurfaceOverride}. When set to {@code null}, blur is
     * applied to below {@link #mBaseSurface}.
     * </p>
     */
    public void setBaseSurfaceOverride(@Nullable SurfaceControl baseSurfaceOverride,
            boolean applyOnDraw) {
        if (mBaseSurfaceOverride != baseSurfaceOverride) {
            boolean applyImmediately = mBaseSurfaceOverride != null && baseSurfaceOverride == null
                    && !applyOnDraw;
            mBaseSurfaceOverride = baseSurfaceOverride;
            if (DEBUG) {
                Log.d(TAG, "setBaseSurfaceOverride: applying blur behind leash " + baseSurfaceOverride);
            }
            SurfaceTransaction transaction = setupBlurSurface();
            applyDepthAndBlur(transaction, applyImmediately, /* skipSimilarBlur */ false);
        }
    }

    protected float getTargetStateDepth() {
        return mLauncher == null ? 0f
                : mLauncher.getStateManager().getState().getDepth(mLauncher);
    }

    public float getBackgroundAppDepth() {
        return mLauncher == null ? DEPTH_70_PERCENT
                : LauncherState.BACKGROUND_APP.getDepth(mLauncher);
    }

    public void dispose() {
        mDisposed = true;
        onWallpaperWindowDetached();
        LauncherPrefs.get(mActivity).removeListener(
                mPreferenceChangeListener,
                LauncherPrefs.ALLOW_WALLPAPER_ZOOMING,
                LauncherPrefs.ALTERNATIVE_WALLPAPER_ZOOMING);
    }

    protected final boolean isDisposed() {
        return mDisposed;
    }

    private @Nullable SurfaceTransaction setupBlurSurface() {
        SurfaceTransaction surfaceTransaction = null;

        if (mBaseSurface != null && mBaseSurface.isValid() && mBaseSurfaceOverride != null) {
            surfaceTransaction = new SurfaceTransaction();
            surfaceTransaction.forSurface(mBaseSurface).setBackgroundBlurRadius(0).setOpaque(false);
            if (mBlurSurface == null) {
                mBlurSurface = new SurfaceControl.Builder()
                        .setName("Overview Blur")
                        .setHidden(false)
                        .build();
                if (DEBUG) {
                    Log.d(TAG, "setupBlurSurface: creating Overview Blur surface " + mBlurSurface);
                }
                surfaceTransaction.forSurface(mBlurSurface).reparent(mBaseSurface);
                if (DEBUG) {
                    Log.d(TAG, "setupBlurSurface: reparenting " + mBlurSurface + " to " + mBaseSurface);
                }
            }
            surfaceTransaction.forSurface(mBlurSurface).setRelativeLayer(mBaseSurfaceOverride, -1);
            if (DEBUG) Log.d(TAG, "setupBlurSurface: relayering to leash " + mBaseSurfaceOverride);
        } else if (mBlurSurface != null) {
            if (DEBUG) Log.d(TAG, "setupBlurSurface: removing blur surface " + mBlurSurface);
            surfaceTransaction = new SurfaceTransaction();
            surfaceTransaction.forSurface(mBlurSurface).setRemove();
            mBlurSurface = null;
        }
        return surfaceTransaction;
    }

    /**
     * Sets the specified app target surface to apply the blur to.
     */
    protected void setBaseSurface(SurfaceControl baseSurface) {
        if (mBaseSurface != baseSurface || mWaitingOnSurfaceValidity) {
            mBaseSurface = baseSurface;
            if (DEBUG) {
                Log.d(TAG, "setSurface:\n\tmWaitingOnSurfaceValidity: " + mWaitingOnSurfaceValidity
                        + "\n\tmBaseSurface: " + mBaseSurface);
            }
            SurfaceTransaction transaction = null;
            if (enableOverviewBackgroundWallpaperBlur()) {
                transaction = setupBlurSurface();
            }
            applyDepthAndBlur(transaction, /* applyImmediately */ false,
                    /* skipSimilarBlur */ false);
        }
    }

    /**
     * Maps depth values to blur amounts as a percentage of the max blur.
     * The blur percentage grows linearly with depth, and maxes out at 30% depth.
     */
    private static float mapDepthToBlur(float depth) {
        return Interpolators.clampToProgress(depth, 0, 0.3f);
    }

    @VisibleForTesting
    static float mapDepthToWallpaperZoom(float depth, boolean wallpaperZoomingEnabled,
            boolean alternativeWallpaperZooming) {
        if (!wallpaperZoomingEnabled) {
            return 0f;
        }
        return alternativeWallpaperZooming ? 1f - depth : depth;
    }
}

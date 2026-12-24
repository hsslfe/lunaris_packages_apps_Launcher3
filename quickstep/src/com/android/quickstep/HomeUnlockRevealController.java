/*
 * Copyright (C) 2024-2026 Lunaris AOSP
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

package com.android.quickstep;

import static com.android.app.animation.Interpolators.LINEAR;
import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Looper;
import android.view.ViewRootImpl;

import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.uioverrides.QuickstepLauncher;
import com.android.launcher3.util.ScreenOnTracker;
import com.android.launcher3.views.HomeClockView;
import com.android.quickstep.util.HomeUnlockReveal;
import com.android.quickstep.util.IosHomeUnlockReveal;
import com.android.quickstep.util.WorkspaceUnlockAnimation;
import com.android.systemui.shared.system.smartspace.ILauncherUnlockAnimationController;
import com.android.systemui.shared.system.smartspace.SmartspaceState;

import java.util.Objects;
import java.util.concurrent.ExecutionException;

public final class HomeUnlockRevealController
        extends ILauncherUnlockAnimationController.Stub
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final long PREPARE_TIMEOUT_MS = 2000;
    private static final long CLOCK_ONLY_DURATION_MS = 450;

    private QuickstepLauncher mLauncher;
    private WorkspaceUnlockAnimation mWorkspaceAnimation;
    private String mActiveStyle;
    private ValueAnimator mAnimator;
    private boolean mAnimatingToUnlocked;
    private boolean mDirectWakeReveal;
    private boolean mWaitingForWorkspaceFrame;
    private boolean mPrepared;
    private volatile long mSleepGeneration;
    // One-way playback callbacks can be queued across a second synchronous prepare
    // even when the screen never reached OFF.
    private volatile long mPreparationId;
    private final Runnable mPrepareTimeout = this::cancel;
    private final ScreenOnTracker.ScreenOnListener mScreenOnListener = isOn -> {
        if (!isOn) onGoingToSleep();
    };
    private final Runnable mSystemUiConnectionListener = () -> {
        if (mLauncher != null && !SystemUiProxy.INSTANCE.get(mLauncher).isActive()) {
            cancel();
        }
    };

    public HomeUnlockRevealController(QuickstepLauncher launcher) {
        mLauncher = launcher;
        ensureWorkspaceAnimation();
        ScreenOnTracker.INSTANCE.get(launcher).addListener(mScreenOnListener);
        LauncherPrefs.getPrefs(launcher).registerOnSharedPreferenceChangeListener(this);
        SystemUiProxy proxy = SystemUiProxy.INSTANCE.get(launcher);
        proxy.addOnStateChangeListener(mSystemUiConnectionListener);
        proxy.setLauncherUnlockAnimationController(
                launcher.getComponentName().getClassName(), this);
    }

    @Override
    public void prepareForUnlock(boolean animateSmartspace, Rect lockscreenSmartspaceBounds,
            int selectedPage) {
        long generation = mSleepGeneration;
        Runnable prepare = () -> {
            if (generation != mSleepGeneration) return;
            cancel();
            if (isEnabled()) {
                boostRenderer();
                ensureWorkspaceAnimation();
                mPrepared = mWorkspaceAnimation.prepareForUnlock();
                if (mPrepared) mPreparationId++;
                // GOING_AWAY can arrive well before the home wallpaper is visible.
                mWaitingForWorkspaceFrame = mPrepared;
                if (mPrepared) {
                    mLauncher.getDragLayer().postDelayed(mPrepareTimeout, PREPARE_TIMEOUT_MS);
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            prepare.run();
            return;
        }
        try {
            MAIN_EXECUTOR.submit(prepare).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while preparing workspace unlock", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Unable to prepare workspace unlock", e.getCause());
        }
    }

    @Override
    public void setUnlockAmount(float amount, boolean forceIfAnimating) {
        long generation = mSleepGeneration;
        long preparation = mPreparationId;
        MAIN_EXECUTOR.execute(() -> {
            if (generation != mSleepGeneration || preparation != mPreparationId) return;
            if (!isEnabled()) {
                cancel();
                return;
            }
            if (!Float.isFinite(amount) || (mAnimator != null && !forceIfAnimating)) {
                return;
            }
            if (mAnimator != null && mAnimatingToUnlocked && amount >= 1f) {
                return;
            }
            mLauncher.getDragLayer().removeCallbacks(mPrepareTimeout);
            boolean wasWaiting = mWaitingForWorkspaceFrame || mDirectWakeReveal;
            stopAnimator();
            if (wasWaiting) mLauncher.updateWallpaperZoomForSystemUi();
            if (amount >= 1f) {
                cancel();
            } else if (mPrepared && mWorkspaceAnimation.finishPreparation()) {
                boostRenderer();
                mWorkspaceAnimation.setUnlockAmount(Utilities.boundToRange(amount, 0f, 1f));
                mLauncher.getDragLayer().postDelayed(mPrepareTimeout, PREPARE_TIMEOUT_MS);
            } else {
                cancel();
            }
        });
    }

    @Override
    public void playUnlockAnimation(boolean unlocked, long duration, long startDelay) {
        // A swipe or awake fingerprint dismissal can release wallpaper on playback.
        playUnlockAnimationInternal(unlocked, duration, startDelay, false, false);
    }

    public boolean isDirectWakeReveal() {
        return mDirectWakeReveal;
    }

    public boolean isWaitingForWorkspaceFrame() {
        return mWaitingForWorkspaceFrame;
    }

    /** Once flags catch up, a later dream or lock belongs to a new transition. */
    public void finishDirectWakeHandoff() {
        mDirectWakeReveal = false;
    }

    @Override
    public void playUnlockAnimationWithWallpaperDepth(boolean unlocked, long duration,
            long startDelay, boolean animateWallpaperDepth) {
        playUnlockAnimationInternal(unlocked, duration, startDelay, animateWallpaperDepth, true);
    }

    private void playUnlockAnimationInternal(boolean unlocked, long duration,
            long startDelay, boolean animateWallpaperDepth, boolean coordinateWallpaper) {
        long generation = mSleepGeneration;
        long preparation = mPreparationId;
        MAIN_EXECUTOR.execute(() -> {
            if (generation != mSleepGeneration || preparation != mPreparationId) return;
            if (!isEnabled()) {
                cancel();
                return;
            }
            if (!mPrepared || !mWorkspaceAnimation.isPrepared()) {
                cancel();
                playClockOnly(unlocked);
                return;
            }
            mLauncher.getDragLayer().removeCallbacks(mPrepareTimeout);
            stopAnimator();
            if (!mWorkspaceAnimation.finishPreparation()) {
                cancel();
                playClockOnly(unlocked);
                return;
            }
            float from = mWorkspaceAnimation.getUnlockAmount();
            float to = unlocked ? 1f : 0f;
            if (duration <= 0 || from == to) {
                cancel();
                playClockOnly(unlocked);
                return;
            }
            ValueAnimator animator = ValueAnimator.ofFloat(from, to);
            mAnimator = animator;
            mAnimatingToUnlocked = unlocked;
            // Only a direct wake can override stale sleep flags. An awake fingerprint
            // uses normal lock checks. Credentials wait for the first workspace frame.
            boolean homeReveal = coordinateWallpaper && unlocked && from == 0f;
            boolean directWake = homeReveal && animateWallpaperDepth;
            mDirectWakeReveal = directWake;
            mWaitingForWorkspaceFrame = homeReveal && !directWake;
            mLauncher.updateWallpaperZoomForSystemUi();
            if (mAnimator != animator) return;
            animator.setDuration(Math.round(
                    mWorkspaceAnimation.getDuration(duration) * Math.abs(to - from)));
            long revealStartDelay = Math.max(0L, startDelay);
            animator.setStartDelay(unlocked ? revealStartDelay / 2 : revealStartDelay);
            long clockDuration = unlocked ? Math.round(
                    mWorkspaceAnimation.getClockDuration(duration) * Math.abs(to - from))
                    : animator.getDuration();
            playClock(unlocked, clockDuration, animator.getStartDelay());
            boostRenderer();
            animator.setInterpolator(LINEAR);
            animator.addUpdateListener(value -> {
                // Preference changes are handled by onSharedPreferenceChanged. Avoid
                // looking up the same preference on every display frame.
                if (mAnimator != value) return;
                if (!ValueAnimator.areAnimatorsEnabled() || !mWorkspaceAnimation.isPrepared()) {
                    cancel();
                } else {
                    boostRenderer();
                    mWorkspaceAnimation.setUnlockAmount((Float) value.getAnimatedValue());
                    if (mWaitingForWorkspaceFrame) {
                        mWaitingForWorkspaceFrame = false;
                        mLauncher.updateWallpaperZoomForSystemUi();
                        if (mAnimator != value) return;
                    }
                    if (unlocked && mWorkspaceAnimation.isFinished()) {
                        cancel();
                    }
                }
            });
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (mAnimator == animation) {
                        mAnimator = null;
                        cancel();
                    }
                }
            });
            animator.start();
        });
    }

    private void playClock(boolean unlocked, long duration, long startDelay) {
        HomeClockView clock = mLauncher.findViewById(R.id.home_clock);
        if (clock != null) {
            clock.onUnlockAnimation(unlocked, duration, startDelay);
        }
    }

    private void playClockOnly(boolean unlocked) {
        if (unlocked && mLauncher != null) {
            playClock(true, CLOCK_ONLY_DURATION_MS, 0);
        }
    }

    @Override
    public void setSmartspaceSelectedPage(int selectedPage) { }

    @Override
    public void setSmartspaceVisibility(int visibility) { }

    @Override
    public void dispatchSmartspaceStateToSysui() {
        MAIN_EXECUTOR.execute(() -> {
            if (mLauncher != null) {
                SystemUiProxy.INSTANCE.get(mLauncher)
                        .notifySysuiSmartspaceStateUpdated(new SmartspaceState());
            }
        });
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
        if (key == null
                || LauncherPrefs.WORKSPACE_UNLOCK_ANIMATION.getSharedPrefKey().equals(key)
                || LauncherPrefs.WORKSPACE_UNLOCK_ANIMATION_STYLE.getSharedPrefKey().equals(key)) {
            MAIN_EXECUTOR.execute(() -> {
                if (mLauncher == null) {
                    return;
                }
                if (!isEnabled() || !Objects.equals(mActiveStyle, getStyle())) {
                    cancel();
                }
            });
        }
    }

    private String getStyle() {
        return LauncherPrefs.WORKSPACE_UNLOCK_ANIMATION_STYLE.get(mLauncher);
    }

    private void ensureWorkspaceAnimation() {
        String style = getStyle();
        if (mWorkspaceAnimation != null && Objects.equals(mActiveStyle, style)) {
            return;
        }
        if (mWorkspaceAnimation != null) {
            mWorkspaceAnimation.reset();
        }
        mActiveStyle = style;
        mWorkspaceAnimation = LauncherPrefs.WORKSPACE_UNLOCK_STYLE_IOS.equals(style)
                ? new IosHomeUnlockReveal(mLauncher)
                : new HomeUnlockReveal(mLauncher);
    }

    private boolean isEnabled() {
        return mLauncher != null && ValueAnimator.areAnimatorsEnabled()
                && LauncherPrefs.WORKSPACE_UNLOCK_ANIMATION.get(mLauncher);
    }

    private void boostRenderer() {
        ViewRootImpl viewRootImpl = mLauncher.getDragLayer().getViewRootImpl();
        if (viewRootImpl == null) {
            return;
        }
        viewRootImpl.notifyRendererOfExpensiveFrame("workspaceUnlock");
        viewRootImpl.notifyRendererForGpuLoadUp("workspaceUnlock");
    }

    private void stopAnimator() {
        mDirectWakeReveal = false;
        mWaitingForWorkspaceFrame = false;
        mAnimatingToUnlocked = false;
        if (mAnimator != null) {
            ValueAnimator animator = mAnimator;
            mAnimator = null;
            animator.removeAllUpdateListeners();
            animator.removeAllListeners();
            animator.cancel();
        }
    }

    /** Invalidate binder work queued before sleep as well as the active reveal. */
    public void onGoingToSleep() {
        mSleepGeneration++;
        cancel();
    }

    public void cancel() {
        if (!mPrepared && mAnimator == null) {
            return;
        }
        boolean reconcileWallpaper = mDirectWakeReveal || mWaitingForWorkspaceFrame
                || (mPrepared && mAnimator == null);
        stopAnimator();
        if (mLauncher != null) {
            mLauncher.getDragLayer().removeCallbacks(mPrepareTimeout);
        }
        if (mWorkspaceAnimation != null) {
            mWorkspaceAnimation.reset();
        }
        mPrepared = false;
        if (reconcileWallpaper && mLauncher != null) {
            mLauncher.updateWallpaperZoomForSystemUi();
        }
    }

    public void destroy() {
        if (mLauncher == null) {
            return;
        }
        cancel();
        ScreenOnTracker.INSTANCE.get(mLauncher).removeListener(mScreenOnListener);
        LauncherPrefs.getPrefs(mLauncher).unregisterOnSharedPreferenceChangeListener(this);
        SystemUiProxy proxy = SystemUiProxy.INSTANCE.get(mLauncher);
        proxy.removeOnStateChangeListener(mSystemUiConnectionListener);
        proxy.clearLauncherUnlockAnimationController(this);
        mWorkspaceAnimation = null;
        mActiveStyle = null;
        mLauncher = null;
    }
}

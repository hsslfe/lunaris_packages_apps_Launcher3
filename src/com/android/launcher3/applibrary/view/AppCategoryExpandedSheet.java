package com.android.launcher3.applibrary.view;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Insettable;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.Utilities;
import com.android.launcher3.R;
import com.android.launcher3.allapps.CategoryAnimation;
import com.android.launcher3.applibrary.model.AppCategoryGroup;
import com.android.launcher3.applibrary.model.AppCategory;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.util.SpringEdgeEffectFactory;
import com.android.launcher3.views.ActivityContext;

import java.util.ArrayList;
import java.util.List;

public class AppCategoryExpandedSheet extends FrameLayout implements Insettable {

    interface ProgressListener {
        void onProgress(float progress);
    }

    private ViewGroup mCardView;
    private View mHeader;
    private float mCardElevation;
    private ImageButton mBackButton;
    private TextView mTitleView;
    private RecyclerView mGridView;
    private ExpandedGridAdapter mAdapter;
    private AppCategory mCategory;
    private final ActivityContext mActivityContext;
    private ProgressListener mProgressListener;
    private final Rect mInsets = new Rect();
    private final List<ProgressListener> mIcons = new ArrayList<>();
    private boolean mCrossfadePreview;
    private AppCategoryCardView mSource;
    private ValueAnimator mAnimator;
    private float mProgress;
    private boolean mClosing;
    private OneShotPreDrawListener mPendingOpen;

    public AppCategoryExpandedSheet(Context context) {
        this(context, null);
    }

    public AppCategoryExpandedSheet(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AppCategoryExpandedSheet(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mActivityContext = ActivityContext.lookupContext(context);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mCardView = findViewById(R.id.expanded_sheet_card);
        getBackground().mutate();
        mCardElevation = mCardView.getElevation();
        mHeader = findViewById(R.id.expanded_sheet_header);
        mBackButton = findViewById(R.id.expanded_sheet_back_button);
        mTitleView = findViewById(R.id.expanded_sheet_title);
        mGridView = findViewById(R.id.expanded_sheet_grid);

        if (mBackButton != null) {
            mBackButton.setOnClickListener(v -> hide(true));
        }

        setOnClickListener(v -> hide(true));
        if (mCardView != null) {
            mCardView.setOnClickListener(v -> {});
            updateBackgroundForTheme();
        }

        if (mGridView != null) {
            int spanCount = calculateAdaptiveSpanCount();
            mGridView.setLayoutManager(new GridLayoutManager(getContext(), spanCount));
            mAdapter = new ExpandedGridAdapter(mActivityContext);
            mGridView.setAdapter(mAdapter);
            mGridView.setItemAnimator(null);
            mGridView.setEdgeEffectFactory(new SpringEdgeEffectFactory());
            mGridView.setNestedScrollingEnabled(true);
        }
    }

    /** Reapply the current surface after a light/dark theme change. */
    public void updateBackgroundForTheme() {
        if (mCardView == null) return;
        AppLibraryAppearance.applySurface(mCardView, false, true);
        int foreground = AppLibraryAppearance.foreground(getContext());
        if (mTitleView != null) mTitleView.setTextColor(foreground);
        if (mBackButton != null) mBackButton.setColorFilter(foreground);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        super.onTouchEvent(event);
        return true;
    }

    @Override
    public void setInsets(Rect insets) {
        if (mInsets.equals(insets)) return;
        mInsets.set(insets);
        requestLayout();
    }

    private int calculateCellHeight() {
        DeviceProfile profile = mActivityContext.getDeviceProfile();
        return LauncherPrefs.APP_LIBRARY_SHOW_LABELS.get(getContext())
                ? profile.getAllAppsProfile().getCellHeightPx()
                : profile.getAllAppsProfile().getIconSizePx() + Utilities.dpToPx(16, getContext());
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);

        float density = getResources().getDisplayMetrics().density;
        int maxCardWidth = Math.min(widthSize - (int) (32 * density), (int) (560 * density));
        int maxSafeCardHeight = heightSize - mInsets.top - mInsets.bottom - (int) (48 * density);

        int spanCount = calculateAdaptiveSpanCount();
        int itemCount = mAdapter != null ? mAdapter.getItemCount() : 0;
        int rowCount = Math.max(1, (itemCount + spanCount - 1) / spanCount);
        int cellHeight = calculateCellHeight();
        int headerAndPadding = (int) (88 * density);
        int desiredCardHeight = headerAndPadding + (rowCount * cellHeight);
        int finalCardHeight = Math.min(desiredCardHeight, maxSafeCardHeight);

        if (mCardView != null) {
            int cardWidthSpec = MeasureSpec.makeMeasureSpec(Math.max(0, maxCardWidth), MeasureSpec.EXACTLY);
            int cardHeightSpec = MeasureSpec.makeMeasureSpec(Math.max(0, finalCardHeight), MeasureSpec.EXACTLY);
            mCardView.measure(cardWidthSpec, cardHeightSpec);
        }

        setMeasuredDimension(widthSize, heightSize);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left;
        int height = bottom - top;

        if (mCardView != null && mCardView.getVisibility() != View.GONE) {
            int cardWidth = mCardView.getMeasuredWidth();
            int cardHeight = mCardView.getMeasuredHeight();
            int cardLeft = (width - cardWidth) / 2;
            int cardTop = mInsets.top + (height - mInsets.top - mInsets.bottom - cardHeight) / 2;
            mCardView.layout(cardLeft, cardTop, cardLeft + cardWidth, cardTop + cardHeight);
        }
    }

    public void refreshIcons() {
        finishBeforeRebind();
        if (mAdapter != null) mAdapter.notifyDataSetChanged();
    }

    public void onCategoriesUpdated(List<AppCategoryGroup> groups) {
        if (!isOpen()) return;
        for (AppCategoryGroup group : groups) {
            if (group.getCategory() == mCategory) {
                finishBeforeRebind();
                if (isOpen()) mAdapter.setApps(group.getApps());
                return;
            }
        }
        hide(false);
    }

    private void finishBeforeRebind() {
        if (mAnimator != null) mAnimator.end();
    }

    void setProgressListener(ProgressListener listener) {
        mProgressListener = listener;
    }

    private int calculateAdaptiveSpanCount() {
        if (mActivityContext instanceof Launcher) {
            DeviceProfile dp = ((Launcher) mActivityContext).getDeviceProfile();
            if (dp.getDeviceProperties().isTablet()) {
                return dp.getDeviceProperties().isLandscape() ? 6 : 5;
            }
            if (dp.getDeviceProperties().isLandscape()) {
                return 6;
            }
        }
        return 4;
    }

    public void show(@NonNull AppCategoryGroup group, @Nullable AppCategoryCardView source) {
        if (isOpen()) hide(false);
        updateBackgroundForTheme();
        mCategory = group.getCategory();
        mSource = source;
        if (mTitleView != null) {
            mTitleView.setText(group.getTitleRes());
        }
        if (mAdapter != null) {
            mAdapter.setApps(group.getApps());
        }

        if (mGridView != null) {
            int spanCount = calculateAdaptiveSpanCount();
            GridLayoutManager layoutManager = (GridLayoutManager) mGridView.getLayoutManager();
            if (layoutManager != null && layoutManager.getSpanCount() != spanCount) {
                layoutManager.setSpanCount(spanCount);
            }
            mGridView.scrollToPosition(0);
        }

        setVisibility(VISIBLE);
        setAlpha(0f);
        mPendingOpen = OneShotPreDrawListener.add(this, () -> {
            mPendingOpen = null;
            setAlpha(1f);
            if (hasSource()) mSource.setPreviewVisible(false);
            if (!ValueAnimator.areAnimatorsEnabled()) {
                applyProgress(1f);
                return;
            }
            prepareIcons();
            applyProgress(0f);
            animateTo(true);
        });
    }

    private boolean hasSource() {
        return mSource != null && mSource.isAttachedToWindow() && mSource.showsCategory(mCategory);
    }

    private void prepareIcons() {
        mGridView.stopScroll();
        SpringEdgeEffectFactory.finishSpringAnimations(mGridView);
        // A short, centered card can be entirely outside its source row.
        // The sheet clips the card's render node even when the grid itself doesn't clip.
        setClipChildren(false);
        mCardView.setClipChildren(false);
        mCardView.setClipToPadding(false);
        mGridView.setClipChildren(false);

        // Measure both endpoints in the same window, including scroll and RTL placement.
        int[] xy = new int[2];
        mCardView.getLocationInWindow(xy);
        float cx = xy[0] + mCardView.getWidth() / 2f;
        float cy = xy[1] + mCardView.getHeight() / 2f;
        float originX = cx;
        float originY = cy;
        AppCategoryCardView source = hasSource() ? mSource : null;
        if (source != null) {
            View cluster = source.findViewById(R.id.card_slot_3_mini_cluster);
            View origin = cluster.getVisibility() == VISIBLE ? cluster : source;
            origin.getLocationInWindow(xy);
            originX = xy[0] + origin.getWidth() / 2f;
            originY = xy[1] + origin.getHeight() / 2f;
        }
        // After scrolling, the source apps may have been recycled. Fade their real
        // preview back in instead of snapping to it when the sheet disappears.
        mCrossfadePreview = source != null && mGridView.findViewHolderForAdapterPosition(0) == null;
        Rect bounds = new Rect();
        for (int i = 0; i < mGridView.getChildCount(); i++) {
            BubbleTextView icon = (BubbleTextView) mGridView.getChildAt(i);
            int position = mGridView.getChildAdapterPosition(icon);
            BubbleTextView preview = source == null || mCrossfadePreview ? null : source.previewAt(position);
            icon.getIconBounds(bounds);
            icon.setPivotX(bounds.exactCenterX());
            icon.setPivotY(bounds.exactCenterY());
            icon.getLocationInWindow(xy);
            float x = xy[0] + bounds.exactCenterX();
            float y = xy[1] + bounds.exactCenterY();
            float size = Math.max(1, bounds.width());
            float targetX = originX;
            float targetY = originY;
            float ratio = .4f;
            if (preview != null) {
                preview.getIconBounds(bounds);
                preview.getLocationInWindow(xy);
                targetX = xy[0] + bounds.exactCenterX();
                targetY = xy[1] + bounds.exactCenterY();
                ratio = bounds.width() / size;
            }
            mIcons.add(iconMotion(icon, i, x - cx, y - cy, targetX - cx, targetY - cy,
                    ratio, preview != null));
        }
    }

    private static ProgressListener iconMotion(BubbleTextView icon, int index,
            float x, float y, float startX, float startY, float ratio, boolean matched) {
        float stagger = Math.min(.18f, index * .035f);
        return progress -> {
            // Interpolate in window space, undoing the parent scale on every frame.
            // Ease the stagger to zero at both ends, including on a reversed opening.
            float t = progress - stagger * progress * (1f - progress);
            float panel = CategoryAnimation.panelScale(progress);
            icon.setTranslationX(Utilities.mapRange(t, startX, x) / panel - x);
            icon.setTranslationY(Utilities.mapRange(t, startY, y) / panel - y);
            float scale = Utilities.mapRange(t, ratio, 1f) / panel;
            icon.setScaleX(scale);
            icon.setScaleY(scale);
            float fade = Utilities.boundToRange((t - .35f) / .65f, 0f, 1f);
            icon.setAlpha(matched ? 1f : fade);
            BubbleTextView.TEXT_ALPHA_PROPERTY.set(icon, fade);
        };
    }

    private void applyProgress(float progress) {
        mProgress = progress;
        float scale = CategoryAnimation.panelScale(progress);
        mCardView.setScaleX(scale);
        mCardView.setScaleY(scale);
        mCardView.getBackground().setAlpha(Math.round(255 * progress));
        mHeader.setAlpha(CategoryAnimation.headerAlpha(progress));
        getBackground().setAlpha(Math.round(255 * progress));
        mCardView.setElevation(mCardElevation * progress);
        for (int i = 0; i < mIcons.size(); i++) mIcons.get(i).onProgress(progress);
        if (mCrossfadePreview && hasSource()) {
            mSource.setPreviewAlpha(Math.max(0f, 1f - progress / .35f));
        }
        if (mProgressListener != null) mProgressListener.onProgress(progress);
    }

    private void animateTo(boolean opening) {
        ValueAnimator animator = CategoryAnimation.animator(opening, mProgress);
        mAnimator = animator;
        animator.addUpdateListener(a -> applyProgress((float) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mAnimator != animation) return;
                mAnimator = null;
                if (opening) resetIcons();
                else finishClose();
            }
        });
        animator.start();
    }

    private void resetIcons() {
        for (ProgressListener icon : mIcons) icon.onProgress(1f);
        mIcons.clear();
        mCrossfadePreview = false;
        setClipChildren(true);
        mCardView.setClipChildren(true);
        mCardView.setClipToPadding(true);
        mGridView.setClipChildren(true);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return mPendingOpen != null || mAnimator != null || super.dispatchTouchEvent(event);
    }

    public void hide(boolean animate) {
        if (!isOpen() || (animate && mClosing)) return;
        mClosing = true;
        if (mPendingOpen != null) {
            mPendingOpen.removeListener();
            mPendingOpen = null;
        }
        boolean reversing = mAnimator != null;
        if (reversing) {
            ValueAnimator animator = mAnimator;
            mAnimator = null;
            animator.cancel();
        }
        if (!animate || !ValueAnimator.areAnimatorsEnabled() || mProgress <= 0f) {
            finishClose();
            return;
        }
        if (!reversing) prepareIcons();
        animateTo(false);
    }

    private void finishClose() {
        setVisibility(GONE);
        if (mSource != null && mSource.showsCategory(mCategory)) mSource.setPreviewVisible(true);
        mSource = null;
        mClosing = false;
        mProgress = 0f;
        if (mProgressListener != null) mProgressListener.onProgress(0f);
        resetIcons();
        mCardView.setScaleX(1f);
        mCardView.setScaleY(1f);
        mCardView.getBackground().setAlpha(255);
        mCardView.setElevation(mCardElevation);
        getBackground().setAlpha(255);
        mHeader.setAlpha(1f);
        setAlpha(1f);
        clearHiddenApps();
    }

    private void clearHiddenApps() {
        mCategory = null;
        if (mGridView != null) {
            mGridView.stopScroll();
            SpringEdgeEffectFactory.finishSpringAnimations(mGridView);
            for (int i = 0; i < mGridView.getChildCount(); i++) {
                ((AppLibraryIconView) mGridView.getChildAt(i)).clearAppIcon();
            }
        }
        if (mAdapter != null) mAdapter.setApps(List.of());
    }

    @Override
    protected void onDetachedFromWindow() {
        hide(false);
        super.onDetachedFromWindow();
    }

    public boolean isOpen() {
        return getVisibility() == View.VISIBLE;
    }

    private class ExpandedGridAdapter extends RecyclerView.Adapter<ExpandedGridAdapter.ViewHolder> {

        private final ActivityContext mActivityContext;
        private final List<AppInfo> mApps = new ArrayList<>();

        ExpandedGridAdapter(ActivityContext activityContext) {
            mActivityContext = activityContext;
        }

        void setApps(List<AppInfo> apps) {
            mApps.clear();
            if (apps != null) {
                mApps.addAll(apps);
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            BubbleTextView icon = (BubbleTextView) inflater.inflate(
                    R.layout.app_library_icon, parent, false);
            int cellHeight = calculateCellHeight();
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    cellHeight
            );
            icon.setLayoutParams(lp);
            return new ViewHolder(icon);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            AppInfo app = mApps.get(position);
            holder.mIcon.getLayoutParams().height = calculateCellHeight();
            holder.mIcon.reset();
            holder.mIcon.applyFromApplicationInfo(app);
            holder.mIcon.setOnClickListener(v -> {
                mActivityContext.getItemOnClickListener().onClick(v);
                hide(false);
            });
            holder.mIcon.setOnLongClickListener(v -> {
                if (mActivityContext instanceof Launcher) {
                    Launcher launcher = (Launcher) mActivityContext;
                    if (launcher.getPopupControllerForAppIcons() != null) {
                        return launcher.getPopupControllerForAppIcons().show(v) != null;
                    }
                }
                return false;
            });
        }

        @Override
        public void onViewRecycled(@NonNull ViewHolder holder) {
            ((AppLibraryIconView) holder.mIcon).clearAppIcon();
            super.onViewRecycled(holder);
        }

        @Override
        public int getItemCount() {
            return mApps.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            final BubbleTextView mIcon;

            ViewHolder(BubbleTextView icon) {
                super(icon);
                mIcon = icon;
            }
        }
    }
}


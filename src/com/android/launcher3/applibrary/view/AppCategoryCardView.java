package com.android.launcher3.applibrary.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.applibrary.model.AppCategory;
import com.android.launcher3.applibrary.model.AppCategoryGroup;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.views.ActivityContext;

import java.util.List;

public class AppCategoryCardView extends LinearLayout {

    public interface OnCategoryExpandListener {
        void onExpandCategory(AppCategoryGroup group, AppCategoryCardView sourceCardView);
    }

    private TextView mTitleView;
    private View mCardContent;
    private BubbleTextView mSlot0;
    private BubbleTextView mSlot1;
    private BubbleTextView mSlot2;
    private BubbleTextView mSlot3Single;
    private LinearLayout mSlot3MiniCluster;
    private BubbleTextView mMiniIcon0;
    private BubbleTextView mMiniIcon1;
    private BubbleTextView mMiniIcon2;
    private BubbleTextView mMiniIcon3;

    private AppCategoryGroup mGroup;
    private OnCategoryExpandListener mExpandListener;

    public AppCategoryCardView(Context context) {
        this(context, null);
    }

    public AppCategoryCardView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AppCategoryCardView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mTitleView = findViewById(R.id.category_title);
        mCardContent = findViewById(R.id.category_card_content);
        mSlot0 = findViewById(R.id.card_slot_0);
        mSlot1 = findViewById(R.id.card_slot_1);
        mSlot2 = findViewById(R.id.card_slot_2);
        mSlot3Single = findViewById(R.id.card_slot_3_single);
        mSlot3MiniCluster = findViewById(R.id.card_slot_3_mini_cluster);
        mMiniIcon0 = findViewById(R.id.mini_icon_0);
        mMiniIcon1 = findViewById(R.id.mini_icon_1);
        mMiniIcon2 = findViewById(R.id.mini_icon_2);
        mMiniIcon3 = findViewById(R.id.mini_icon_3);
        updateAppearance();

        OnClickListener expandClick = v -> {
            if (mExpandListener != null && mGroup != null) {
                mExpandListener.onExpandCategory(mGroup, this);
            }
        };

        if (mTitleView != null) {
            mTitleView.setOnClickListener(expandClick);
        }
        if (mSlot3MiniCluster != null) {
            mSlot3MiniCluster.setOnClickListener(expandClick);
        }
        if (mCardContent != null) {
            mCardContent.setOnClickListener(expandClick);
        }
    }

    private void updateAppearance() {
        AppLibraryAppearance.applySurface(mCardContent, false, false);
        AppLibraryAppearance.applySurface(mSlot3MiniCluster, true, false);
        int foreground = AppLibraryAppearance.foreground(getContext());
        mTitleView.setTextColor(foreground);
        mTitleView.setShadowLayer(foreground == android.graphics.Color.BLACK ? 0f : 2.5f,
                0f, 1f, 0x66000000);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (mCardContent != null) {
            int width =
                    MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
            boolean labels = LauncherPrefs.APP_LIBRARY_SHOW_LABELS.get(getContext());
            mCardContent.getLayoutParams().height =
                    Math.round(width * (labels ? 1.2f : .96f))
                            + mTitleView.getLineHeight()
                            + Utilities.dpToPx(6, getContext());
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    public void setOnCategoryExpandListener(OnCategoryExpandListener listener) {
        mExpandListener = listener;
    }

    boolean showsCategory(AppCategory category) {
        return mGroup != null && mGroup.getCategory() == category;
    }

    void setPreviewVisible(boolean visible) {
        // Keep the card and title in place while the expanded grid draws the icons.
        setPreviewAlpha(visible ? 1f : 0f);
    }

    void setPreviewAlpha(float alpha) {
        ((View) mSlot0.getParent()).setAlpha(alpha);
        ((View) mSlot2.getParent()).setAlpha(alpha);
    }

    @Nullable
    BubbleTextView previewAt(int position) {
        if (mGroup == null || position < 0 || position >= mGroup.getAppCount()) return null;
        switch (position) {
            case 0: return mSlot0;
            case 1: return mSlot1;
            case 2: return mSlot2;
            case 3: return mGroup.getAppCount() <= 4 ? mSlot3Single : mMiniIcon0;
            case 4: return mMiniIcon1;
            case 5: return mMiniIcon2;
            case 6: return mMiniIcon3;
            default: return null;
        }
    }

    public void bindGroup(AppCategoryGroup group, ActivityContext activityContext) {
        if (group == null || !showsCategory(group.getCategory())) setPreviewVisible(true);
        mGroup = group;
        updateAppearance();
        if (group == null) {
            return;
        }

        if (mTitleView != null) {
            mTitleView.setText(group.getTitleRes());
        }

        List<AppInfo> apps = group.getApps();
        int count = apps.size();

        bindSlot(mSlot0, count > 0 ? apps.get(0) : null, activityContext);
        bindSlot(mSlot1, count > 1 ? apps.get(1) : null, activityContext);
        bindSlot(mSlot2, count > 2 ? apps.get(2) : null, activityContext);

        if (count <= 4) {
            if (mSlot3MiniCluster != null) {
                mSlot3MiniCluster.setVisibility(View.GONE);
            }
            bindSlot(mSlot3Single, count > 3 ? apps.get(3) : null, activityContext);
        } else {
            if (mSlot3Single != null) {
                mSlot3Single.setVisibility(View.GONE);
            }
            if (mSlot3MiniCluster != null) {
                mSlot3MiniCluster.setVisibility(View.VISIBLE);
                bindMiniIcon(mMiniIcon0, apps.get(3));
                bindMiniIcon(mMiniIcon1, count > 4 ? apps.get(4) : null);
                bindMiniIcon(mMiniIcon2, count > 5 ? apps.get(5) : null);
                bindMiniIcon(mMiniIcon3, count > 6 ? apps.get(6) : null);
            }
        }
    }

    private void bindSlot(BubbleTextView view, AppInfo app, ActivityContext activityContext) {
        if (view == null) {
            return;
        }
        if (app != null) {
            view.setVisibility(View.VISIBLE);
            view.reset();
            view.applyFromApplicationInfo(app);
            view.setOnClickListener(activityContext.getItemOnClickListener());
            view.setOnLongClickListener(v -> {
                if (activityContext instanceof Launcher) {
                    Launcher launcher = (Launcher) activityContext;
                    if (launcher.getPopupControllerForAppIcons() != null) {
                        return launcher.getPopupControllerForAppIcons().show(v) != null;
                    }
                }
                return false;
            });
        } else {
            ((AppLibraryIconView) view).clearAppIcon();
            view.setVisibility(View.INVISIBLE);
        }
    }

    private void bindMiniIcon(BubbleTextView view, AppInfo app) {
        if (view == null) {
            return;
        }
        if (app != null) {
            view.setVisibility(View.VISIBLE);
            view.reset();
            view.applyFromApplicationInfo(app);
            // The cluster opens the category; its miniature icons are not separate targets.
            view.setClickable(false);
            view.setLongClickable(false);
            view.setFocusable(false);
        } else {
            ((AppLibraryIconView) view).clearAppIcon();
            view.setVisibility(View.INVISIBLE);
        }
    }

    void clearAppIcons() {
        setPreviewVisible(true);
        mGroup = null;
        mExpandListener = null;
        for (BubbleTextView icon : new BubbleTextView[] {
                mSlot0, mSlot1, mSlot2, mSlot3Single,
                mMiniIcon0, mMiniIcon1, mMiniIcon2, mMiniIcon3}) {
            if (icon != null) ((AppLibraryIconView) icon).clearAppIcon();
        }
    }
}

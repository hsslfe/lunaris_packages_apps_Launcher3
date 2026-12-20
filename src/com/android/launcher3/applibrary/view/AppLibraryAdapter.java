package com.android.launcher3.applibrary.view;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.applibrary.model.AppCategory;
import com.android.launcher3.applibrary.model.AppCategoryGroup;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.views.ActivityContext;

import java.util.ArrayList;
import java.util.List;

public class AppLibraryAdapter extends RecyclerView.Adapter<AppLibraryAdapter.ViewHolder> {
    private final ActivityContext mActivityContext;
    private final List<AppCategoryGroup> mGroups = new ArrayList<>();
    private AppCategoryCardView.OnCategoryExpandListener mExpandListener;

    public AppLibraryAdapter(ActivityContext activityContext) {
        mActivityContext = activityContext;
    }

    public void setOnCategoryExpandListener(AppCategoryCardView.OnCategoryExpandListener listener) {
        mExpandListener = listener;
    }

    public void setGroups(List<AppCategoryGroup> groups) {
        mGroups.clear();
        if (groups != null) mGroups.addAll(groups);
        notifyDataSetChanged();
    }

    boolean isSuggestionsPosition(int position) {
        return position >= 0 && position < mGroups.size()
                && mGroups.get(position).getCategory() == AppCategory.SUGGESTIONS;
    }

    @Override
    public int getItemViewType(int position) {
        return isSuggestionsPosition(position) ? 1 : 0;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(
                viewType == 1 ? R.layout.app_library_suggestions : R.layout.app_library_category_card,
                parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AppCategoryGroup group = mGroups.get(position);
        if (isSuggestionsPosition(position)) {
            bindSuggestions((AppLibrarySuggestionsRow) holder.itemView, group.getApps());
        } else {
            AppCategoryCardView card = (AppCategoryCardView) holder.itemView;
            card.setOnCategoryExpandListener(mExpandListener);
            card.bindGroup(group, mActivityContext);
        }
    }

    private void bindSuggestions(AppLibrarySuggestionsRow container, List<AppInfo> apps) {
        AppLibraryAppearance.applySurface(container, false, false);
        LinearLayout row = container.getIconRow();
        int height = LauncherPrefs.APP_LIBRARY_SHOW_LABELS.get(row.getContext())
                ? mActivityContext.getDeviceProfile().getAllAppsProfile().getCellHeightPx()
                : mActivityContext.getDeviceProfile().getAllAppsProfile().getIconSizePx()
                        + Utilities.dpToPx(12, row.getContext());
        while (row.getChildCount() > apps.size()) {
            ((AppLibraryIconView) row.getChildAt(row.getChildCount() - 1)).clearAppIcon();
            row.removeViewAt(row.getChildCount() - 1);
        }
        for (int i = 0; i < apps.size(); i++) {
            BubbleTextView icon;
            if (i < row.getChildCount()) {
                icon = (BubbleTextView) row.getChildAt(i);
            } else {
                icon = (BubbleTextView) mActivityContext.getLayoutInflater()
                        .inflate(R.layout.app_library_icon, row, false);
                row.addView(icon);
            }
            icon.reset();
            icon.applyFromApplicationInfo(apps.get(i));
            icon.setOnClickListener(mActivityContext.getItemOnClickListener());
            icon.setLayoutParams(new LinearLayout.LayoutParams(0, height, 1));
        }
        container.requestLayout();
    }

    @Override
    public void onViewRecycled(@NonNull ViewHolder holder) {
        if (holder.itemView instanceof AppCategoryCardView card) {
            card.clearAppIcons();
        } else if (holder.itemView instanceof AppLibrarySuggestionsRow container) {
            LinearLayout row = container.getIconRow();
            container.scrollTo(0, 0);
            for (int i = 0; i < row.getChildCount(); i++) {
                ((AppLibraryIconView) row.getChildAt(i)).clearAppIcon();
            }
        }
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return mGroups.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        ViewHolder(View view) {
            super(view);
        }
    }
}

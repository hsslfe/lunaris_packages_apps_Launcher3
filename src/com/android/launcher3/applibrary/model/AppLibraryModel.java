package com.android.launcher3.applibrary.model;

import android.content.Context;
import android.os.Process;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.VisibleForTesting;

import com.android.launcher3.allapps.AllAppsStore;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.util.Executors;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;

public class AppLibraryModel implements AllAppsStore.OnUpdateListener {

    public interface AppLibraryModelListener {
        void onCategoriesUpdated(List<AppCategoryGroup> groups);

        void onAllAppsUpdated(List<AppInfo> allApps);

    }

    private static final Comparator<AppInfo> APP_NAME_COMPARATOR =
            (a, b) -> {
                if (a == null && b == null) return 0;
                if (a == null) return 1;
                if (b == null) return -1;
                String titleA = a.title != null ? a.title.toString() : "";
                String titleB = b.title != null ? b.title.toString() : "";
                int res = String.CASE_INSENSITIVE_ORDER.compare(titleA, titleB);
                if (res != 0) return res;
                return a.user.hashCode() - b.user.hashCode();
            };

    private final Context mContext;
    private final AllAppsStore mAppsStore;
    private final List<AppLibraryModelListener> mListeners = new CopyOnWriteArrayList<>();
    private final Executor mBackgroundExecutor;
    private final Executor mMainExecutor;
    private volatile boolean mEnabled;
    private volatile int mBuildGeneration;
    private boolean mBuildRunning;
    private volatile boolean mDestroyed;
    private List<AppInfo> mAllAppsList = Collections.emptyList();
    private List<AppCategoryGroup> mCategoryGroups = Collections.emptyList();
    private Locale mSearchLocale;
    private String[] mSearchTitles;
    private String[] mLowercaseTitles;

    public AppLibraryModel(Context context, AllAppsStore appsStore) {
        this(context, appsStore, true);
    }

    public AppLibraryModel(Context context, AllAppsStore appsStore, boolean enabled) {
        this(context, appsStore, enabled, Executors.ORDERED_BG_EXECUTOR, Executors.MAIN_EXECUTOR);
    }

    @VisibleForTesting
    AppLibraryModel(
            Context context,
            AllAppsStore appsStore,
            boolean enabled,
            Executor backgroundExecutor,
            Executor mainExecutor) {
        mContext = context.getApplicationContext();
        mAppsStore = appsStore;
        mEnabled = enabled;
        mBackgroundExecutor = backgroundExecutor;
        mMainExecutor = mainExecutor;
        if (mAppsStore != null) mAppsStore.addUpdateListener(this);
        scheduleRebuild();
    }

    public void setEnabled(boolean enabled) {
        if (mDestroyed || mEnabled == enabled) return;
        mEnabled = enabled;
        ++mBuildGeneration;
        if (enabled) {
            scheduleRebuild();
        } else {
            clearData();
            notifyListeners();
        }
    }

    private void setAllApps(List<AppInfo> apps) {
        mAllAppsList = apps;
        mSearchTitles = null;
        mLowercaseTitles = null;
    }

    private void clearData() {
        setAllApps(Collections.emptyList());
        mCategoryGroups = Collections.emptyList();
    }

    public void addListener(AppLibraryModelListener listener) {
        if (!mDestroyed && listener != null && !mListeners.contains(listener)) {
            mListeners.add(listener);
            listener.onCategoriesUpdated(mCategoryGroups);
            listener.onAllAppsUpdated(mAllAppsList);
        }
    }

    public void removeListener(AppLibraryModelListener listener) {
        if (listener != null) {
            mListeners.remove(listener);
        }
    }

    public void destroy() {
        mDestroyed = true;
        ++mBuildGeneration;
        if (mAppsStore != null) {
            mAppsStore.removeUpdateListener(this);
        }
        mListeners.clear();
        clearData();
    }

    @Override
    public void onAppsUpdated() {
        if (mDestroyed || !mEnabled) return;
        ++mBuildGeneration;
        scheduleRebuild();
    }

    private boolean isCurrentBuild(int generation) {
        return !mDestroyed && mEnabled && generation == mBuildGeneration;
    }

    private void scheduleRebuild() {
        if (mDestroyed || !mEnabled || mAppsStore == null || mBuildRunning) return;
        mBuildRunning = true;
        int generation = mBuildGeneration;
        AppInfo[] apps = mAppsStore.getApps();
        AppInfo[] snapshot = apps == null ? AppInfo.EMPTY_ARRAY : apps.clone();
        mBackgroundExecutor.execute(
                () -> {
                    try {
                        rebuildCategories(snapshot, generation);
                    } catch (RuntimeException e) {
                        Log.e("AppLibraryModel", "Unable to rebuild categories", e);
                        mMainExecutor.execute(
                                () -> {
                                    mBuildRunning = false;
                                    if (generation != mBuildGeneration) scheduleRebuild();
                                });
                    }
                });
    }

    private void rebuildCategories(AppInfo[] rawApps, int generation) {
        if (!isCurrentBuild(generation)) {
            postCategories(generation, List.of(), List.of());
            return;
        }
        // Metadata lookups and sorting run off the UI thread, once per coalesced rebuild.
        AppCategoryEngine categories = new AppCategoryEngine(mContext);
        List<AppInfo> allApps = new ArrayList<>(rawApps.length);
        for (AppInfo app : rawApps) {
            if (app != null && app.componentName != null) {
                allApps.add(app);
            }
        }
        allApps.sort(APP_NAME_COMPARATOR);
        EnumMap<AppCategory, List<AppInfo>> map = new EnumMap<>(AppCategory.class);
        for (AppCategory cat : AppCategory.values()) {
            map.put(cat, new ArrayList<>());
        }

        for (AppInfo app : allApps) {
            if (!isCurrentBuild(generation)) {
                postCategories(generation, List.of(), List.of());
                return;
            }
            AppCategory category = categories.getCategoryForApp(app);
            List<AppInfo> list = map.get(category);
            if (list != null) {
                list.add(app);
            }
        }

        List<AppInfo> suggestions = new ArrayList<>();
        int maxSuggestions = Math.min(4, allApps.size());
        for (int i = 0; i < maxSuggestions; i++) {
            suggestions.add(allApps.get(i));
        }
        map.put(AppCategory.SUGGESTIONS, suggestions);

        List<AppInfo> appsByInstallTime = new ArrayList<>(allApps);
        appsByInstallTime.sort((a, b) -> Long.compare(b.firstInstallTime, a.firstInstallTime));
        List<AppInfo> recentlyAdded = new ArrayList<>();
        int maxRecent = Math.min(12, appsByInstallTime.size());
        for (int i = 0; i < maxRecent; i++) {
            recentlyAdded.add(appsByInstallTime.get(i));
        }
        map.put(AppCategory.RECENTLY_ADDED, recentlyAdded);

        List<AppCategoryGroup> groups = new ArrayList<>();
        for (AppCategory cat : AppCategory.values()) {
            List<AppInfo> appsInCat = map.get(cat);
            if (appsInCat != null && !appsInCat.isEmpty()) {
                groups.add(new AppCategoryGroup(cat, appsInCat));
            }
        }

        groups.sort(Comparator.comparingInt(g -> g.getCategory().getPriority()));
        postCategories(generation, allApps, groups);
    }

    private void postCategories(
            int generation, List<AppInfo> allApps, List<AppCategoryGroup> groups) {
        mMainExecutor.execute(
                () -> {
                    mBuildRunning = false;
                    if (!isCurrentBuild(generation)) {
                        scheduleRebuild();
                        return;
                    }
                    setAllApps(Collections.unmodifiableList(allApps));
                    mCategoryGroups = Collections.unmodifiableList(groups);
                    notifyListeners();
                });
    }

    private void notifyListeners() {
        if (mDestroyed) return;
        for (AppLibraryModelListener listener : mListeners) {
            listener.onCategoriesUpdated(mCategoryGroups);
            listener.onAllAppsUpdated(mAllAppsList);
        }
    }

    /**
     * Replace only the existing top row; keep the category model and default suggestions intact.
     * The pin picker lists apps for the current user and stores flattened component names.
     */
    public static List<AppCategoryGroup> withPinnedSuggestions(
            List<AppCategoryGroup> groups, List<AppInfo> allApps,
            boolean enabled, Set<String> pinnedComponents) {
        if (!enabled || pinnedComponents == null || pinnedComponents.isEmpty()
                || allApps == null || allApps.isEmpty()) {
            return groups;
        }
        List<AppInfo> pinned = new ArrayList<>();
        for (AppInfo app : allApps) {
            if (app != null && app.componentName != null
                    && Process.myUserHandle().equals(app.user)
                    && pinnedComponents.contains(app.componentName.flattenToString())) {
                pinned.add(app);
            }
        }
        if (pinned.isEmpty()) return groups;
        List<AppCategoryGroup> result = new ArrayList<>(groups);
        for (int i = 0; i < result.size(); i++) {
            if (result.get(i).getCategory() == AppCategory.SUGGESTIONS) {
                result.set(i, new AppCategoryGroup(AppCategory.SUGGESTIONS, pinned));
                return result;
            }
        }
        return groups;
    }

    public List<AppCategoryGroup> getCategoryGroups() {
        return mCategoryGroups;
    }

    public List<AppInfo> getAllApps() {
        return mAllAppsList;
    }

    public List<AppInfo> searchApps(String query) {
        if (TextUtils.isEmpty(query)) {
            return mAllAppsList;
        }

        Locale locale = Locale.getDefault();
        String lowerQuery = query.toLowerCase(locale).trim();
        int size = mAllAppsList.size();
        if (mSearchTitles == null || !locale.equals(mSearchLocale)) {
            mSearchLocale = locale;
            mSearchTitles = new String[size];
            mLowercaseTitles = new String[size];
        }

        List<AppInfo> results = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            AppInfo app = mAllAppsList.get(i);
            if (app.title == null) continue;
            // A label can change in place before the next store snapshot arrives.
            if (!TextUtils.equals(mSearchTitles[i], app.title)) {
                mSearchTitles[i] = app.title.toString();
                mLowercaseTitles[i] = mSearchTitles[i].toLowerCase(locale);
            }
            if (mLowercaseTitles[i].contains(lowerQuery)) results.add(app);
        }
        return results;
    }
}

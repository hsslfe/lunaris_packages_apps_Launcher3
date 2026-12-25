package com.android.launcher3.applibrary.view;

import static com.android.launcher3.icons.BitmapInfo.FLAG_THEMED;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import androidx.test.annotation.UiThreadTest;
import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.allapps.CategoryAnimation;
import com.android.launcher3.applibrary.model.AppCategory;
import com.android.launcher3.applibrary.model.AppCategoryGroup;
import com.android.launcher3.icons.BitmapInfo;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.util.SandboxApplication;
import com.android.launcher3.util.TestActivityContext;
import com.android.launcher3.util.Themes;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@SmallTest
@UiThreadTest
@RunWith(AndroidJUnit4.class)
public class AppLibraryAppearanceTest {
    @Rule public SandboxApplication mApp = new SandboxApplication();

    @Rule
    public TestActivityContext mContext = new TestActivityContext(mApp, R.style.LauncherTheme);

    @Test
    public void labelsOn_growsCardHeight_withoutChangingItsWidth() {
        LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_SHOW_LABELS, false);
        AppCategoryCardView card =
                (AppCategoryCardView)
                        LayoutInflater.from(mContext)
                                .inflate(
                                        R.layout.app_library_category_card,
                                        new FrameLayout(mContext),
                                        false);
        int widthSpec =
                View.MeasureSpec.makeMeasureSpec(
                        Utilities.dpToPx(180, mContext), View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        card.measure(widthSpec, heightSpec);
        int heightWithoutLabels = card.getMeasuredHeight();
        int width = card.getMeasuredWidth();
        LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_SHOW_LABELS, true);
        card.requestLayout();
        card.measure(widthSpec, heightSpec);
        assertEquals(width, card.getMeasuredWidth());
        assertTrue(card.getMeasuredHeight() > heightWithoutLabels);
    }

    @Test
    public void categoryTitle_isInsideTheOriginalCardSurface() {
        AppCategoryCardView card =
                (AppCategoryCardView)
                        LayoutInflater.from(mContext)
                                .inflate(
                                        R.layout.app_library_category_card,
                                        new FrameLayout(mContext),
                                        false);
        assertEquals(
                card.findViewById(R.id.category_card_content),
                card.findViewById(R.id.category_title).getParent());
    }

    @Test
    public void labelToggle_removesTextWithoutChangingAccessibleName() {
        LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_SHOW_LABELS, false);
        AppLibraryIconView icon =
                (AppLibraryIconView)
                        LayoutInflater.from(mContext)
                                .inflate(
                                        R.layout.app_library_icon,
                                        new FrameLayout(mContext),
                                        false);
        icon.setContentDescription("Camera");
        icon.applyLabel("Camera");
        assertFalse(icon.shouldShowLabel());
        assertTrue(icon.getText().length() == 0);
        assertEquals("Camera", icon.getContentDescription());
        LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_SHOW_LABELS, true);
        icon.applyLabel("Camera");
        assertTrue(icon.shouldShowLabel());
        assertEquals("Camera", icon.getText().toString());
    }

    @Test
    public void appList_hidesCategoriesButKeepsItsSurface_andCancelRestoresCategories() {
        AppLibraryContainerView library =
                (AppLibraryContainerView)
                        LayoutInflater.from(mContext)
                                .inflate(R.layout.app_library, new FrameLayout(mContext), false);
        try {
            library.onSearchStateChanged(true);
            assertEquals(View.INVISIBLE, library.getGridView().getVisibility());
            assertEquals(0f, library.getGridView().getAlpha(), 0f);
            assertEquals(View.VISIBLE, library.getSearchResultsView().getVisibility());
            assertNotNull(library.getSearchResultsView().getBackground());
            library.onSearchStateChanged(false);
            assertEquals(View.VISIBLE, library.getGridView().getVisibility());
            assertEquals(1f, library.getGridView().getAlpha(), 0f);
            assertEquals(View.GONE, library.getSearchResultsView().getVisibility());
            assertEquals(0f, library.getSearchResultsView().getAlpha(), 0f);
            library.onSearchStateChanged(true);
            library.reset();
            assertEquals(View.VISIBLE, library.getGridView().getVisibility());
            assertEquals(1f, library.getGridView().getScaleX(), 0f);
            assertEquals(1f, library.getGridView().getScaleY(), 0f);
            assertEquals(View.GONE, library.getSearchResultsView().getVisibility());
            assertEquals(0f, library.findViewById(R.id.app_library_search_list_motion)
                    .getTranslationY(), 0f);
        } finally {
            library.reset();
        }
    }

    @Test
    public void appListMotion_hasVisibleLiftAndBoundedSettle() {
        assertEquals(64f, AppLibraryContainerView.searchListOffsetDp(0f), 0f);
        assertTrue(AppLibraryContainerView.searchListOffsetDp(0.25f) > 30f);
        assertEquals(-8f, AppLibraryContainerView.searchListOffsetDp(0.68f), 0.001f);
        assertTrue(AppLibraryContainerView.searchListOffsetDp(0.85f) < 0f);
        assertEquals(0f, AppLibraryContainerView.searchListOffsetDp(1f), 0.001f);
        assertEquals(0f, AppLibraryContainerView.smoothSearchPhase(0.1f, 0.24f, 0.64f), 0f);
        assertEquals(1f, AppLibraryContainerView.smoothSearchPhase(0.8f, 0.24f, 0.64f), 0f);
        for (int i = 0; i <= 100; i++) {
            float offset = AppLibraryContainerView.searchListOffsetDp(i / 100f);
            assertTrue(offset >= -8.001f && offset <= 64.001f);
        }
    }

    @Test
    public void allLibraryIcons_followThemePreference_withoutReinflating() {
        FrameLayout parent = new FrameLayout(mContext);
        View card =
                LayoutInflater.from(mContext)
                        .inflate(R.layout.app_library_category_card, parent, false);
        View row =
                LayoutInflater.from(mContext)
                        .inflate(R.layout.app_library_search_row, parent, false);
        AppLibraryIconView icon =
                (AppLibraryIconView)
                        LayoutInflater.from(mContext)
                                .inflate(R.layout.app_library_icon, parent, false);
        AppInfo app = new AppInfo();
        AppLibraryIconView[] icons = {
            icon,
            card.findViewById(R.id.card_slot_0),
            card.findViewById(R.id.mini_icon_0),
            card.findViewById(R.id.mini_icon_3),
            row.findViewById(R.id.app_icon)
        };
        for (boolean themed : new boolean[] {false, true, false}) {
            LauncherPrefs.get(mContext).put(LauncherPrefs.DRAWER_THEMED_ICONS,
                    themed ? LauncherPrefs.DRAWER_THEMED_ICONS_ON
                            : LauncherPrefs.DRAWER_THEMED_ICONS_OFF);
            for (AppLibraryIconView view : icons) {
                assertEquals(
                        themed ? FLAG_THEMED : 0,
                        view.getIconCreationFlagsForInfo(app) & FLAG_THEMED);
            }
        }
        LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_SHOW_LABELS, true);
        assertFalse(((AppLibraryIconView) row.findViewById(R.id.app_icon)).shouldShowLabel());
        assertFalse(((AppLibraryIconView) card.findViewById(R.id.mini_icon_0)).shouldShowLabel());
        assertTrue(icon.shouldShowLabel());
        assertNotNull(row.findViewById(R.id.app_title));
    }

    @Test
    public void monetLightMode_keepsLibraryTextWhite_andExistingSurfaces() {
        LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_USE_MONET, true);
        Configuration config = new Configuration(mContext.getResources().getConfiguration());
        config.uiMode =
                (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                        | Configuration.UI_MODE_NIGHT_NO;
        ContextThemeWrapper light = new ContextThemeWrapper(mContext, R.style.LauncherTheme);
        light.applyOverrideConfiguration(config);
        assertFalse(Utilities.isDarkTheme(light));
        LayoutInflater inflater = LayoutInflater.from(light);
        FrameLayout parent = new FrameLayout(light);
        View card = inflater.inflate(R.layout.app_library_category_card, parent, false);
        View row = inflater.inflate(R.layout.app_library_search_row, parent, false);
        View sheet = inflater.inflate(R.layout.app_library_expanded_sheet, parent, false);
        for (TextView text :
                new TextView[] {
                    card.findViewById(R.id.category_title), card.findViewById(R.id.card_slot_0),
                    row.findViewById(R.id.app_title), sheet.findViewById(R.id.expanded_sheet_title)
                }) {
            assertEquals(Color.WHITE, text.getCurrentTextColor());
        }
        GradientDrawable categoryBackground =
                (GradientDrawable) card.findViewById(R.id.category_card_content).getBackground();
        GradientDrawable expandedBackground =
                (GradientDrawable) sheet.findViewById(R.id.expanded_sheet_card).getBackground();
        int monet = Themes.getAttrColor(light, R.attr.allAppsSurfaceLow);
        assertEquals(monet, categoryBackground.getColor().getDefaultColor());
        assertEquals(ColorUtils.setAlphaComponent(
                        ColorUtils.blendARGB(monet, Color.BLACK, .30f), 242),
                expandedBackground.getColor().getDefaultColor());
    }

    @Test
    public void recyclingIcon_releasesItsAppAndDrawableReferences() {
        AppLibraryIconView icon =
                (AppLibraryIconView)
                        LayoutInflater.from(mContext)
                                .inflate(
                                        R.layout.app_library_icon,
                                        new FrameLayout(mContext),
                                        false);
        AppInfo app = new AppInfo();
        app.title = "Camera";
        app.componentName = new ComponentName("test.camera", "test.camera.Main");
        app.intent = new Intent().setComponent(app.componentName);
        app.bitmap = BitmapInfo.fromBitmap(Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888));
        icon.applyFromApplicationInfo(app);
        assertNotNull(icon.getIcon());
        icon.clearAppIcon();
        assertNull(icon.getTag());
        assertNull(icon.getIcon());
        for (android.graphics.drawable.Drawable drawable : icon.getCompoundDrawablesRelative()) {
            assertNull(drawable);
        }
    }

    @Test
    public void categoryAnimation_reversesAndRestoresIconTransforms() {
        View icon = new View(mContext);
        CategoryAnimation.Icon motion =
                new CategoryAnimation.Icon(icon, null, 3, 80f, -40f, .4f, true);
        motion.apply(0f);
        assertEquals(80f, icon.getTranslationX(), .001f);
        assertEquals(-40f, icon.getTranslationY(), .001f);
        assertEquals(.4f, icon.getScaleX() * CategoryAnimation.panelScale(0f), .001f);
        assertEquals(1f, icon.getAlpha(), .001f);
        motion.apply(.45f);
        float intermediate = icon.getTranslationX();
        motion.apply(.7f);
        assertTrue(icon.getTranslationX() < intermediate);
        motion.apply(.45f);
        assertEquals(intermediate, icon.getTranslationX(), .001f);
        motion.apply(1f);
        assertEquals(0f, icon.getTranslationX(), .001f);
        assertEquals(0f, icon.getTranslationY(), .001f);
        assertEquals(1f, icon.getScaleX(), .001f);
        assertEquals(1f, icon.getScaleY(), .001f);
    }

    @Test
    public void categoryAnimation_extraIconsFadeIntoCluster() {
        View icon = new View(mContext);
        CategoryAnimation.Icon motion =
                new CategoryAnimation.Icon(icon, null, 7, 10f, 20f, .4f, false);
        motion.apply(0f);
        assertEquals(0f, icon.getAlpha(), .001f);
        motion.apply(1f);
        assertEquals(1f, icon.getAlpha(), .001f);
        motion.apply(0f);
        assertEquals(0f, icon.getAlpha(), .001f);
    }

    @Test
    public void hidingExpandedCategory_releasesItsAppList() {
        AppCategoryExpandedSheet sheet =
                (AppCategoryExpandedSheet)
                        LayoutInflater.from(mContext)
                                .inflate(
                                        R.layout.app_library_expanded_sheet,
                                        new FrameLayout(mContext),
                                        false);
        androidx.recyclerview.widget.RecyclerView grid =
                sheet.findViewById(R.id.expanded_sheet_grid);
        sheet.show(new AppCategoryGroup(AppCategory.SOCIAL, List.of(new AppInfo())), null);
        assertEquals(1, grid.getAdapter().getItemCount());
        sheet.hide(false);
        assertEquals(0, grid.getAdapter().getItemCount());
        assertFalse(sheet.isOpen());
    }

    @Test
    public void darkMode_expandedCategory_keepsExistingSurface() {
        LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_USE_MONET, true);
        Configuration config = new Configuration(mContext.getResources().getConfiguration());
        config.uiMode =
                (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                        | Configuration.UI_MODE_NIGHT_YES;
        ContextThemeWrapper dark = new ContextThemeWrapper(mContext, R.style.LauncherTheme);
        dark.applyOverrideConfiguration(config);
        assertTrue(Utilities.isDarkTheme(dark));
        View sheet =
                LayoutInflater.from(dark)
                        .inflate(R.layout.app_library_expanded_sheet, new FrameLayout(dark), false);
        GradientDrawable background =
                (GradientDrawable) sheet.findViewById(R.id.expanded_sheet_card).getBackground();
        int expected =
                ColorUtils.blendARGB(
                        Themes.getAttrColor(dark, R.attr.allAppsSurfaceLow), Color.BLACK, .40f);
        assertEquals(
                ColorUtils.setAlphaComponent(expected, 217),
                background.getColor().getDefaultColor());
    }

    @Test
    public void neutralSurfaces_areTranslucent_andTextHasContrast_inBothThemes() {
        try {
            LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_USE_MONET, false);
            for (boolean dark : new boolean[] {false, true}) {
                Configuration config = new Configuration(mContext.getResources().getConfiguration());
                config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                        | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
                ContextThemeWrapper themed = new ContextThemeWrapper(mContext, R.style.LauncherTheme);
                themed.applyOverrideConfiguration(config);
                assertEquals(dark, Utilities.isDarkTheme(themed));
                LayoutInflater inflater = LayoutInflater.from(themed);
                FrameLayout parent = new FrameLayout(themed);
                AppLibraryContainerView library = (AppLibraryContainerView)
                        inflater.inflate(R.layout.app_library, parent, false);
                View card = inflater.inflate(R.layout.app_library_category_card, parent, false);
                int base = dark ? 0xff262626 : Color.WHITE;
                int foreground = dark ? Color.WHITE : Color.BLACK;
                int surface = ColorUtils.setAlphaComponent(base, 179);
                for (View view : new View[] {
                        card.findViewById(R.id.category_card_content),
                        library.findViewById(R.id.app_library_search_box),
                        library.getSearchResultsView()
                }) {
                    assertEquals(surface, ((GradientDrawable) view.getBackground())
                            .getColor().getDefaultColor());
                }
                View expanded = library.findViewById(R.id.expanded_sheet_card);
                assertEquals(ColorUtils.setAlphaComponent(base, dark ? 217 : 242),
                        ((GradientDrawable) expanded.getBackground()).getColor().getDefaultColor());
                for (TextView text : new TextView[] {
                        card.findViewById(R.id.category_title),
                        card.findViewById(R.id.card_slot_0),
                        library.getSearchBar().getEditText(),
                        library.findViewById(R.id.expanded_sheet_title)
                }) {
                    assertEquals(foreground, text.getCurrentTextColor());
                }
            }
        } finally {
            LauncherPrefs.get(mContext).put(LauncherPrefs.APP_LIBRARY_USE_MONET, true);
        }
    }
}

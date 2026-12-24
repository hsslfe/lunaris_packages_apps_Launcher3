/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.quickstep.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class CosUnlockAnimationSpecTest {
    @Test
    public void phoneKeepsGridScaleStaggerAndSpringRebound() {
        CosUnlockAnimationSpec spec = new CosUnlockAnimationSpec(3f, false, false);
        assertEquals(6f, spec.startScale, 0f);
        assertEquals(1200f, spec.columnSpacing, 0f);
        assertEquals(1500f, spec.rowSpacing, 0f);
        CosUnlockAnimationSpec.Item top = spec.item(2, 0, 1, 1, 5, 540, 240, 120, 1080, 2400);
        CosUnlockAnimationSpec.Item lower = spec.item(2, 1, 1, 1, 5, 540, 480, 120, 1080, 2400);
        assertEquals(0.38f, top.spring.response, 0.0001f);
        assertEquals(0.42f, lower.spring.response, 0.0001f);
        assertTrue(top.spring.value(0.33) > 1f);
        assertTrue(spec.dockTranslation.value(0.32) > 1f);
        assertEquals(1f, spec.dockTranslation.value(3.0), 0.0001f);
    }

    @Test
    public void largeScreensKeepOriginalScaleAndSpacing() {
        CosUnlockAnimationSpec tablet = new CosUnlockAnimationSpec(2f, false, true);
        CosUnlockAnimationSpec panels = new CosUnlockAnimationSpec(2f, true, false);
        assertEquals(4f, tablet.startScale, 0f);
        assertEquals(4f, panels.startScale, 0f);
        assertEquals(800f, tablet.columnSpacing, 0f);
        assertEquals(600f, panels.columnSpacing, 0f);
        assertEquals(800f, panels.rowSpacing, 0f);
    }

    @Test
    public void homeWallpaperUsesTheLiveWindowAndAvoidsAnEmptyStandardZoom() {
        assertEquals(0f, BaseDepthController.homeWallpaperStart(0f, 1f, 0.3f), 0f);
        assertEquals(0.7f, BaseDepthController.homeWallpaperStart(0f, 0f, 0.7f), 0f);
        assertEquals(0.4f, BaseDepthController.homeWallpaperStart(0.4f, 1f, 0.3f), 0f);
        assertEquals(0.4f, BaseDepthController.homeWallpaperStart(0.4f, 0f, 0.7f), 0f);
        assertEquals(0f, BaseDepthController.homeWallpaperStart(0f, 0f, 0f), 0f);
    }

    @Test
    public void onlyTheCurrentWallpaperWindowCanResumeAReportedZoom() {
        assertEquals(0f, BaseDepthController.wallpaperHandoffStart(false, 0.8f), 0f);
        assertEquals(0f, BaseDepthController.wallpaperHandoffStart(true, -1f), 0f);
        assertEquals(0.4f, BaseDepthController.wallpaperHandoffStart(true, 0.4f), 0f);
        assertEquals(1f, BaseDepthController.wallpaperHandoffStart(true, 1f), 0f);
    }
}

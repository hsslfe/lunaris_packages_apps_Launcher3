package com.android.launcher3.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.SharedPreferences;
import android.view.animation.Interpolator;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class AppLaunchAnimationSettingsTest {
    private static final String P = AppLaunchAnimationSettings.PREFIX;

    private SharedPreferences prefs() {
        SharedPreferences prefs = mock(SharedPreferences.class);
        when(prefs.getString(anyString(), anyString())).thenAnswer(i -> i.getArgument(1));
        when(prefs.getInt(anyString(), anyInt())).thenAnswer(i -> i.getArgument(1));
        return prefs;
    }

    @Test
    public void masterOffAndStock_leaveOriginalAnimationUntouched() {
        SharedPreferences prefs = prefs();
        when(prefs.getString(P + "open_preset", "stock")).thenReturn("custom");
        assertNull(AppLaunchAnimationSettings.readProfile(prefs, true));
        when(prefs.getBoolean(AppLaunchAnimationSettings.ENABLED, false)).thenReturn(true);
        assertNull(AppLaunchAnimationSettings.readProfile(prefs, false));
    }

    @Test
    public void openAndCloseValues_areIndependentAndClamped() {
        SharedPreferences prefs = prefs();
        when(prefs.getBoolean(AppLaunchAnimationSettings.ENABLED, false)).thenReturn(true);
        when(prefs.getString(P + "open_preset", "stock")).thenReturn("custom");
        when(prefs.getString(P + "close_preset", "stock")).thenReturn("custom");
        when(prefs.getInt(P + "open_duration", 500)).thenReturn(100);
        when(prefs.getInt(P + "close_duration", 500)).thenReturn(9000);
        assertEquals(250, AppLaunchAnimationSettings.readProfile(prefs, true).duration);
        assertEquals(1000, AppLaunchAnimationSettings.readProfile(prefs, false).duration);
    }

    @Test
    public void geometryCurves_haveSafeBoundsAndExactEndpoints() {
        SharedPreferences prefs = prefs();
        when(prefs.getBoolean(AppLaunchAnimationSettings.ENABLED, false)).thenReturn(true);
        when(prefs.getString(P + "open_preset", "stock")).thenReturn("custom");
        for (String curve : new String[] {
                "stock", "emphasized", "out", "ease", "linear", "bezier", "spring"}) {
            when(prefs.getString(P + "open_curve", "stock")).thenReturn(curve);
            AppLaunchAnimationSettings lab = AppLaunchAnimationSettings.readProfile(prefs, true);
            Interpolator motion = lab.curve(input -> input);
            assertEquals(0f, motion.getInterpolation(0f), .0001f);
            assertEquals(1f, motion.getInterpolation(1f), .0001f);
            for (int i = 0; i <= 100; i++) {
                float value = motion.getInterpolation(i / 100f);
                assertTrue(value >= 0f && value <= 1f);
            }
            assertEquals(24f, lab.radius(24f, 0f, 2f), .0001f);
            assertEquals(24f, lab.radius(24f, 1f, 2f), .0001f);
            assertEquals(.65f, lab.closeMorphProgress(lab.closeShapeProgress(.65f)), .0001f);
        }
    }
}

package com.android.launcher3.applibrary.view;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.util.Themes;

/** Shared App Library colors. Update only when binding or changing appearance. */
final class AppLibraryAppearance {
    private AppLibraryAppearance() {}

    static boolean usesMonet(Context context) {
        return LauncherPrefs.APP_LIBRARY_USE_MONET.get(context);
    }

    static int foreground(Context context) {
        return !usesMonet(context) && !Utilities.isDarkTheme(context)
                ? Color.BLACK : Color.WHITE;
    }

    static int surface(Context context, boolean cluster, boolean expanded) {
        final boolean dark = Utilities.isDarkTheme(context);
        if (usesMonet(context)) {
            int color = Themes.getAttrColor(context,
                    cluster ? R.attr.allAppsSurfaceHighest : R.attr.allAppsSurfaceLow);
            if (expanded) {
                color = ColorUtils.blendARGB(color, Color.BLACK, dark ? .40f : .30f);
                color = ColorUtils.setAlphaComponent(color, dark ? 217 : 242);
            }
            return color;
        }
        // Translucent neutral cards, not opaque black or a blur/material effect.
        final int base = dark ? (cluster ? 0xff424242 : 0xff262626)
                : (cluster ? 0xffdedede : Color.WHITE);
        return ColorUtils.setAlphaComponent(base, expanded ? (dark ? 217 : 242) : 179);
    }

    static void applySurface(View view, boolean cluster, boolean expanded) {
        if (view == null || !(view.getBackground() instanceof GradientDrawable)) return;
        Context context = view.getContext();
        GradientDrawable drawable = (GradientDrawable) view.getBackground().mutate();
        drawable.setColor(surface(context, cluster, expanded));
        boolean monet = usesMonet(context);
        int stroke = Utilities.isDarkTheme(context) ? 0x33ffffff : 0x26000000;
        drawable.setStroke(monet ? 0 : Math.max(1, Utilities.dpToPx(1, context)),
                monet ? Color.TRANSPARENT : stroke);
    }

    static void applyPreview(View view) {
        if (view == null || !(view.getBackground() instanceof GradientDrawable)) return;
        GradientDrawable drawable = (GradientDrawable) view.getBackground().mutate();
        Context context = view.getContext();
        drawable.setColor(usesMonet(context) ? 0xf21c2636
                : ColorUtils.setAlphaComponent(Utilities.isDarkTheme(context)
                        ? 0xff262626 : Color.WHITE, 242));
    }
}

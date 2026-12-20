// SPDX-License-Identifier: Apache-2.0
package com.android.launcher3;

import android.app.WallpaperColors;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

import com.android.launcher3.util.WallpaperColorHints;

/** Shared paint for the real dock and its settings sample. Geometry belongs to the host. */
public final class HotseatBackground {
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mStrokeBounds = new RectF();
    private final Rect mBounds = new Rect();
    private boolean mGlass;
    private boolean mGradient;
    private boolean mDefaultFill;
    private boolean mDefaultRim;
    private int mFillAlpha;
    private int mStrokeAlpha;

    public HotseatBackground() {
        mStroke.setStyle(Paint.Style.STROKE);
    }

    public static float radius(Context context, Rect bounds, String shape) {
        float max = Math.min(bounds.width(), bounds.height()) / 2f;
        if (Hotseat.HOTSEAT_SHAPE_ROUNDED_SQUARE.equals(shape)) {
            return Math.min(max, context.getResources().getDimension(
                    R.dimen.hotseat_rounded_square_corner_radius));
        }
        return max;
    }

    public void update(Context context) {
        String mode = LauncherPrefs.HOTSEAT_COLOR_MODE.get(context);
        boolean contrast = LauncherPrefs.HOTSEAT_CONTRAST.get(context);
        boolean lightWallpaper = (WallpaperColorHints.get(context).getHints()
                & WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0;
        int fill = switch (mode) {
            case "monet" -> context.getColor(android.R.color.system_accent1_600);
            case "adaptive" -> lightWallpaper ? 0xff171b22 : 0xffe2e8f2;
            case "custom" -> LauncherPrefs.HOTSEAT_CUSTOM_COLOR.get(context);
            default -> context.getColor(R.color.appseat_color);
        };
        // Adjust the tint only. Both transparency sliders remain authoritative.
        fill |= 0xff000000;
        if (contrast) {
            int target = lightWallpaper ? Color.BLACK : Color.WHITE;
            double luminance = ColorUtils.calculateLuminance(fill);
            if (lightWallpaper ? luminance > .16 : luminance < .55) {
                fill = ColorUtils.blendARGB(fill, target, .32f);
            }
        }
        mGlass = LauncherPrefs.HOTSEAT_GLASS.get(context);
        mFill.setColor(fill);
        int opacity = Utilities.boundToRange(LauncherPrefs.HOTSEAT_OPACITY.get(context), 0, 100);
        mFillAlpha = Math.round(255f * opacity / 100f);
        mDefaultFill = "default".equals(mode) && !mGlass && !contrast && opacity == 40;

        String rim = LauncherPrefs.HOTSEAT_OUTLINE_MODE.get(context);
        int stroke = switch (rim) {
            case "monet" -> context.getColor(android.R.color.system_accent1_200);
            case "match" -> fill;
            case "custom" -> LauncherPrefs.HOTSEAT_OUTLINE_COLOR.get(context);
            default -> Color.WHITE;
        };
        mStroke.setColor(stroke | 0xff000000);
        int width = Utilities.boundToRange(LauncherPrefs.HOTSEAT_OUTLINE_WIDTH.get(context), 5, 30);
        mStroke.setStrokeWidth(context.getResources().getDisplayMetrics().density * width / 10f);
        int transparency = Utilities.boundToRange(
                LauncherPrefs.HOTSEAT_OUTLINE_TRANSPARENCY.get(context), 0, 100);
        mGradient = "gradient".equals(LauncherPrefs.HOTSEAT_OUTLINE_STYLE.get(context));
        boolean enabled = LauncherPrefs.HOTSEAT_OUTLINE.get(context);
        mDefaultRim = enabled && "default".equals(rim) && !mGradient && width == 10
                && transparency == 86;
        mStrokeAlpha = !enabled ? 0 : mDefaultRim ? 35 : Math.round(255f * (100 - transparency) / 100f);
        mBounds.setEmpty();
    }

    private void prepare(Rect bounds) {
        if (mBounds.equals(bounds)) return;
        mBounds.set(bounds);
        mStrokeBounds.set(bounds);
        float inset = mStroke.getStrokeWidth() / 2f;
        mStrokeBounds.inset(inset, inset);
        int fill = mFill.getColor() | 0xff000000;
        int stroke = mStroke.getColor() | 0xff000000;
        mFill.setShader(mGlass ? new LinearGradient(0, bounds.top, 0, bounds.bottom,
                new int[] {ColorUtils.blendARGB(fill, Color.WHITE, .24f), fill,
                        ColorUtils.blendARGB(fill, Color.BLACK, .20f)},
                new float[] {0f, .39f, 1f}, Shader.TileMode.CLAMP) : null);
        mStroke.setShader(mGradient ? new LinearGradient(bounds.left, bounds.top,
                bounds.right, bounds.bottom,
                new int[] {ColorUtils.blendARGB(stroke, Color.WHITE, .30f), stroke,
                        ColorUtils.blendARGB(stroke, Color.BLACK, .35f)},
                null, Shader.TileMode.CLAMP) : null);
    }

    public boolean useBlurRim() {
        return mDefaultRim;
    }

    public void draw(Canvas canvas, Rect bounds, float radius, float alpha, boolean tintOverride) {
        if (bounds.isEmpty()) return;
        prepare(bounds);
        if (mFillAlpha > 0 && !(tintOverride && mDefaultFill)) {
            mFill.setAlpha(Math.round(alpha * mFillAlpha));
            canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom,
                    radius, radius, mFill);
        }
        if (mStrokeAlpha > 0 && !(tintOverride && mDefaultRim)) {
            float r = Math.max(0f, radius - mStroke.getStrokeWidth() / 2f);
            mStroke.setAlpha(Math.round(alpha * mStrokeAlpha));
            canvas.drawRoundRect(mStrokeBounds, r, r, mStroke);
        }
    }
}

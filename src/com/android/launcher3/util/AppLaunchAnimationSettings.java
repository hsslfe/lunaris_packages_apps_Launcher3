package com.android.launcher3.util;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import com.android.launcher3.LauncherPrefs;

/** Immutable, per-transition values for the standard icon launch/return path. */
public final class AppLaunchAnimationSettings {
    public static final String PREFIX = "pref_animation_lab_";
    public static final String ENABLED = PREFIX + "enabled";
    public final int duration;
    public final int stiffness;
    public final float damping;
    public final float velocity;
    public final float morph;
    public final int radiusDp;
    public final float homeScale;
    public final float homeAlpha;
    public final int revealDelay;
    public final float bounce;
    private final String curve;
    private final int x1, y1, x2, y2;

    private AppLaunchAnimationSettings(int duration, int stiffness, int damping, int velocity,
            int morph, int radius, int scale, int alpha, int delay, int bounce,
            String curve, int x1, int y1, int x2, int y2) {
        this.duration = duration;
        this.stiffness = stiffness;
        this.damping = damping / 100f;
        this.velocity = velocity / 100f;
        this.morph = morph / 100f;
        radiusDp = radius;
        homeScale = scale / 100f;
        homeAlpha = alpha / 100f;
        revealDelay = delay;
        this.bounce = bounce / 100f;
        this.curve = curve;
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
    }

    /** Null means the original engine and constants must be used without alteration. */
    public static AppLaunchAnimationSettings read(Context context, boolean opening) {
        if (LauncherPrefs.COS_APP_ANIMATIONS.get(context) || !ValueAnimator.areAnimatorsEnabled()) {
            return null;
        }
        return readProfile(LauncherPrefs.getPrefs(context), opening);
    }

    static AppLaunchAnimationSettings readProfile(SharedPreferences prefs, boolean opening) {
        try {
            if (!prefs.getBoolean(ENABLED, false)) return null;
        } catch (ClassCastException e) {
            return null;
        }
        String key = PREFIX + (opening ? "open_" : "close_");
        String preset = string(prefs, key + "preset", "stock");
        if ("stock".equals(preset)) return null;
        switch (preset) {
            case "fluid":
                return new AppLaunchAnimationSettings(opening ? 450 : 500, 300, 90,
                        100, 100, 0, 90, 85, 0, 0, "emphasized", 20, 0, 20, 100);
            case "relaxed":
                return new AppLaunchAnimationSettings(opening ? 650 : 700, 230, 92,
                        80, 110, 0, 88, 85, 0, 0, "ease", 20, 0, 20, 100);
            case "snappy":
                return new AppLaunchAnimationSettings(opening ? 300 : 350, 420, 100,
                        100, 80, 0, 95, 90, 0, 0, "out", 20, 0, 20, 100);
            case "bouncy":
                return new AppLaunchAnimationSettings(opening ? 500 : 550, 300, 75,
                        100, 100, 0, 90, 85, 0, 10, "spring", 20, 0, 20, 100);
            case "custom":
                return new AppLaunchAnimationSettings(
                        number(prefs,key+"duration",opening ? 500 : 500,250,1000),
                        number(prefs,key+"stiffness",270,100,600),
                        number(prefs,key+"damping",90,65,100),
                        number(prefs,key+"velocity",100,0,150),
                        number(prefs,key+"morph",100,50,150),
                        number(prefs,key+"radius",0,0,32),
                        number(prefs,key+"scale",85,80,100),
                        number(prefs,key+"alpha",85,50,100),
                        number(prefs,key+"delay",0,0,100),
                        number(prefs,key+"bounce",0,0,15),
                        string(prefs,key+"curve","stock"),
                        number(prefs,key+"x1",20,0,100),
                        number(prefs,key+"y1",0,0,100),
                        number(prefs,key+"x2",20,0,100),
                        number(prefs,key+"y2",100,0,100));
            default:
                return null;
        }
    }

    private static String string(SharedPreferences prefs, String key, String def) {
        try {
            String value = prefs.getString(key, def);
            return value == null ? def : value;
        } catch (ClassCastException e) {
            return def;
        }
    }

    private static int number(SharedPreferences prefs, String key, int def, int min, int max) {
        try {
            return Math.max(min, Math.min(max, prefs.getInt(key, def)));
        } catch (ClassCastException e) {
            return def;
        }
    }

    /** Bounded geometry curve; the real closing rectangle spring stays physics-driven. */
    public Interpolator curve(Interpolator stock) {
        switch (curve) {
            case "emphasized": return new PathInterpolator(.2f, 0f, 0f, 1f);
            case "out": return new PathInterpolator(0f, 0f, .2f, 1f);
            case "ease": return new PathInterpolator(.4f, 0f, .2f, 1f);
            case "linear": return input -> input;
            case "bezier":
                return new PathInterpolator(x1 / 100f, y1 / 100f, x2 / 100f, y2 / 100f);
            case "spring":
                // Sample once when creating the transition. Monotonic bounded geometry
                // prevents negative crops and preserves exact initial/final window bounds.
                Path path = new Path();
                path.moveTo(0f, 0f);
                double w = Math.sqrt(stiffness) * duration / 1000d;
                double z = Math.min(.999, damping);
                double wd = w * Math.sqrt(1 - z * z);
                double b = (z * w - velocity) / Math.max(.001, wd);
                float last = 0f;
                double end = response(1d, w, z, wd, b);
                for (int i = 1; i < 100; i++) {
                    float t = i / 100f;
                    last = Math.max(last, clamp((float) (response(t, w, z, wd, b)
                            / Math.max(.1, end))));
                    path.lineTo(t, last);
                }
                path.lineTo(1f, 1f);
                return new PathInterpolator(path);
            default: return stock;
        }
    }

    private static double response(double t, double w, double z, double wd, double b) {
        return 1 - Math.exp(-z * w * t) * (Math.cos(wd * t) + b * Math.sin(wd * t));
    }

    /** A small bounded overshoot of home pushback, never of the app surface crop. */
    public Interpolator openingHomeCurve(Interpolator stock) {
        Interpolator motion = curve(stock);
        if (bounce == 0f) return motion;
        return input -> {
            float t = clamp(input);
            if (t == 0f || t == 1f) return t;
            float bump = t <= .55f ? 0f
                    : (float) Math.sin(Math.PI * (t - .55f) / .45f);
            return Math.min(1f + bounce, motion.getInterpolation(t) + bounce * bump);
        };
    }

    public float closeShapeProgress(float threshold) {
        return (float) Math.pow(clamp(threshold), 1f / morph);
    }

    /** Keep the true start/end radii; add rounding only while the window is moving. */
    public float radius(float original, float progress, float density) {
        float t = clamp(progress);
        return Math.max(0f, original + radiusDp * density * 4f * t * (1f - t));
    }

    public float closeMorphProgress(float progress) {
        // Faster/slower crossfade while retaining the original endpoints.
        return (float) Math.pow(clamp(progress), morph);
    }

    public float springStiffness() {
        float factor = 500f / duration;
        return Math.max(80f, Math.min(1800f, stiffness * factor * factor));
    }

    public float springDamping() {
        return Math.max(.65f, damping - bounce);
    }

    public static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}

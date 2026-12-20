// SPDX-License-Identifier: Apache-2.0
package com.android.launcher3.settings.preferences;

import android.content.Context;
import android.util.AttributeSet;

import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;

/** The UI exposes transparency, but existing profiles store background opacity. */
public final class HotseatSliderPreference extends CustomSeekBarPreference {
    public HotseatSliderPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    private boolean isOpacity() {
        return LauncherPrefs.HOTSEAT_OPACITY.getSharedPrefKey().equals(getKey());
    }

    @Override
    protected void onSetInitialValue(boolean restoreValue, Object defaultValue) {
        if (isOpacity()) {
            mValue = 100 - getPersistedInt(100 - mValue);
        } else {
            super.onSetInitialValue(restoreValue, defaultValue);
        }
    }

    @Override
    protected boolean persistInt(int value) {
        return super.persistInt(isOpacity() ? 100 - value : value);
    }

    @Override
    public String formatValue(int value) {
        if (LauncherPrefs.HOTSEAT_OUTLINE_WIDTH.getSharedPrefKey().equals(getKey())) {
            return getContext().getString(R.string.hotseat_outline_width_dp, value / 10f);
        }
        if (isOpacity() || LauncherPrefs.HOTSEAT_OUTLINE_TRANSPARENCY.getSharedPrefKey()
                .equals(getKey())) {
            return value + "%";
        }
        return super.formatValue(value);
    }
}

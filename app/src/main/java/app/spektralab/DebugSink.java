// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektralab;

import android.util.Log;

/**
 * Lightweight Logcat bridge for {@link SelfHeal} inside SpektraCam.
 */
public final class DebugSink {
    private static final String TAG = "SpektraCamEngine";

    private DebugSink() {}

    public static void text(String category, String message) {
        Log.d(TAG, "[" + category + "] " + message);
    }

    public static void textNow(String category, String message) {
        Log.w(TAG, "[" + category + "] " + message);
    }
}

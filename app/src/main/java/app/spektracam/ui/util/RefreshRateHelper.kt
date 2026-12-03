// SpektraCam - Cross-OEM High Refresh Rate Window Helper (120Hz / 144Hz)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.ui.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Display
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Unlocks the display's peak native refresh rate (90Hz / 120Hz / 144Hz) on both
 * Activity windows AND Material3 ModalBottomSheet / Dialog windows across ColorOS,
 * HyperOS, OriginOS, OneUI, MagicOS, and Pixel.
 */
object RefreshRateHelper {

    @Suppress("DEPRECATION")
    fun applyHighRefreshRateToWindow(window: Window?) {
        if (window == null) return
        runCatching {
            val disp: Display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.context.display ?: window.windowManager?.defaultDisplay
            } else {
                window.windowManager?.defaultDisplay
            } ?: return

            val curMode = disp.mode
            val bestMode = disp.supportedModes
                .filter { it.physicalWidth == curMode.physicalWidth && it.physicalHeight == curMode.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?: disp.supportedModes.maxByOrNull { it.refreshRate }
                ?: curMode

            val lp = window.attributes
            var changed = false
            if (lp.preferredDisplayModeId != bestMode.modeId) {
                lp.preferredDisplayModeId = bestMode.modeId
                changed = true
            }
            if (lp.preferredRefreshRate != bestMode.refreshRate) {
                lp.preferredRefreshRate = bestMode.refreshRate
                changed = true
            }
            if (changed) {
                window.attributes = lp
            }

            // Android 15+ (API 35): hint peak frame rate on the root DecorView so Compose animations stay 120Hz
            if (Build.VERSION.SDK_INT >= 35) {
                runCatching {
                    val m = android.view.View::class.java.getMethod(
                        "setRequestedFrameRate",
                        Float::class.javaPrimitiveType
                    )
                    m.invoke(window.decorView, bestMode.refreshRate)
                }
            }
        }
    }

    private tailrec fun findActivity(context: Context?): Activity? = when (context) {
        is Activity -> context
        is ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    fun resolveWindowForView(view: android.view.View): Window? {
        val dialogWin = (view.parent as? DialogWindowProvider)?.window
        if (dialogWin != null) return dialogWin
        return findActivity(view.context)?.window
    }
}

/**
 * Call inside any ModalBottomSheet, Dialog, or full-screen overlay to guarantee its Window
 * requests native 120Hz/144Hz instead of falling back to 60Hz on OEM ROMs.
 */
@Composable
fun UnlockHighRefreshRateForCurrentWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val win = RefreshRateHelper.resolveWindowForView(view)
        RefreshRateHelper.applyHighRefreshRateToWindow(win)
        onDispose { }
    }
}

// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.spektracam.util.AppLogger

/**
 * Ultra-lightweight, zero-Compose, zero-GL, zero-Camera crash recovery screen running
 * in its own isolated `:crash` process.
 * Even if a customer's phone crashes immediately upon opening SpektraCam, this screen
 * opens reliably so they can 1-tap share or copy the diagnostic log back to the developer.
 */
class CrashReportActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val summary = intent.getStringExtra(EXTRA_CRASH_SUMMARY) ?: "Uncaught exception occurred"
        val reportText = runCatching { AppLogger.buildFullDiagnosticReport(this) }
            .getOrDefault(summary)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D0D10"))
            setPadding(44, 110, 44, 60)
        }

        val title = TextView(this).apply {
            text = "TRED ran into an error"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Device model and error logs were collected automatically. Tap “Share Logs” or “Copy Logs” below and send them to the developer for a quick fix."
            setTextColor(Color.parseColor("#B0B4BC"))
            textSize = 13f
            setPadding(0, 14, 0, 28)
        }
        root.addView(subtitle)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val shareBtn = Button(this).apply {
            text = "Share Log File"
            setBackgroundColor(Color.parseColor("#F2B705"))
            setTextColor(Color.BLACK)
            setOnClickListener {
                val ok = AppLogger.shareLogReport(this@CrashReportActivity)
                if (!ok) {
                    AppLogger.copyLogReportToClipboard(this@CrashReportActivity)
                    Toast.makeText(this@CrashReportActivity, "Switched to copying all logs to clipboard", Toast.LENGTH_LONG).show()
                }
            }
        }

        val copyBtn = Button(this).apply {
            text = "Copy Logs"
            setBackgroundColor(Color.parseColor("#25272E"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val ok = AppLogger.copyLogReportToClipboard(this@CrashReportActivity)
                Toast.makeText(
                    this@CrashReportActivity,
                    if (ok) "Full diagnostic log copied — you can paste and send it" else "Copy failed",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val restartBtn = Button(this).apply {
            text = "Reopen"
            setBackgroundColor(Color.parseColor("#25272E"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val i = Intent(this@CrashReportActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(i)
                finish()
            }
        }

        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(8, 0, 8, 0)
        }
        btnRow.addView(shareBtn, lp)
        btnRow.addView(copyBtn, lp)
        btnRow.addView(restartBtn, lp)
        root.addView(btnRow)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#16171C"))
            setPadding(24, 24, 24, 24)
        }
        val logView = TextView(this).apply {
            text = reportText.takeLast(16000)
            setTextColor(Color.parseColor("#D5D9E0"))
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        scroll.addView(logView)
        val scrollLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply { topMargin = 28 }
        root.addView(scroll, scrollLp)

        setContentView(root)
    }

    companion object {
        const val EXTRA_CRASH_SUMMARY = "extra_crash_summary"
    }
}

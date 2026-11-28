// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam

import android.app.ActivityManager
import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Process
import app.spektracam.data.PresetRepository
import app.spektracam.develop.DevelopQueue
import app.spektracam.engine.DualEngineManager
import app.spektracam.engine.LutBaker
import app.spektracam.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SpektraCamApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var engineManager: DualEngineManager
        private set
    lateinit var lutBaker: LutBaker
        private set
    lateinit var developQueue: DevelopQueue
        private set
    lateinit var presetRepository: PresetRepository
        private set

    override fun onCreate() {
        super.onCreate()
        // Never initialize camera/Vulkan engines inside the isolated :crash reporter process
        if (currentProcessName().endsWith(":crash")) return

        AppLogger.init(this)

        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                AppLogger.recordCrash(this, t.name, e)
                val crashIntent = Intent(this, CrashReportActivity::class.java).apply {
                    putExtra(
                        CrashReportActivity.EXTRA_CRASH_SUMMARY,
                        "${e.javaClass.simpleName}: ${e.message}"
                    )
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(crashIntent)
                Thread.sleep(250L)
            }
            try {
                Process.killProcess(Process.myPid())
            } catch (_: Throwable) {
                prevHandler?.uncaughtException(t, e)
            }
        }

        engineManager = DualEngineManager(this)
        lutBaker = LutBaker(this, engineManager)
        developQueue = DevelopQueue(this, engineManager, lutBaker, appScope)
        presetRepository = PresetRepository(this)

        appScope.launch {
            engineManager.ensureInitialized()
        }
    }

    private fun currentProcessName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return getProcessName() ?: ""
        }
        return runCatching {
            val pid = Process.myPid()
            val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            am.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName ?: ""
        }.getOrDefault("")
    }
}

package com.jd.app.monitor

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.util.Log
import androidx.test.runner.AndroidJUnitRunner
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.internal.GeneratedComponentManagerHolder
import java.util.concurrent.CountDownLatch

class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, name: String?, context: Context?): Application {
        return super.newApplication(cl, HiltTestApplication::class.java.name, context)
    }

    /**
     * A push that comes during a run would start [MonitorMessagingService] inside the test process, where no test has
     * built the Hilt component, and crash the run (ISSUE-NOV12.3-O90). The service is off for the run's length.
     * An androidTest manifest cannot remove it: that manifest goes into the test APK, the service lives in the app APK.
     * Android starts no service before this call, so no push slips in first.
     */
    override fun onCreate(arguments: Bundle?) {
        setMessagingService(PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        pinEnglish()
        super.onCreate(arguments)
    }

    private var localesBefore: LocaleList? = null

    /**
     * The tests check the English texts; a phone in another language would show its translation (ISSUE-NOV25.22-O152).
     * The Monitor's own language is English for the run and set back in [finish]; a killed run leaves it English.
     */
    private fun pinEnglish() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val manager = targetContext.getSystemService(LocaleManager::class.java)
        localesBefore = manager.applicationLocales
        manager.applicationLocales = LocaleList.forLanguageTags("en")
    }

    private fun restoreLocales() {
        val before = localesBefore ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            targetContext.getSystemService(LocaleManager::class.java).applicationLocales = before
        }
    }

    /**
     * The installed Monitor's WorkManager job (trail pruning, every 15 min) can fall due during a run; Android then starts
     * its job service in the test process, whose [HiltTestApplication] sets up no WorkManager, and the run crashes
     * (ISSUE-DEC13.5-O237). A test WorkManager, with its own empty database, ends such a job harmlessly; the Monitor
     * schedules its job again at its next start. A test that needs its own WorkManager still sets one up.
     */
    override fun callApplicationOnCreate(app: Application) {
        super.callApplicationOnCreate(app)
        WorkManagerTestInitHelper.initializeTestWorkManager(app, Configuration.Builder().build())
    }

    /**
     * The installed Monitor's live alarm (its notification's full-screen intent, or the alarm engine) or the launcher can
     * start one of its Hilt screens during a run; with no test having built the Hilt component it would crash the run
     * (ISSUE-DEC17.4-O250). Such a start gets [UnrequestedScreen], which closes at once. Nothing is changed on the phone,
     * so a killed run leaves the real alarm screen working; a test's own start, with its component built, is untouched.
     */
    override fun newActivity(cl: ClassLoader, className: String, intent: Intent?): Activity {
        val isHiltScreen = runCatching { GeneratedComponentManagerHolder::class.java.isAssignableFrom(cl.loadClass(className)) }.getOrDefault(false)
        if (isHiltScreen && !hasTestComponent()) {
            Log.w(TAG, "$className started with no test's Hilt component: closed")
            return super.newActivity(cl, UnrequestedScreen::class.java.name, intent)
        }
        return super.newActivity(cl, className, intent)
    }

    private fun hasTestComponent(): Boolean {
        val app = targetContext.applicationContext as? HiltTestApplication ?: return true
        return try {
            app.generatedComponent()
            true
        } catch (_: IllegalStateException) {
            false
        }
    }

    /** Back to the manifest's state (on), so the installed Monitor receives pushes again after the run. */
    override fun finish(resultCode: Int, results: Bundle?) {
        setMessagingService(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        restoreLocales()
        super.finish(resultCode, results)
    }

    private fun setMessagingService(state: Int) {
        val app = targetContext
        app.packageManager.setComponentEnabledSetting(
            ComponentName(app, MonitorMessagingService::class.java), state, PackageManager.DONT_KILL_APP
        )
    }

    private companion object {
        const val TAG = "HiltTestRunner"
    }
}

/** Stands in for a Hilt screen no test asked for (ISSUE-DEC17.4-O250): closes at once, so the run goes on. */
class UnrequestedScreen : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
        created.countDown()
    }

    companion object {
        /** Counted down at each start; for the runner's own test. */
        @Volatile var created = CountDownLatch(1)
    }
}

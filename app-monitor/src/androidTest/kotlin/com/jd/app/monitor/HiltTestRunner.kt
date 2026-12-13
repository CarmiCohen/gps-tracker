package com.jd.app.monitor

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.android.testing.HiltTestApplication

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
        super.onCreate(arguments)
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

    /** Back to the manifest's state (on), so the installed Monitor receives pushes again after the run. */
    override fun finish(resultCode: Int, results: Bundle?) {
        setMessagingService(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        super.finish(resultCode, results)
    }

    private fun setMessagingService(state: Int) {
        val app = targetContext
        app.packageManager.setComponentEnabledSetting(
            ComponentName(app, MonitorMessagingService::class.java), state, PackageManager.DONT_KILL_APP
        )
    }
}

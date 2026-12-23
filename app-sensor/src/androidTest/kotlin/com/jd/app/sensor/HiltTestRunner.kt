package com.jd.app.sensor

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, name: String?, context: Context?): Application {
        return super.newApplication(cl, HiltTestApplication::class.java.name, context)
    }

    override fun onCreate(arguments: Bundle?) {
        pinEnglish()
        super.onCreate(arguments)
    }

    private var localesBefore: LocaleList? = null

    /**
     * The tests check the English texts; the Sensor in Hebrew would show its translation (ISSUE-DEC23.2-O272). The
     * Sensor's own language is English for the run and set back in [finish]; a killed run leaves it English.
     */
    private fun pinEnglish() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val manager = targetContext.getSystemService(LocaleManager::class.java)
        localesBefore = manager.applicationLocales
        manager.applicationLocales = LocaleList.forLanguageTags("en")
    }

    override fun finish(resultCode: Int, results: Bundle?) {
        val before = localesBefore
        if (before != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            targetContext.getSystemService(LocaleManager::class.java).applicationLocales = before
        }
        super.finish(resultCode, results)
    }
}

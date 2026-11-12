package no.mummi.samling

import android.app.Application
import android.app.Instrumentation
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/**
 * Runs instrumented tests with a plain [Application] instead of MummiApplication, so a test run never starts
 * the app's own side effects (Firestore sync, automatic backup, update check, photo sweep).
 */
class TestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, className: String?, context: Context?): Application =
        Instrumentation.newApplication(Application::class.java, context)
}

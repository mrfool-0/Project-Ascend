package com.ascend.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.*
import com.ascend.app.cloud.ProgressWorker
import com.ascend.app.focus.FocusControl
import com.ascend.app.focus.FocusService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun focusServiceHasNoScreenReadingCapability() {
        val name = ComponentName(context, FocusService::class.java)
        val service = context.packageManager.getServiceInfo(name, PackageManager.GET_META_DATA)
        assertEquals(android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE, service.permission)
        val info = context.getSystemService(AccessibilityManager::class.java).installedAccessibilityServiceList
            .first { it.resolveInfo.serviceInfo.name == name.className }
        assertEquals(0, info.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT)
        assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, info.eventTypes)
    }

    @Test fun essentialAppsAreNotBlockable() {
        val reserved = setOf(context.packageName, "com.android.settings", "com.android.systemui", "com.android.phone")
        for (pkg in reserved) assertFalse(FocusControl.safe(context, pkg))
        val displayed = FocusControl.apps(context)
        assertTrue(displayed.none { it.id in reserved })
        assertEquals(displayed.size, displayed.distinctBy { it.id }.size)
    }

    @Test fun backupRequiresConnectivityBeforeExecution() {
        val manager = WorkManager.getInstance(context)
        val reconnectProbe = InstrumentationRegistry.getArguments().getString("probeReconnect") == "true"
        if (reconnectProbe) {
            val app = context.applicationContext as AscendApplication
            check(runBlocking { app.repository.dashboard(java.time.LocalDate.now()).first().profile?.googleAccountEmail == null }) {
                "Use an isolated offline test profile for the connectivity probe."
            }
        }
        val job = if (reconnectProbe) ProgressWorker.request() else ProgressWorker.request(delaySeconds = 86_400)
        // Inspect the actual enqueued request during its initial delay. Keep the production queue untouched.
        val name = "qa-" + job.id
        try {
            manager.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, job).result.get()
            val info = requireNotNull(manager.getWorkInfoById(job.id).get())
            assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
            assertEquals(WorkInfo.State.ENQUEUED, info.state)
            if (reconnectProbe) {
                // Start offline, then restore connectivity externally. The test never changes device settings.
                Thread.sleep(5_000)
                assertEquals(WorkInfo.State.ENQUEUED, manager.getWorkInfoById(job.id).get()?.state)
                val end = android.os.SystemClock.elapsedRealtime() + 60_000L
                while (android.os.SystemClock.elapsedRealtime() < end && manager.getWorkInfoById(job.id).get()?.state == WorkInfo.State.ENQUEUED)
                    Thread.sleep(250)
                assertEquals(WorkInfo.State.SUCCEEDED, manager.getWorkInfoByIdFlow(job.id)
                    .let { flow -> runBlocking { kotlinx.coroutines.withTimeout(5_000) { flow.first { it?.state?.isFinished == true } } } }?.state)
            } else assertEquals(86_400_000L, info.initialDelayMillis)
        } finally {
            manager.cancelUniqueWork(name).result.get()
        }
    }
}

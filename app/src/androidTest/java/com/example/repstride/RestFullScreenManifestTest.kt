package com.example.repstride
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class RestFullScreenManifestTest {
    @Test fun privateAlertActivityAndPermissions() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val info = c.packageManager.getActivityInfo(ComponentName(c, RestCompleteActivity::class.java), 0)
        assertFalse(info.exported); assertTrue(info.enabled)
        val permissions = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        assertTrue("android.permission.USE_FULL_SCREEN_INTENT" in permissions)
        assertTrue("android.permission.SYSTEM_ALERT_WINDOW" in permissions)
    }
}

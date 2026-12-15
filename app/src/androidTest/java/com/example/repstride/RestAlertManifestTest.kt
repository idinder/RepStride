package com.example.repstride

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RestAlertManifestTest {
    @Suppress("DEPRECATION")
    @Test fun receiverIsPrivateAndPermissionsAreDeclared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val receiver = context.packageManager.getReceiverInfo(ComponentName(context, RestAlarmReceiver::class.java), 0)
        assertFalse(receiver.exported)
        assertTrue(receiver.enabled)
        val permissions = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        assertTrue("android.permission.POST_NOTIFICATIONS" in permissions)
        assertTrue("android.permission.SCHEDULE_EXACT_ALARM" in permissions)
        assertTrue("android.permission.VIBRATE" in permissions)
    }
}

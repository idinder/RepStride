package com.example.repstride

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncStatusPolicyTest {
    @Test fun unknown() {
        val status = SyncStatusPolicy.evaluate(false, true, 0L, null, SyncStatusPolicy.Work.IDLE)
        assertEquals("No completed cloud sync yet", status.headline)
        assertEquals(true, status.warnBeforeSignOut)
    }
    @Test fun unconfirmed() {
        val status = SyncStatusPolicy.evaluate(true, false, 0L, null, SyncStatusPolicy.Work.IDLE)
        assertEquals("No completed cloud sync yet", status.headline)
        assertEquals(true, status.warnBeforeSignOut)
    }
    @Test fun pending() {
        val status = SyncStatusPolicy.evaluate(true, true, 100L, null, SyncStatusPolicy.Work.IDLE)
        assertEquals("Local changes pending sync", status.headline)
        assertEquals(true, status.warnBeforeSignOut)
    }
    @Test fun confirmed() {
        val status = SyncStatusPolicy.evaluate(true, false, 100L, null, SyncStatusPolicy.Work.IDLE)
        assertEquals("Local changes confirmed at last completed sync", status.headline)
        assertEquals(false, status.warnBeforeSignOut)
    }
    @Test fun running() {
        val status = SyncStatusPolicy.evaluate(true, false, 100L, null, SyncStatusPolicy.Work.RUNNING)
        assertEquals("Synchronising…", status.headline)
        assertEquals(true, status.warnBeforeSignOut)
    }
    @Test fun queued_pending() {
        val status = SyncStatusPolicy.evaluate(true, true, 100L, null, SyncStatusPolicy.Work.QUEUED)
        assertEquals("Sync queued — waiting for network or Android scheduling", status.headline)
        assertEquals(true, status.warnBeforeSignOut)
    }
    @Test fun queued_refresh() {
        val status = SyncStatusPolicy.evaluate(true, false, 100L, null, SyncStatusPolicy.Work.QUEUED)
        assertEquals("Sync queued — waiting for network or Android scheduling", status.headline)
        assertEquals(false, status.warnBeforeSignOut)
    }
    @Test fun error() {
        val status = SyncStatusPolicy.evaluate(true, false, 100L, "Denied", SyncStatusPolicy.Work.IDLE)
        assertEquals("Sync needs attention", status.headline)
        assertEquals(true, status.warnBeforeSignOut)
    }
    @Test fun retry() {
        val status = SyncStatusPolicy.evaluate(true, true, 100L, "Temporary", SyncStatusPolicy.Work.QUEUED)
        assertEquals("Sync retry queued", status.headline)
        assertEquals(true, status.warnBeforeSignOut)
    }
    @Test fun running_error() {
        val status = SyncStatusPolicy.evaluate(true, true, 100L, "Temporary", SyncStatusPolicy.Work.RUNNING)
        assertEquals("Synchronising…", status.headline)
        assertEquals(true, status.warnBeforeSignOut)
    }
}

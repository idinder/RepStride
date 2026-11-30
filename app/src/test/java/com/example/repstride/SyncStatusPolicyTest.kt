package com.example.repstride

import org.junit.Assert
import org.junit.Test

class SyncStatusPolicyTest {
    @Test
    fun unknown() {
        val status = SyncStatusPolicy.evaluate(false, true, 0L, null, SyncStatusPolicy.Work.IDLE)
        Assert.assertEquals("No completed cloud sync yet", status.headline)
        Assert.assertEquals(true, status.warnBeforeSignOut)
    }
    @Test
    fun unconfirmed() {
        val status = SyncStatusPolicy.evaluate(true, false, 0L, null, SyncStatusPolicy.Work.IDLE)
        Assert.assertEquals("No completed cloud sync yet", status.headline)
        Assert.assertEquals(true, status.warnBeforeSignOut)
    }
    @Test
    fun pending() {
        val status = SyncStatusPolicy.evaluate(true, true, 100L, null, SyncStatusPolicy.Work.IDLE)
        Assert.assertEquals("Local changes pending sync", status.headline)
        Assert.assertEquals(true, status.warnBeforeSignOut)
    }
    @Test
    fun confirmed() {
        val status = SyncStatusPolicy.evaluate(true, false, 100L, null, SyncStatusPolicy.Work.IDLE)
        Assert.assertEquals("Local changes confirmed at last completed sync", status.headline)
        Assert.assertEquals(false, status.warnBeforeSignOut)
    }
    @Test
    fun running() {
        val status = SyncStatusPolicy.evaluate(true, false, 100L, null, SyncStatusPolicy.Work.RUNNING)
        Assert.assertEquals("Synchronising…", status.headline)
        Assert.assertEquals(true, status.warnBeforeSignOut)
    }
    @Test
    fun queued_pending() {
        val status = SyncStatusPolicy.evaluate(true, true, 100L, null, SyncStatusPolicy.Work.QUEUED)
        Assert.assertEquals(
            "Sync queued — waiting for network or Android scheduling",
            status.headline
        )
        Assert.assertEquals(true, status.warnBeforeSignOut)
    }
    @Test
    fun queued_refresh() {
        val status = SyncStatusPolicy.evaluate(true, false, 100L, null, SyncStatusPolicy.Work.QUEUED)
        Assert.assertEquals(
            "Sync queued — waiting for network or Android scheduling",
            status.headline
        )
        Assert.assertEquals(false, status.warnBeforeSignOut)
    }
    @Test
    fun error() {
        val status = SyncStatusPolicy.evaluate(true, false, 100L, "Denied", SyncStatusPolicy.Work.IDLE)
        Assert.assertEquals("Sync needs attention", status.headline)
        Assert.assertEquals(true, status.warnBeforeSignOut)
    }
    @Test
    fun retry() {
        val status = SyncStatusPolicy.evaluate(true, true, 100L, "Temporary", SyncStatusPolicy.Work.QUEUED)
        Assert.assertEquals("Sync retry queued", status.headline)
        Assert.assertEquals(true, status.warnBeforeSignOut)
    }
    @Test
    fun running_error() {
        val status = SyncStatusPolicy.evaluate(true, true, 100L, "Temporary", SyncStatusPolicy.Work.RUNNING)
        Assert.assertEquals("Synchronising…", status.headline)
        Assert.assertEquals(true, status.warnBeforeSignOut)
    }
}
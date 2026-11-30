package com.example.repstride

/** Pure presentation policy; a revision is not a count of pending activities. */
object SyncStatusPolicy {
    enum class Work { IDLE, QUEUED, RUNNING }
    data class Status(val headline: String, val warnBeforeSignOut: Boolean)

    fun evaluate(known: Boolean, pending: Boolean, lastSuccess: Long, error: String?, work: Work): Status {
        val confirmed = known && !pending && lastSuccess > 0 && error == null
        val headline = when {
            work == Work.RUNNING -> "Synchronising…"
            error != null && work == Work.QUEUED -> "Sync retry queued"
            error != null -> "Sync needs attention"
            work == Work.QUEUED -> "Sync queued — waiting for network or Android scheduling"
            !known || lastSuccess <= 0L -> "No completed cloud sync yet"
            pending -> "Local changes pending sync"
            else -> "Local changes confirmed at last completed sync"
        }
        return Status(headline, !confirmed || work == Work.RUNNING)
    }
}

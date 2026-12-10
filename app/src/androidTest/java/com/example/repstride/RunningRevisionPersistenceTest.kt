package com.example.repstride.com.example.repstride

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.repstride.ActivityRecord
import com.example.repstride.ActivityRecordCodec
import com.example.repstride.ActivityRevisionConflict
import com.example.repstride.CloudActivity
import com.example.repstride.CloudLocalStore
import com.example.repstride.ExerciseInput
import com.example.repstride.FitnessCalculator
import com.example.repstride.HistoryFilter
import com.example.repstride.HistoryRange
import com.example.repstride.HistoryReader
import com.example.repstride.HistorySort
import com.example.repstride.RepStrideDatabase
import com.example.repstride.RunInput
import com.example.repstride.RunRevision
import com.example.repstride.RunningCalculator
import com.example.repstride.SyncJournal
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RunningRevisionPersistenceTest {
    private lateinit var db: RepStrideDatabase
    @Before
    fun setup() { db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, RepStrideDatabase::class.java).build() }
    @After
    fun cleanup() { db.close() }
    private fun run(id: String = "run-1", t: Long = 1000L, distance: Int = 420, duration: Int = 1980): ActivityRecord =
        ActivityRecord(
            id,
            t,
            run = RunningCalculator.analyze(
                RunInput(
                    "Easy run",
                    distance,
                    duration / 60,
                    duration % 60,
                    null,
                    avgHr = 152,
                    rpe = 8
                )
            )
        )
    private fun result(r: ActivityRecord, distance: Int) = RunningCalculator.analyze(requireNotNull(r.run).input.copy(distanceCentiKm=distance))
    private suspend fun current(store: CloudLocalStore) = CloudLocalStore.decode(store.snapshot().first.single())
    @Test
    fun legacyAndEditedCloudEnvelopesRoundTrip() {
        val original=run(); val edited= RunRevision.edit(original,result(original,450),2000L)
        Assert.assertTrue(original.revisionTrail.isEmpty()); Assert.assertEquals(
            2,
            edited.revisionTrail.size
        )
        Assert.assertEquals(
            original,
            ActivityRecordCodec.decode(ActivityRecordCodec.encode(original))
        )
        Assert.assertEquals(
            edited,
            ActivityRecordCodec.decode(JSONObject(ActivityRecordCodec.encode(edited).toString()))
        )
        Assert.assertFalse(
            CloudActivity(original.id, original).fields().containsKey("revisionTrail")
        )
        val envelope= CloudActivity(edited.id, edited)
        Assert.assertEquals(envelope, CloudActivity.parse(edited.id, envelope.fields()))
        try { CloudActivity.parse(edited.id,envelope.fields()-"revisionTrail"); Assert.fail("Expected missing revision rejection")
        } catch(_: IllegalArgumentException) { }
    }
    @Test
    fun editRetainsIdAndUpdatesTimestampAtomically() = runBlocking {
        val store = CloudLocalStore(db, "uid:a");
        val original = run(); store.save(original)
        val initial = SyncJournal(db, "uid:a").begin()
        val edited = store.edit(original, result(original, 450), 2000L)
        Assert.assertEquals(original.id, edited.id); Assert.assertEquals(
        2000L,
        current(store).timestamp
    )
        Assert.assertEquals(450, current(store).run!!.input.distanceCentiKm)
        Assert.assertEquals(edited, current(store)); Assert.assertEquals(
        initial + 1,
        SyncJournal(db, "uid:a").begin()
    )
        val unchanged = store.edit(edited, edited.run!!, edited.timestamp)
        Assert.assertEquals(edited, unchanged); Assert.assertEquals(
        initial + 1,
        SyncJournal(db, "uid:a").begin()
    )
    }
    @Test
    fun offlineMultipleEditsDoNotRegressOnOldDownload() = runBlocking {
        val local = CloudLocalStore(db, "uid:a");
        val original = run(); local.save(original)
        val first = local.edit(original, result(original, 450), 1000L)
        val second = local.edit(first, result(first, 470), 1000L)
        Assert.assertEquals(3, second.revisionTrail.size)
        Assert.assertEquals(
            0,
            local.merge(
                listOf(
                    CloudActivity(original.id, original),
                    CloudActivity(first.id, first)
                )
            )
        )
        Assert.assertEquals(second, current(local))
        val receiver = CloudLocalStore(db, "uid:b"); receiver.save(original)
        Assert.assertEquals(1, receiver.merge(listOf(CloudActivity(second.id, second))))
        Assert.assertEquals(second, current(receiver)); Assert.assertEquals(
        0,
        receiver.merge(listOf(CloudActivity(second.id, second)))
    )
    }
    @Test
    fun divergentEditDoesNotOverwriteEitherVersion() = runBlocking {
        val store = CloudLocalStore(db, "uid:a");
        val base = run(); store.save(base)
        val local = store.edit(base, result(base, 450), 1000L)
        val remote = RunRevision.edit(base, result(base, 500), 1000L)
        try {
            store.merge(
                listOf(
                    CloudActivity(
                        remote.id,
                        remote
                    )
                )
            ); Assert.fail("Expected revision conflict")
        } catch (_: ActivityRevisionConflict) {
        }
        Assert.assertEquals(local, current(store)); Assert.assertEquals(
        500,
        remote.run!!.input.distanceCentiKm
    )
    }
    @Test
    fun staleEditorCannotReplaceNewerRecord() = runBlocking {
        val store = CloudLocalStore(db, "uid:a");
        val base = run(); store.save(base)
        val latest = store.edit(base, result(base, 450), 1000L)
        try {
            store.edit(
                base,
                result(base, 490),
                1000L
            ); Assert.fail("Expected stale editor rejection")
        } catch (_: IllegalStateException) {
        }
        Assert.assertEquals(latest, current(store))
    }
    @Test
    fun tombstoneWinsOverOfflineEditAndPreventsResurrection() = runBlocking {
        val store = CloudLocalStore(db, "uid:a");
        val original = run(); store.save(original)
        val edited = store.edit(original, result(original, 450), 1000L)
        store.merge(listOf(CloudActivity(original.id, null)))
        Assert.assertTrue(store.snapshot().first.isEmpty()); Assert.assertEquals(
        original.id,
        store.snapshot().second.single().recordId
    )
        Assert.assertEquals(0, store.merge(listOf(CloudActivity(edited.id, edited))))
        try {
            store.edit(
                edited,
                result(edited, 500),
                1000L
            ); Assert.fail("Expected deleted editor rejection")
        } catch (_: IllegalStateException) {
        }
        Assert.assertTrue(store.snapshot().first.isEmpty())
    }
    @Test
    fun localDeletionWinsOverNewerRemoteRevision() = runBlocking {
        val store = CloudLocalStore(db, "uid:a");
        val base = run(); store.save(base); store.delete(base.id)
        val remote = RunRevision.edit(base, result(base, 490), 1000L)
        Assert.assertEquals(0, store.merge(listOf(CloudActivity(remote.id, remote))))
        Assert.assertTrue(store.snapshot().first.isEmpty())
    }
    @Test
    fun editIsOwnerScopedAndStrengthRecordsRemainImmutable() = runBlocking {
        val a = CloudLocalStore(db, "uid:a");
        val b = CloudLocalStore(db, "uid:b");
        val base = run(); a.save(base); b.save(base)
        a.edit(base, result(base, 450), 1000L)
        Assert.assertEquals(base, current(b))
        val workout = ActivityRecord(
            "w",
            1000L,
            workout = FitnessCalculator.analyzeWorkout(
                listOf(
                    ExerciseInput(
                        "Pull-up",
                        null,
                        null,
                        listOf(5)
                    )
                )
            )
        )
        a.save(workout)
        try {
            a.edit(workout, base.run!!, 1000L); Assert.fail("Expected workout edit rejection")
        } catch (_: IllegalArgumentException) {
        }
        Assert.assertEquals(
            workout,
            CloudLocalStore.decode(a.snapshot().first.first { it.recordId == "w" })
        )
    }
    @Test
    fun sortedPagesKeepTiesAndSkipStrength() = runBlocking {
        val store = CloudLocalStore(db, "uid:a")
        listOf(
            run("a", 1000, 420, 1800),
            run("b", 1000, 420, 2000),
            run("c", 2000, 600, 2200),
            run("d", 3000, 300, 1200)
        ).forEach { store.save(it) }
        store.save(
            ActivityRecord(
                "strength",
                4000,
                workout = FitnessCalculator.analyzeWorkout(
                    listOf(
                        ExerciseInput(
                            "Push-up",
                            null,
                            null,
                            listOf(10)
                        )
                    )
                )
            )
        )
        val reader = HistoryReader(db, "uid:a");
        val filter = HistoryFilter.all.first()
        val one = reader.page(filter, HistoryRange(), limit = 2, sort = HistorySort.DISTANCE)
        Assert.assertEquals(
            listOf("c", "b"),
            one.records.map { it.id }); Assert.assertNotNull(one.next)
        val two = reader.page(
            filter,
            HistoryRange(),
            after = one.next,
            limit = 2,
            sort = HistorySort.DISTANCE
        )
        Assert.assertEquals(
            listOf("a", "d"),
            two.records.map { it.id }); Assert.assertNull(two.next)
        Assert.assertEquals(
            listOf("c", "b", "a", "d"),
            reader.page(filter, HistoryRange(), sort = HistorySort.DURATION).records.map { it.id })
        Assert.assertEquals(
            listOf("a", "b", "c", "d", "strength"),
            reader.page(filter, HistoryRange(), sort = HistorySort.OLDEST).records.map { it.id })
    }
}
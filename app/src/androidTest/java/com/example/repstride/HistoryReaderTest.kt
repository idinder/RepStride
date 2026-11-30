package com.example.repstride

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
class HistoryReaderTest {
    private lateinit var db: RepStrideDatabase
    private lateinit var repo: LocalActivityRepository
    private lateinit var reader: HistoryReader
    private val all = HistoryFilter.all.first()
    private fun workout(id: String, timestamp: Long, vararg names: String) = ActivityRecord(id, timestamp,
        workout = FitnessCalculator.analyzeWorkout(names.map { ExerciseInput(it, 1, 10, listOf(10)) }))
    private fun run(id: String, timestamp: Long, type: String = "Easy run") = ActivityRecord(id, timestamp,
        run = RunningCalculator.analyze(RunInput(type, 500, 35, 30, 500)))

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, RepStrideDatabase::class.java).build()
        repo = LocalActivityRepository(db.activities(), "uid:a")
        reader = HistoryReader(db, "uid:a")
    }
    @After fun close() { db.close() }

    @Test fun equalTimestampsAndMoreThan100RowsPageWithoutGaps() = runBlocking {
        val ids = (1..151).map { "id-${it.toString().padStart(3, '0')}" }
        for (id in ids) assertTrue(repo.save(workout(id, 1000, "Push-up")))
        var cursor: HistoryCursor? = null
        val actual = mutableListOf<String>()
        do {
            val page = reader.page(all, HistoryRange(), cursor)
            assertTrue(page.records.size <= 50)
            assertEquals(151, page.totalSaved)
            actual.addAll(page.records.map { it.id })
            cursor = page.next
        } while (cursor != null)
        assertEquals(ids.reversed(), actual)
    }
    @Test fun sparseExerciseFilterAcrossBatchesAndNextPage() = runBlocking {
        for (i in 1..260) repo.save(workout("w$i", 1000L + i, if (i % 4 == 0) "Plank" else "Push-up"))
        val filter = HistoryFilter.all.first { it.name == "Plank" }
        val p1 = reader.page(filter, HistoryRange())
        val p2 = reader.page(filter, HistoryRange(), requireNotNull(p1.next))
        assertEquals(50, p1.records.size)
        assertEquals(15, p2.records.size)
        assertNull(p2.next)
        assertEquals((260 downTo 4 step 4).map { "w$it" }, (p1.records + p2.records).map { it.id })
    }
    @Test fun dateBoundsAndOwnerIsolation() = runBlocking {
        repo.save(run("before", 99)); repo.save(run("start", 100)); repo.save(run("last", 199)); repo.save(run("after", 200))
        LocalActivityRepository(db.activities(), "uid:b").save(run("other", 150))
        val page = reader.page(all, HistoryRange(100, 200))
        assertEquals(listOf("last", "start"), page.records.map { it.id })
        assertEquals(4, page.totalSaved)
    }
    @Test fun activityAndRunTypeFilters() = runBlocking {
        repo.save(run("easy", 101)); repo.save(run("maf", 102, "MAF run")); repo.save(workout("mixed", 103, "Plank", "Push-up"))
        assertEquals(listOf("maf", "easy"), reader.page(HistoryFilter.all.first { it.kind == HistoryFilter.Kind.RUN }, HistoryRange()).records.map { it.id })
        assertEquals(listOf("maf"), reader.page(HistoryFilter.all.first { it.name == "MAF run" }, HistoryRange()).records.map { it.id })
        assertEquals(listOf("mixed"), reader.page(HistoryFilter.all.first { it.name == "Push-up" }, HistoryRange()).records.map { it.id })
        assertTrue(reader.page(HistoryFilter.all.first { it.name == "Calf Raises" }, HistoryRange()).records.isEmpty())
    }
    @Test fun comparisonFindsOlderMatchingExercisesAcrossPages() = runBlocking {
        val current = workout("current", 10000, "Plank", "Calf Raises")
        repo.save(current)
        for (i in 1..120) repo.save(workout("unrelated$i", 1000L + i, "Push-up"))
        repo.save(workout("older-plank", 900, "Plank")); repo.save(workout("older-calf", 800, "Calf Raises"))
        repo.save(workout("oldest", 700, "Plank"))
        assertEquals(listOf("older-plank", "older-calf"), reader.previous(current).map { it.id })
    }
    @Test fun comparisonFindsMatchingRunType() = runBlocking {
        val current = run("current", 1000, "MAF run")
        repo.save(current); repo.save(run("easy", 900)); repo.save(run("older", 800, "MAF run")); repo.save(run("oldest", 700, "MAF run"))
        assertEquals(listOf("older"), reader.previous(current).map { it.id })
    }
    @Test fun localDateRangeIncludesEndDayAndHandlesDst() {
        val zone = TimeZone.getTimeZone("America/New_York")
        val range = HistoryRange.days(HistoryDay(2026, 3, 8), HistoryDay(2026, 3, 8), zone)
        assertEquals(23L * 60 * 60 * 1000, range.until - range.from)
        try { HistoryRange.days(HistoryDay(2026, 4, 3), HistoryDay(2026, 4, 2), zone); fail("Reversed dates accepted") }
        catch (_: IllegalArgumentException) { }
    }
}

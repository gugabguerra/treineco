package com.example.gymplan

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class ModelTest {
    private val ex = Exercise(1, "Leg press", 4, "10", "80", "Seat 5", "Back pad 2")

    @Test
    fun weightChangesAreLogged() {
        var d = Data().upsertPlan(Plan(10, "A"))
        d = d.upsertExercise(10, ex, now = 100)
        d = d.upsertExercise(10, ex.copy(sets = 3), now = 200)   // same weight: no log
        d = d.upsertExercise(10, ex.copy(weight = "90"), now = 300)
        assertEquals(listOf(WeightEntry(100, 80.0), WeightEntry(300, 90.0)), d.history[1])
        assertEquals(1, d.plans[0].exercises.size)
        assertEquals(emptyMap<Long, List<WeightEntry>>(), d.deletePlan(10).history)
    }

    @Test
    fun leadingNumberComesFromTheStartOfTheWeight() {
        assertEquals(3.75, leadingNum("3,75 PWR")!!, 0.0)
        assertEquals(3.75, leadingNum("3.75 PWR")!!, 0.0)
        assertEquals(12.0, leadingNum(" 12")!!, 0.0)
        assertNull(leadingNum("PWR"))
        assertNull(leadingNum("+"))
        assertNull(leadingNum(""))
    }

    @Test
    fun ticksClearTogetherAfterTheConfiguredWindow() {
        val a = ex.copy(id = 1); val b = ex.copy(id = 2)
        var d = Data(tickHours = 6).upsertPlan(Plan(10, "A", listOf(a, b))).toggleDone(1, now = 0)
        d = d.toggleDone(2, now = 5 * 3_600_000L)                      // ticked 5 h later
        assertEquals(true, d.isDone(1, now = 10 * 3_600_000L))         // 5 h after the last tick
        assertEquals(false, d.isDone(1, now = 12 * 3_600_000L))        // 7 h after the last tick
        assertEquals(false, d.isDone(2, now = 12 * 3_600_000L))
        assertEquals(emptyMap<Long, Long>(), d.expireDone(now = 12 * 3_600_000L).done)
        assertSame(d, d.expireDone(now = 10 * 3_600_000L))             // nothing stale: same instance
        // ticking a stale plan starts over instead of reviving the old ticks
        val next = d.toggleDone(2, now = 50 * 3_600_000L)
        assertEquals(false, next.isDone(1, now = 50 * 3_600_000L))
        assertEquals(true, next.isDone(2, now = 50 * 3_600_000L))
        assertEquals(false, d.toggleDone(2, now = 10 * 3_600_000L).isDone(2, now = 10 * 3_600_000L))
        assertEquals(mapOf(2L to 5 * 3_600_000L), d.deleteExercise(10, 1).done)
        assertEquals(false, d.clearDone(listOf(1L)).isDone(1, now = 10 * 3_600_000L))
    }

    @Test
    fun weightsSplitDetectsVariedPerSetWeights() {
        assertEquals(false, ex.copy(id = 1).weightsSplit())
        assertEquals(false, ex.copy(id = 1, weightsPerSet = listOf("20", "20", "20")).weightsSplit())
        assertEquals(true, ex.copy(id = 1, weightsPerSet = listOf("20", "20", "22.5")).weightsSplit())
        assertEquals(true, ex.copy(id = 1, weightsPerSet = listOf("3,75", "3,75 PWR", "5")).weightsSplit())
    }

    @Test
    fun tickHoursRoundTripAndDefault() {
        assertEquals(12, parseData(Data(tickHours = 12).toJson()).tickHours)
        assertEquals(DEFAULT_TICK_HOURS, parseData("""{"plans":[]}""").tickHours)
    }

    @Test
    fun legacyEpochDayTicksAreRead() {
        val json = """{"plans":[{"id":10,"name":"A","exercises":[]}],"done":{"1":20000}}"""
        assertEquals(mapOf(1L to 20000 * DAY_MS), parseData(json).done)
        assertEquals(ExerciseDefaults(), parseData(json).defaults)
    }

    @Test
    fun newStrengthExerciseSetsDefaults() {
        var d = Data().upsertPlan(Plan(10, "A")).upsertExercise(10, ex)
        assertEquals(ExerciseDefaults(4, "10", "80"), d.defaults)
        d = d.upsertExercise(10, ex.copy(weight = "90"))                // editing keeps them
        assertEquals(ExerciseDefaults(4, "10", "80"), d.defaults)
        d = d.upsertExercise(10, Exercise(2, "Bike", 1, "", "", "", "", cardio = true, minutes = 20))
        assertEquals(ExerciseDefaults(4, "10", "80"), d.defaults)       // cardio keeps them
    }

    @Test
    fun cloneAndReorderPlans() {
        val a = ex.copy(id = 1); val b = ex.copy(id = 2)
        var next = 100L
        var d = Data().upsertPlan(Plan(10, "A", listOf(a, b))).upsertPlan(Plan(20, "B")).toggleDone(1, now = 0)
        d = d.clonePlan(10, "A copy", now = 5) { next++ }
        assertEquals(listOf(10L, 102L, 20L), d.plans.map { it.id })
        assertEquals(listOf(100L, 101L), d.plans[1].exercises.map { it.id })
        assertEquals(listOf("Leg press", "Leg press"), d.plans[1].exercises.map { it.name })
        assertEquals(listOf(WeightEntry(5, 80.0)), d.history[100])
        assertEquals(false, d.isDone(100, now = 1))
        d = d.reorderPlans(listOf(20, 10))
        assertEquals(listOf(20L, 10L, 102L), d.plans.map { it.id })
    }

    @Test
    fun cloneExerciseInsertsAfterOriginal() {
        val a = ex.copy(id = 1); val b = ex.copy(id = 2)
        val d = Data().upsertPlan(Plan(10, "A", listOf(a, b))).cloneExercise(10, 1, "Leg press (copy)", now = 7, id = 9)
        assertEquals(listOf(1L, 9L, 2L), d.plans[0].exercises.map { it.id })
        assertEquals(a.copy(id = 9, name = "Leg press (copy)"), d.plans[0].exercises[1])
        assertEquals(listOf(WeightEntry(7, 80.0)), d.history[9])
    }

    @Test
    fun cardioTracksMinutes() {
        val bike = Exercise(2, "Bike", 1, "", "", "Seat 7", "", cardio = true, minutes = 20, intensity = "Level 8")
        var d = Data().upsertPlan(Plan(10, "A")).upsertExercise(10, bike, now = 100)
        d = d.upsertExercise(10, bike.copy(minutes = 30), now = 200)
        assertEquals(listOf(WeightEntry(100, 20.0), WeightEntry(200, 30.0)), d.history[2])
    }

    @Test
    fun reorderKeepsAllExercises() {
        val a = ex.copy(id = 1); val b = ex.copy(id = 2); val c = ex.copy(id = 3)
        var d = Data().upsertPlan(Plan(10, "A", listOf(a, b, c)))
        d = d.reorderExercises(10, listOf(3, 1, 2))
        assertEquals(listOf(3L, 1L, 2L), d.plans[0].exercises.map { it.id })
        d = d.reorderExercises(10, listOf(2))                       // unlisted ids keep relative order after
        assertEquals(listOf(2L, 3L, 1L), d.plans[0].exercises.map { it.id })
    }

    @Test
    fun perSetRepsAndWeightsRoundTrip() {
        val split = ex.copy(
            sets = 3, reps = "12", weight = "70",
            repsPerSet = listOf(12, 10, 8), weightsPerSet = listOf("70", "80", "75"),
        )
        val d = Data().upsertPlan(Plan(10, "A")).upsertExercise(10, split, now = 100)
        assertEquals(split, parseData(d.toJson()).plans[0].exercises[0])
        assertEquals(80.0, split.tracked, 0.0)                     // heaviest set is tracked
        assertEquals(ExerciseDefaults(3, "12", "70"), d.defaults)  // pre-fills the weight as typed
    }

    @Test
    fun textWeightsRoundTripAndTrackTheirLeadingNumber() {
        val pwr = ex.copy(
            sets = 3, weight = "3,75",
            weightsPerSet = listOf("3,75", "3,75 PWR", "5"),
        )
        val d = Data().upsertPlan(Plan(10, "A")).upsertExercise(10, pwr, now = 100)
        assertEquals(pwr, parseData(d.toJson()).plans[0].exercises[0])
        assertEquals(5.0, pwr.tracked, 0.0)                        // "PWR" counts by its leading 3,75; 5 is heaviest
        assertEquals(listOf(WeightEntry(100, 5.0)), d.history[1])
    }

    @Test
    fun allTextWeightsHaveNoTrackedNumber() {
        val pwr = ex.copy(sets = 2, weight = "PWR", weightsPerSet = listOf("PWR", "+"))
        assertEquals(0.0, pwr.tracked, 0.0)
        assertEquals(true, pwr.hasLoad)                            // still worth showing on the card
    }

    @Test
    fun cardRepsHidesSingleSetCount() {
        assertEquals("× 10", ex.copy(sets = 1, reps = "10").cardReps())
        assertEquals("3 × 10", ex.copy(sets = 3, reps = "10", repsPerSet = listOf(10, 10, 10)).cardReps())
        assertEquals("12 / 10 / 8", ex.copy(sets = 3, reps = "12", repsPerSet = listOf(12, 10, 8)).cardReps())
    }

    @Test
    fun cardWeightsShowsVariationsAndTruncatesAboveThree() {
        assertEquals(null, ex.copy(sets = 3, weightsPerSet = listOf("70", "70", "70")).cardWeights())
        assertEquals("70 / 65 / 60", ex.copy(sets = 3, weightsPerSet = listOf("70", "65", "60")).cardWeights())
        assertEquals("70 / 65 / 60 / ...",
            ex.copy(sets = 4, weightsPerSet = listOf("70", "65", "60", "55")).cardWeights())
    }

    @Test
    fun summariesKeepRepeatedSets() {
        // 6 / 6 / 8 must not collapse to 6 / 8: the repeat is part of the prescription.
        assertEquals("6 / 6 / 8",
            ex.copy(sets = 3, weightsPerSet = listOf("6", "6", "8")).cardWeights())
        assertEquals("12 / 12 / 10", ex.copy(sets = 3, reps = "12", repsPerSet = listOf(12, 12, 10)).cardReps())
        assertEquals("10 / 10 / 8", summary(listOf("10", "10", "8")))
    }

    @Test
    fun cardRepsTruncatesAboveThree() {
        assertEquals("5 × 12", ex.copy(sets = 5, reps = "12", repsPerSet = listOf(12, 12, 12, 12, 12)).cardReps())
        assertEquals("12 / 10 / 8", ex.copy(sets = 3, reps = "12", repsPerSet = listOf(12, 10, 8)).cardReps())
        assertEquals("12 / 10 / 8 / ...", ex.copy(sets = 4, reps = "12", repsPerSet = listOf(12, 10, 8, 6)).cardReps())
    }

    @Test
    fun cloneExerciseToPlanAppendsFreshCopy() {
        val d = Data().upsertPlan(Plan(10, "A", listOf(ex))).upsertPlan(Plan(11, "B"))
        val out = d.cloneExerciseToPlan(10, ex.id, 11, now = 100, id = 99)
        val src = out.plans.first { it.id == 10L }.exercises
        val dst = out.plans.first { it.id == 11L }.exercises
        assertEquals(listOf(ex), src)                              // source untouched
        assertEquals(listOf(ex.copy(id = 99)), dst)                // appended, fresh id
        assertEquals(listOf(WeightEntry(100, ex.tracked)), out.history[99L])
    }

    @Test
    fun legacyExerciseWithoutBreakdownLoads() {
        val json = """{"plans":[{"id":10,"name":"A","exercises":[{"id":1,"name":"Leg press","sets":4,"reps":"8-12","weight":80,"seat":"Seat 5","notes":""}]}]}"""
        val e = parseData(json).plans[0].exercises[0]
        assertEquals("80", e.weight)                               // the old numeric weight reads as text
        assertEquals(emptyList<Int>(), e.repsPerSet)
        assertEquals(emptyList<String>(), e.weightsPerSet)
        assertEquals(80.0, e.tracked, 0.0)
    }

    @Test
    fun legacyNumericPerSetWeightsLoad() {
        val json = """{"plans":[{"id":10,"name":"A","exercises":[{"id":1,"name":"Leg press","sets":3,"reps":"10",
            "weight":70.5,"seat":"","notes":"","weightsPerSet":[70.5,80,80.0]}]}]}"""
        val e = parseData(json).plans[0].exercises[0]
        assertEquals(listOf("70.5", "80", "80"), e.weightsPerSet)  // numbers keep their value, no rounding
        assertEquals(80.0, e.tracked, 0.0)
    }

    @Test
    fun jsonRoundTrip() {
        val d = Data()
            .upsertPlan(Plan(10, "A"))
            .upsertExercise(10, ex, now = 100)
            .copy(body = listOf(WeightEntry(5, 82.5)))
            .toggleDone(1, now = 1_700_000_000_000L)
            .upsertExercise(10, Exercise(2, "Treadmill", 1, "", "", "", "", true, 25, "8 km/h, 3%"), now = 100)
        assertEquals(d, parseData(d.toJson()))
    }

    @Test
    fun exportedBackupImportsBackUnchanged() {
        val d = Data()
            .upsertPlan(Plan(10, "A"))
            .upsertExercise(10, ex, now = 100)
            .copy(body = listOf(WeightEntry(5, 82.5)))
            .toggleDone(1, now = 1_700_000_000_000L)
        assertEquals(d, parseBackup(d.toJson()))
    }

    @Test
    fun backupMustBeAJsonObjectWithPlans() {
        assertNull(parseBackup(""))
        assertNull(parseBackup("not json"))
        assertNull(parseBackup("[]"))
        assertNull(parseBackup("{}"))
        assertNull(parseBackup("""{"foo":1}"""))
        assertNull(parseBackup("""{"plans":{}}"""))
        assertNull(parseBackup("""{"plans":[{"name":"missing id"}]}"""))
        assertEquals(Data(), parseBackup("""{"plans":[]}"""))     // an emptied app is a valid backup
        assertEquals(listOf("A"), parseBackup("""{"plans":[{"id":10,"name":"A"}]}""")?.plans?.map { it.name })
    }

    @Test
    fun oversizedImportIsRejected() {
        val fit = ByteArray(MAX_BACKUP_BYTES) { 'x'.code.toByte() }
        assertEquals(MAX_BACKUP_BYTES, fit.inputStream().readTextAtMost()?.length)
        val tooBig = fit + 'x'.code.toByte()
        assertNull(tooBig.inputStream().readTextAtMost())
    }

    @Test
    fun fmtClockRoundsUpToWholeSeconds() {
        assertEquals("0:00", fmtClock(0))
        assertEquals("0:05", fmtClock(5_000))
        assertEquals("0:05", fmtClock(4_200))                     // 4.2 s still reads 0:05
        assertEquals("1:30", fmtClock(90_000))
        assertEquals("60:00", fmtClock(3_600_000))                // the 1 h cap, no hour rollover
    }

    @Test
    fun manualTimerCountsPausesResumesAndEnds() {
        val started = ManualTimer().start(now = 0, seconds = 90)
        assertEquals(TimerPhase.RUNNING, started.phase)
        assertEquals(90_000L, started.endAt)
        assertEquals(90_000L, started.totalMs)
        assertEquals(60_000L, started.remaining(30_000))

        val paused = started.pause(now = 30_000)
        assertEquals(TimerPhase.PAUSED, paused.phase)
        assertEquals(60_000L, paused.remainingMs)
        assertEquals(60_000L, paused.remaining(999_999))          // frozen while paused
        assertEquals(paused, paused.tick(999_999))                // tick only acts on RUNNING

        val resumed = paused.resume(now = 50_000)
        assertEquals(TimerPhase.RUNNING, resumed.phase)
        assertEquals(110_000L, resumed.endAt)

        assertEquals(resumed, resumed.tick(109_999))              // before the end: nothing changes
        val done = resumed.tick(110_000)
        assertEquals(TimerPhase.DONE, done.phase)
        assertEquals(0L, done.remaining(110_000))
        assertEquals(ManualTimer(), done.reset())

        assertEquals(ManualTimer(), ManualTimer().pause(0))       // idle is a no-op
        assertEquals(ManualTimer(), ManualTimer().resume(0))
    }

    @Test
    fun timersRoundTripClampAndIgnoreLegacyManualSeconds() {
        val d = Data(timers = listOf(CountdownTimer(7, "Tea", 120, ManualTimer(TimerPhase.PAUSED, 0, 45_000, 120_000))))
        assertEquals(d, parseData(d.toJson()))
        assertTrue(d.toJson().contains("\"timers\""))
        assertFalse(d.toJson().contains("manualSeconds"))
        // Old files' manualSeconds is ignored: no timer is created and it is not written back.
        val old = parseData("""{"plans":[],"restSeconds":120,"manualSeconds":60}""")
        assertTrue(old.timers.isEmpty())
        assertFalse(old.toJson().contains("manualSeconds"))
        assertFalse(old.toJson().contains("restSeconds"))
        // More than ten timers are clamped to ten.
        val many = (1..12).joinToString(",", prefix="[", postfix="]") { """{"id":$it,"name":"T$it","seconds":10}""" }
        assertEquals(MAX_TIMERS, parseData("""{"timers":$many}""").timers.size)
        // Out-of-range durations clamp; missing fields use defaults.
        val parsed = parseData("""{"timers":[
            {"id":1,"name":"big","seconds":99999},
            {"id":2,"name":"small","seconds":-5},
            {"id":3}
        ]}""").timers
        assertEquals(MAX_TIMER_SECONDS, parsed[0].seconds)
        assertEquals(MIN_TIMER_SECONDS, parsed[1].seconds)
        assertEquals(DEFAULT_TIMER_SECONDS, parsed[2].seconds)
        assertEquals("", parsed[2].name)
        assertEquals(ManualTimer(), parsed[2].timer)
    }

    @Test
    fun timerCrudTransitionsAndLimit() {
        var d = Data()
        for (i in 1..MAX_TIMERS) d = d.addTimer("T$i", 60, id = i.toLong())
        assertEquals(MAX_TIMERS, d.timers.size)
        val full = d
        assertSame(full, full.addTimer("extra", 30, id = 99))
        // Editing trims the name, clamps seconds and resets the countdown.
        d = d.startTimer(1, 0)
        d = d.updateTimer(1, "  Tea  ", 99999)
        val t1 = d.timers.first { it.id == 1L }
        assertEquals("Tea", t1.name)
        assertEquals(MAX_TIMER_SECONDS, t1.seconds)
        assertEquals(ManualTimer(), t1.timer)
        // Start, pause, resume, tick and reset follow the ManualTimer core.
        d = d.startTimer(2, 1000)
        assertEquals(ManualTimer().start(1000, 60), d.timers.first { it.id == 2L }.timer)
        d = d.pauseTimer(2, 10_000)
        assertEquals(TimerPhase.PAUSED, d.timers.first { it.id == 2L }.timer.phase)
        assertEquals(51_000L, d.timers.first { it.id == 2L }.timer.remainingMs)
        d = d.resumeTimer(2, 20_000)
        assertEquals(71_000L, d.timers.first { it.id == 2L }.timer.endAt)
        assertSame(d, d.tickTimers(70_999))
        val done = d.tickTimers(71_000)
        assertEquals(TimerPhase.DONE, done.timers.first { it.id == 2L }.timer.phase)
        // Several timers run at once; paused ones still count as active.
        val both = done.startTimer(3, 50_000)
        assertTrue(both.hasActiveTimer())
        val paused = both.pauseTimer(3, 55_000)
        assertTrue(paused.hasActiveTimer())
        val reset = paused.resetTimer(3)
        assertFalse(reset.hasActiveTimer())
        assertSame(reset, reset.deleteTimer(404))
        assertEquals(MAX_TIMERS - 1, reset.deleteTimer(1).timers.size)
        assertFalse(Data().hasActiveTimer())
    }

    @Test
    fun reorderTimersKeepsUnlistedAtEndAndLeavesStateAlone() {
        val d = Data(timers = listOf(CountdownTimer(1, "A", 60), CountdownTimer(2, "B", 90), CountdownTimer(3, "C", 120)))
            .startTimer(2, 1000)
            .pauseTimer(2, 5000)
        var out = d.reorderTimers(listOf(3, 2))
        assertEquals(listOf(3L, 2L, 1L), out.timers.map { it.id })
        assertEquals(d.timers.first { it.id == 2L }, out.timers.first { it.id == 2L })
        out = out.reorderTimers(listOf(1))                         // unlisted ids keep relative order after
        assertEquals(listOf(1L, 3L, 2L), out.timers.map { it.id })
        assertEquals(d.timers.first { it.id == 2L }, out.timers.first { it.id == 2L })
    }

    @Test
    fun holdExercisesTrackSecondsAndRoundTrip() {
        val plank = Exercise(1, "Plank", 2, "", "", "", "", timed = true, holdSeconds = 30)
        assertEquals("a hold tracks its seconds per rep", 30.0, plank.tracked, 0.0)
        assertEquals("a hold charts in seconds", "s", plank.unit)

        val d = Data(plans = listOf(Plan(1, "Day A", listOf(plank))))
        val back = parseData(d.toJson()).plans[0].exercises[0]
        assertTrue("the kind survives a save", back.timed)
        assertEquals("the hold survives a save", 30, back.holdSeconds)

        // Files from before hold exercises keep strength defaults.
        val old = parseData(
            """{"plans":[{"id":1,"name":"Day A","exercises":[
                {"id":9,"name":"Squat","sets":3,"reps":"5","weight":"100","seat":"","notes":""}]}]}"""
        ).plans[0].exercises[0]
        assertFalse("an exercise saved before holds is not a hold", old.timed)
        assertEquals("an exercise saved before holds holds nothing", 0, old.holdSeconds)
    }

    @Test
    fun holdChangesLogHistoryAndKeepStrengthDefaults() {
        val plank = Exercise(1, "Plank", 2, "", "", "", "", timed = true, holdSeconds = 30)
        val d = Data(plans = listOf(Plan(1, "Day A", listOf(plank))))
            .upsertExercise(1, plank.copy(holdSeconds = 45), now = 100)
        assertEquals("a longer hold logs one point", listOf(WeightEntry(100, 45.0)), d.history[1])
        assertEquals("a hold never prefills the strength defaults", ExerciseDefaults(), d.defaults)

        // Same number, different kind: cardio -> hold with equal tracked values still logs.
        val switched = Data(plans = listOf(Plan(1, "A")))
            .upsertExercise(1, Exercise(1, "X", 1, "", "", "", "", cardio = true, minutes = 30), now = 0)
            .upsertExercise(1, Exercise(1, "X", 1, "", "", "", "", timed = true, holdSeconds = 30), now = 1)
        assertEquals("switching kind logs even when the number matches", 2, switched.history[1]?.size)
    }

    @Test
    fun completionsRecordOnlyDateAndTimeForEveryKind() {
        val uniform = ex.copy(id = 1, weight = "15", weightsPerSet = listOf(" 80 ", "80"))
        val split = ex.copy(id = 2, weight = "70", weightsPerSet = listOf("70", " ", "65", "60", "55"))
        val text = ex.copy(id = 3, weight = "3,75 PWR", weightsPerSet = emptyList())
        val bodyweight = ex.copy(id = 4, weight = "", weightsPerSet = emptyList())
        val cardio = Exercise(5, "Bike", 1, "", "", "", "", cardio = true, minutes = 25)
        val hold = Exercise(6, "Plank", 2, "", "", "", "", timed = true, holdSeconds = 30)
        var d = Data().upsertPlan(Plan(10, "A", listOf(uniform, split, text, bodyweight, cardio, hold)))
        for (i in 1..6) d = d.toggleDone(i.toLong(), now = 99L + i)

        for (i in 1..6) assertEquals(listOf(99L + i), d.completions[i.toLong()])
    }

    @Test
    fun laterLoadEditsDoNotChangeOldCompletions() {
        var d = Data().upsertPlan(Plan(10, "A", listOf(ex))).toggleDone(1, now = 100)
        d = d.upsertExercise(10, ex.copy(weight = "95"), now = 200)
        assertEquals(listOf(100L), d.completions[1])
    }

    @Test
    fun unmarkAndUndoRemoveOnlyTheirCompletion() {
        val hour = 3_600_000L
        var d = Data(tickHours = 1).upsertPlan(Plan(10, "A", listOf(ex)))
        d = d.toggleDone(1, now = 0)                 // first completion at 0
        d = d.toggleDone(1, now = 2 * hour)          // expiry then second completion at 2 h
        assertEquals(2, d.completions[1]?.size)

        d = d.toggleDone(1, now = 2 * hour + 1)      // unmark removes only the 2 h entry
        assertEquals(listOf(0L), d.completions[1])
        assertEquals(emptyMap<Long, Long>(), d.done)

        d = d.toggleDone(1, now = 4 * hour)
        assertEquals(2, d.completions[1]?.size)
        val undone = d.undoDone(1, 4 * hour)
        assertEquals(listOf(0L), undone.completions[1])
        assertEquals(emptyMap<Long, Long>(), undone.done)
        assertSame(d, d.undoDone(1, 4 * hour + 1))
        assertSame(d, d.undoDone(1, 0))

        // Legacy ticks without a completion can still be unmarked.
        val legacy = Data(plans = listOf(Plan(10, "A", listOf(ex))), done = mapOf(1L to 0L))
        val unmarked = legacy.toggleDone(1, now = 1)
        assertEquals(emptyMap<Long, Long>(), unmarked.done)
        assertEquals(emptyMap<Long, List<Long>>(), unmarked.completions)
    }

    @Test
    fun clearExpireDeleteAndClonesTreatCompletionsCorrectly() {
        val a = ex.copy(id = 1); val b = ex.copy(id = 2)
        var d = Data(tickHours = 1).upsertPlan(Plan(10, "A", listOf(a, b))).toggleDone(1, now = 0)
        val cleared = d.clearDone(listOf(1))
        assertTrue(cleared.done.isEmpty())
        assertEquals(d.completions, cleared.completions)
        val expired = d.expireDone(now = 3_600_000L)
        assertTrue(expired.done.isEmpty())
        assertEquals(d.completions, expired.completions)
        assertEquals(d.completions, d.deleteExercise(10, 2).completions)
        assertEquals(emptyMap<Long, List<Long>>(), d.deleteExercise(10, 1).completions)
        assertEquals(emptyMap<Long, List<Long>>(), d.deletePlan(10).completions)

        var next = 100L
        d = d.upsertPlan(Plan(20, "B"))
        val planClone = d.clonePlan(10, "A copy", now = 200) { next++ }
        assertEquals(setOf(1L), planClone.completions.keys)
        val exerciseClone = d.cloneExercise(10, 1, "A copy", now = 300, id = 200)
        assertEquals(setOf(1L), exerciseClone.completions.keys)
        val toPlanClone = d.cloneExerciseToPlan(10, 1, 20, now = 400, id = 300)
        assertEquals(setOf(1L), toPlanClone.completions.keys)
    }

    @Test
    fun completionsRoundTripAndOldFilesLoadWithoutThem() {
        val hour = 3_600_000L
        val start = 1_700_000_000_000L
        val d = Data(tickHours = 1).upsertPlan(Plan(10, "A", listOf(ex)))
            .toggleDone(1, now = start)
            .toggleDone(1, now = start + 2 * hour)
        assertEquals(d, parseData(d.toJson()))
        assertTrue(d.toJson().contains("\"completions\""))
        val old = parseData("""{"plans":[{"id":10,"name":"A","exercises":[]}]}""")
        assertEquals(emptyMap<Long, List<Long>>(), old.completions)
    }

    @Test
    fun oldCompletionObjectsReadTheirDatesAndIgnoreLoads() {
        val json = """{"plans":[{"id":10,"name":"A","exercises":[
            {"id":1,"name":"Leg press","sets":4,"reps":"10","weight":"80","seat":"","notes":""}]}],
            "completions":{"1":[
                {"date":1700000000000,"weight":"80","unit":"kg"},
                {"date":1700003600000,"weight":"90","unit":"kg"}]}}"""
        val d = parseData(json)
        assertEquals(listOf(1_700_000_000_000L, 1_700_003_600_000L), d.completions[1])
        val array = JSONObject(d.toJson()).getJSONObject("completions").getJSONArray("1")
        assertEquals(2, array.length())
        assertTrue(array.get(0) is Number)
        assertTrue(array.get(1) is Number)
    }

    @Test
    fun completionDaysGroupsByZoneDayWithAscendingTimes() {
        val late = Instant.parse("2024-12-31T23:30:00Z").toEpochMilli()
        val early = Instant.parse("2025-01-01T00:30:00Z").toEpochMilli()
        assertEquals(
            mapOf(
                LocalDate.of(2024, 12, 31) to listOf(late),
                LocalDate.of(2025, 1, 1) to listOf(early),
            ),
            completionDays(listOf(early, late), ZoneId.of("UTC")),
        )
        assertEquals(
            mapOf(LocalDate.of(2024, 12, 31) to listOf(late, early)),
            completionDays(listOf(early, late), ZoneId.of("America/Sao_Paulo")),
        )
    }

    @Test
    fun monthCellsFillsSixWeeksForLeapFebruary() {
        val feb = YearMonth.of(2024, 2)
        val monday = monthCells(feb, DayOfWeek.MONDAY)
        assertEquals(42, monday.size)
        assertEquals(listOf(null, null, null), monday.take(3))
        assertEquals(LocalDate.of(2024, 2, 1), monday[3])
        assertEquals(LocalDate.of(2024, 2, 29), monday[31])
        assertTrue(monday.drop(32).all { it == null })

        val sunday = monthCells(feb, DayOfWeek.SUNDAY)
        assertEquals(42, sunday.size)
        assertEquals(listOf(null, null, null, null), sunday.take(4))
        assertEquals(LocalDate.of(2024, 2, 1), sunday[4])
        assertEquals(LocalDate.of(2024, 2, 29), sunday[32])
        assertTrue(sunday.drop(33).all { it == null })
    }

    @Test
    fun lastCompletedNeedsMoreThanHalfAndPicksNewestQualifiedSession() {
        val hour = 3_600_000L
        val plan2 = Plan(10, "A", listOf(ex.copy(id = 1), ex.copy(id = 2)))
        val plan3 = Plan(10, "A", listOf(ex.copy(id = 1), ex.copy(id = 2), ex.copy(id = 3)))

        // Exactly half is not enough; both exercises is above half.
        val half = Data(plans = listOf(plan2), completions = mapOf(1L to listOf(0L)))
        assertNull(half.lastCompleted(plan2))
        val both = Data(plans = listOf(plan2), completions = mapOf(
            1L to listOf(0L),
            2L to listOf(hour),
        ))
        assertEquals(hour, both.lastCompleted(plan2))

        // Repeating one exercise in the session does not count it twice.
        val repeated = Data(plans = listOf(plan3), completions = mapOf(
            1L to listOf(0L, hour),
        ))
        assertNull(repeated.lastCompleted(plan3))

        // A session across midnight stays together when the gap is under the window.
        val across = Data(plans = listOf(plan2), completions = mapOf(
            1L to listOf(23 * hour),
            2L to listOf(25 * hour),
        ))
        assertEquals(25 * hour, across.lastCompleted(plan2))

        // A newer partial session leaves the older complete session as the answer.
        val olderComplete = Data(plans = listOf(plan2), completions = mapOf(
            1L to listOf(0L),
            2L to listOf(hour, 10 * hour),
        ))
        assertEquals(hour, olderComplete.lastCompleted(plan2))

        val twoOfThree = Data(plans = listOf(plan3), completions = mapOf(
            1L to listOf(0L),
            2L to listOf(0L),
        ))
        assertEquals(0L, twoOfThree.lastCompleted(plan3))
    }

    @Test
    fun openingPlanIdSkipsRecentAndEmptyPlans() {
        val hour = 3_600_000L
        val plan1 = Plan(10, "A", listOf(ex.copy(id = 1)))
        val plan2 = Plan(20, "B", listOf(ex.copy(id = 2)))
        val empty = Plan(30, "Empty")
        val now = 100 * hour
        fun data(vararg plans: Plan, completed: Map<Long, Long> = emptyMap()) = Data(
            plans = plans.toList(),
            tickHours = 6,
            completions = completed.mapValues { (_, at) -> listOf(at) },
        )

        assertEquals(10L, data(plan1, plan2).openingPlanId(now))
        assertEquals(20L, data(plan1, plan2, completed = mapOf(1L to now - hour)).openingPlanId(now))
        assertEquals(10L, data(plan1, plan2, completed = mapOf(1L to now - hour, 2L to now - hour)).openingPlanId(now))
        assertEquals(20L, data(empty, plan2).openingPlanId(now))
        assertEquals(10L, data(plan1, plan2, completed = mapOf(1L to now - 6 * hour)).openingPlanId(now))
        assertNull(Data().openingPlanId(now))
    }
}

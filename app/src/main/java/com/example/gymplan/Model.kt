package com.example.gymplan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

data class Exercise(
    val id: Long,
    val name: String,
    val sets: Int,
    val reps: String,   // text so "8-12" or "to failure" work
    val weight: String, // kg, or a machine label like "PWR" when no clear weight exists
    val seat: String,
    val notes: String,  // other adjustments
    val cardio: Boolean = false,
    val minutes: Int = 0,       // cardio duration
    val intensity: String = "", // cardio: speed / incline / level, free text
    val repsPerSet: List<Int> = emptyList(),      // empty: every set uses [reps]
    val weightsPerSet: List<String> = emptyList(), // empty: every set uses [weight]
    val timed: Boolean = false,      // hold exercise: seconds per rep are the key value (plank)
    val holdSeconds: Int = 0,        // hold per rep; [sets] counts the reps
)

private val leadingNumRegex = Regex("""^\s*(\d+(?:[.,]\d+)?)""")

/** The number a weight string starts with ("3,75 PWR" -> 3.75); null when it starts with text. */
fun leadingNum(s: String): Double? =
    leadingNumRegex.find(s)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()

/** The number whose evolution we track: the hold seconds, cardio duration, or heaviest set. */
val Exercise.tracked get() = when {
    timed -> holdSeconds.toDouble()
    cardio -> minutes.toDouble()
    else -> weightsPerSet.mapNotNull(::leadingNum).maxOrNull() ?: leadingNum(weight) ?: 0.0
}

/** True when there is a load to show: a numeric weight, or text ("PWR") standing in for one. */
val Exercise.hasLoad get() = cardio || tracked > 0.0 || weight.isNotBlank() && leadingNum(weight) == null
val Exercise.unit get() = if (timed) "s" else if (cardio) "min" else "kg"

/** Training-list reps: "10" for one set, "× 10" when sets is 1, "3 × 10", or "12 / 10 / 8" when reps vary. */
fun Exercise.cardReps(): String = when {
    repsPerSet.distinct().size > 1 -> abbreviate(repsPerSet.map { it.toString() }, 3)
    sets == 1 -> "× ${repsSummary()}"
    else -> "$sets × ${repsSummary()}"
}

/** Training-list weights when they vary: "70 / 65 / 60"; over three values, the first three and "...". */
fun Exercise.cardWeights(): String? {
    val values = weightsPerSet.map { it.trim() }.filter { it.isNotEmpty() }
    if (values.distinct().size <= 1) return null
    return abbreviate(values, 3)
}

/** True when per-set weights differ, so the exercise screen shows a per-set table. */
fun Exercise.weightsSplit(): Boolean =
    weightsPerSet.map { it.trim() }.filter { it.isNotBlank() }.distinct().size > 1

/** Joins distinct values with " / "; past [max] values, shows the first [max] and " / ...". */
private fun abbreviate(values: List<String>, max: Int): String =
    if (values.size > max) values.take(max).joinToString(" / ") + " / ..." else values.joinToString(" / ")

data class Plan(val id: Long, val name: String, val exercises: List<Exercise> = emptyList())

data class WeightEntry(val date: Long, val weight: Double)

/** Sets, reps and weight of the last strength exercise added; pre-fills the next new one. */
data class ExerciseDefaults(val sets: Int = 3, val reps: String = "10", val weight: String? = null)

/** How long a plan's completed checks survive after its last tick; adjustable in Settings. */
const val DEFAULT_TICK_HOURS = 6

/** Windows the Settings picker offers, in hours. */
val TICK_HOURS_OPTIONS = listOf(3, 6, 12, 24)

/** Countdown durations in seconds, their bounds, and how many timers can exist at once. */
const val DEFAULT_TIMER_SECONDS = 90
const val MIN_TIMER_SECONDS = 1
const val MAX_TIMER_SECONDS = 3600
const val MAX_TIMERS = 10

fun coerceTimerSeconds(seconds: Int) = seconds.coerceIn(MIN_TIMER_SECONDS, MAX_TIMER_SECONDS)

data class Data(
    val plans: List<Plan> = emptyList(),
    val body: List<WeightEntry> = emptyList(),
    val history: Map<Long, List<WeightEntry>> = emptyMap(), // exercise id -> weight changes
    val done: Map<Long, Long> = emptyMap(), // exercise id -> epoch ms it was marked complete
    val defaults: ExerciseDefaults = ExerciseDefaults(),
    val tickHours: Int = DEFAULT_TICK_HOURS,
    val timers: List<CountdownTimer> = emptyList(),
    val completions: Map<Long, List<Long>> = emptyMap(), // exercise id -> completion times, oldest first
)

fun newId() = System.nanoTime()

const val DAY_MS = 24 * 60 * 60 * 1000L

private fun Plan.lastDone(done: Map<Long, Long>) = exercises.mapNotNull { done[it.id] }.maxOrNull()

/**
 * A plan's ticks all clear together once its most recent tick is [tickHours] old, so a session
 * that runs past midnight stays checked and the next session starts clean.
 */
fun Data.isDone(exId: Long, now: Long = System.currentTimeMillis()): Boolean {
    if (exId !in done) return false
    val last = plans.find { p -> p.exercises.any { it.id == exId } }?.lastDone(done) ?: return false
    return now - last < tickHours * 3_600_000L
}

/** Drops the ticks of plans whose last tick is [tickHours] old or more; returns `this` when none are. */
fun Data.expireDone(now: Long = System.currentTimeMillis()): Data {
    val stale = plans.filter { p -> p.lastDone(done)?.let { now - it >= tickHours * 3_600_000L } == true }
        .flatMap { p -> p.exercises.map { it.id } }
    return if (stale.isEmpty()) this else copy(done = done - stale.toSet())
}

private fun Data.removeCompletion(exId: Long, at: Long): Data {
    val log = completions[exId] ?: return this
    val i = log.indexOf(at)
    if (i < 0) return this
    val left = log.toMutableList().apply { removeAt(i) }
    return copy(completions = if (left.isEmpty()) completions - exId else completions + (exId to left))
}

/** Expires first, so ticking a stale plan never revives its old ticks. */
fun Data.toggleDone(exId: Long, now: Long = System.currentTimeMillis()) = expireDone(now).run {
    if (exId in done) {
        removeCompletion(exId, done.getValue(exId)).copy(done = done - exId)
    } else {
        val known = plans.any { p -> p.exercises.any { it.id == exId } }
        copy(
            done = done + (exId to now),
            completions = if (known) completions + (exId to completions[exId].orEmpty() + now) else completions,
        )
    }
}

/** Undoes the tick at [at], removing its completion too; a mismatched tick is a no-op. */
fun Data.undoDone(exId: Long, at: Long): Data {
    if (done[exId] != at) return this
    return removeCompletion(exId, at).copy(done = done - exId)
}

/** Last date of the newest session where more than half the plan's exercises were completed. */
fun Data.lastCompleted(plan: Plan): Long? {
    val entries = plan.exercises.flatMap { e ->
        completions[e.id].orEmpty().map { e.id to it }
    }.sortedBy { it.second }
    if (entries.isEmpty()) return null
    val gap = tickHours * 3_600_000L
    val sessions = mutableListOf<MutableList<Pair<Long, Long>>>()
    var session = mutableListOf<Pair<Long, Long>>()
    entries.forEach { entry ->
        if (session.isNotEmpty() && entry.second - session.last().second >= gap) {
            sessions.add(session)
            session = mutableListOf()
        }
        session.add(entry)
    }
    sessions.add(session)
    return sessions.asReversed().firstOrNull { s ->
        s.map { it.first }.distinct().size * 2 > plan.exercises.size
    }?.last()?.second
}

/** Completion times grouped by local day in [zone], ascending inside each day. */
fun completionDays(log: List<Long>, zone: ZoneId): Map<LocalDate, List<Long>> =
    log.sorted().groupBy { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }

/** Six calendar weeks for [month], with blanks before the 1st and after the last day. */
fun monthCells(month: YearMonth, firstDay: DayOfWeek): List<LocalDate?> {
    val blanks = (month.atDay(1).dayOfWeek.value - firstDay.value + 7) % 7
    val length = month.lengthOfMonth()
    return List(42) { i ->
        val day = i - blanks + 1
        if (day in 1..length) month.atDay(day) else null
    }
}

/** First plan with exercises not completed recently, else the first plan; null with no plans. */
fun Data.openingPlanId(now: Long): Long? {
    val window = tickHours * 3_600_000L
    return plans.firstOrNull { p ->
        p.exercises.isNotEmpty() && lastCompleted(p)?.let { now - it < window } != true
    }?.id ?: plans.firstOrNull()?.id
}

/** Puts the plan's exercises in the order of [ids]; ids not listed keep their place at the end. */
fun Data.reorderExercises(planId: Long, ids: List<Long>): Data {
    val plan = plans.first { it.id == planId }
    val pos = ids.withIndex().associate { (i, id) -> id to i }
    return upsertPlan(plan.copy(exercises = plan.exercises.sortedBy { pos[it.id] ?: Int.MAX_VALUE }))
}

/** Puts the plans in the order of [ids]; ids not listed keep their place at the end. */
fun Data.reorderPlans(ids: List<Long>): Data {
    val pos = ids.withIndex().associate { (i, id) -> id to i }
    return copy(plans = plans.sortedBy { pos[it.id] ?: Int.MAX_VALUE })
}

/**
 * Inserts a copy of the plan right after it, under [name], with fresh exercise ids. Each copied
 * exercise starts its own history at its current value; ticks are not copied.
 */
fun Data.clonePlan(planId: Long, name: String, now: Long = System.currentTimeMillis(), id: () -> Long = ::newId): Data {
    val i = plans.indexOfFirst { it.id == planId }
    val src = plans[i]
    val exs = src.exercises.map { it.copy(id = id()) }
    val clone = Plan(id(), name, exs)
    return copy(
        plans = plans.toMutableList().apply { add(i + 1, clone) },
        history = history + exs.associate { it.id to listOf(WeightEntry(now, it.tracked)) },
    )
}

/** Inserts a copy of the exercise right after it, under [name]; its history starts fresh. */
fun Data.cloneExercise(planId: Long, exId: Long, name: String, now: Long = System.currentTimeMillis(), id: Long = newId()): Data {
    val plan = plans.first { it.id == planId }
    val i = plan.exercises.indexOfFirst { it.id == exId }
    val e = plan.exercises[i].copy(id = id, name = name)
    return upsertPlan(plan.copy(exercises = plan.exercises.toMutableList().apply { add(i + 1, e) }))
        .copy(history = history + (id to listOf(WeightEntry(now, e.tracked))))
}

/**
 * Copies the exercise to the end of another plan, under a fresh id; its history starts at its
 * current value and ticks are not copied.
 */
fun Data.cloneExerciseToPlan(
    fromPlanId: Long, exId: Long, toPlanId: Long, now: Long = System.currentTimeMillis(), id: Long = newId(),
): Data {
    val e = plans.first { it.id == fromPlanId }.exercises.first { it.id == exId }.copy(id = id)
    val target = plans.first { it.id == toPlanId }
    return upsertPlan(target.copy(exercises = target.exercises + e))
        .copy(history = history + (id to listOf(WeightEntry(now, e.tracked))))
}

fun Data.clearDone(exIds: Collection<Long>) = copy(done = done - exIds.toSet())

fun Data.upsertPlan(p: Plan) = copy(
    plans = if (plans.any { it.id == p.id }) plans.map { if (it.id == p.id) p else it } else plans + p
)

fun Data.deletePlan(id: Long): Data {
    val exIds = plans.find { it.id == id }?.exercises?.map { it.id }.orEmpty().toSet()
    return copy(
        plans = plans.filter { it.id != id },
        history = history - exIds,
        done = done - exIds,
        completions = completions - exIds,
    )
}

/** Saves the exercise and logs a history point whenever its weight is new or changed. */
fun Data.upsertExercise(planId: Long, e: Exercise, now: Long = System.currentTimeMillis()): Data {
    val plan = plans.first { it.id == planId }
    val old = plan.exercises.find { it.id == e.id }
    val exs = if (old != null) plan.exercises.map { if (it.id == e.id) e else it } else plan.exercises + e
    val h = if (old?.tracked == e.tracked && old.cardio == e.cardio && old.timed == e.timed) history
    else history + (e.id to history[e.id].orEmpty() + WeightEntry(now, e.tracked))
    val defs = if (old == null && !e.cardio && !e.timed) ExerciseDefaults(e.sets, e.reps, e.weight.ifBlank { null }) else defaults
    return upsertPlan(plan.copy(exercises = exs)).copy(history = h, defaults = defs)
}

fun Data.deleteExercise(planId: Long, exId: Long): Data {
    val plan = plans.first { it.id == planId }
    return upsertPlan(plan.copy(exercises = plan.exercises.filter { it.id != exId }))
        .copy(history = history - exId, done = done - exId, completions = completions - exId)
}

// --- Countdown timers ---

/** Phases of the manual timer, saved as the plain `phase` int. */
object TimerPhase {
    const val IDLE = 0
    const val RUNNING = 1
    const val PAUSED = 2
    const val DONE = 3
}

/**
 * Manual countdown state. Wall-clock based (`endAt`), so it survives tab switches and rotations;
 * every transition is a pure function taking `now`, so tests don't depend on the clock.
 */
data class ManualTimer(
    val phase: Int = TimerPhase.IDLE,
    val endAt: Long = 0,        // RUNNING: the epoch ms the countdown reaches zero
    val remainingMs: Long = 0,  // PAUSED: the ms left when it was paused
    val totalMs: Long = 0,      // the duration this run started with, for the progress ring
)

/** One user-created timer on the Timer tab: its name, duration, and countdown state. */
data class CountdownTimer(
    val id: Long,
    val name: String = "",
    val seconds: Int = DEFAULT_TIMER_SECONDS,
    val timer: ManualTimer = ManualTimer(),
)

fun ManualTimer.start(now: Long, seconds: Int) =
    ManualTimer(TimerPhase.RUNNING, now + seconds * 1000L, 0, seconds * 1000L)

fun ManualTimer.pause(now: Long) =
    if (phase == TimerPhase.RUNNING) copy(phase = TimerPhase.PAUSED, remainingMs = (endAt - now).coerceAtLeast(0)) else this

fun ManualTimer.resume(now: Long) =
    if (phase == TimerPhase.PAUSED) copy(phase = TimerPhase.RUNNING, endAt = now + remainingMs, remainingMs = 0) else this

fun ManualTimer.reset() = ManualTimer()

/** Past the end this flips RUNNING to DONE and leaves everything else alone. */
fun ManualTimer.tick(now: Long) =
    if (phase == TimerPhase.RUNNING && now >= endAt) copy(phase = TimerPhase.DONE, remainingMs = 0) else this

/** Ms left to display: running counts down, paused holds its value, idle and done show none. */
fun ManualTimer.remaining(now: Long) = when (phase) {
    TimerPhase.RUNNING -> (endAt - now).coerceAtLeast(0)
    TimerPhase.PAUSED -> remainingMs
    else -> 0
}

private fun Data.mapTimer(id: Long, f: (CountdownTimer) -> CountdownTimer): Data {
    val i = timers.indexOfFirst { it.id == id }
    if (i < 0) return this
    return copy(timers = timers.toMutableList().apply { set(i, f(get(i))) })
}

/** Adds a timer, trimmed and clamped; a full list of [MAX_TIMERS] is unchanged. */
fun Data.addTimer(name: String, seconds: Int, id: Long = newId()): Data =
    if (timers.size >= MAX_TIMERS) this
    else copy(timers = timers + CountdownTimer(id, name.trim(), coerceTimerSeconds(seconds)))

/** Renames or re-times a timer; the change resets its countdown to idle. */
fun Data.updateTimer(id: Long, name: String, seconds: Int): Data = mapTimer(id) {
    it.copy(name = name.trim(), seconds = coerceTimerSeconds(seconds), timer = ManualTimer())
}

fun Data.deleteTimer(id: Long): Data =
    if (timers.none { it.id == id }) this else copy(timers = timers.filter { it.id != id })

fun Data.startTimer(id: Long, now: Long): Data = mapTimer(id) { it.copy(timer = ManualTimer().start(now, it.seconds)) }

fun Data.pauseTimer(id: Long, now: Long): Data = mapTimer(id) { it.copy(timer = it.timer.pause(now)) }

fun Data.resumeTimer(id: Long, now: Long): Data = mapTimer(id) { it.copy(timer = it.timer.resume(now)) }

fun Data.resetTimer(id: Long): Data = mapTimer(id) { it.copy(timer = ManualTimer()) }

/** Puts the timers in the order of [ids]; ids not listed keep their place at the end. */
fun Data.reorderTimers(ids: List<Long>): Data {
    val pos = ids.withIndex().associate { (i, id) -> id to i }
    return copy(timers = timers.sortedBy { pos[it.id] ?: Int.MAX_VALUE })
}

/** Ticks every running timer; returns `this` when no timer changed. */
fun Data.tickTimers(now: Long): Data {
    var changed = false
    val next = timers.map {
        val t = it.timer.tick(now)
        if (t != it.timer) { changed = true; it.copy(timer = t) } else it
    }
    return if (changed) copy(timers = next) else this
}

/** True while any timer is running or paused, so the app stays on the Timer tab rules. */
fun Data.hasActiveTimer(): Boolean =
    timers.any { it.timer.phase == TimerPhase.RUNNING || it.timer.phase == TimerPhase.PAUSED }

/** "m:ss" for a duration in ms, rounded up to whole seconds; minutes may pass 59 ("60:00"). */
fun fmtClock(ms: Long): String {
    val s = (ms + 999) / 1000
    return "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
}

// --- JSON ---

private fun entriesJson(l: List<WeightEntry>) =
    JSONArray(l.map { JSONObject().put("date", it.date).put("weight", it.weight) })

private fun completionsJson(l: List<Long>) = JSONArray(l)

private fun JSONArray.objs() = (0 until length()).map { getJSONObject(it) }

private fun entries(a: JSONArray?) =
    a?.objs()?.map { WeightEntry(it.getLong("date"), it.getDouble("weight")) }.orEmpty()

private fun completions(a: JSONArray?): List<Long> = buildList {
    if (a == null) return@buildList
    for (i in 0 until a.length()) when (val v = a.opt(i)) {
        is Number -> add(v.toLong())
        is JSONObject -> if (v.has("date")) add(v.optLong("date"))
    }
}

fun Data.toJson(): String = JSONObject()
    .put("plans", JSONArray(plans.map { p ->
        JSONObject().put("id", p.id).put("name", p.name).put("exercises", JSONArray(p.exercises.map { e ->
            JSONObject().put("id", e.id).put("name", e.name).put("sets", e.sets).put("reps", e.reps)
                .put("weight", e.weight).put("seat", e.seat).put("notes", e.notes)
                .put("cardio", e.cardio).put("minutes", e.minutes).put("intensity", e.intensity)
                .put("timed", e.timed).put("holdSeconds", e.holdSeconds)
                .put("repsPerSet", JSONArray(e.repsPerSet))
                .put("weightsPerSet", JSONArray(e.weightsPerSet))
        }))
    }))
    .put("body", entriesJson(body))
    .put("history", JSONObject().apply { history.forEach { (k, v) -> put(k.toString(), entriesJson(v)) } })
    .put("done", JSONObject().apply { done.forEach { (k, v) -> put(k.toString(), v) } })
    .put("completions", JSONObject().apply { completions.forEach { (k, v) -> put(k.toString(), completionsJson(v)) } })
    .put("defaults", JSONObject().put("sets", defaults.sets).put("reps", defaults.reps)
        .apply { defaults.weight?.let { put("weight", it) } })
    .put("tickHours", tickHours)
    .put("timers", JSONArray(timers.map { t ->
        JSONObject().put("id", t.id).put("name", t.name).put("seconds", t.seconds)
            .put("phase", t.timer.phase).put("endAt", t.timer.endAt)
            .put("remainingMs", t.timer.remainingMs).put("totalMs", t.timer.totalMs)
    }))
    .toString()

/** Reads a weight field: old files hold JSON numbers, current files strings. Numbers keep their value. */
private fun weightText(v: Any?): String = when (v) {
    is Number -> if (v.toDouble() % 1.0 == 0.0) v.toLong().toString() else v.toString()
    is String -> v
    else -> ""
}

fun parseData(s: String): Data {
    val o = JSONObject(s)
    val h = o.optJSONObject("history")
    val dn = o.optJSONObject("done")
    val cp = o.optJSONObject("completions")
    val df = o.optJSONObject("defaults")
    return Data(
        plans = o.optJSONArray("plans")?.objs()?.map { p ->
            Plan(p.getLong("id"), p.getString("name"), p.optJSONArray("exercises")?.objs()?.map { e ->
                Exercise(
                    e.getLong("id"), e.getString("name"), e.optInt("sets"), e.optString("reps"),
                    weightText(e.opt("weight")), e.optString("seat"), e.optString("notes"),
                    e.optBoolean("cardio"), e.optInt("minutes"), e.optString("intensity"),
                    repsPerSet = e.optJSONArray("repsPerSet")?.let { a -> List(a.length()) { a.optInt(it) } }.orEmpty(),
                    weightsPerSet = e.optJSONArray("weightsPerSet")?.let { a -> List(a.length()) { weightText(a.opt(it)) } }.orEmpty(),
                    timed = e.optBoolean("timed"), holdSeconds = e.optInt("holdSeconds"),
                )
            }.orEmpty())
        }.orEmpty(),
        body = entries(o.optJSONArray("body")),
        history = h?.keys()?.asSequence()?.associate { it.toLong() to entries(h.getJSONArray(it)) }.orEmpty(),
        // Before ticks expired after 24 h, "done" held epoch days; read those as that day's start.
        done = dn?.keys()?.asSequence()?.associate { k ->
            k.toLong() to dn.getLong(k).let { if (it < 100_000_000L) it * DAY_MS else it }
        }.orEmpty(),
        completions = cp?.keys()?.asSequence()?.associate { k ->
            k.toLong() to completions(cp.optJSONArray(k))
        }.orEmpty(),
        defaults = df?.let {
            ExerciseDefaults(it.optInt("sets", 3), it.optString("reps", "10"),
                if (it.has("weight")) weightText(it.opt("weight")) else null)
        } ?: ExerciseDefaults(),
        tickHours = o.optInt("tickHours", DEFAULT_TICK_HOURS).takeIf { it > 0 } ?: DEFAULT_TICK_HOURS,
        // Older `manualSeconds` files are ignored: no timer is created from that field.
        timers = o.optJSONArray("timers")?.objs()?.distinctBy { it.optLong("id") }?.take(MAX_TIMERS)?.map { t ->
            CountdownTimer(
                id = t.optLong("id"),
                name = t.optString("name"),
                seconds = coerceTimerSeconds(t.optInt("seconds", DEFAULT_TIMER_SECONDS)),
                timer = ManualTimer(
                    phase = t.optInt("phase", TimerPhase.IDLE).coerceIn(TimerPhase.IDLE, TimerPhase.DONE),
                    endAt = t.optLong("endAt"),
                    remainingMs = t.optLong("remainingMs").coerceAtLeast(0),
                    totalMs = t.optLong("totalMs").coerceAtLeast(0),
                ),
            )
        }.orEmpty(),
    )
}

/** Exports are a few KB; a larger pick is not a Treineco backup and is not read into memory. */
const val MAX_BACKUP_BYTES = 1 shl 20

/**
 * Parses a file picked for import. Returns null unless it is a JSON object with a `plans` array,
 * so a stray file can never import as empty data and wipe everything.
 */
fun parseBackup(s: String): Data? = try {
    if (JSONObject(s).optJSONArray("plans") == null) null else parseData(s)
} catch (e: Exception) {
    null
}

/** Reads the stream as UTF-8, or returns null when it holds more than [maxBytes]. */
fun InputStream.readTextAtMost(maxBytes: Int = MAX_BACKUP_BYTES): String? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8 * 1024)
    while (true) {
        val n = read(buf)
        if (n < 0) break
        out.write(buf, 0, n)
        if (out.size() > maxBytes) return null
    }
    return out.toString("UTF-8")
}

class Store(private val file: File) {
    var data by mutableStateOf(load())
        private set

    private fun load(): Data {
        if (!file.exists()) return Data()
        return try {
            parseData(file.readText())
        } catch (e: Exception) {
            // keep the unreadable file instead of overwriting it on the next save
            file.renameTo(File(file.path + ".bad-" + System.currentTimeMillis()))
            Data()
        }
    }

    fun update(f: (Data) -> Data) {
        data = f(data)
        val tmp = File(file.path + ".tmp")
        tmp.writeText(data.toJson())
        tmp.renameTo(file) // atomic replace: a crash mid-write can't corrupt the saved data
    }
}

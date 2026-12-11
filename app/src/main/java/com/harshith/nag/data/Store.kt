package com.harshith.nag.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Tiny JSON-file store. The whole app state is a few KB, so it is kept in memory,
 * exposed as a StateFlow, and written atomically on every change.
 */
object Store {
    private lateinit var file: File
    private val lock = Any()
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> get() = _state

    fun init(context: Context) {
        synchronized(lock) {
            if (::file.isInitialized) return
            file = File(context.filesDir, "nag.json")
            _state.value = try {
                if (file.exists()) decode(JSONObject(file.readText())) else AppState()
            } catch (e: Exception) {
                // Keep a copy of an unreadable file rather than silently losing it.
                runCatching { file.copyTo(File(context.filesDir, "nag.corrupt.json"), overwrite = true) }
                AppState()
            }
        }
    }

    fun get(): AppState = _state.value

    fun update(block: (AppState) -> AppState): AppState = synchronized(lock) {
        val next = block(_state.value)
        if (next != _state.value) {
            _state.value = next
            save(next)
        }
        next
    }

    private fun save(s: AppState) {
        val tmp = File(file.parentFile, "nag.json.tmp")
        tmp.writeText(encode(s).toString())
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    /** Export for backup (Settings → Export). */
    fun exportJson(): String = encode(get()).toString(2)

    /**
     * Restore a backup (Settings → Import). Throws if [text] isn't a Nag backup, leaving the
     * current data untouched. Live nags are dropped, and days the backup never saw are not
     * marked missed: the day close-out resumes from yesterday.
     */
    fun importJson(text: String, today: Long) {
        val o = JSONObject(text)
        require(o.has("tasks") && o.has("v")) { "Not a Pester backup" }
        val s = decode(o)
        update {
            s.copy(
                nags = emptyMap(),
                closedThroughDay = maxOf(s.closedThroughDay, today - 1),
                // Today's past occurrences that the backup didn't answer must not all fire at once.
                started = s.started + it.started,
                sweepShownDay = it.sweepShownDay,
            )
        }
    }

    // ---------------- encoding ----------------

    private fun encode(s: AppState): JSONObject = JSONObject().apply {
        put("v", 1)
        put("tasks", JSONArray().apply { s.tasks.forEach { put(encTask(it)) } })
        put("extras", JSONArray().apply {
            s.extras.forEach { put(JSONObject().put("t", it.taskId).put("d", it.day).put("m", it.minuteOfDay)) }
        })
        put("records", JSONObject().apply {
            s.records.forEach { (k, r) ->
                put(k, JSONObject().put("o", r.outcome.name).put("r", r.reason ?: JSONObject.NULL).put("at", r.at))
            }
        })
        put("nags", JSONArray().apply { s.nags.values.forEach { put(encNag(it)) } })
        put("started", JSONArray().apply { s.started.forEach { put(it) } })
        put("settings", JSONObject().apply {
            put("qs", s.settings.quietStart); put("qe", s.settings.quietEnd)
            put("sw", s.settings.sweepMinute); put("skips", s.settings.weeklySkips)
            put("auto", s.settings.autostartConfirmed); put("onb", s.settings.onboarded)
        })
        put("closed", s.closedThroughDay)
        put("sweepDay", s.sweepShownDay)
        put("lateSweep", s.lateSweepPending)
    }

    private fun encTask(t: Task) = JSONObject().apply {
        put("id", t.id); put("title", t.title); put("type", t.type.name); put("repeat", t.repeat.name)
        put("days", JSONArray().apply { t.days.forEach { put(it) } })
        put("n", t.everyN); put("x", t.perWeek); put("min", t.minuteOfDay); put("profile", t.profile.name)
        put("start", t.startDay); put("archived", t.archived); put("created", t.createdAt)
    }

    private fun encNag(n: Nag) = JSONObject().apply {
        put("key", n.key); put("t", n.taskId); put("d", n.day); put("m", n.minuteOfDay); put("at", n.scheduledAt)
        put("lvl", n.level); put("next", n.nextLevel); put("nextAt", n.nextAt); put("snz", n.snoozesUsed)
        put("top", n.topShows); put("quiet", n.quiet); put("show", n.showing)
    }

    private fun decode(o: JSONObject): AppState {
        val tasks = o.optJSONArray("tasks").objects().map { t ->
            Task(
                id = t.getString("id"),
                title = t.getString("title"),
                type = enumOr(t.optString("type"), TaskType.HABIT),
                repeat = enumOr(t.optString("repeat"), RepeatKind.DAILY),
                days = t.optJSONArray("days").ints().toSet(),
                everyN = t.optInt("n", 2),
                perWeek = t.optInt("x", 3),
                minuteOfDay = t.getInt("min"),
                profile = enumOr(t.optString("profile"), Profile.STANDARD),
                startDay = t.getLong("start"),
                archived = t.optBoolean("archived"),
                createdAt = t.optLong("created"),
            )
        }
        val extras = o.optJSONArray("extras").objects().map { Extra(it.getString("t"), it.getLong("d"), it.getInt("m")) }
        val records = mutableMapOf<String, Record>()
        o.optJSONObject("records")?.let { r ->
            r.keys().forEach { k ->
                val x = r.getJSONObject(k)
                records[k] = Record(
                    enumOr(x.optString("o"), Outcome.DONE),
                    if (x.isNull("r")) null else x.optString("r"),
                    x.optLong("at"),
                )
            }
        }
        val nags = o.optJSONArray("nags").objects().map { n ->
            Nag(
                key = n.getString("key"), taskId = n.getString("t"), day = n.getLong("d"), minuteOfDay = n.getInt("m"),
                scheduledAt = n.getLong("at"), level = n.optInt("lvl"), nextLevel = n.optInt("next", 1),
                nextAt = n.getLong("nextAt"), snoozesUsed = n.optInt("snz"), topShows = n.optInt("top"),
                quiet = n.optBoolean("quiet"), showing = n.optBoolean("show"),
            )
        }.associateBy { it.key }
        val started = o.optJSONArray("started").strings().toSet()
        val so = o.optJSONObject("settings") ?: JSONObject()
        val d = Settings()
        val settings = Settings(
            quietStart = so.optInt("qs", d.quietStart), quietEnd = so.optInt("qe", d.quietEnd),
            sweepMinute = so.optInt("sw", d.sweepMinute), weeklySkips = so.optInt("skips", d.weeklySkips),
            autostartConfirmed = so.optBoolean("auto"), onboarded = so.optBoolean("onb"),
        )
        return AppState(
            tasks = tasks, extras = extras, records = records, nags = nags, started = started, settings = settings,
            closedThroughDay = o.optLong("closed", Long.MIN_VALUE),
            sweepShownDay = o.optLong("sweepDay", Long.MIN_VALUE),
            lateSweepPending = o.optBoolean("lateSweep"),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
        runCatching { enumValueOf<E>(name ?: "") }.getOrDefault(fallback)

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

    private fun JSONArray?.ints(): List<Int> =
        if (this == null) emptyList() else (0 until length()).map { getInt(it) }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { getString(it) }
}

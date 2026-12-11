package com.harshith.nag.data

import android.content.Context
import android.util.AtomicFile
import com.harshith.nag.engine.Clock
import com.harshith.nag.engine.Rules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Tiny JSON-file store. The whole app state is a few KB, so it is kept in memory,
 * exposed as a StateFlow, and written durably (AtomicFile: fsync + backup) on every change.
 * Once per day a last-good copy is kept too, so a damaged file can be recovered.
 */
object Store {
    private const val FILE = "nag.json"
    private const val LAST_GOOD = "nag.lastgood.json"
    private const val CORRUPT_PREFIX = "nag.corrupt-"
    private const val KEEP_CORRUPT = 3
    private const val INSTALL_ID = "install.id"

    private lateinit var main: AtomicFile
    private lateinit var lastGood: AtomicFile
    private val lock = Any()
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> get() = _state

    /** True when the last save failed: the next update saves even if nothing changed. */
    private var dirty = false

    /** closedThroughDay of the last-good snapshot on disk. */
    private var lastGoodDay: Long? = null

    /**
     * Random id of this install, kept in no-backup storage so it never travels with the data.
     * Saved files carry it as "dev": a file whose "dev" differs came from somewhere else
     * (auto-backup, device transfer, reinstall) and is settled once, see [settleRestored].
     */
    private var installId: String? = null

    /** Whether [installId] was already on disk at this start (false on a fresh/reinstalled app). */
    private var hadLocalId = false

    /** Set when the data file couldn't be read at start-up; shown once by the UI. */
    @Volatile
    var recoveryNote: String? = null
        private set

    fun clearRecoveryNote() { recoveryNote = null }

    fun init(context: Context) {
        synchronized(lock) {
            if (::main.isInitialized) return
            val dir = context.filesDir
            readInstallId(context)
            main = AtomicFile(File(dir, FILE))
            lastGood = AtomicFile(File(dir, LAST_GOOD))
            _state.value = load(dir)
        }
    }

    private fun readInstallId(context: Context) {
        val f = File(context.noBackupFilesDir, INSTALL_ID)
        val existing = runCatching { f.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        hadLocalId = existing != null
        installId = existing ?: UUID.randomUUID().toString().also { id ->
            // If this write fails the in-memory id still serves this run.
            runCatching { f.writeText(id) }
        }
    }

    /**
     * Data written by another install (or before this install had an id) is settled once and
     * saved straight away, so its "dev" becomes ours. Legacy files without "dev" are left alone.
     */
    private fun settleIfForeign(o: JSONObject, s: AppState): AppState {
        val dev = o.optString("dev", "")
        if (dev.isEmpty() || (dev == installId && hadLocalId)) return s
        val settled = runCatching { settleRestored(s, System.currentTimeMillis()) }.getOrElse { return s }
        dirty = try {
            save(settled)
            false
        } catch (e: Exception) {
            true
        }
        return settled
    }

    private fun load(dir: File): AppState {
        val base = main.baseFile
        if (!base.exists() && !File(base.path + ".bak").exists()) {
            lastGoodDay = runCatching { readJson(lastGood).optLong("closed", Long.MIN_VALUE) }.getOrNull()
            return AppState()
        }
        return try {
            val o = readJson(main)
            val s = decode(o)
            lastGoodDay = runCatching { readJson(lastGood).optLong("closed", Long.MIN_VALUE) }.getOrNull()
            settleIfForeign(o, s)
        } catch (e: Exception) {
            // Keep a copy of the unreadable file rather than silently losing it.
            runCatching { base.copyTo(File(dir, "$CORRUPT_PREFIX${System.currentTimeMillis()}.json"), overwrite = true) }
            runCatching { pruneCorrupt(dir) }
            val restoredJson = runCatching { readJson(lastGood) }.getOrNull()
            val restored = restoredJson?.let { o -> runCatching { decode(o) }.getOrNull() }
            if (restoredJson != null && restored != null) {
                lastGoodDay = restored.closedThroughDay
                val day = Clock.shortDay(Clock.today(lastGood.baseFile.lastModified()))
                recoveryNote = "Your data file was damaged. Pester restored the copy from $day."
                settleIfForeign(restoredJson, restored)
            } else {
                recoveryNote = "Your data file couldn't be read. A copy was kept and Pester started fresh."
                AppState()
            }
        }
    }

    private fun readJson(f: AtomicFile): JSONObject = JSONObject(String(f.readFully(), Charsets.UTF_8))

    private fun pruneCorrupt(dir: File) {
        dir.listFiles { _, name -> name.startsWith(CORRUPT_PREFIX) && name.endsWith(".json") }
            ?.sortedByDescending { it.name.removePrefix(CORRUPT_PREFIX).removeSuffix(".json").toLongOrNull() ?: 0L }
            ?.drop(KEEP_CORRUPT)
            ?.forEach { it.delete() }
    }

    fun get(): AppState = _state.value

    fun update(block: (AppState) -> AppState): AppState = synchronized(lock) {
        val cur = _state.value
        val next = block(cur)
        if (next != cur || dirty) {
            _state.value = next
            // A failed write keeps the in-memory state; the next update retries it.
            dirty = try {
                save(next)
                false
            } catch (e: Exception) {
                true
            }
        }
        next
    }

    private fun save(s: AppState) {
        val bytes = encode(s).toString().toByteArray(Charsets.UTF_8)
        write(main, bytes)
        // A new day was closed out: refresh the last-good snapshot (at most about once a day).
        if (s.closedThroughDay != lastGoodDay) {
            runCatching {
                write(lastGood, bytes)
                lastGoodDay = s.closedThroughDay
            }
        }
    }

    private fun write(f: AtomicFile, bytes: ByteArray) {
        val out = f.startWrite()
        try {
            out.write(bytes)
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
            throw e
        }
    }

    /** Export for backup (Settings → Export). */
    fun exportJson(): String = encode(get()).toString(2)

    /**
     * Restore a backup (Settings → Import). Throws if [text] isn't a Nag backup, leaving the
     * current data untouched. The backup is settled like any restored data ([settleRestored]).
     */
    fun importJson(text: String, today: Long) {
        val o = JSONObject(text)
        require(o.has("tasks") && o.has("v")) { "Not a Pester backup" }
        val s = decode(o)
        val now = System.currentTimeMillis()
        // [today] is only a fallback for a clock that can't be read sensibly.
        val settled = runCatching { settleRestored(s, now) }.getOrElse {
            s.copy(nags = emptyMap(), closedThroughDay = maxOf(s.closedThroughDay, today))
        }
        update { settled.copy(sweepShownDay = it.sweepShownDay) }
    }

    /**
     * Makes restored data safe to resume: live nags are dropped, the days the data never saw
     * (and today so far) stay neutral instead of being marked missed, and today's occurrences
     * whose time already passed are marked started so they don't all fire at once. Later
     * occurrences today still nag normally.
     */
    private fun settleRestored(s: AppState, now: Long): AppState {
        val today = Clock.today(now)
        val past = Rules.occurrences(s, today)
            .filter { Clock.at(today, it.minuteOfDay) <= now && s.records[it.key] == null }
            .map { it.key }
        return s.copy(
            nags = emptyMap(),
            started = s.started + past,
            // Engine.advance only closes days after this, so the gap days stay neutral.
            closedThroughDay = maxOf(s.closedThroughDay, today),
        )
    }

    // ---------------- encoding ----------------

    private fun encode(s: AppState): JSONObject = JSONObject().apply {
        put("v", 1)
        installId?.let { put("dev", it) }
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
            put("pop", s.settings.popupsConfirmed)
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
        if (t.monthDay != null) put("dom", t.monthDay)
        if (t.endDay != null) put("end", t.endDay)
    }

    private fun encNag(n: Nag) = JSONObject().apply {
        put("key", n.key); put("t", n.taskId); put("d", n.day); put("m", n.minuteOfDay); put("at", n.scheduledAt)
        put("lvl", n.level); put("next", n.nextLevel); put("nextAt", n.nextAt); put("snz", n.snoozesUsed)
        put("top", n.topShows); put("quiet", n.quiet); put("show", n.showing)
    }

    /** Tolerant: one malformed entry is dropped instead of failing the whole file. */
    private fun decode(o: JSONObject): AppState {
        val tasks = o.optJSONArray("tasks").objects().mapNotNull { t ->
            runCatching {
                Task(
                    id = t.getString("id"),
                    title = t.getString("title"),
                    type = enumOr(t.optString("type"), TaskType.HABIT),
                    repeat = enumOr(t.optString("repeat"), RepeatKind.DAILY),
                    days = t.optJSONArray("days").ints().filter { it in 1..7 }.toSet(),
                    everyN = t.optInt("n", 2).coerceAtLeast(1),
                    perWeek = t.optInt("x", 3).coerceIn(1, 7),
                    minuteOfDay = t.getInt("min").coerceIn(0, 1439),
                    profile = enumOr(t.optString("profile"), Profile.STANDARD),
                    startDay = t.getLong("start"),
                    archived = t.optBoolean("archived"),
                    createdAt = t.optLong("created"),
                    monthDay = if (t.has("dom")) t.optInt("dom").coerceIn(1, 31) else null,
                    endDay = if (t.has("end")) t.optLong("end") else null,
                ).let { x -> if (x.endDay != null && x.endDay < x.startDay) x.copy(endDay = x.startDay) else x }
            }.getOrNull()
        }
        val extras = o.optJSONArray("extras").objects().mapNotNull {
            runCatching { Extra(it.getString("t"), it.getLong("d"), it.getInt("m").coerceIn(0, 1439)) }.getOrNull()
        }
        val records = mutableMapOf<String, Record>()
        o.optJSONObject("records")?.let { r ->
            r.keys().forEach { k ->
                runCatching {
                    val x = r.getJSONObject(k)
                    records[k] = Record(
                        enumOr(x.optString("o"), Outcome.DONE),
                        if (x.isNull("r")) null else x.optString("r"),
                        x.optLong("at"),
                    )
                }
            }
        }
        val nags = o.optJSONArray("nags").objects().mapNotNull { n ->
            runCatching {
                Nag(
                    key = n.getString("key"), taskId = n.getString("t"), day = n.getLong("d"),
                    minuteOfDay = n.getInt("m").coerceIn(0, 1439),
                    scheduledAt = n.getLong("at"), level = n.optInt("lvl"), nextLevel = n.optInt("next", 1),
                    nextAt = n.getLong("nextAt"), snoozesUsed = n.optInt("snz"), topShows = n.optInt("top"),
                    quiet = n.optBoolean("quiet"), showing = n.optBoolean("show"),
                )
            }.getOrNull()
        }.associateBy { it.key }
        val started = o.optJSONArray("started").strings().toSet()
        val so = o.optJSONObject("settings") ?: JSONObject()
        val d = Settings()
        val settings = Settings(
            quietStart = so.optInt("qs", d.quietStart).coerceIn(0, 1439),
            quietEnd = so.optInt("qe", d.quietEnd).coerceIn(0, 1439),
            sweepMinute = so.optInt("sw", d.sweepMinute).coerceIn(0, 1439),
            weeklySkips = so.optInt("skips", d.weeklySkips).coerceIn(0, 7),
            autostartConfirmed = so.optBoolean("auto"), onboarded = so.optBoolean("onb"),
            popupsConfirmed = so.optBoolean("pop"),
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
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray?.ints(): List<Int> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { runCatching { getInt(it) }.getOrNull() }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { runCatching { getString(it) }.getOrNull() }
}

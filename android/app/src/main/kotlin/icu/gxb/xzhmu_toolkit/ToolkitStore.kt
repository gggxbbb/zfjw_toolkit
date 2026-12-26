package icu.gxb.xzhmu_toolkit

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

private const val defaultProfile = "00000000-0000-0000-0000-000000000000"
internal const val teachingPlanKey = "teaching_plan"
internal const val recordOverridesKey = "record_overrides"
internal const val planOverridesKey = "plan_overrides"
internal const val dynamicColorFlag = "ui.dynamic_color"
internal const val showNonCurrentWeekCoursesFlag = "timetable.show_non_current_week"
internal const val showTimetableWeekendsFlag = "timetable.show_weekends"
internal const val autoSyncOnLaunchFlag = "sync.auto_on_launch"
internal const val autoSyncIntervalHoursKey = "sync.auto_interval_hours"
internal const val keepSessionAliveFlag = "sync.keep_session_alive"
internal const val backgroundSyncWifiOnlyFlag = "sync.wifi_only"
internal const val lastSilentSyncAtKey = "sync.last_silent_at"
internal const val creditRequirementsKey = "academic.credit_requirements"
internal const val visitPreparationsKey = "timetable.visit_preparations"

internal enum class Goal(val key: String, val label: String, val default: Double) {
    TotalTarget("jwgpa.targetGPA", "总 GPA 目标", 3.0),
    DegreeTarget("jwgpa.targetGPA.degree", "学位 GPA 目标", 3.0),
    TotalMinimum("jwgpa.minGPA.all", "总 GPA 最低要求", 2.0),
    DegreeMinimum("jwgpa.minGPA.degree", "学位 GPA 最低要求", 2.0),
}

internal val preferenceLabels = mapOf(
    teachingPlanKey to "教学计划", recordOverridesKey to "成绩修改", planOverridesKey to "教学计划修改",
    dynamicColorFlag to "系统动态配色",
    showNonCurrentWeekCoursesFlag to "显示非本周课程",
    showTimetableWeekendsFlag to "课表显示周末",
    autoSyncOnLaunchFlag to "启动时自动静默同步", autoSyncIntervalHoursKey to "自动同步间隔",
    keepSessionAliveFlag to "启动时静默刷新登录态", backgroundSyncWifiOnlyFlag to "仅在 Wi-Fi 下后台联网",
    lastSilentSyncAtKey to "最近一次静默检查",
    creditRequirementsKey to "分类学分要求", visitPreparationsKey to "见习准备",
) + Goal.entries.associate { it.key to it.label }

@Entity(tableName = "profiles")
internal data class Profile(
    @PrimaryKey val id: String, val name: String, val createdAt: Long, val rulePreset: String = "xzhmu",
)

@Entity(
    tableName = "grade_snapshots",
    foreignKeys = [ForeignKey(entity = Profile::class, parentColumns = ["id"], childColumns = ["profileId"])],
    indices = [Index(value = ["profileId", "capturedAt"])],
)
internal data class GradeSnapshot(
    @PrimaryKey val id: String, val profileId: String, val source: String, val capturedAt: Long, val records: List<CourseRecord>,
)

internal data class GradeHistoryEntry(val id: String, val source: String, val capturedAt: Long) {
    val sourceLabel get() = when (source) {
        "file" -> "HTML 文件"
        "manual" -> "手动录入"
        else -> "教务系统"
    }
}

@Entity(tableName = "timetable_terms")
internal data class StoredTerm(
    @PrimaryKey val id: String, val label: String, val startDay: Long, val weeks: Int, val checkedAt: Long,
) {
    fun toTerm() = TimetableTerm(id, label, LocalDate.ofEpochDay(startDay), weeks, checkedAt)
}

@Entity(
    tableName = "timetable_snapshots",
    foreignKeys = [ForeignKey(entity = StoredTerm::class, parentColumns = ["id"], childColumns = ["term"])],
    indices = [Index(value = ["term", "capturedAt"])],
)
internal data class StoredTimetable(
    @PrimaryKey val id: String, val term: String, val capturedAt: Long, val sessions: List<ClassSession>,
) {
    fun toVersion() = TimetableVersion(id, capturedAt, sessions)
}

@Entity(tableName = "settings")
internal data class Setting(@PrimaryKey val key: String, val json: String)

@Entity(tableName = "exam_schedules")
internal data class ExamSchedule(
    @PrimaryKey val id: String, val label: String, val checkedAt: Long, val exams: List<Exam>,
)

internal class SnapshotConverters {
    @TypeConverter fun encodeRecords(records: List<CourseRecord>) = JSONArray(records.map(CourseRecord::toJson)).toString()
    @TypeConverter fun decodeRecords(json: String) = JSONArray(json).objects().map { CourseRecord.fromJson(it) }
    @TypeConverter fun encodeSessions(sessions: List<ClassSession>) = JSONArray(sessions.map(ClassSession::toJson)).toString()
    @TypeConverter fun decodeSessions(json: String) = JSONArray(json).objects().map(ClassSession::fromJson)
    @TypeConverter fun encodeExams(exams: List<Exam>) = JSONArray(exams.map(Exam::toJson)).toString()
    @TypeConverter fun decodeExams(json: String) = JSONArray(json).objects().map(Exam::fromJson)
}

@Dao
internal interface ToolkitDao {
    @Query("SELECT * FROM profiles ORDER BY rowid")
    suspend fun profiles(): List<Profile>

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun ensureProfile(profile: Profile)

    @Insert suspend fun insertProfiles(profiles: List<Profile>)
    @Insert suspend fun insertGrades(snapshots: List<GradeSnapshot>)
    @Update suspend fun updateSnapshot(snapshot: GradeSnapshot)
    @Insert suspend fun insertVersions(snapshots: List<StoredTimetable>)
    @Upsert suspend fun putTerms(terms: List<StoredTerm>)
    @Upsert suspend fun putSetting(setting: Setting)
    @Upsert suspend fun putExams(schedules: List<ExamSchedule>)
    @Insert suspend fun insertChanges(changes: List<StoredChange>)
    @Upsert suspend fun putPending(pending: List<PendingTimetable>)
    @Upsert suspend fun putChecks(checks: List<SyncCheck>)

    @Query("SELECT * FROM academic_changes ORDER BY capturedAt DESC, id")
    suspend fun changes(): List<StoredChange>

    @Query("SELECT * FROM academic_changes ORDER BY capturedAt DESC, id ASC LIMIT :limit")
    suspend fun recentChanges(limit: Int): List<StoredChange>

    @Query("SELECT * FROM academic_changes WHERE isRead = 0 ORDER BY capturedAt DESC, id")
    suspend fun unreadChanges(): List<StoredChange>

    @Query("UPDATE academic_changes SET isRead = 1 WHERE id IN (:ids)")
    suspend fun markRead(ids: List<String>)

    @Query("SELECT * FROM pending_timetables ORDER BY capturedAt DESC, term DESC")
    suspend fun pending(): List<PendingTimetable>

    @Query("DELETE FROM pending_timetables WHERE term = :term")
    suspend fun deletePending(term: String)

    @Query("SELECT * FROM sync_checks ORDER BY checkedAt DESC, scope DESC")
    suspend fun checks(): List<SyncCheck>

    @Query("DELETE FROM academic_changes") suspend fun clearChanges()
    @Query("DELETE FROM pending_timetables") suspend fun clearPending()
    @Query("DELETE FROM sync_checks") suspend fun clearChecks()

    @Query("SELECT * FROM exam_schedules ORDER BY id DESC")
    suspend fun examSchedules(): List<ExamSchedule>

    @Query("DELETE FROM exam_schedules")
    suspend fun clearExams()

    @Query("SELECT * FROM grade_snapshots ORDER BY rowid")
    suspend fun gradeSnapshots(): List<GradeSnapshot>

    @Query("SELECT id, source, capturedAt FROM grade_snapshots WHERE profileId = :profile ORDER BY capturedAt DESC, rowid DESC")
    suspend fun gradeHistory(profile: String): List<GradeHistoryEntry>

    @Query("SELECT * FROM grade_snapshots WHERE id = :id AND profileId = :profile")
    suspend fun gradeSnapshot(id: String, profile: String): GradeSnapshot?

    @Query("SELECT * FROM timetable_terms ORDER BY id DESC")
    suspend fun terms(): List<StoredTerm>

    @Query("SELECT * FROM timetable_terms WHERE id = :id")
    suspend fun term(id: String): StoredTerm?

    @Query("SELECT * FROM timetable_snapshots ORDER BY rowid")
    suspend fun timetableSnapshots(): List<StoredTimetable>

    @Query("SELECT * FROM timetable_snapshots WHERE term = :term ORDER BY capturedAt DESC, rowid DESC")
    suspend fun timetableHistory(term: String): List<StoredTimetable>

    @Query("SELECT * FROM timetable_snapshots WHERE term = :term ORDER BY capturedAt DESC, rowid DESC LIMIT 1")
    suspend fun latestTimetable(term: String): StoredTimetable?

    @Query("SELECT * FROM timetable_snapshots WHERE term = :term ORDER BY capturedAt DESC, rowid DESC LIMIT 2")
    suspend fun recentTimetables(term: String): List<StoredTimetable>

    @Query("SELECT * FROM settings")
    suspend fun settings(): List<Setting>

    @Query("SELECT json FROM settings WHERE key = :key")
    suspend fun settingJson(key: String): String?

    @Query("DELETE FROM settings WHERE key = :key")
    suspend fun deleteSetting(key: String)

    @Query("DELETE FROM grade_snapshots")
    suspend fun clearGrades()

    @Query("DELETE FROM timetable_snapshots")
    suspend fun clearVersions()

    @Query("DELETE FROM profiles")
    suspend fun clearProfiles()

    @Query("DELETE FROM timetable_terms")
    suspend fun clearTerms()
}

@Database(
    entities = [Profile::class, GradeSnapshot::class, StoredTerm::class, StoredTimetable::class, Setting::class,
        ExamSchedule::class, PendingTimetable::class, StoredChange::class, SyncCheck::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(SnapshotConverters::class)
internal abstract class ToolkitDatabase : RoomDatabase() {
    abstract fun dao(): ToolkitDao

    companion object {
        fun open(context: Context): ToolkitDatabase =
            Room.databaseBuilder(context.applicationContext, ToolkitDatabase::class.java, "xzhmu-toolkit.db").build()

        suspend fun <T> withDatabase(context: Context, work: suspend (ToolkitDatabase) -> T): T {
            val db = open(context)
            try {
                return work(db)
            } finally {
                db.close()
            }
        }
    }
}

internal data class ToolkitData(
    val rawGrades: List<CourseRecord>,
    val gradeHistory: List<GradeHistoryEntry>,
    val rawPlan: TeachingPlan?,
    val recordOverrides: RecordOverrides,
    val planOverrides: PlanOverrides,
    val goals: Map<Goal, Double>,
    val terms: List<TimetableTerm>,
    val exams: List<ExamSchedule>,
    val dynamicColorEnabled: Boolean = true,
    val syncPreferences: SyncPreferences = SyncPreferences(),
    val showNonCurrentWeekCourses: Boolean = false,
    val showTimetableWeekends: Boolean = true,
    val unreadChanges: List<AcademicChange> = emptyList(),
    val pendingTimetables: List<PendingTimetable> = emptyList(),
    val lastModuleChecks: Map<CaptureKind, ModuleSyncState> = emptyMap(),
    val creditRequirements: Map<CreditGroup, Double> = emptyMap(),
    val visitPreparations: Map<String, VisitPreparation> = emptyMap(),
) {
    val grades = recordOverrides.applyTo(rawGrades)
    val stats = if (gradeHistory.isEmpty() && grades.isEmpty()) null else computeStats(grades)
    val plan = when {
        rawPlan != null -> planOverrides.applyTo(rawPlan)
        planOverrides != PlanOverrides() -> planOverrides.applyTo(TeachingPlan("", 0.0, emptyList()))
        else -> null
    }
}

internal class ToolkitStore(private val db: ToolkitDatabase) {
    private val dao = db.dao()

    suspend fun load(): ToolkitData = db.withTransaction {
        val history = dao.gradeHistory(defaultProfile)
        val settings = settings()
        val exams = dao.examSchedules()
        val examsByTerm = exams.associateBy(ExamSchedule::id)
        val terms = dao.terms().map { stored ->
            val term = stored.toTerm()
            val examWeek = lastExamWeek(term.monday, examsByTerm[term.id]?.exams.orEmpty())
            term.copy(weeks = maxOf(term.configuredWeeks, examWeek))
        }
        ToolkitData(
            history.firstOrNull()?.let { gradesFor(it.id) }.orEmpty(), history,
            settings.optJSONObject(teachingPlanKey)?.let(TeachingPlan::fromJson),
            RecordOverrides.fromJson(settings.optJSONObject(recordOverridesKey)),
            PlanOverrides.fromJson(settings.optJSONObject(planOverridesKey)),
            Goal.entries.associateWith { goal ->
                val stored = (settings.value(goal.key) as Number?)?.toDouble()
                stored?.takeIf { it > 0 || goal == Goal.TotalMinimum || goal == Goal.DegreeMinimum } ?: goal.default
            },
            terms, exams,
            unreadChanges = dao.unreadChanges().map(StoredChange::toChange),
            pendingTimetables = dao.pending(),
            lastModuleChecks = dao.checks().distinctBy { it.scope.substringBefore('/') }.associate {
                val kind = CaptureKind.valueOf(it.scope.substringBefore('/'))
                kind to ModuleSyncState(kind, SyncStep.Complete, it.checkedAt, it.summary)
            },
            dynamicColorEnabled = settings.optBoolean(dynamicColorFlag, true),
            showNonCurrentWeekCourses = settings.optBoolean(showNonCurrentWeekCoursesFlag, false),
            showTimetableWeekends = settings.optBoolean(showTimetableWeekendsFlag, true),
            creditRequirements = readCreditRequirements(settings.optJSONObject(creditRequirementsKey)),
            visitPreparations = readVisitPreparations(settings.optJSONObject(visitPreparationsKey)),
            syncPreferences = SyncPreferences(
                autoOnLaunch = settings.optBoolean(autoSyncOnLaunchFlag, false),
                intervalHours = settings.optInt(autoSyncIntervalHoursKey, 12),
                keepSessionAlive = settings.optBoolean(keepSessionAliveFlag, false),
                wifiOnly = settings.optBoolean(backgroundSyncWifiOnlyFlag, false),
                lastSilentAt = settings.optLong(lastSilentSyncAtKey, 0),
            ),
        )
    }

    suspend fun saveGrades(source: String, records: List<CourseRecord>) = db.withTransaction {
        require(records.isNotEmpty()) { "未读取到有效成绩" }
        val now = Instant.now().epochSecond
        dao.ensureProfile(Profile(defaultProfile, "默认档案", now))
        dao.insertGrades(listOf(GradeSnapshot(UUID.randomUUID().toString(), defaultProfile, source, now, records)))
    }

    suspend fun gradesFor(id: String): List<CourseRecord> =
        checkNotNull(dao.gradeSnapshot(id, defaultProfile)) { "成绩快照已不存在" }.records

    suspend fun setSetting(key: String, value: Any?) {
        require(key in preferenceLabels)
        if (value == null) dao.deleteSetting(key) else dao.putSetting(Setting(key, JSONArray(listOf(value)).toString()))
    }

    suspend fun saveGoals(goals: Map<Goal, Double?>) = db.withTransaction {
        goals.forEach { (goal, value) -> setSetting(goal.key, value) }
    }

    suspend fun saveCreditRequirements(total: Double?, categories: Map<CreditGroup, Double>) = db.withTransaction {
        require(total == null || total.isFinite() && total > 0)
        val overrides = PlanOverrides.fromJson(settings().optJSONObject(planOverridesKey))
        setSetting(planOverridesKey, overrides.copy(graduationCredits = total).toJson())
        val requirements = JSONObject()
        categories.forEach { (group, value) ->
            require(value.isFinite() && value >= 0)
            requirements.put(group.name, value)
        }
        setSetting(creditRequirementsKey, requirements.takeIf { categories.isNotEmpty() })
    }

    suspend fun savePreparation(id: String, preparation: VisitPreparation?) = db.withTransaction {
        val all = settings().optJSONObject(visitPreparationsKey) ?: JSONObject()
        if (preparation == null) all.remove(id) else all.put(id, preparation.toJson())
        setSetting(visitPreparationsKey, all.takeIf { it.length() > 0 })
    }

    suspend fun saveExams(capture: ExamCapture) {
        dao.putExams(listOf(ExamSchedule(capture.term, capture.label, Instant.now().epochSecond, capture.exams)))
    }

    suspend fun applyOnlineCapture(batch: CaptureBatch, capturedAt: Long, issues: List<String> = emptyList()):
        Map<CaptureKind, String> = db.withTransaction {
        val checks = dao.checks().associateBy(SyncCheck::scope)
        val summaries = mutableMapOf<CaptureKind, String>()
        for (kind in CaptureKind.entries.filter(batch::contains)) {
            val term = when (kind) {
                CaptureKind.Exams -> batch.exams?.term
                CaptureKind.Timetable -> batch.timetable?.term
                else -> null
            }
            val scope = if (term == null) kind.name else "${kind.name}/$term"
            val last = checks[scope]
            if (last != null && last.checkedAt > capturedAt) {
                summaries[kind] = last.summary
                continue
            }
            val summary = when (kind) {
                CaptureKind.Grades -> applyGrades(checkNotNull(batch.grades), capturedAt)
                CaptureKind.Plan -> applyPlan(checkNotNull(batch.plan), capturedAt)
                CaptureKind.Exams -> applyExams(checkNotNull(batch.exams), capturedAt)
                CaptureKind.Timetable -> applyTimetable(checkNotNull(batch.timetable), batch.calendars, capturedAt)
            }
            dao.putChecks(listOf(SyncCheck(scope, capturedAt, summary)))
            summaries[kind] = summary
        }
        if (issues.isEmpty() && summaries.size == CaptureKind.entries.size) {
            setSetting(lastSilentSyncAtKey, maxOf(settings().optLong(lastSilentSyncAtKey), capturedAt))
        }
        summaries
    }

    private suspend fun recordChanges(kind: CaptureKind, term: String?, at: Long, changes: List<ChangeDetail>): String {
        if (changes.isEmpty()) return "无变化"
        dao.insertChanges(changes.map { it.stored(kind, term, at) })
        return "更新 ${changes.size} 项"
    }

    private suspend fun applyGrades(records: List<CourseRecord>, at: Long): String {
        val previous = dao.gradeHistory(defaultProfile).firstOrNull()?.let { checkNotNull(dao.gradeSnapshot(it.id, defaultProfile)) }
        val changes = previous?.let {
            val overrides = RecordOverrides.fromJson(settings().optJSONObject(recordOverridesKey))
            gradeChanges(it.records, records, overrides)
        }.orEmpty()
        if (previous == null || changes.isNotEmpty()) {
            dao.ensureProfile(Profile(defaultProfile, "默认档案", at))
            dao.insertGrades(listOf(GradeSnapshot(UUID.randomUUID().toString(), defaultProfile, "webview", at, records)))
        } else {
            // 为旧快照补齐课程性质，保留记录顺序、采集时间和历史标识。
            val categories = records.groupBy(CourseRecord::recordKey).mapValues { (_, rows) ->
                rows.mapNotNull(CourseRecord::kcxzmc).distinct().singleOrNull()
            }
            val enriched = previous.records.map { it.copy(kcxzmc = categories[it.recordKey] ?: it.kcxzmc) }
            if (enriched != previous.records) dao.updateSnapshot(previous.copy(records = enriched))
        }
        return if (previous == null) "已保存 ${records.size} 条成绩" else recordChanges(CaptureKind.Grades, null, at, changes)
    }

    private suspend fun applyPlan(plan: TeachingPlan, at: Long): String {
        val old = settings().optJSONObject(teachingPlanKey)?.let(TeachingPlan::fromJson)
        val changes = old?.let { teachingPlanChanges(it, plan) }.orEmpty()
        if (old == null || changes.isNotEmpty()) {
            setSetting(teachingPlanKey, plan.copy(savedAt = at).toJson())
        } else if (old.sourceId != plan.sourceId || old.courses.any { it.nature.isBlank() }) {
            val byKey = plan.courses.associateBy(PlannedCourse::key)
            val enriched = old.copy(sourceId = plan.sourceId, courses = old.courses.map { course ->
                if (course.nature.isBlank()) course.copy(nature = byKey[course.key]?.nature.orEmpty()) else course
            })
            if (old != enriched) setSetting(teachingPlanKey, enriched.toJson())
        }
        return if (old == null) "已保存教学计划" else recordChanges(CaptureKind.Plan, null, at, changes)
    }

    private suspend fun applyExams(capture: ExamCapture, at: Long): String {
        val old = dao.examSchedules().firstOrNull { it.id == capture.term }
        val changes = old?.let { examChanges(it.exams, capture.exams) }.orEmpty()
        dao.putExams(listOf(ExamSchedule(capture.term, capture.label, at,
            if (old != null && changes.isEmpty()) old.exams else capture.exams)))
        return if (old == null) "已保存 ${capture.exams.size} 场考试" else recordChanges(CaptureKind.Exams, capture.term, at, changes)
    }

    private suspend fun applyTimetable(capture: TimetableCapture, calendars: Map<String, TermCalendar>, at: Long): String {
        val term = dao.term(capture.term)
        val pending = if (term == null || calendars.isNotEmpty()) dao.pending() else emptyList()
        for (saved in pending) {
            val calendar = calendars[saved.term] ?: continue
            if (saved.term != capture.term && saved.capturedAt <= at && dao.term(saved.term) == null) {
                activateTimetable(saved, calendar)
                recordConfiguredTerm(saved)
            }
        }
        val previous = if (term == null) pending.firstOrNull { it.term == capture.term }?.sessions
            else dao.latestTimetable(capture.term)?.sessions
        val changes = previous?.let { timetableChanges(it, capture.sessions) }.orEmpty()
        val calendar = calendars[capture.term]
        if (term == null) {
            val latest = PendingTimetable(capture.term, capture.label,
                if (previous != null && changes.isEmpty()) previous else capture.sessions, at)
            if (calendar == null) dao.putPending(listOf(latest))
            else activateTimetable(latest, calendar)
        } else {
            dao.putTerms(listOf(term.copy(label = capture.label, weeks = maxOf(term.weeks, capture.sessions.lastWeek()), checkedAt = at)))
            if (changes.isNotEmpty() || previous == null) {
                dao.insertVersions(listOf(StoredTimetable(UUID.randomUUID().toString(), term.id, at, capture.sessions)))
            }
        }
        return when {
            changes.isNotEmpty() -> recordChanges(CaptureKind.Timetable, capture.term, at, changes)
            term == null && calendar == null -> "已保存，待设置学期起始日期"
            term == null || previous == null -> "已保存课表"
            else -> "无变化"
        }
    }

    suspend fun recentChanges(limit: Int = 100): List<StoredChange> {
        require(limit >= 0) { "查询条数须为非负数" }
        return dao.recentChanges(limit)
    }

    suspend fun markChangesRead(ids: List<String>) = db.withTransaction {
        ids.distinct().chunked(500).forEach { dao.markRead(it) }
    }

    suspend fun configurePendingTerm(term: String, monday: LocalDate, weeks: Int) = db.withTransaction {
        val pending = checkNotNull(dao.pending().firstOrNull { it.term == term }) { "待设置的学期已变化，请重新打开" }
        activateTimetable(pending, monday, weeks)
        recordConfiguredTerm(pending)
    }

    private suspend fun activateTimetable(pending: PendingTimetable, calendar: TermCalendar) {
        val weeks = maxOf(calendar.weeks ?: 1, pending.sessions.lastWeek())
        activateTimetable(pending, calendar.monday, weeks)
    }

    private suspend fun activateTimetable(pending: PendingTimetable, monday: LocalDate, weeks: Int) {
        val term = pending.term
        validateTerm(monday, weeks, pending.sessions.lastWeek())
        dao.putTerms(listOf(StoredTerm(term, pending.label, monday.toEpochDay(), weeks, pending.capturedAt)))
        dao.insertVersions(listOf(StoredTimetable(UUID.randomUUID().toString(), term, pending.capturedAt, pending.sessions)))
        dao.deletePending(term)
    }

    private suspend fun recordConfiguredTerm(pending: PendingTimetable) {
        dao.putChecks(listOf(SyncCheck("${CaptureKind.Timetable.name}/${pending.term}", pending.capturedAt, "已保存课表")))
    }

    private suspend fun settings(): JSONObject {
        val saved = dao.settings().filter { it.key in preferenceLabels }.associate { it.key to JSONArray(it.json).get(0) }
        return jsonObject(*preferenceLabels.keys.map { it to saved[it] }.toTypedArray())
    }

    suspend fun timetableHistory(term: String) = dao.timetableHistory(term).map(StoredTimetable::toVersion)
    suspend fun latestTimetable(term: String) = dao.latestTimetable(term)?.toVersion()
    suspend fun recentTimetables(term: String) = dao.recentTimetables(term).map(StoredTimetable::toVersion)

    suspend fun saveTermSettings(term: String, monday: LocalDate, weeks: Int) = db.withTransaction {
        val current = checkNotNull(dao.term(term)) { "学期已不存在" }
        val courseWeek = dao.latestTimetable(term)?.sessions.orEmpty().lastWeek()
        validateTerm(monday, weeks, courseWeek)
        dao.putTerms(listOf(current.copy(startDay = monday.toEpochDay(), weeks = weeks)))
    }

    suspend fun saveTimetable(capture: TimetableCapture, monday: LocalDate, weeks: Int, expectedVersion: String?) = db.withTransaction {
        val previous = dao.latestTimetable(capture.term)
        check(expectedVersion == previous?.id) { "本机课表已变化，请重新采集并核对" }
        val now = Instant.now().epochSecond
        val unchanged = previous != null && previous.sessions.fingerprint() == capture.sessions.fingerprint()
        if (unchanged) {
            val term = checkNotNull(dao.term(capture.term))
            dao.putTerms(listOf(term.copy(checkedAt = now)))
        } else {
            validateTerm(monday, weeks, capture.sessions.lastWeek())
            dao.putTerms(listOf(StoredTerm(capture.term, capture.label, monday.toEpochDay(), weeks, now)))
            dao.insertVersions(listOf(StoredTimetable(UUID.randomUUID().toString(), capture.term, now, capture.sessions)))
        }
    }

    suspend fun exportBackup(): BackupDocument = db.withTransaction { exportDocument() }
    suspend fun previewBackup(incoming: BackupDocument) = previewBackup(incoming, exportBackup())

    private suspend fun exportDocument(): BackupDocument = BackupDocument.create(jsonObject(
        "profiles" to JSONArray(dao.profiles().map { profile ->
            jsonObject("id" to profile.id, "name" to profile.name, "createdAt" to iso(profile.createdAt), "rulePreset" to profile.rulePreset)
        }),
        "snapshots" to JSONArray(dao.gradeSnapshots().map { snapshot ->
            jsonObject("id" to snapshot.id, "profileId" to snapshot.profileId, "source" to snapshot.source,
                "capturedAt" to iso(snapshot.capturedAt), "records" to JSONArray(snapshot.records.map(CourseRecord::toJson)))
        }),
        "terms" to JSONArray(dao.terms().map { entry ->
            jsonObject("id" to entry.id, "label" to entry.label, "monday" to "${LocalDate.ofEpochDay(entry.startDay)}T00:00:00",
                "weeks" to entry.weeks, "checkedAt" to iso(entry.checkedAt))
        }),
        "versions" to JSONArray(dao.timetableSnapshots().map { version ->
            jsonObject("id" to version.id, "term" to version.term, "capturedAt" to iso(version.capturedAt),
                "sessions" to JSONArray(version.sessions.map(ClassSession::toJson)))
        }),
        "exams" to JSONArray(dao.examSchedules().map { schedule ->
            jsonObject("id" to schedule.id, "label" to schedule.label, "checkedAt" to iso(schedule.checkedAt),
                "exams" to JSONArray(schedule.exams.map(Exam::toJson)))
        }),
        "pendingTimetables" to JSONArray(dao.pending().map {
            jsonObject("id" to it.term, "label" to it.label, "capturedAt" to iso(it.capturedAt),
                "sessions" to JSONArray(it.sessions.map(ClassSession::toJson)))
        }),
        "academicChanges" to JSONArray(dao.changes().map {
            jsonObject("id" to it.id, "kind" to it.kind, "term" to it.term, "action" to it.action, "title" to it.title,
                "capturedAt" to iso(it.capturedAt), "payload" to JSONObject(it.payload), "isRead" to it.isRead)
        }),
        "syncChecks" to JSONArray(dao.checks().map {
            jsonObject("id" to it.scope, "checkedAt" to iso(it.checkedAt), "summary" to it.summary)
        }),
        "preferences" to settings(),
    ))

    suspend fun restoreBackup(preview: BackupPreview, replace: Boolean) = db.withTransaction {
        val current = exportDocument()
        check(canonical(current.data) == canonical(preview.local.data)) { "本机数据已变化，请重新选择备份并核对预览" }
        val checked = previewBackup(BackupDocument.parse(preview.incoming.encode()), current)
        check(replace || checked.conflicts.isEmpty()) { "存在冲突，无法合并" }
        val target = if (replace) checked.incoming.data else checked.merged
        dao.clearGrades()
        dao.clearVersions()
        dao.clearProfiles()
        dao.clearTerms()
        dao.clearExams()
        dao.clearPending()
        dao.clearChanges()
        dao.clearChecks()
        dao.insertProfiles(target.getJSONArray("profiles").objects().map {
            Profile(it.getString("id"), it.getString("name"), timestamp(it.getString("createdAt")).epochSecond, it.getString("rulePreset"))
        })
        dao.insertGrades(target.getJSONArray("snapshots").objects().map {
            GradeSnapshot(it.getString("id"), it.getString("profileId"), it.getString("source"),
                timestamp(it.getString("capturedAt")).epochSecond,
                it.getJSONArray("records").objects().map { record -> CourseRecord.fromJson(record) })
        })
        dao.putTerms(target.getJSONArray("terms").objects().map {
            StoredTerm(it.getString("id"), it.getString("label"), backupDate(it.getString("monday")).toLocalDate().toEpochDay(),
                it.getInt("weeks"), timestamp(it.getString("checkedAt")).epochSecond)
        })
        dao.insertVersions(target.getJSONArray("versions").objects().map {
            StoredTimetable(it.getString("id"), it.getString("term"), timestamp(it.getString("capturedAt")).epochSecond,
                it.getJSONArray("sessions").objects().map(ClassSession::fromJson))
        })
        dao.putExams(target.getJSONArray("exams").objects().map {
            ExamSchedule(it.getString("id"), it.getString("label"), timestamp(it.getString("checkedAt")).epochSecond,
                it.getJSONArray("exams").objects().map(Exam::fromJson))
        })
        dao.putPending(target.getJSONArray("pendingTimetables").objects().map {
            PendingTimetable(it.getString("id"), it.getString("label"), it.getJSONArray("sessions").objects().map(ClassSession::fromJson),
                timestamp(it.getString("capturedAt")).epochSecond)
        })
        dao.insertChanges(target.getJSONArray("academicChanges").objects().map {
            StoredChange(it.getString("id"), it.getString("kind"), it.value("term") as String?, it.getString("action"),
                it.getString("title"), timestamp(it.getString("capturedAt")).epochSecond, it.getJSONObject("payload").toString(),
                it.getBoolean("isRead"))
        })
        dao.putChecks(target.getJSONArray("syncChecks").objects().map {
            SyncCheck(it.getString("id"), timestamp(it.getString("checkedAt")).epochSecond, it.getString("summary"))
        })
        val preferences = target.getJSONObject("preferences")
        preferenceLabels.keys.forEach { setSetting(it, preferences.value(it)) }
    }
}

private fun iso(epoch: Long) = Instant.ofEpochSecond(epoch).toString()

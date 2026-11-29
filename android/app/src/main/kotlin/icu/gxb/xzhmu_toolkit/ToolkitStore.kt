package icu.gxb.xzhmu_toolkit

import android.content.Context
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
    @Insert suspend fun insertVersions(snapshots: List<StoredTimetable>)
    @Upsert suspend fun putTerms(terms: List<StoredTerm>)
    @Upsert suspend fun putSetting(setting: Setting)
    @Upsert suspend fun putExams(schedules: List<ExamSchedule>)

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
    entities = [Profile::class, GradeSnapshot::class, StoredTerm::class, StoredTimetable::class, Setting::class, ExamSchedule::class],
    version = 1,
)
@TypeConverters(SnapshotConverters::class)
internal abstract class ToolkitDatabase : RoomDatabase() {
    abstract fun dao(): ToolkitDao

    companion object {
        fun open(context: Context): ToolkitDatabase =
            Room.databaseBuilder(context.applicationContext, ToolkitDatabase::class.java, "xzhmu-toolkit.db").build()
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
            dynamicColorEnabled = settings.optBoolean(dynamicColorFlag, true),
            showNonCurrentWeekCourses = settings.optBoolean(showNonCurrentWeekCoursesFlag, false),
            showTimetableWeekends = settings.optBoolean(showTimetableWeekendsFlag, true),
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

    suspend fun saveExams(capture: ExamCapture) {
        dao.putExams(listOf(ExamSchedule(capture.term, capture.label, Instant.now().epochSecond, capture.exams)))
    }

    suspend fun saveCapture(batch: CaptureBatch, review: TimetableReview?, monday: LocalDate?, weeks: Int) = db.withTransaction {
        batch.grades?.let { saveGrades(batch.gradeSource, it) }
        batch.plan?.let { setSetting(teachingPlanKey, it.copy(savedAt = Instant.now().epochSecond).toJson()) }
        batch.exams?.let { saveExams(it) }
        batch.timetable?.let { capture ->
            checkNotNull(review) { "请先核对课表" }
            saveTimetable(capture, checkNotNull(monday) { "请选择学期起始日期" }, weeks, review.previous?.id)
        }
    }

    suspend fun inspectSilentCapture(batch: CaptureBatch, capturedAt: Long, issues: List<String>): SilentSyncComparison = db.withTransaction {
        val current = load()
        val summaries = mutableMapOf<CaptureKind, String>()
        val grades = batch.grades?.let {
            val changed = changedGradeCount(current.rawGrades, it)
            summaries[CaptureKind.Grades] = if (changed == 0) "无变化" else "更新 $changed 条成绩记录"
            it.takeIf { changed > 0 }
        }
        val plan = batch.plan?.let {
            val previous = current.rawPlan
            val changed = previous == null || previous.sourceId != it.sourceId || previous.programName != it.programName ||
                previous.graduationCredits != it.graduationCredits || !sameRecords(previous.courses, it.courses)
            summaries[CaptureKind.Plan] = if (changed) "教学计划更新" else "无变化"
            it.takeIf { changed }
        }
        val existingExams = batch.exams?.let { captured -> current.exams.firstOrNull { it.id == captured.term } }
        val exams = batch.exams?.let {
            val changed = existingExams == null || existingExams.label != it.label || !sameRecords(existingExams.exams, it.exams)
            summaries[CaptureKind.Exams] = if (changed) "考表更新" else "无变化"
            it.takeIf { changed }
        }
        val timetable = batch.timetable?.let {
            val term = current.terms.firstOrNull { term -> term.id == it.term }
            val previous = latestTimetable(it.term)
            val changes = diffTimetable(previous?.sessions.orEmpty(), it.sessions)
            summaries[CaptureKind.Timetable] = when {
                term == null -> "新学期课表"
                changes.isNotEmpty() -> "更新 ${changes.size} 个课次"
                else -> "无变化"
            }
            TimetableReview(it, term, previous, changes).takeIf { term == null || changes.isNotEmpty() }
        }
        val pending = PendingSyncReview(
            capturedAt, CaptureBatch(grades, plan = plan, exams = exams, timetable = timetable?.capture), timetable,
            SyncReviewBaseline(current.gradeHistory.firstOrNull()?.id, current.rawPlan, existingExams?.exams), issues,
        ).takeIf(PendingSyncReview::hasAnyUpdate)
        if (pending == null) {
            if (existingExams != null) dao.putExams(listOf(existingExams.copy(checkedAt = maxOf(capturedAt, existingExams.checkedAt))))
            batch.timetable?.let { captured -> dao.term(captured.term)?.let {
                dao.putTerms(listOf(it.copy(checkedAt = maxOf(capturedAt, it.checkedAt))))
            } }
            if (issues.isEmpty() && summaries.size == CaptureKind.entries.size) setSetting(lastSilentSyncAtKey, capturedAt)
        }
        SilentSyncComparison(pending, summaries)
    }

    suspend fun savePendingSync(review: PendingSyncReview, monday: LocalDate?, weeks: Int) = db.withTransaction {
        val current = load()
        check(!review.hasGradeChanges || current.gradeHistory.firstOrNull()?.id == review.baseline.gradeSnapshot) {
            "本机成绩已变化，请重新同步并核对"
        }
        check(!review.hasPlanChanges || current.rawPlan == review.baseline.plan) { "本机教学计划已变化，请重新同步并核对" }
        review.batch.exams?.let { captured ->
            check(current.exams.firstOrNull { it.id == captured.term }?.exams == review.baseline.exams) {
                "本机考表已变化，请重新同步并核对"
            }
        }
        review.timetableReview?.let { captured ->
            val term = current.terms.firstOrNull { it.id == captured.capture.term }
            check(term?.monday == captured.term?.monday && term?.configuredWeeks == captured.term?.configuredWeeks) {
                "本机学期设置已变化，请重新同步并核对"
            }
        }
        saveCapture(review.batch, review.timetableReview, monday, weeks)
        if (review.issues.isEmpty()) setSetting(lastSilentSyncAtKey, review.capturedAt)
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
        val exams = dao.examSchedules().firstOrNull { it.id == term }?.exams.orEmpty()
        validateTerm(monday, weeks, maxOf(courseWeek, lastExamWeek(monday, exams)))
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
        val preferences = target.getJSONObject("preferences")
        preferenceLabels.keys.forEach { setSetting(it, preferences.value(it)) }
    }
}

private fun iso(epoch: Long) = Instant.ofEpochSecond(epoch).toString()

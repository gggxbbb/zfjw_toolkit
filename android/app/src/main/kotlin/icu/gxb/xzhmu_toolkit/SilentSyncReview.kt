package icu.gxb.xzhmu_toolkit

internal data class SyncReviewBaseline(
    val gradeSnapshot: String?,
    val plan: TeachingPlan?,
    val exams: List<Exam>?,
)

internal data class PendingSyncReview(
    val capturedAt: Long,
    val batch: CaptureBatch,
    val timetableReview: TimetableReview?,
    val baseline: SyncReviewBaseline,
    val issues: List<String>,
) {
    val hasGradeChanges get() = batch.grades != null
    val hasPlanChanges get() = batch.plan != null
    val hasExamChanges get() = batch.exams != null
    val timetableChangeCount get() = timetableReview?.changes?.size ?: 0
    val updateCount get() = listOf(hasGradeChanges, hasPlanChanges, hasExamChanges, timetableReview != null).count { it }
    val hasAnyUpdate get() = updateCount > 0
}

internal data class SilentSyncComparison(
    val pending: PendingSyncReview?,
    val summaries: Map<CaptureKind, String>,
)

internal fun <T> sameRecords(current: List<T>, incoming: List<T>) =
    current.groupingBy { it }.eachCount() == incoming.groupingBy { it }.eachCount()

internal fun changedGradeCount(current: List<CourseRecord>, incoming: List<CourseRecord>): Int {
    val old = current.groupingBy { it }.eachCount()
    val fresh = incoming.groupingBy { it }.eachCount()
    val added = fresh.entries.sumOf { (record, count) -> (count - old.getOrDefault(record, 0)).coerceAtLeast(0) }
    val removed = old.entries.sumOf { (record, count) -> (count - fresh.getOrDefault(record, 0)).coerceAtLeast(0) }
    return maxOf(added, removed)
}

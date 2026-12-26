package icu.gxb.xzhmu_toolkit

internal data class HeadlessCaptureOutcome(
    val batch: CaptureBatch?,
    val modules: List<ModuleSyncState>,
    val sessions: CampusSessions,
    val issues: List<String>,
)

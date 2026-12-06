package icu.gxb.xzhmu_toolkit

internal data class HeadlessCaptureOutcome(
    val batch: CaptureBatch?,
    val modules: List<ModuleSyncState>,
    val sessionVerified: Boolean,
    val needsAuth: Boolean,
    val issues: List<String>,
)

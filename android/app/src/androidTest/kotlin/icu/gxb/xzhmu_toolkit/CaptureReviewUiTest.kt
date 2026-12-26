package icu.gxb.xzhmu_toolkit

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureReviewUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun reviewsBothSemestersAndSavesAllImportedGradesFromTheFixedButton() = withModel { model ->
        val document = Jsoup.parse("""<table id="tabGrid"><tbody></tbody></table>""")
        val body = checkNotNull(document.selectFirst("tbody"))
        for (index in 1..48) {
            val recent = index <= 24
            val fields = mapOf(
                "kch" to "MED$index", "kcmc" to "医学课程 $index",
                "cj" to if (recent) "优秀" else "", "bfzcj" to if (recent) "91" else "85",
                "xnm" to "2025", "xqm" to if (recent) "12" else "3", "xnmmc" to "2025-2026",
                "xqmmc" to if (recent) "2" else "第一学期",
            )
            val row = body.appendElement("tr").addClass("jqgrow")
            fields.forEach { (key, value) -> row.appendElement("td").attr("aria-describedby", "tabGrid_$key").text(value) }
        }
        val records = parseGradeHtml(document.outerHtml())
        val previousSnapshots = runBlocking { model.store.load().gradeHistory.map { it.id }.toSet() }
        compose.setContent {
            ToolkitTheme {
                CompositionLocalProvider(LocalBusy provides model.busy) {
                    GradeImportReview(records) { model.update({ saveGrades("file", records) }) }
                }
            }
        }
        val list = compose.onNode(hasScrollAction())
        list.performScrollToNode(hasText("2025-2026 第2学期"))
        list.performScrollToNode(hasText(records.first().name))
        compose.onAllNodes(hasText("优秀")).onFirst().assertIsDisplayed()
        val save = compose.onNodeWithText("保存导入成绩").assertIsDisplayed()
        val position = save.getUnclippedBoundsInRoot()
        list.performScrollToNode(hasText("2025-2026 第一学期"))
        list.performScrollToNode(hasText(records.last().name))
        compose.onAllNodes(hasText("85")).onFirst().assertIsDisplayed()
        assertEquals(position, save.assertIsDisplayed().getUnclippedBoundsInRoot())
        captureReviewScreen("ui-audit-grade-import")
        save.performClick()
        compose.waitUntil(5_000) {
            compose.runOnIdle { !model.busy && model.data?.gradeHistory?.any { it.id !in previousSnapshots } == true }
        }
        val snapshot = runBlocking { model.store.load().gradeHistory.single { it.id !in previousSnapshots } }
        assertEquals("file", snapshot.source)
        assertEquals(records, runBlocking { model.store.gradesFor(snapshot.id) })
    }

    @Test
    fun viewingPendingSyncPreservesItsTaskAndWritesTheNewSnapshotOnce() = withModel { model ->
        val before = runBlocking { model.store.load() }
        val checkedAt = maxOf(Instant.now().epochSecond, before.gradeHistory.maxOfOrNull { it.capturedAt } ?: 0L,
            before.lastModuleChecks[CaptureKind.Grades]?.checkedAt ?: 0L) + 1
        val original = CourseRecord(kch = "OBSERVER", kcmc = "医学导论", cj = "80")
        runBlocking(Dispatchers.Main) { model.startOnlineSave(CaptureBatch(grades = listOf(original)), emptyList(), checkedAt).await() }
        val previous = compose.runOnUiThread { model.backgroundSync }
        assertEquals(SyncIndicatorStatus.UpToDate, previous.status)
        val previousIds = runBlocking { model.store.load().gradeHistory.map { it.id }.toSet() }
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            ToolkitTheme { ToolkitApp(model, nav) }
        }
        val database = ToolkitDatabase.open(compose.activity.applicationContext)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val transactionFinished = CompletableDeferred<Unit>()
        try {
            compose.runOnIdle {
                model.run(operation = {
                    database.withTransaction {
                        database.dao().checks()
                        entered.complete(Unit)
                        release.await()
                    }
                }, onFailure = { transactionFinished.completeExceptionally(IllegalStateException(it)) },
                    onSuccess = { transactionFinished.complete(Unit) })
            }
            compose.waitUntil(5_000) { entered.isCompleted }
            val revised = original.copy(cj = "93")
            val save = compose.runOnIdle { model.startOnlineSave(CaptureBatch(grades = listOf(revised)), emptyList(), checkedAt + 1) }
            assertTrue(save.isActive)
            compose.runOnIdle { nav.openToolkitDetail(model, Destination.SyncProgress) }
            compose.onNodeWithText("同步进度").assertIsDisplayed()
            assertEquals(previous, compose.runOnIdle { model.backgroundSync })
            assertTrue(save.isActive)
            release.complete(Unit)
            runBlocking { save.await() }
            val newHistory = runBlocking { model.store.load().gradeHistory.filter { it.id !in previousIds } }
            assertEquals(1, newHistory.size)
            assertEquals(listOf(revised), runBlocking { model.store.gradesFor(newHistory.single().id) })
            val module = compose.runOnIdle { model.backgroundSync.modules.single { it.kind == CaptureKind.Grades } }
            assertEquals(checkedAt + 1, module.checkedAt)
            assertEquals(SyncStep.Complete, module.status)
            compose.onNodeWithText("同步进度").assertIsDisplayed()
        } finally {
            release.complete(Unit)
            if (entered.isCompleted) runBlocking { transactionFinished.await() }
            database.close()
        }
    }

    @Test
    fun progressViewKeepsCompletedModulesAndObservesTheNextSavedResult() = withModel { model ->
        val grades = listOf(CourseRecord(kch = "MED01", kcmc = "医学导论", cj = "优秀"))
        val issue = "考表：需要重新登录数字徐医"
        val access = CampusSession()
        access.academicVerified()
        access.academicDenied()
        access.loginFormRequired()
        runBlocking(Dispatchers.Main) {
            model.startOnlineSave(CaptureBatch(grades = grades), listOf(issue), sessions = access.sessions).await()
        }
        val previous = compose.runOnUiThread { model.backgroundSync }
        val close = compose.activity::finish
        compose.setContent {
            ToolkitTheme {
                CompositionLocalProvider(LocalSnackbar provides remember { SnackbarHostState() }) {
                    SyncStatusView(model, fullScreen = true, dismiss = close) {
                        error("查看同步详情时意外打开了 ${it.title}")
                    }
                }
            }
        }
        compose.onNodeWithText("同步进度").assertIsDisplayed()
        compose.onNodeWithText("去登录数字徐医").assertIsDisplayed()
        compose.onNodeWithText("数字徐医登录已过期，离线数据仍可查看").assertIsDisplayed()
        assertEquals(previous, compose.runOnIdle { model.backgroundSync })
        val exams = ExamCapture("2026/3", "第一学期", emptyList())
        runBlocking(Dispatchers.Main) { model.startOnlineSave(CaptureBatch(exams = exams), emptyList()).await() }
        compose.onNodeWithText("已是最新").assertIsDisplayed()
        compose.onNodeWithText("教学管理平台会话有效").assertIsDisplayed()
        compose.onNodeWithText("立即同步全部").assertIsDisplayed()
        assertEquals(SyncStep.Complete, model.backgroundSync.modules.single { it.kind == CaptureKind.Grades }.status)
        assertEquals(SyncStep.Complete, model.backgroundSync.modules.single { it.kind == CaptureKind.Exams }.status)
        assertEquals(grades, runBlocking { model.store.load().rawGrades })
        captureReviewScreen("ui-audit-sync-progress")
    }

    private fun withModel(test: (ToolkitModel) -> Unit) {
        val model = compose.runOnUiThread { ViewModelProvider(compose.activity)[ToolkitModel::class.java] }
        compose.waitUntil(5_000) { compose.runOnUiThread { model.data != null && !model.busy } }
        val backup = runBlocking { model.store.exportBackup() }
        try {
            test(model)
        } finally {
            runBlocking { model.store.restoreBackup(model.store.previewBackup(backup), replace = true) }
        }
    }
}

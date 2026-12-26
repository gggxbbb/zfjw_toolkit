package icu.gxb.xzhmu_toolkit

import org.junit.Assert.assertEquals
import org.junit.Test

class CampusSessionTest {
    @Test
    fun hallCanOpenAnIntermediatePageBeforeTheAcademicRedirect() {
        val access = CampusSession()
        assertEquals(SessionRoute.OpenPortal, access.enterPortal())
        assertEquals(SessionRoute.Continue, access.portalDestination(portalHost, "/"))
        access.portalVerified()
        assertEquals(SessionRoute.AwaitAcademic, access.portalDestination(portalHost, "/index.html"))
        assertEquals(SessionRoute.AwaitAcademic, access.portalDestination(portalHost, "/2026/index.html"))
        assertEquals(SessionRoute.Resume, access.portalDestination(academicHost, "/sso/jznewsixlogin"))
        assertEquals(SessionRoute.AcademicUnavailable, access.academicDenied())
        assertEquals(SessionHealth.Valid, access.sessions.portal)
    }

    @Test
    fun onlyAnInteractivePortalLoginExpiresThePortalSession() {
        for (stage in listOf(BrowserStage.Fetching, BrowserStage.Probing)) {
            for (host in listOf(authHost, portalHost)) {
                val access = CampusSession()
                assertEquals(SessionRoute.OpenPortal, access.redirect(stage, host, "/authserver/login"))
                assertEquals(SessionRoute.Continue, access.redirect(BrowserStage.Portal, authHost, "/authserver/login"))
                assertEquals(SessionHealth.Unknown, access.sessions.portal)
                assertEquals(SessionRoute.NeedsAuth, access.loginFormRequired())
                assertEquals(CampusSessions(SessionHealth.Expired, SessionHealth.Expired), access.sessions)
            }
        }
    }

    @Test
    fun academicRejectionAfterPortalHandoffStopsWithoutAnotherLoginPrompt() {
        val access = CampusSession()
        assertEquals(SessionRoute.OpenPortal, access.academicDenied())
        access.portalVerified()
        assertEquals(SessionRoute.AcademicUnavailable, access.academicDenied())
        assertEquals(SessionRoute.AcademicUnavailable, access.portalDestination(academicHost, "/xtgl/login_slogin.html"))
        assertEquals(SessionRoute.AcademicUnavailable, access.loginFormRequired())
        assertEquals(CampusSessions(SessionHealth.Valid, SessionHealth.Expired), access.sessions)
        access.academicVerified()
        assertEquals(SessionRoute.OpenPortal, access.academicDenied())
        assertEquals(SessionRoute.NeedsAuth, access.loginFormRequired())
    }

    @Test
    fun expiredAcademicSessionReentersPortalAndResumesTheInterruptedQuery() {
        val queue = CaptureQueue(CaptureKind.entries, CapturePurpose.DataSync)
        queue.fetch(0)
        queue.advance(SyncStep.Complete)
        queue.fetch(500)
        val access = CampusSession()
        access.academicVerified()
        assertEquals(SessionHealth.Unknown, access.sessions.portal)
        assertEquals(SessionRoute.OpenPortal, access.redirect(queue.stage, academicHost, "/xtgl/login_slogin.html"))
        assertEquals(SessionHealth.Expired, access.sessions.academic)
        assertEquals(SessionHealth.Unknown, access.sessions.portal)
        queue.stage = BrowserStage.Portal
        assertEquals(SessionRoute.Continue, access.redirect(queue.stage, authHost, "/authserver/login"))
        assertEquals(SessionRoute.Continue, access.redirect(queue.stage, portalHost, "/2026/index.html"))
        access.portalVerified()
        assertEquals(SessionRoute.Resume, access.portalDestination(academicHost, "/xtgl/index_initMenu.html"))
        queue.fetch(1_000)
        assertEquals(CaptureKind.Plan, queue.current)
        assertEquals(SyncStep.Complete, queue.progress(CaptureKind.Grades))
        access.academicVerified()
        assertEquals(CampusSessions(SessionHealth.Valid, SessionHealth.Valid), access.sessions)
    }
}

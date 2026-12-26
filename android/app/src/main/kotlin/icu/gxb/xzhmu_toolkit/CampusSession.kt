package icu.gxb.xzhmu_toolkit

internal data class CampusSessions(
    val portal: SessionHealth = SessionHealth.Unknown,
    val academic: SessionHealth = SessionHealth.Unknown,
)

internal enum class SessionRoute { Continue, OpenPortal, AwaitAcademic, Resume, AcademicUnavailable, NeedsAuth }

internal class CampusSession {
    var sessions = CampusSessions()
        private set
    private var portalAttempted = false

    fun redirect(stage: BrowserStage, host: String?, path: String): SessionRoute {
        if (stage != BrowserStage.Fetching && stage != BrowserStage.Probing) return SessionRoute.Continue
        if (host == portalHost || host == authHost || host == academicHost && isLogin(path)) {
            return academicDenied()
        }
        return SessionRoute.Continue
    }

    fun academicDenied(): SessionRoute {
        sessions = sessions.copy(academic = SessionHealth.Expired)
        if (portalAttempted) return SessionRoute.AcademicUnavailable
        return enterPortal()
    }

    fun enterPortal(): SessionRoute {
        portalAttempted = true
        sessions = sessions.copy(portal = SessionHealth.Unknown)
        return SessionRoute.OpenPortal
    }

    fun loginFormRequired(): SessionRoute {
        // 已经从办事大厅打开服务时，教务单独要求验证不能判定门户过期。
        if (sessions.portal == SessionHealth.Valid) return SessionRoute.AcademicUnavailable
        sessions = sessions.copy(portal = SessionHealth.Expired)
        return SessionRoute.NeedsAuth
    }

    fun portalDestination(host: String?, path: String): SessionRoute {
        // 办事大厅打开服务时会先加载 /index.html，随后跳转到教务单点登录页。
        if (host == portalHost && path in portalHomePaths && sessions.portal == SessionHealth.Valid) {
            return SessionRoute.AwaitAcademic
        }
        if (host != academicHost) return SessionRoute.Continue
        if (isLogin(path) || path == "/") {
            sessions = sessions.copy(academic = SessionHealth.Expired)
            return SessionRoute.AcademicUnavailable
        }
        return SessionRoute.Resume
    }

    fun portalVerified() {
        sessions = sessions.copy(portal = SessionHealth.Valid)
    }

    fun academicVerified() {
        sessions = sessions.copy(academic = SessionHealth.Valid)
        portalAttempted = false
    }

    private fun isLogin(path: String) = path.contains("login_slogin", ignoreCase = true)
}

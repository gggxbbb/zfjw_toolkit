package icu.gxb.xzhmu_toolkit

import android.accounts.*
import android.app.Service
import android.content.*
import android.os.Bundle
import android.util.Log
import kotlinx.coroutines.runBlocking

class CalendarAccountService : Service() {
    private val authenticator by lazy {
        object : AbstractAccountAuthenticator(this) {
            private fun unsupported(): Bundle = Bundle().apply {
                putInt(AccountManager.KEY_ERROR_CODE, AccountManager.ERROR_CODE_UNSUPPORTED_OPERATION)
                putString(AccountManager.KEY_ERROR_MESSAGE, "请在徐医工具箱的设置中管理系统日历")
            }
            override fun editProperties(r: AccountAuthenticatorResponse, type: String) = unsupported()
            override fun addAccount(r: AccountAuthenticatorResponse, type: String, token: String?,
                features: Array<out String>?, options: Bundle?) = unsupported()
            override fun confirmCredentials(r: AccountAuthenticatorResponse, a: Account, options: Bundle?) = unsupported()
            override fun getAuthToken(r: AccountAuthenticatorResponse, a: Account, token: String, options: Bundle?) = unsupported()
            override fun getAuthTokenLabel(token: String) = token
            override fun updateCredentials(r: AccountAuthenticatorResponse, a: Account, token: String?, options: Bundle?) = unsupported()
            override fun hasFeatures(r: AccountAuthenticatorResponse, a: Account, features: Array<out String>) =
                Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, features.isEmpty()) }
        }
    }
    override fun onBind(intent: Intent) = authenticator.iBinder
}

class CalendarSyncService : Service() {
    private val adapter by lazy {
        object : AbstractThreadedSyncAdapter(this, true) {
            override fun onPerformSync(account: Account, extras: Bundle, authority: String,
                provider: ContentProviderClient, result: SyncResult) {
                val database = ToolkitDatabase.open(context)
                try {
                    runBlocking { SystemCalendar(context).refresh(database) }
                } catch (error: SecurityException) {
                    result.stats.numAuthExceptions++
                    Log.w("SystemCalendar", "同步需要日历权限", error)
                } catch (error: Exception) {
                    result.databaseError = true
                    Log.e("SystemCalendar", "日历同步失败", error)
                } finally {
                    database.close()
                }
            }
        }
    }
    override fun onBind(intent: Intent) = adapter.syncAdapterBinder
}

package ee.nano.sync

import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException

internal class FirstLaunchSignOut(
    private val databaseExisted: Boolean,
    private val hasSession: () -> Boolean,
    private val signOut: () -> Unit,
) {
    fun run(): Boolean {
        if (databaseExisted) return false
        return try {
            if (hasSession()) {
                signOut()
                AppLog.w(TAG, "Signed out the Keychain session left by an earlier install")
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "The session of an earlier install was not signed out", e)
            false
        }
    }

    private companion object {
        const val TAG = "FirstLaunchSignOut"
    }
}

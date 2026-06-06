package ee.ohuseire.oie

import android.app.Application
import android.util.Log

class OieApp : Application() {

    var firebaseAvailable = false
        private set

    override fun onCreate() {
        super.onCreate()
        firebaseAvailable = checkFirebase()
    }

    private fun checkFirebase(): Boolean = try {
        com.google.firebase.FirebaseApp.getInstance()
        true
    } catch (e: Exception) {
        Log.w(TAG, "Firebase not available (placeholder google-services.json?): ${e.message}")
        false
    }

    companion object {
        private const val TAG = "OieApp"
    }
}

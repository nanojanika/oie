package ee.nano.sync

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.app.PollenApp

class FirebaseProviderImpl(private val context: Context) : IFirebaseProvider {

    override val isAvailable: Boolean
        get() = (context.applicationContext as? PollenApp)?.firebaseAvailable ?: true

    override val auth: FirebaseAuth
        get() = FirebaseAuth.getInstance()

    override val firestore: FirebaseFirestore
        get() = FirebaseFirestore.getInstance()
}

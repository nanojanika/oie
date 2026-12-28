package ee.nano.sync

import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class DependentTargetResolver(
    private val dependents: StateFlow<List<DependentPerson>>,
    private val dependentsConfirmedFor: StateFlow<String?>,
    private val linkedChildren: StateFlow<List<LinkedChild>>,
    private val signedIn: StateFlow<String?>,
    private val wait: Duration = DEPENDENTS_WAIT
) {
    class DependentsNotLoadedException : IllegalStateException("The dependents list has not loaded")

    class UserChangedException : IllegalStateException("The user changed")

    fun known(uid: String, currentUid: String): Boolean? = when {
        uid == currentUid -> false
        dependents.value.any { it.id == uid } -> true
        dependentsConfirmedFor.value == currentUid -> false
        linkedChildren.value.any { it.uid == uid } -> false
        else -> null
    }

    suspend fun resolve(uid: String, currentUid: String): Boolean {
        known(uid, currentUid)?.let { return it }
        withTimeoutOrNull(wait) {
            combine(dependents, dependentsConfirmedFor, linkedChildren, signedIn) { _, _, _, now ->
                now != currentUid || known(uid, currentUid) != null
            }.first { it }
        }
        if (signedIn.value != currentUid) throw UserChangedException()
        return known(uid, currentUid) ?: throw DependentsNotLoadedException()
    }

    companion object {
        internal val DEPENDENTS_WAIT = 3.seconds
    }
}

package ee.nano.sync

import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.sync.RelationCommands
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

enum class PairingStatus { IDLE, GENERATED, SUCCESS, FAILED, EXPIRED }

internal fun shareTapMakesCode(code: String?, status: PairingStatus): Boolean = code == null || status == PairingStatus.SUCCESS

internal class PairingController(
    private val scope: CoroutineScope,
    private val relationCommands: RelationCommands,
    private val onChildUnlinked: (String) -> Unit
) {

    private val _pairingStatus = MutableStateFlow(PairingStatus.IDLE)
    val pairingStatus: StateFlow<PairingStatus> = _pairingStatus.asStateFlow()

    private var pairingTimeoutJob: Job? = null

    private val _pairingCode = MutableStateFlow<String?>(null)
    val pairingCode: StateFlow<String?> = _pairingCode.asStateFlow()

    private var knownParentUids: Set<String> = emptySet()
    private var parentsAtCode: Set<String> = emptySet()

    fun generatePairingCode() {
        if (_pairingStatus.value == PairingStatus.SUCCESS) reset()
        scope.launch {
            val generated = relationCommands.generatePairingCode()
            val code = generated?.code
            _pairingCode.value = code
            if (generated != null && code != null) {
                parentsAtCode = knownParentUids
                _pairingStatus.value = PairingStatus.GENERATED
                relationCommands.listenToPairingCodeDeletion(code) {
                    if (_pairingCode.value == code && _pairingStatus.value == PairingStatus.GENERATED) {
                        _pairingStatus.value = PairingStatus.FAILED
                    }
                }
                startPairingTimeout(code, (PAIRING_CODE_LIFETIME - generated.sinceCreatedMs.milliseconds).coerceAtLeast(Duration.ZERO))
            }
        }
    }

    fun reset() {
        pairingTimeoutJob?.cancel()
        _pairingCode.value = null
        _pairingStatus.value = PairingStatus.IDLE
        parentsAtCode = emptySet()
    }

    private fun startPairingTimeout(code: String, remaining: Duration) {
        pairingTimeoutJob?.cancel()
        pairingTimeoutJob = scope.launch {
            delay(remaining)
            if (_pairingCode.value == code && _pairingStatus.value == PairingStatus.GENERATED) {
                _pairingStatus.value = PairingStatus.EXPIRED
                relationCommands.withdrawPairingCode(code)
            }
        }
    }

    fun onLinkedParents(parents: List<LinkedParent>) {
        knownParentUids = parents.mapTo(mutableSetOf()) { it.uid }
        if (_pairingStatus.value == PairingStatus.GENERATED && parents.any { it.uid !in parentsAtCode }) {
            _pairingStatus.value = PairingStatus.SUCCESS
            pairingTimeoutJob?.cancel()
        }
    }

    suspend fun previewChildLinkByCode(code: String): ChildLinkPreview? =
        relationCommands.previewChildByCode(code.uppercase())

    suspend fun linkChildByCodeAndWait(code: String, allowExistingUpdate: Boolean): LinkedChild? =
        relationCommands.linkChildByCode(code.uppercase(), allowExistingUpdate)

    fun linkChildByCode(code: String, allowExistingUpdate: Boolean) {
        scope.launch {
            relationCommands.linkChildByCode(code.uppercase(), allowExistingUpdate)
        }
    }

    fun unlinkChild(uid: String) {
        relationCommands.unlinkChild(uid)
        onChildUnlinked(uid)
    }

    private companion object {
        val PAIRING_CODE_LIFETIME = 10.minutes
    }
}

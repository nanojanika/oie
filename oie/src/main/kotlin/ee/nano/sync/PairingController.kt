package ee.nano.sync

import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.LinkedParent
import ee.nano.domain.sync.RelationCommands
import ee.nano.sync.SyncViewModel.PairingStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

    fun generatePairingCode() {
        scope.launch {
            val code = relationCommands.generatePairingCode()
            _pairingCode.value = code
            if (code != null) {
                _pairingStatus.value = PairingStatus.GENERATED
                relationCommands.listenToPairingCodeDeletion(code) {
                    if (_pairingStatus.value == PairingStatus.GENERATED) {
                        _pairingStatus.value = PairingStatus.FAILED
                    }
                }
                startPairingTimeout()
            }
        }
    }

    private fun startPairingTimeout() {
        pairingTimeoutJob?.cancel()
        pairingTimeoutJob = scope.launch {
            delay(PAIRING_CODE_LIFETIME_MS)
            if (_pairingStatus.value == PairingStatus.GENERATED) {
                _pairingStatus.value = PairingStatus.EXPIRED
            }
        }
    }

    fun onLinkedParents(parents: List<LinkedParent>) {
        if (_pairingStatus.value == PairingStatus.GENERATED && parents.isNotEmpty()) {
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
        const val PAIRING_CODE_LIFETIME_MS = 10 * 60 * 1000L
    }
}
